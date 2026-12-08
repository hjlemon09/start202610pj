package com.sapcommerce.ancestor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Resolves the {@code extends} names of the analyzed source types to fully qualified names and follows them up to the
 * topmost ancestor.
 * <p>
 * Simple names are looked up in the order of the Java language: member types of the enclosing types, types of the
 * same file and single-type imports, the same package, on-demand ({@code .*}) imports, then {@code java.lang}.
 * Types outside the analyzed sources are checked against the running JDK only (java.*, javax.* …); for other
 * outside types the name is decided from the imports when that is certain, and is UNRESOLVED otherwise.
 * <p>
 * When a fully qualified name is declared in several analyzed files (an addon's {@code acceleratoraddon/web/src} and
 * its copy in a storefront's {@code web/addonsrc}, for example), the declaration closest to the referring file is used:
 * the one in the same extension, else the one in the nearest extension reached through {@code requires-extension}
 * (direct dependencies first), else the first one in resource-files.csv order.
 */
public final class TypeResolver {
    /** How a type name was found. */
    public enum Status {
        /** Declared in the analyzed .java files. */
        SOURCE,
        /** A JDK class (java.*, javax.* …); its own parents are followed through the running JDK. */
        JDK,
        /** A class of a jar extracted by jar-decompiler; its parents are read from the class file and followed. */
        JAR,
        /** Not in the analyzed sources, the JDK nor the jars; the name is certain but its parents cannot be followed. */
        EXTERNAL,
        /** Not in the analyzed sources and the fully qualified name cannot be decided (several on-demand imports). */
        UNRESOLVED,
        /** The extends chain comes back to a type already on it. */
        CYCLE
    }

    /** How one of several declarations of the same name was chosen (see {@link #findSource}). */
    public static final String SAME_EXTENSION = "SAME_EXTENSION", REQUIRED_EXTENSION = "REQUIRED_EXTENSION",
            REPORT_ORDER = "REPORT_ORDER";

    /**
     * A resolved type name; {@code decl} is set for SOURCE. {@code candidates}: possible names when UNRESOLVED.
     * {@code selectedBy}: for a name declared in several analyzed files, how the declaration was chosen
     * (SAME_EXTENSION, REQUIRED_EXTENSION or REPORT_ORDER); empty otherwise.
     */
    public record Ref(String name, Status status, JavaSourceParser.TypeDecl decl, List<String> candidates, String selectedBy) {
        public Ref(String name, Status status, JavaSourceParser.TypeDecl decl, List<String> candidates) {
            this(name, status, decl, candidates, "");
        }

        /** Identity of the type: its name, plus its file when it is an analyzed declaration (names may repeat). */
        public String key() {
            return decl == null ? name : name + '\u0000' + decl.owner;
        }
    }

    /**
     * Ancestry of one type: its topmost ancestors, for each of them the path from this type up to it (the first one
     * found along the parents in declaration order), the longest extends path length, and the chain along first parents.
     */
    public record Ancestry(List<Ref> roots, List<List<Ref>> paths, int depth, List<String> chain) {
        static Ancestry leaf(Ref r) {
            return new Ancestry(List.of(r), List.of(List.of(r)), 0, List.of(r.name()));
        }
    }

    /** Context of a declaration: its file's extension, package and imports. */
    record Context(String extension, String packageName, List<String> imports, List<String> wildcardImports,
            List<JavaSourceParser.TypeDecl> fileTypes) {
    }

    private final Map<String, JavaSourceParser.TypeDecl> index = new LinkedHashMap<>();
    private final Map<String, List<JavaSourceParser.TypeDecl>> duplicates = new LinkedHashMap<>();
    private final Map<JavaSourceParser.TypeDecl, Context> contexts = new IdentityHashMap<>();
    private final Map<JavaSourceParser.TypeDecl, Ancestry> memo = new IdentityHashMap<>();
    private final Map<String, Optional<Class<?>>> jdk = new HashMap<>();
    private final Map<String, Ancestry> jarMemo = new HashMap<>();
    private final JarClassIndex jars; // null: jar-decompiler output not used
    private final Map<String, List<String>> requires; // extension -> its requires-extension names
    private final Map<String, Map<String, Integer>> distances = new HashMap<>();

    public TypeResolver() {
        this(null);
    }

    public TypeResolver(JarClassIndex jars) {
        this(jars, Map.of());
    }

    /** {@code requires}: requires-extension of each extension; used to choose among declarations of the same name. */
    public TypeResolver(JarClassIndex jars, Map<String, List<String>> requires) {
        this.jars = jars;
        this.requires = requires;
    }

    /**
     * Adds every type of a parsed file (member types included) of {@code extension}. The first declaration of a name is
     * the default; the others are kept in {@link #duplicates()} and chosen by extension (see {@link #findSource}).
     */
    void add(JavaSourceParser.SourceFile file, Object owner, String extension) {
        Context c = new Context(extension, file.packageName(), file.imports(), file.wildcardImports(), file.types());
        for (JavaSourceParser.TypeDecl d : file.types()) add(d, c, owner);
    }

    private void add(JavaSourceParser.TypeDecl d, Context c, Object owner) {
        d.owner = owner;
        contexts.put(d, c);
        JavaSourceParser.TypeDecl first = index.putIfAbsent(d.fqn, d);
        if (first != null) duplicates.computeIfAbsent(d.fqn, k -> new ArrayList<>(List.of(first))).add(d);
        for (JavaSourceParser.TypeDecl m : d.members) add(m, c, owner);
    }

    /** Fully qualified names declared more than once, with every declaration in resource-files.csv order. */
    public Map<String, List<JavaSourceParser.TypeDecl>> duplicates() {
        return duplicates;
    }

    public int typeCount() {
        return index.size();
    }

    /** Direct parents: extends of a class (at most one) or of an interface (several). Enums and records have none. */
    public List<Ref> parents(JavaSourceParser.TypeDecl d) {
        List<Ref> out = new ArrayList<>();
        for (String name : d.extendsNames) out.add(resolve(name, d));
        return out;
    }

    public List<Ref> interfaces(JavaSourceParser.TypeDecl d) {
        List<Ref> out = new ArrayList<>();
        for (String name : d.implementsNames) out.add(resolve(name, d));
        return out;
    }

    public Ancestry ancestry(JavaSourceParser.TypeDecl d) {
        return ancestry(d, Set.of());
    }

    private Ancestry ancestry(JavaSourceParser.TypeDecl d, Set<JavaSourceParser.TypeDecl> path) {
        Ancestry known = memo.get(d);
        if (known != null) return known;
        List<Ref> parents = parents(d);
        if (parents.isEmpty()) {
            Ancestry self = Ancestry.leaf(new Ref(d.fqn, Status.SOURCE, d, List.of()));
            memo.put(d, self);
            return self;
        }
        Set<JavaSourceParser.TypeDecl> onPath = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        onPath.addAll(path);
        onPath.add(d);
        Merge m = new Merge(new Ref(d.fqn, Status.SOURCE, d, List.of()));
        for (Ref p : parents) {
            if (p.status() == Status.SOURCE && onPath.contains(p.decl()))
                m.add(Ancestry.leaf(new Ref(p.name(), Status.CYCLE, p.decl(), List.of())));
            else if (p.status() == Status.SOURCE) m.add(ancestry(p.decl(), onPath));
            else if (p.status() == Status.JDK) m.add(jdkAncestry(jdkClass(p.name())));
            else if (p.status() == Status.JAR) m.add(jarAncestry(p.name(), List.of()));
            else m.add(Ancestry.leaf(p));
        }
        Ancestry result = m.build();
        if (!m.cycle) memo.put(d, result); // results inside a cycle depend on where the walk entered it
        return result;
    }

    /** Ancestry of a type from the ancestries of its direct parents, in declaration order. */
    private static final class Merge {
        final Ref self;
        final List<Ref> roots = new ArrayList<>();
        final List<List<Ref>> paths = new ArrayList<>();
        int depth;
        List<String> chain;
        boolean cycle;

        Merge(Ref self) {
            this.self = self;
        }

        void add(Ancestry a) {
            for (int i = 0; i < a.roots().size(); i++) {
                Ref r = a.roots().get(i);
                if (roots.stream().anyMatch(x -> x.key().equals(r.key()))) continue; // first path found is kept
                roots.add(r);
                List<Ref> p = new ArrayList<>();
                p.add(self);
                p.addAll(a.paths().get(i));
                paths.add(List.copyOf(p));
                cycle |= r.status() == Status.CYCLE;
            }
            depth = Math.max(depth, 1 + a.depth());
            if (chain == null) {
                List<String> c = new ArrayList<>();
                c.add(self.name());
                c.addAll(a.chain());
                chain = List.copyOf(c);
            }
        }

        Ancestry build() {
            return new Ancestry(List.copyOf(roots), List.copyOf(paths), depth, chain);
        }
    }

    /**
     * Ancestry of a JDK class through reflection: its superclass (java.lang.Object not counted) or, for an interface,
     * its super-interfaces, up to the top.
     */
    private Ancestry jdkAncestry(Class<?> c) {
        String name = c.getName().replace('$', '.');
        List<Class<?>> parents = new ArrayList<>();
        if (c.isInterface()) parents.addAll(List.of(c.getInterfaces()));
        else if (c.getSuperclass() != null && c.getSuperclass() != Object.class) parents.add(c.getSuperclass());
        if (parents.isEmpty()) return Ancestry.leaf(new Ref(name, Status.JDK, null, List.of()));
        Merge m = new Merge(new Ref(name, Status.JDK, null, List.of()));
        for (Class<?> p : parents) m.add(jdkAncestry(p));
        return m.build();
    }

    /**
     * Ancestry of a jar class from its class file header. A parent is looked up like a fully qualified name in the
     * sources: analyzed sources, then the JDK, then the jars; otherwise it is EXTERNAL.
     */
    private Ancestry jarAncestry(String name, List<String> path) {
        Ancestry known = jarMemo.get(name);
        if (known != null) return known;
        JarClassIndex.Header h = jars.header(name);
        List<String> parents = h == null ? List.of() : h.parents();
        if (parents.isEmpty()) {
            Ancestry self = Ancestry.leaf(new Ref(name, Status.JAR, null, List.of()));
            jarMemo.put(name, self);
            return self;
        }
        List<String> onPath = new ArrayList<>(path);
        onPath.add(name);
        Merge m = new Merge(new Ref(name, Status.JAR, null, List.of()));
        for (String p : parents) {
            Ref ref = resolveQualified(p);
            if (ref.status() == Status.SOURCE) m.add(ancestry(ref.decl()));
            else if (ref.status() == Status.JDK) m.add(jdkAncestry(jdkClass(ref.name())));
            else if (ref.status() == Status.JAR && onPath.contains(ref.name()))
                m.add(Ancestry.leaf(new Ref(ref.name(), Status.CYCLE, null, List.of())));
            else if (ref.status() == Status.JAR) m.add(jarAncestry(ref.name(), onPath));
            else m.add(Ancestry.leaf(ref));
        }
        Ancestry result = m.build();
        if (!m.cycle) jarMemo.put(name, result);
        return result;
    }

    /**
     * A canonical name read from a jar class: analyzed sources, JDK, jars, else EXTERNAL. A jar class belongs to no
     * extension, so of several declarations in the sources the first one (resource-files.csv order) is used.
     */
    private Ref resolveQualified(String fqn) {
        Ref hit = findSource(fqn, null);
        return hit != null ? hit : external(fqn);
    }

    /**
     * The analyzed declaration of a fully qualified name as seen from {@code from} (null: no referring declaration), or
     * null when it is not in the analyzed sources. Of several declarations: the one in from's extension, else the one in
     * the extension nearest to it along requires-extension (fewest steps), else the first in resource-files.csv order.
     * Several declarations at the same nearest distance are decided by resource-files.csv order too.
     */
    Ref findSource(String fqn, JavaSourceParser.TypeDecl from) {
        JavaSourceParser.TypeDecl first = index.get(fqn);
        if (first == null) return null;
        List<JavaSourceParser.TypeDecl> all = duplicates.get(fqn);
        if (all == null) return source(first);
        Map<String, Integer> dist = from == null ? Map.of() : distances(contexts.get(from).extension());
        JavaSourceParser.TypeDecl best = null;
        int bestDistance = Integer.MAX_VALUE;
        boolean tie = false;
        for (JavaSourceParser.TypeDecl d : all) {
            Integer x = dist.get(contexts.get(d).extension());
            if (x == null) continue;
            if (x < bestDistance) {
                best = d;
                bestDistance = x;
                tie = false;
            } else if (x == bestDistance) {
                tie = true;
            }
        }
        if (best == null) return source(first, REPORT_ORDER);
        return source(best, tie ? REPORT_ORDER : bestDistance == 0 ? SAME_EXTENSION : REQUIRED_EXTENSION);
    }

    /** Steps from {@code extension} to every extension it requires, directly or not (itself: 0). Breadth first. */
    private Map<String, Integer> distances(String extension) {
        return distances.computeIfAbsent(extension, start -> {
            Map<String, Integer> out = new HashMap<>();
            out.put(start, 0);
            java.util.ArrayDeque<String> queue = new java.util.ArrayDeque<>(List.of(start));
            while (!queue.isEmpty()) {
                String e = queue.poll();
                for (String next : requires.getOrDefault(e, List.of())) {
                    if (out.containsKey(next)) continue;
                    out.put(next, out.get(e) + 1);
                    queue.add(next);
                }
            }
            return out;
        });
    }

    /** A name not in the analyzed sources: JDK, then the jars, else EXTERNAL. */
    private Ref external(String fqn) {
        Class<?> c = jdkClass(fqn);
        if (c != null) return new Ref(c.getName().replace('$', '.'), Status.JDK, null, List.of());
        if (inJars(fqn)) return new Ref(fqn, Status.JAR, null, List.of());
        return new Ref(fqn, Status.EXTERNAL, null, List.of());
    }

    private boolean inJars(String fqn) {
        return jars != null && jars.find(fqn) != null;
    }

    /** Resolves a type name as written in {@code d}'s extends/implements clause. */
    public Ref resolve(String written, JavaSourceParser.TypeDecl d) {
        Ref r = resolveName(written, d);
        return r.status() == Status.EXTERNAL ? external(r.name()) : r;
    }

    private Ref resolveName(String written, JavaSourceParser.TypeDecl d) {
        Context c = contexts.get(d);
        int dot = written.indexOf('.');
        String first = dot < 0 ? written : written.substring(0, dot);
        String rest = dot < 0 ? "" : written.substring(dot);
        if (dot > 0 && Character.isLowerCase(first.charAt(0))) { // fully qualified (package names are lower case)
            Ref hit = findSource(written, d);
            return hit != null ? hit : new Ref(written, Status.EXTERNAL, null, List.of());
        }
        Ref base = resolveSimple(first, d, c);
        if (rest.isEmpty() || base.status() == Status.UNRESOLVED) {
            if (base.status() == Status.UNRESOLVED && !rest.isEmpty()) {
                List<String> candidates = base.candidates().stream().map(x -> x + rest).toList();
                return new Ref(written, Status.UNRESOLVED, null, candidates);
            }
            return base;
        }
        String fqn = base.name() + rest;
        Ref hit = findSource(fqn, d);
        if (hit != null) return hit;
        // Outer type in the sources but the member type is not (inherited member type, or not declared): keep the name.
        return new Ref(fqn, base.status() == Status.SOURCE ? Status.UNRESOLVED : Status.EXTERNAL, null,
                base.status() == Status.SOURCE ? List.of(fqn) : List.of());
    }

    private Ref resolveSimple(String s, JavaSourceParser.TypeDecl d, Context c) {
        // 1) Member types of the enclosing types (and the enclosing types themselves).
        for (JavaSourceParser.TypeDecl e = d.outer; e != null; e = e.outer) {
            for (JavaSourceParser.TypeDecl m : e.members) if (m.name.equals(s)) return source(m);
            if (e.name.equals(s)) return source(e);
        }
        // 2) Types of the same file, then single-type imports.
        for (JavaSourceParser.TypeDecl top : c.fileTypes()) if (top.name.equals(s)) return source(top);
        for (String imp : c.imports()) {
            if (imp.equals(s) || imp.endsWith("." + s)) return known(imp, d);
        }
        // 3) Same package.
        String samePackage = c.packageName().isEmpty() ? s : c.packageName() + "." + s;
        Ref hit = findSource(samePackage, d);
        if (hit != null) return hit;
        if (inJars(samePackage)) return new Ref(samePackage, Status.EXTERNAL, null, List.of()); // same package in a jar
        // 4) On-demand imports, 5) java.lang.
        for (String w : c.wildcardImports()) {
            hit = findSource(w + "." + s, d);
            if (hit != null) return hit;
        }
        for (String w : c.wildcardImports())
            if (inJdk(w + "." + s)) return new Ref(w + "." + s, Status.EXTERNAL, null, List.of());
        List<String> inJars = c.wildcardImports().stream().map(w -> w + "." + s).filter(this::inJars).toList();
        if (inJars.size() == 1) return new Ref(inJars.get(0), Status.EXTERNAL, null, List.of());
        if (inJdk("java.lang." + s)) return new Ref("java.lang." + s, Status.EXTERNAL, null, List.of());
        // Not found anywhere: without on-demand imports it can only be a type of the same package outside the sources.
        if (c.wildcardImports().isEmpty()) return new Ref(samePackage, Status.EXTERNAL, null, List.of());
        List<String> candidates = new ArrayList<>();
        candidates.add(samePackage);
        for (String w : c.wildcardImports()) candidates.add(w + "." + s);
        return new Ref(s, Status.UNRESOLVED, null, List.copyOf(candidates));
    }

    private Ref source(JavaSourceParser.TypeDecl d) {
        return source(d, "");
    }

    private Ref source(JavaSourceParser.TypeDecl d, String selectedBy) {
        return new Ref(d.fqn, Status.SOURCE, d, List.of(), selectedBy);
    }

    private Ref known(String fqn, JavaSourceParser.TypeDecl from) {
        Ref hit = findSource(fqn, from);
        return hit != null ? hit : new Ref(fqn, Status.EXTERNAL, null, List.of());
    }

    /** Whether the running JDK has this class (java.*, javax.* …); application classes are never loaded. */
    private boolean inJdk(String fqn) {
        return jdkClass(fqn) != null;
    }

    /**
     * The JDK class of a canonical name ({@code java.util.Map.Entry} is tried as {@code java.util.Map$Entry} too), or
     * null. Only the platform class loader is asked, so classes of the analyzed application are never loaded.
     */
    private Class<?> jdkClass(String fqn) {
        return jdk.computeIfAbsent(fqn, n -> {
            String binary = n;
            while (true) {
                try {
                    return Optional.of(Class.forName(binary, false, ClassLoader.getPlatformClassLoader()));
                } catch (ClassNotFoundException | LinkageError e) {
                    int dot = binary.lastIndexOf('.');
                    if (dot < 0) return Optional.<Class<?>>empty();
                    binary = binary.substring(0, dot) + "$" + binary.substring(dot + 1);
                }
            }
        }).orElse(null);
    }
}
