package com.sapcommerce.ancestor;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Classes of the jars extracted by jar-decompiler. Its jars.csv lists every jar and its output folder; an output folder
 * holds the jar's entries as they are ({@code com/example/Hello.class}) with the decompiled {@code Hello.java} next to
 * the class file. A class is looked up by its package folder, and its parents are read from the class file header
 * (super class and interfaces), so the chain can be followed through the jars without the decompiled sources.
 */
public final class JarClassIndex {
    static final String JARS_CSV = "jars.csv";

    /** One extracted jar of jars.csv ({@code status} DONE). */
    public record Jar(String relativePath, String jarPath, Path outputDir) {
    }

    /**
     * A class found in a jar's output folder. {@code javaFile}: the decompiled .java of its top-level class (inner
     * classes are inside it), or null when there is none; {@code relativePath}: path of {@link #file()} in the folder.
     */
    public record Entry(String name, Jar jar, Path classFile, Path javaFile, String relativePath) {
        public Path file() {
            return javaFile != null ? javaFile : classFile;
        }
    }

    /** Class file header: kind (class, interface, enum, record, annotation) and direct parents as canonical names. */
    public record Header(String kind, List<String> parents) {
    }

    private final Path jarsCsv;
    private final Map<String, String> sourceSummary;
    private final List<Jar> jars;
    private final int skippedJars;
    private final Map<String, int[]> packages; // package folder "a/b" -> indexes of the jars that have classes in it
    private final Map<String, Optional<List<Entry>>> found = new HashMap<>();
    private final Map<String, Optional<Header>> headers = new HashMap<>();
    private final Map<String, List<Entry>> duplicates = new LinkedHashMap<>();
    private final Map<String, String> headerErrors = new LinkedHashMap<>();
    private final int walkErrors;

    private JarClassIndex(Path jarsCsv, Map<String, String> sourceSummary, List<Jar> jars, int skippedJars,
            Map<String, int[]> packages, int walkErrors) {
        this.jarsCsv = jarsCsv;
        this.sourceSummary = sourceSummary;
        this.jars = jars;
        this.skippedJars = skippedJars;
        this.packages = packages;
        this.walkErrors = walkErrors;
    }

    /**
     * Reads jars.csv (the file, a jar-decompiler result folder, or its reports folder: the latest result) and lists the
     * package folders of every DONE jar's output folder.
     */
    public static JarClassIndex load(Path spec, Consumer<String> progress) throws IOException {
        Path csv = AncestorAnalyzer.resolve(spec, JARS_CSV);
        if (csv == null)
            throw new IOException(JARS_CSV + " not found for " + spec.toAbsolutePath().normalize() + " (run jar-decompiler first)");
        Map<String, String> summary = new LinkedHashMap<>();
        Path summaryFile = csv.resolveSibling("summary.csv");
        if (Files.isRegularFile(summaryFile))
            for (Map<String, String> r : Csv.read(summaryFile, "metric", "value")) summary.put(r.get("metric"), r.get("value"));
        List<Jar> jars = new ArrayList<>();
        int skipped = 0;
        for (Map<String, String> r : Csv.read(csv, "jar_relative_path", "output_dir", "status")) {
            Path out = Path.of(r.get("output_dir"));
            if (!"DONE".equals(r.get("status")) || !Files.isDirectory(out)) {
                skipped++;
                continue;
            }
            jars.add(new Jar(r.get("jar_relative_path"), r.getOrDefault("jar_path", ""), out.toAbsolutePath().normalize()));
        }
        Map<String, List<Integer>> byPackage = new HashMap<>();
        int[] errors = {0};
        for (int i = 0; i < jars.size(); i++) {
            Set<String> dirs = new HashSet<>();
            Path out = jars.get(i).outputDir();
            Files.walkFileTree(out, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    // META-INF/versions/<n>/ (multi-release jars) are not the classes used by default.
                    return dir.getParent() != null && dir.getParent().equals(out) && dir.getFileName().toString()
                            .equalsIgnoreCase("META-INF") ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (attrs.isRegularFile() && file.getFileName().toString().endsWith(".class"))
                        dirs.add(slash(out.relativize(file.getParent())));
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException e) {
                    errors[0]++;
                    return FileVisitResult.CONTINUE;
                }
            });
            for (String d : dirs) byPackage.computeIfAbsent(d, k -> new ArrayList<>()).add(i);
            if ((i + 1) % 500 == 0) progress.accept("[info] listed " + (i + 1) + " / " + jars.size() + " jar output folders");
        }
        Map<String, int[]> packages = new HashMap<>();
        for (Map.Entry<String, List<Integer>> e : byPackage.entrySet())
            packages.put(e.getKey(), e.getValue().stream().mapToInt(Integer::intValue).toArray());
        return new JarClassIndex(csv, summary, List.copyOf(jars), skipped, packages, errors[0]);
    }

    public Path jarsCsv() {
        return jarsCsv;
    }

    /** summary.csv of the jar-decompiler run (empty when not found). */
    public Map<String, String> sourceSummary() {
        return sourceSummary;
    }

    public List<Jar> jars() {
        return jars;
    }

    /** Rows of jars.csv not used: status other than DONE, or output folder missing. */
    public int skippedJars() {
        return skippedJars;
    }

    public int packageCount() {
        return packages.size();
    }

    /** Files and folders that could not be listed while indexing. */
    public int walkErrors() {
        return walkErrors;
    }

    /** Classes found in more than one jar, with every jar (jars.csv order; the first one is used). */
    public Map<String, List<Entry>> duplicates() {
        return duplicates;
    }

    /** Class files whose header could not be read, with the error. */
    public Map<String, String> headerErrors() {
        return headerErrors;
    }

    /** Number of distinct class names that were looked up and found. */
    public long foundCount() {
        return found.values().stream().filter(Optional::isPresent).count();
    }

    /**
     * The class of a canonical name ({@code a.b.Outer.Inner} is also tried as {@code a/b/Outer$Inner.class}), from the
     * first jar in jars.csv order that has it, or null.
     */
    public Entry find(String canonical) {
        return found.computeIfAbsent(canonical, n -> {
            String[] parts = n.split("\\.");
            for (int k = parts.length - 1; k >= 0; k--) { // longest package first: a.b.C.D -> a/b/C/D, a/b/C$D, ...
                String pkg = String.join("/", java.util.Arrays.copyOfRange(parts, 0, k));
                int[] in = packages.get(pkg);
                if (in == null) continue;
                String binary = String.join("$", java.util.Arrays.copyOfRange(parts, k, parts.length));
                List<Entry> hits = new ArrayList<>();
                for (int i : in) {
                    Jar jar = jars.get(i);
                    Path dir = pkg.isEmpty() ? jar.outputDir() : jar.outputDir().resolve(pkg);
                    Path cls = dir.resolve(binary + ".class");
                    if (!Files.isRegularFile(cls)) continue;
                    Path java = dir.resolve(parts[k] + ".java");
                    boolean hasJava = Files.isRegularFile(java);
                    String rel = (pkg.isEmpty() ? "" : pkg + "/") + (hasJava ? parts[k] + ".java" : binary + ".class");
                    hits.add(new Entry(n, jar, cls, hasJava ? java : null, rel));
                }
                if (hits.isEmpty()) continue;
                if (hits.size() > 1) duplicates.put(n, List.copyOf(hits));
                return Optional.of(List.copyOf(hits));
            }
            return Optional.empty();
        }).map(l -> l.get(0)).orElse(null);
    }

    /** Header of a found class, or null when it is not found or its class file cannot be read (see headerErrors()). */
    public Header header(String canonical) {
        Entry e = find(canonical);
        if (e == null) return null;
        return headers.computeIfAbsent(canonical, n -> {
            try {
                return Optional.of(readHeader(Files.readAllBytes(e.classFile())));
            } catch (IOException | RuntimeException ex) {
                headerErrors.put(n, e.classFile() + ": " + ex);
                return Optional.empty();
            }
        }).orElse(null);
    }

    /**
     * Reads access flags, super class and interfaces of a class file. Implicit parents are left out as for the sources:
     * java.lang.Object, java.lang.Enum of an enum, java.lang.Record of a record, java.lang.annotation.Annotation of an
     * annotation interface.
     */
    static Header readHeader(byte[] bytes) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
        if (in.readInt() != 0xCAFEBABE) throw new IOException("not a class file");
        in.readUnsignedShort(); // minor
        in.readUnsignedShort(); // major
        int count = in.readUnsignedShort();
        String[] utf8 = new String[count];
        int[] classNameIndex = new int[count];
        for (int i = 1; i < count; i++) {
            int tag = in.readUnsignedByte();
            switch (tag) {
                case 1 -> utf8[i] = in.readUTF();
                case 7 -> classNameIndex[i] = in.readUnsignedShort();
                case 8, 16, 19, 20 -> in.skipNBytes(2);
                case 15 -> in.skipNBytes(3);
                case 3, 4, 9, 10, 11, 12, 17, 18 -> in.skipNBytes(4);
                case 5, 6 -> {
                    in.skipNBytes(8);
                    i++; // long and double take two entries
                }
                default -> throw new IOException("bad constant pool tag " + tag);
            }
        }
        int access = in.readUnsignedShort();
        in.readUnsignedShort(); // this_class
        int superIndex = in.readUnsignedShort();
        String superName = superIndex == 0 ? null : canonical(utf8[classNameIndex[superIndex]]);
        List<String> interfaces = new ArrayList<>();
        int n = in.readUnsignedShort();
        for (int i = 0; i < n; i++) interfaces.add(canonical(utf8[classNameIndex[in.readUnsignedShort()]]));
        String kind;
        if ((access & 0x2000) != 0) kind = "annotation";
        else if ((access & 0x0200) != 0) kind = "interface";
        else if ((access & 0x4000) != 0 && "java.lang.Enum".equals(superName)) kind = "enum";
        else if ("java.lang.Record".equals(superName)) kind = "record";
        else kind = "class";
        List<String> parents = switch (kind) {
            case "interface" -> List.copyOf(interfaces);
            case "class" -> superName == null || superName.equals("java.lang.Object") ? List.of() : List.of(superName);
            default -> List.of();
        };
        return new Header(kind, parents);
    }

    /** {@code a/b/Outer$Inner} -> {@code a.b.Outer.Inner}. */
    static String canonical(String internal) {
        return internal.replace('/', '.').replace('$', '.');
    }

    private static String slash(Path p) {
        return p.toString().replace('\\', '/');
    }
}
