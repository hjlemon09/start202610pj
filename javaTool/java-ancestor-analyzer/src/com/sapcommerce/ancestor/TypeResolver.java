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

    /** A resolved type name; {@code decl} is set for SOURCE. {@code candidates}: possible names when UNRESOLVED. */
    public record Ref(String name, Status status, JavaSourceParser.TypeDecl decl, List<String> candidates) {
    }

    /** Ancestry of one type: its topmost ancestors, the longest extends path length, and the chain along first parents. */
    public record Ancestry(List<Ref> roots, int depth, List<String> chain) {
    }

    /** Context of a declaration: its file's package and imports. */
    record Context(String packageName, List<String> imports, List<String> wildcardImports, List<JavaSourceParser.TypeDecl> fileTypes) {
    }

    private final Map<String, JavaSourceParser.TypeDecl> index = new LinkedHashMap<>();
    private final Map<String, List<JavaSourceParser.TypeDecl>> duplicates = new LinkedHashMap<>();
    private final Map<JavaSourceParser.TypeDecl, Context> contexts = new IdentityHashMap<>();
    private final Map<JavaSourceParser.TypeDecl, Ancestry> memo = new IdentityHashMap<>();
    private final Map<String, Optional<Class<?>>> jdk = new HashMap<>();
    private final Map<String, Ancestry> jarMemo = new HashMap<>();
    private final JarClassIndex jars; // null: jar-decompiler output not used

    public TypeResolver() {
        this(null);
    }

    public TypeResolver(JarClassIndex jars) {
        this.jars = jars;
    }

    /** Adds every type of a parsed file (member types included). The first declaration of a name wins. */
    void add(JavaSourceParser.SourceFile file, Object owner) {
        Context c = new Context(file.packageName(), file.imports(), file.wildcardImports(), file.types());
        for (JavaSourceParser.TypeDecl d : file.types()) add(d, c, owner);
    }

    private void add(JavaSourceParser.TypeDecl d, Context c, Object owner) {
        d.owner = owner;
        contexts.put(d, c);
        JavaSourceParser.TypeDecl first = index.putIfAbsent(d.fqn, d);
        if (first != null) duplicates.computeIfAbsent(d.fqn, k -> new ArrayList<>(List.of(first))).add(d);
        for (JavaSourceParser.TypeDecl m : d.members) add(m, c, owner);
    }

    /** Fully qualified names declared more than once, with every declaration (the first one is used). */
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
            Ancestry self = new Ancestry(List.of(new Ref(d.fqn, Status.SOURCE, d, List.of())), 0, List.of(d.fqn));
            memo.put(d, self);
            return self;
        }
        Set<JavaSourceParser.TypeDecl> onPath = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        onPath.addAll(path);
        onPath.add(d);
        List<Ref> roots = new ArrayList<>();
        int depth = 0;
        List<String> chain = null;
        boolean cycle = false;
        for (Ref p : parents) {
            List<String> sub;
            if (p.status() == Status.SOURCE && onPath.contains(p.decl())) {
                addRoot(roots, new Ref(p.name(), Status.CYCLE, p.decl(), List.of()));
                depth = Math.max(depth, 1);
                sub = List.of(p.name());
                cycle = true;
            } else if (p.status() == Status.SOURCE) {
                Ancestry a = ancestry(p.decl(), onPath);
                for (Ref r : a.roots()) addRoot(roots, r);
                depth = Math.max(depth, 1 + a.depth());
                sub = a.chain();
                cycle |= a.roots().stream().anyMatch(r -> r.status() == Status.CYCLE);
            } else if (p.status() == Status.JDK) {
                Ancestry a = jdkAncestry(jdkClass(p.name()));
                for (Ref r : a.roots()) addRoot(roots, r);
                depth = Math.max(depth, 1 + a.depth());
                sub = a.chain();
            } else if (p.status() == Status.JAR) {
                Ancestry a = jarAncestry(p.name(), List.of());
                for (Ref r : a.roots()) addRoot(roots, r);
                depth = Math.max(depth, 1 + a.depth());
                sub = a.chain();
                cycle |= a.roots().stream().anyMatch(r -> r.status() == Status.CYCLE);
            } else {
                addRoot(roots, p);
                depth = Math.max(depth, 1);
                sub = List.of(p.name());
            }
            if (chain == null) {
                chain = new ArrayList<>();
                chain.add(d.fqn);
                chain.addAll(sub);
            }
        }
        Ancestry result = new Ancestry(List.copyOf(roots), depth, List.copyOf(chain));
        if (!cycle) memo.put(d, result); // results inside a cycle depend on where the walk entered it
        return result;
    }

    private static void addRoot(List<Ref> roots, Ref r) {
        for (Ref x : roots) if (x.name().equals(r.name())) return;
        roots.add(r);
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
        if (parents.isEmpty()) return new Ancestry(List.of(new Ref(name, Status.JDK, null, List.of())), 0, List.of(name));
        List<Ref> roots = new ArrayList<>();
        int depth = 0;
        List<String> chain = null;
        for (Class<?> p : parents) {
            Ancestry a = jdkAncestry(p);
            for (Ref r : a.roots()) addRoot(roots, r);
            depth = Math.max(depth, 1 + a.depth());
            if (chain == null) {
                chain = new ArrayList<>();
                chain.add(name);
                chain.addAll(a.chain());
            }
        }
        return new Ancestry(List.copyOf(roots), depth, List.copyOf(chain));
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
            Ancestry self = new Ancestry(List.of(new Ref(name, Status.JAR, null, List.of())), 0, List.of(name));
            jarMemo.put(name, self);
            return self;
        }
        List<String> onPath = new ArrayList<>(path);
        onPath.add(name);
        List<Ref> roots = new ArrayList<>();
        int depth = 0;
        List<String> chain = null;
        boolean cycle = false;
        for (String p : parents) {
            Ref ref = resolveQualified(p);
            Ancestry a;
            if (ref.status() == Status.SOURCE) a = ancestry(ref.decl());
            else if (ref.status() == Status.JDK) a = jdkAncestry(jdkClass(ref.name()));
            else if (ref.status() == Status.JAR && onPath.contains(ref.name()))
                a = new Ancestry(List.of(new Ref(ref.name(), Status.CYCLE, null, List.of())), 0, List.of(ref.name()));
            else if (ref.status() == Status.JAR) a = jarAncestry(ref.name(), onPath);
            else a = new Ancestry(List.of(ref), 0, List.of(ref.name()));
            for (Ref r : a.roots()) addRoot(roots, r);
            cycle |= a.roots().stream().anyMatch(r -> r.status() == Status.CYCLE);
            depth = Math.max(depth, 1 + a.depth());
            if (chain == null) {
                chain = new ArrayList<>();
                chain.add(name);
                chain.addAll(a.chain());
            }
        }
        Ancestry result = new Ancestry(List.copyOf(roots), depth, List.copyOf(chain));
        if (!cycle) jarMemo.put(name, result);
        return result;
    }

    /** A canonical name: analyzed sources, JDK, jars, else EXTERNAL. */
    private Ref resolveQualified(String fqn) {
        JavaSourceParser.TypeDecl hit = index.get(fqn);
        if (hit != null) return source(hit);
        return external(fqn);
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
            JavaSourceParser.TypeDecl hit = index.get(written);
            return hit != null ? new Ref(written, Status.SOURCE, hit, List.of()) : new Ref(written, Status.EXTERNAL, null, List.of());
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
        JavaSourceParser.TypeDecl hit = index.get(fqn);
        if (hit != null) return new Ref(fqn, Status.SOURCE, hit, List.of());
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
            if (imp.equals(s) || imp.endsWith("." + s)) return known(imp);
        }
        // 3) Same package.
        String samePackage = c.packageName().isEmpty() ? s : c.packageName() + "." + s;
        JavaSourceParser.TypeDecl hit = index.get(samePackage);
        if (hit != null) return source(hit);
        if (inJars(samePackage)) return new Ref(samePackage, Status.EXTERNAL, null, List.of()); // same package in a jar
        // 4) On-demand imports, 5) java.lang.
        for (String w : c.wildcardImports()) {
            hit = index.get(w + "." + s);
            if (hit != null) return source(hit);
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
        return new Ref(d.fqn, Status.SOURCE, d, List.of());
    }

    private Ref known(String fqn) {
        JavaSourceParser.TypeDecl hit = index.get(fqn);
        return hit != null ? source(hit) : new Ref(fqn, Status.EXTERNAL, null, List.of());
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
