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
            "duplicate-types.csv", "jar-duplicate-classes.csv",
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

    private static String join(List<TypeResolver.Ref> refs, JarClassIndex jars, java.util.function.Function<Location, String> part) {
        return refs.stream().map(x -> part.apply(Location.of(x, jars))).collect(Collectors.joining(";"));
    }

    private static void ancestors(Path file, AncestorAnalyzer.Result r) throws IOException {
        JarClassIndex jars = r.jars();
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "extension", "extension_relative_dir", "relative_path", "file_path", "status", "detail", "package",
                    "type_name", "fqn", "kind", "direct_parent", "direct_parent_status", "direct_parent_file_path",
                    "direct_interfaces", "root_ancestor", "root_ancestor_status", "root_ancestor_kind", "root_ancestor_extension",
                    "root_ancestor_jar", "root_ancestor_relative_path", "root_ancestor_file_path", "depth", "chain",
                    "unresolved_candidates");
            for (AncestorAnalyzer.FileResult f : r.files()) {
                AncestorAnalyzer.JavaFile jf = f.file();
                if (!"OK".equals(f.status())) {
                    List<Object> row = new ArrayList<>(List.of(jf.extension(), jf.extensionRelativeDir(), jf.relativePath(),
                            jf.filePath(), f.status(), f.detail(), f.packageName()));
                    while (row.size() < 24) row.add("");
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
                        join(f.parents(), jars, Location::filePath), names(f.interfaces()), names(roots), rootStatus(f),
                        join(roots, jars, Location::kind), join(roots, jars, Location::extension), join(roots, jars, Location::jar),
                        join(roots, jars, Location::relativePath), join(roots, jars, Location::filePath), f.ancestry().depth(),
                        String.join(" > ", f.ancestry().chain()), String.join(";", candidates));
            }
        }
    }

    /** One row per topmost ancestor that has at least one descendant among the reported files. */
    private static void roots(Path file, AncestorAnalyzer.Result r) throws IOException {
        record Agg(TypeResolver.Ref root, List<AncestorAnalyzer.FileResult> files) {
        }
        Map<String, Agg> byRoot = new LinkedHashMap<>();
        for (AncestorAnalyzer.FileResult f : r.files()) {
            if (!"OK".equals(f.status()) || f.parents().isEmpty()) continue;
            for (TypeResolver.Ref root : f.ancestry().roots())
                byRoot.computeIfAbsent(root.name(), k -> new Agg(root, new ArrayList<>())).files().add(f);
        }
        List<Agg> sorted = new ArrayList<>(byRoot.values());
        sorted.sort(Comparator.comparingInt((Agg a) -> -a.files().size()).thenComparing(a -> a.root().name()));
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "root_ancestor", "root_ancestor_status", "root_ancestor_kind", "root_ancestor_extension",
                    "root_ancestor_jar", "root_ancestor_relative_path", "root_ancestor_file_path", "descendant_files",
                    "descendant_extension_count", "descendant_extensions", "max_depth", "examples");
            for (Agg a : sorted) {
                Location l = Location.of(a.root(), r.jars());
                Set<String> exts = new TreeSet<>(), names = new TreeSet<>();
                for (AncestorAnalyzer.FileResult f : a.files()) {
                    exts.add(f.file().extension());
                    names.add(f.type().name());
                }
                Csv.row(out, a.root().name(), a.root().status(), l.kind(), l.extension(), l.jar(), l.relativePath(),
                        l.filePath(), a.files().size(), exts.size(), String.join(";", exts),
                        a.files().stream().mapToInt(f -> f.ancestry().depth()).max().orElse(0),
                        names.stream().limit(MAX_EXAMPLES).collect(Collectors.joining(";")));
            }
        }
    }

    /**
     * root-ancestors.csv per reported extension: one row per (extension, topmost ancestor) counting only that
     * extension's files. {@code share_percent} is relative to the extension's files that have a parent.
     */
    private static void extensionRoots(Path file, AncestorAnalyzer.Result r) throws IOException {
        record Agg(TypeResolver.Ref root, List<AncestorAnalyzer.FileResult> files) {
        }
        Map<String, List<AncestorAnalyzer.FileResult>> byExtension = new java.util.TreeMap<>();
        for (AncestorAnalyzer.FileResult f : r.files())
            if ("OK".equals(f.status())) byExtension.computeIfAbsent(f.file().extension(), k -> new ArrayList<>()).add(f);
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "extension", "extension_relative_dir", "extension_type_files", "extension_files_with_parent",
                    "extension_self_files", "root_ancestor", "root_ancestor_status", "root_ancestor_kind",
                    "root_ancestor_extension", "root_ancestor_jar", "root_ancestor_relative_path", "root_ancestor_file_path",
                    "root_in_same_extension", "descendant_files", "share_percent", "max_depth", "examples");
            for (Map.Entry<String, List<AncestorAnalyzer.FileResult>> e : byExtension.entrySet()) {
                List<AncestorAnalyzer.FileResult> files = e.getValue();
                Map<String, Agg> byRoot = new LinkedHashMap<>();
                int withParent = 0;
                for (AncestorAnalyzer.FileResult f : files) {
                    if (f.parents().isEmpty()) continue;
                    withParent++;
                    for (TypeResolver.Ref root : f.ancestry().roots())
                        byRoot.computeIfAbsent(root.name(), k -> new Agg(root, new ArrayList<>())).files().add(f);
                }
                List<Agg> sorted = new ArrayList<>(byRoot.values());
                sorted.sort(Comparator.comparingInt((Agg a) -> -a.files().size()).thenComparing(a -> a.root().name()));
                String relDir = files.get(0).file().extensionRelativeDir();
                for (Agg a : sorted) {
                    Location l = Location.of(a.root(), r.jars());
                    Set<String> names = new TreeSet<>();
                    for (AncestorAnalyzer.FileResult f : a.files()) names.add(f.type().name());
                    Csv.row(out, e.getKey(), relDir, files.size(), withParent, files.size() - withParent, a.root().name(),
                            a.root().status(), l.kind(), l.extension(), l.jar(), l.relativePath(), l.filePath(),
                            l.extension().equals(e.getKey()), a.files().size(),
                            String.format(java.util.Locale.ROOT, "%.1f", 100.0 * a.files().size() / withParent),
                            a.files().stream().mapToInt(f -> f.ancestry().depth()).max().orElse(0),
                            names.stream().limit(MAX_EXAMPLES).collect(Collectors.joining(";")));
                }
            }
        }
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
            Csv.row(out, "fqn", "used", "extension", "relative_path", "file_path");
            for (Map.Entry<String, List<JavaSourceParser.TypeDecl>> e : r.duplicates().entrySet()) {
                boolean first = true;
                for (JavaSourceParser.TypeDecl d : e.getValue()) {
                    AncestorAnalyzer.JavaFile f = (AncestorAnalyzer.JavaFile) d.owner;
                    Csv.row(out, e.getKey(), first, f.extension(), f.relativePath(), f.filePath());
                    first = false;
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
