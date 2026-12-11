package com.sapcommerce.ancestor;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/** Writes one timestamped report folder per run (UTF-8 BOM, CRLF, every value quoted). */
public final class ReportWriter {
    public static final List<String> FILES = List.of("java-ancestors.csv", "root-ancestors.csv", "extension-root-ancestors.csv",
            "ancestor_tree.txt", "duplicate-types.csv", "jar-duplicate-classes.csv",
            "targets.csv", "summary.csv");
    /** Type names listed in the examples column of root-ancestors.csv. */
    static final int MAX_EXAMPLES = 5;

    private ReportWriter() {
    }

    static Path createDirectory(Path outRoot) throws IOException {
        Files.createDirectories(outRoot);
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        return Files.createTempDirectory(outRoot, timestamp + "_").toAbsolutePath().normalize();
    }

    static void write(Path dir, AncestorAnalyzer.Result r) throws IOException {
        try {
            ancestors(dir.resolve("java-ancestors.csv"), r);
            roots(dir.resolve("root-ancestors.csv"), r);
            extensionRoots(dir.resolve("extension-root-ancestors.csv"), r);
            tree(dir.resolve("ancestor_tree.txt"), r);
            duplicates(dir.resolve("duplicate-types.csv"), r);
            jarDuplicates(dir.resolve("jar-duplicate-classes.csv"), r);
            targets(dir.resolve("targets.csv"), r);
            summary(dir.resolve("summary.csv"), r);
        } catch (IOException e) {
            throw new IOException("Report write failed; partial files may exist at " + dir + ": " + e.getMessage(), e);
        }
    }

    /** SELF when the type has no extends; otherwise the statuses of its topmost ancestors. */
    public static String rootStatus(AncestorAnalyzer.FileResult f) {
        if (f.parents().isEmpty()) return "SELF";
        return f.ancestry().roots().stream().map(x -> x.status().name()).distinct().collect(Collectors.joining(";"));
    }

    private static String names(List<TypeResolver.Ref> refs) {
        return refs.stream().map(TypeResolver.Ref::name).collect(Collectors.joining(";"));
    }

    /** How each parent was chosen among declarations of the same name; empty when none of them was declared twice. */
    private static String selectedBy(List<TypeResolver.Ref> refs) {
        if (refs.stream().allMatch(x -> x.selectedBy().isEmpty())) return "";
        return refs.stream().map(TypeResolver.Ref::selectedBy).collect(Collectors.joining(";"));
    }

    /** Topmost ancestors with the same name but declared in different files are different rows. */
    private static Comparator<Agg> byDescendants() {
        return Comparator.comparingInt((Agg a) -> -a.files().size()).thenComparing(a -> a.root().name())
                .thenComparing(a -> Location.of(a.root(), null).filePath());
    }

    private static String statuses(List<TypeResolver.Ref> refs) {
        return refs.stream().map(x -> x.status().name()).collect(Collectors.joining(";"));
    }

    /**
     * Where a type is: for SOURCE (analyzed .java) its extension and paths, for JAR the jar (jar_relative_path of
     * jars.csv), the path in the jar's output folder and the decompiled .java (the .class when there is none).
     */
    record Location(String kind, String extension, String jar, String relativePath, String filePath) {
        static final Location NONE = new Location("", "", "", "", "");

        static Location of(TypeResolver.Ref ref, JarClassIndex jars) {
            if (ref.status() == TypeResolver.Status.SOURCE && ref.decl() != null
                    && ref.decl().owner instanceof AncestorAnalyzer.JavaFile f)
                return new Location(ref.decl().kind(), f.extension(), "", f.relativePath(), f.filePath());
            if (ref.status() == TypeResolver.Status.JAR && jars != null) {
                JarClassIndex.Entry e = jars.find(ref.name());
                JarClassIndex.Header h = jars.header(ref.name());
                if (e != null)
                    return new Location(h == null ? "" : h.kind(), "", e.jar().relativePath(), e.relativePath(), e.file().toString());
            }
            return NONE;
        }
    }

    /** {generated_source, original_extension} of a type's .java in an extension; both empty for jar and other types. */
    static String[] generated(Location l) {
        return l.extension().isEmpty() ? new String[] {"", ""} : AncestorAnalyzer.generatedColumns(l.relativePath());
    }

    private static String join(List<TypeResolver.Ref> refs, JarClassIndex jars, java.util.function.Function<Location, String> part) {
        return refs.stream().map(x -> part.apply(Location.of(x, jars))).collect(Collectors.joining(";"));
    }

    private static void ancestors(Path file, AncestorAnalyzer.Result r) throws IOException {
        JarClassIndex jars = r.jars();
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "extension", "extension_relative_dir", "relative_path", "file_path", "status", "detail", "package",
                    "type_name", "fqn", "kind", "direct_parent", "direct_parent_status", "direct_parent_file_path",
                    "direct_parent_selected_by", "direct_interfaces", "root_ancestor", "root_ancestor_status", "root_ancestor_kind", "root_ancestor_extension",
                    "root_ancestor_jar", "root_ancestor_relative_path", "root_ancestor_file_path", "depth", "chain",
                    "unresolved_candidates", "generated_source", "original_extension");
            for (AncestorAnalyzer.FileResult f : r.files()) {
                AncestorAnalyzer.JavaFile jf = f.file();
                String[] generated = AncestorAnalyzer.generatedColumns(jf.relativePath());
                if (!"OK".equals(f.status())) {
                    List<Object> row = new ArrayList<>(List.of(jf.extension(), jf.extensionRelativeDir(), jf.relativePath(),
                            jf.filePath(), f.status(), f.detail(), f.packageName()));
                    while (row.size() < 25) row.add("");
                    row.add(generated[0]);
                    row.add(generated[1]);
                    Csv.row(out, row);
                    continue;
                }
                JavaSourceParser.TypeDecl t = f.type();
                List<TypeResolver.Ref> roots = f.ancestry().roots();
                Set<String> candidates = new TreeSet<>();
                for (TypeResolver.Ref x : f.parents()) candidates.addAll(x.candidates());
                for (TypeResolver.Ref x : roots) candidates.addAll(x.candidates());
                Csv.row(out, jf.extension(), jf.extensionRelativeDir(), jf.relativePath(), jf.filePath(), f.status(),
                        f.detail(), f.packageName(), t.name(), t.fqn(), t.kind(), names(f.parents()), statuses(f.parents()),
                        join(f.parents(), jars, Location::filePath), selectedBy(f.parents()), names(f.interfaces()), names(roots), rootStatus(f),
                        join(roots, jars, Location::kind), join(roots, jars, Location::extension), join(roots, jars, Location::jar),
                        join(roots, jars, Location::relativePath), join(roots, jars, Location::filePath), f.ancestry().depth(),
                        String.join(" > ", f.ancestry().chain()), String.join(";", candidates), generated[0], generated[1]);
            }
        }
    }

    /** A topmost ancestor with its descendants among the reported files. */
    private record Agg(TypeResolver.Ref root, List<AncestorAnalyzer.FileResult> files) {
    }

    /** Topmost ancestors of the reported files that have a parent: most descendants first, then by name. */
    private static List<Agg> byRoot(AncestorAnalyzer.Result r) {
        Map<String, Agg> byRoot = new LinkedHashMap<>();
        for (AncestorAnalyzer.FileResult f : r.files()) {
            if (!"OK".equals(f.status()) || f.parents().isEmpty()) continue;
            for (TypeResolver.Ref root : f.ancestry().roots())
                byRoot.computeIfAbsent(root.key(), k -> new Agg(root, new ArrayList<>())).files().add(f);
        }
        List<Agg> sorted = new ArrayList<>(byRoot.values());
        sorted.sort(byDescendants());
        return sorted;
    }

    /** One row per topmost ancestor that has at least one descendant among the reported files. */
    private static void roots(Path file, AncestorAnalyzer.Result r) throws IOException {
        List<Agg> sorted = byRoot(r);
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "root_ancestor", "root_ancestor_status", "root_ancestor_kind", "root_ancestor_extension",
                    "root_ancestor_jar", "root_ancestor_relative_path", "root_ancestor_file_path", "descendant_files",
                    "descendant_extension_count", "descendant_extensions", "max_depth", "examples",
                    "root_ancestor_generated_source", "root_ancestor_original_extension");
            for (Agg a : sorted) {
                Location l = Location.of(a.root(), r.jars());
                String[] g = generated(l);
                Set<String> exts = new TreeSet<>(), names = new TreeSet<>();
                for (AncestorAnalyzer.FileResult f : a.files()) {
                    exts.add(f.file().extension());
                    names.add(f.type().name());
                }
                Csv.row(out, a.root().name(), a.root().status(), l.kind(), l.extension(), l.jar(), l.relativePath(),
                        l.filePath(), a.files().size(), exts.size(), String.join(";", exts),
                        a.files().stream().mapToInt(f -> f.ancestry().depth()).max().orElse(0),
                        names.stream().limit(MAX_EXAMPLES).collect(Collectors.joining(";")), g[0], g[1]);
            }
        }
    }

    /**
     * root-ancestors.csv per reported extension: one row per (extension, topmost ancestor) counting only that
     * extension's files. {@code share_percent} is relative to the extension's files that have a parent.
     */
    private static void extensionRoots(Path file, AncestorAnalyzer.Result r) throws IOException {
        Map<String, List<AncestorAnalyzer.FileResult>> byExtension = new java.util.TreeMap<>();
        for (AncestorAnalyzer.FileResult f : r.files())
            if ("OK".equals(f.status())) byExtension.computeIfAbsent(f.file().extension(), k -> new ArrayList<>()).add(f);
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "extension", "extension_relative_dir", "extension_type_files", "extension_files_with_parent",
                    "extension_self_files", "root_ancestor", "root_ancestor_status", "root_ancestor_kind",
                    "root_ancestor_extension", "root_ancestor_jar", "root_ancestor_relative_path", "root_ancestor_file_path",
                    "root_in_same_extension", "descendant_files", "share_percent", "max_depth", "examples",
                    "root_ancestor_generated_source", "root_ancestor_original_extension");
            for (Map.Entry<String, List<AncestorAnalyzer.FileResult>> e : byExtension.entrySet()) {
                List<AncestorAnalyzer.FileResult> files = e.getValue();
                Map<String, Agg> byRoot = new LinkedHashMap<>();
                int withParent = 0;
                for (AncestorAnalyzer.FileResult f : files) {
                    if (f.parents().isEmpty()) continue;
                    withParent++;
                    for (TypeResolver.Ref root : f.ancestry().roots())
                        byRoot.computeIfAbsent(root.key(), k -> new Agg(root, new ArrayList<>())).files().add(f);
                }
                List<Agg> sorted = new ArrayList<>(byRoot.values());
                sorted.sort(byDescendants());
                String relDir = files.get(0).file().extensionRelativeDir();
                for (Agg a : sorted) {
                    Location l = Location.of(a.root(), r.jars());
                    Set<String> names = new TreeSet<>();
                    for (AncestorAnalyzer.FileResult f : a.files()) names.add(f.type().name());
                    String[] g = generated(l);
                    Csv.row(out, e.getKey(), relDir, files.size(), withParent, files.size() - withParent, a.root().name(),
                            a.root().status(), l.kind(), l.extension(), l.jar(), l.relativePath(), l.filePath(),
                            l.extension().equals(e.getKey()), a.files().size(),
                            String.format(java.util.Locale.ROOT, "%.1f", 100.0 * a.files().size() / withParent),
                            a.files().stream().mapToInt(f -> f.ancestry().depth()).max().orElse(0),
                            names.stream().limit(MAX_EXAMPLES).collect(Collectors.joining(";")), g[0], g[1]);
                }
            }
        }
    }

    /** A type in ancestor_tree.txt; {@code reported}: it is the main type of a reported file. */
    private static final class Node {
        final TypeResolver.Ref ref;
        boolean reported;
        final Map<String, Node> children = new java.util.TreeMap<>();

        Node(TypeResolver.Ref ref) {
            this.ref = ref;
        }
    }

    /**
     * ancestor_tree.txt: for each topmost ancestor of root-ancestors.csv (same order), the tree of its descendants among
     * the reported files, built from each file's path up to that ancestor. Types on the way that are not reported
     * files (jar classes, other extensions, JDK) are shown as intermediate nodes. A type reachable along several paths
     * (interfaces with several parents) is shown under the first parent that leads to the ancestor.
     */
    private static void tree(Path file, AncestorAnalyzer.Result r) throws IOException {
        List<Agg> sorted = byRoot(r);
        Set<JavaSourceParser.TypeDecl> reported = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (AncestorAnalyzer.FileResult f : r.files()) if ("OK".equals(f.status())) reported.add(f.type());
        String rule = "=".repeat(100);
        try (BufferedWriter out = Csv.writer(file)) {
            line(out, "java-ancestor-analyzer ancestor tree");
            line(out, "report_dir: " + file.getParent());
            line(out, "targets: " + (r.options().targets().isEmpty() ? "ALL_IN_REPORT" : String.join(";", r.options().targets())));
            line(out, "root_ancestors: " + sorted.size());
            line(out, "legend: '*' = main type of a reported file (target extension); no mark = intermediate type (not reported)");
            line(out, "        [status | kind | extension or jar] file path");
            for (int i = 0; i < sorted.size(); i++) {
                Agg a = sorted.get(i);
                Node top = new Node(a.root());
                for (AncestorAnalyzer.FileResult f : a.files()) {
                    int k = indexOf(f.ancestry().roots(), a.root().key());
                    List<TypeResolver.Ref> path = f.ancestry().paths().get(k);
                    Node n = top;
                    for (int j = path.size() - 2; j >= 0; j--) { // path: the file's type ... the root
                        TypeResolver.Ref x = path.get(j);
                        n = n.children.computeIfAbsent(x.name() + '\u0000' + Location.of(x, r.jars()).filePath(),
                                key -> new Node(x));
                    }
                    n.reported = true;
                }
                top.reported = a.root().decl() != null && reported.contains(a.root().decl());
                line(out, "");
                line(out, rule);
                line(out, "[" + (i + 1) + "/" + sorted.size() + "] " + a.root().name() + "  descendant_files=" + a.files().size()
                        + "  max_depth=" + a.files().stream().mapToInt(f -> f.ancestry().depth()).max().orElse(0));
                line(out, rule);
                line(out, label(top, r.jars()));
                children(out, top, "", r.jars());
            }
        }
    }

    private static int indexOf(List<TypeResolver.Ref> roots, String key) {
        for (int i = 0; i < roots.size(); i++) if (roots.get(i).key().equals(key)) return i;
        throw new IllegalStateException("root not found: " + key);
    }

    private static void children(BufferedWriter out, Node n, String indent, JarClassIndex jars) throws IOException {
        int i = 0;
        for (Node c : n.children.values()) {
            boolean last = ++i == n.children.size();
            line(out, indent + (last ? "└── " : "├── ") + label(c, jars));
            children(out, c, indent + (last ? "    " : "│   "), jars);
        }
    }

    private static String label(Node n, JarClassIndex jars) {
        TypeResolver.Ref at = n.ref.status() == TypeResolver.Status.CYCLE && n.ref.decl() != null // where the cycle is
                ? new TypeResolver.Ref(n.ref.name(), TypeResolver.Status.SOURCE, n.ref.decl(), List.of()) : n.ref;
        Location l = Location.of(at, jars);
        List<String> info = new ArrayList<>(List.of(n.ref.status().name()));
        if (!l.kind().isEmpty()) info.add(l.kind());
        if (!l.extension().isEmpty()) info.add(l.extension());
        if (!l.jar().isEmpty()) info.add(l.jar());
        return (n.reported ? "* " : "") + n.ref.name() + "  [" + String.join(" | ", info) + "]"
                + (l.filePath().isEmpty() ? "" : "  " + l.filePath());
    }

    private static void line(BufferedWriter out, String s) throws IOException {
        out.write(s);
        out.write("\r\n");
    }

    /** Classes found in more than one jar (only the ones looked up while following parents). */
    private static void jarDuplicates(Path file, AncestorAnalyzer.Result r) throws IOException {
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "class_name", "used", "jar_relative_path", "relative_path", "file_path");
            if (r.jars() == null) return;
            for (Map.Entry<String, List<JarClassIndex.Entry>> e : r.jars().duplicates().entrySet()) {
                boolean first = true;
                for (JarClassIndex.Entry x : e.getValue()) {
                    Csv.row(out, e.getKey(), first, x.jar().relativePath(), x.relativePath(), x.file());
                    first = false;
                }
            }
        }
    }

    private static void duplicates(Path file, AncestorAnalyzer.Result r) throws IOException {
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "fqn", "report_order", "extension", "relative_path", "file_path", "generated_source",
                    "original_extension");
            for (Map.Entry<String, List<JavaSourceParser.TypeDecl>> e : r.duplicates().entrySet()) {
                int order = 0;
                for (JavaSourceParser.TypeDecl d : e.getValue()) {
                    AncestorAnalyzer.JavaFile f = (AncestorAnalyzer.JavaFile) d.owner;
                    String[] g = AncestorAnalyzer.generatedColumns(f.relativePath());
                    Csv.row(out, e.getKey(), ++order, f.extension(), f.relativePath(), f.filePath(), g[0], g[1]);
                }
            }
        }
    }

    private static void targets(Path file, AncestorAnalyzer.Result r) throws IOException {
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "extension", "status", "report_files", "java_files", "excluded_java_files");
            for (AncestorAnalyzer.Target t : r.targets())
                Csv.row(out, t.name(), t.status(), t.reportFiles(), t.javaFiles(), t.excludedJavaFiles());
        }
    }

    private static void summary(Path file, AncestorAnalyzer.Result r) throws IOException {
        AncestorAnalyzer.Options o = r.options();
        Map<String, Long> rootStatuses = r.files().stream().filter(f -> "OK".equals(f.status()))
                .collect(Collectors.groupingBy(ReportWriter::rootStatus, java.util.TreeMap::new, Collectors.counting()));
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "metric", "value");
            Csv.row(out, "resource_files_csv", r.resourceFilesCsv());
            Csv.row(out, "source_scan_complete", r.sourceSummary().getOrDefault("scan_complete", ""));
            Csv.row(out, "target_mode", o.targets().isEmpty() ? "ALL_IN_REPORT" : "SPECIFIED");
            Csv.row(out, "target_count", r.targets().size());
            Csv.row(out, "targets_not_in_report", r.targets().stream().filter(t -> "NOT_IN_REPORT".equals(t.status())).count());
            Csv.row(out, "indexed_java_files", r.indexedFiles());
            Csv.row(out, "indexed_types", r.indexedTypes());
            Csv.row(out, "read_errors", r.readErrors());
            Csv.row(out, "duplicate_type_names", r.duplicates().size());
            Csv.row(out, "extension_dependencies_source", r.dependencies().source());
            Csv.row(out, "extension_dependency_edges", r.dependencies().edgeCount());
            for (String by : List.of(TypeResolver.SAME_EXTENSION, TypeResolver.REQUIRED_EXTENSION, TypeResolver.REPORT_ORDER))
                Csv.row(out, "direct_parent_selected_by." + by, r.files().stream()
                        .filter(f -> f.parents().stream().anyMatch(x -> x.selectedBy().equals(by))).count());
            Csv.row(out, "reported_java_files", r.files().size());
            JarClassIndex j = r.jars();
            Csv.row(out, "jar_decompiler_jars_csv", j == null ? "" : j.jarsCsv());
            Csv.row(out, "jar_decompiler_complete", j == null ? "" : j.sourceSummary().getOrDefault("complete", ""));
            Csv.row(out, "jars_indexed", j == null ? 0 : j.jars().size());
            Csv.row(out, "jars_skipped", j == null ? 0 : j.skippedJars());
            Csv.row(out, "jar_package_folders", j == null ? 0 : j.packageCount());
            Csv.row(out, "jar_classes_found", j == null ? 0 : j.foundCount());
            Csv.row(out, "jar_duplicate_classes", j == null ? 0 : j.duplicates().size());
            Csv.row(out, "jar_class_read_errors", j == null ? 0 : j.headerErrors().size());
            Csv.row(out, "status.OK", r.count("OK"));
            Csv.row(out, "status.NO_TYPE", r.count("NO_TYPE"));
            Csv.row(out, "status.READ_ERROR", r.count("READ_ERROR"));
            for (Map.Entry<String, Long> e : rootStatuses.entrySet()) Csv.row(out, "root_ancestor_status." + e.getKey(), e.getValue());
            Csv.row(out, "max_depth", r.files().stream().filter(f -> f.ancestry() != null)
                    .mapToInt(f -> f.ancestry().depth()).max().orElse(0));
            Csv.row(out, "excluded_dir_names", String.join(";", o.excludedDirs()));
            Csv.row(out, "complete", r.complete());
            for (String w : r.warnings()) Csv.row(out, "warning", w);
        }
    }
}
