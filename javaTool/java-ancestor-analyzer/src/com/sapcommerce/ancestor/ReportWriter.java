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
    public static final List<String> FILES = List.of("java-ancestors.csv", "root-ancestors.csv", "duplicate-types.csv",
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
            duplicates(dir.resolve("duplicate-types.csv"), r);
            targets(dir.resolve("targets.csv"), r);
            summary(dir.resolve("summary.csv"), r);
        } catch (IOException e) {
            throw new IOException("Report write failed; partial files may exist at " + dir + ": " + e.getMessage(), e);
        }
    }

    /** SELF when the type has no extends; otherwise the statuses of its topmost ancestors. */
    static String rootStatus(AncestorAnalyzer.FileResult f) {
        if (f.parents().isEmpty()) return "SELF";
        return f.ancestry().roots().stream().map(x -> x.status().name()).distinct().collect(Collectors.joining(";"));
    }

    private static String names(List<TypeResolver.Ref> refs) {
        return refs.stream().map(TypeResolver.Ref::name).collect(Collectors.joining(";"));
    }

    private static String statuses(List<TypeResolver.Ref> refs) {
        return refs.stream().map(x -> x.status().name()).collect(Collectors.joining(";"));
    }

    private static AncestorAnalyzer.JavaFile fileOf(TypeResolver.Ref ref) {
        return ref.decl() != null && ref.decl().owner instanceof AncestorAnalyzer.JavaFile f ? f : null;
    }

    private static void ancestors(Path file, AncestorAnalyzer.Result r) throws IOException {
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "extension", "extension_relative_dir", "relative_path", "file_path", "status", "detail", "package",
                    "type_name", "fqn", "kind", "direct_parent", "direct_parent_status", "direct_interfaces",
                    "root_ancestor", "root_ancestor_status", "root_ancestor_kind", "root_ancestor_extension",
                    "root_ancestor_relative_path", "root_ancestor_file_path", "depth", "chain", "unresolved_candidates");
            for (AncestorAnalyzer.FileResult f : r.files()) {
                AncestorAnalyzer.JavaFile jf = f.file();
                if (!"OK".equals(f.status())) {
                    Csv.row(out, jf.extension(), jf.extensionRelativeDir(), jf.relativePath(), jf.filePath(), f.status(),
                            f.detail(), f.packageName(), "", "", "", "", "", "", "", "", "", "", "", "", "", "", "");
                    continue;
                }
                JavaSourceParser.TypeDecl t = f.type();
                List<TypeResolver.Ref> roots = f.ancestry().roots();
                List<String> kinds = new ArrayList<>(), exts = new ArrayList<>(), paths = new ArrayList<>(), filePaths = new ArrayList<>();
                for (TypeResolver.Ref root : roots) {
                    AncestorAnalyzer.JavaFile rf = root.status() == TypeResolver.Status.SOURCE ? fileOf(root) : null;
                    kinds.add(rf == null ? "" : root.decl().kind());
                    exts.add(rf == null ? "" : rf.extension());
                    paths.add(rf == null ? "" : rf.relativePath());
                    filePaths.add(rf == null ? "" : rf.filePath());
                }
                Set<String> candidates = new TreeSet<>();
                for (TypeResolver.Ref x : f.parents()) candidates.addAll(x.candidates());
                for (TypeResolver.Ref x : roots) candidates.addAll(x.candidates());
                Csv.row(out, jf.extension(), jf.extensionRelativeDir(), jf.relativePath(), jf.filePath(), f.status(),
                        f.detail(), f.packageName(), t.name(), t.fqn(), t.kind(), names(f.parents()), statuses(f.parents()),
                        names(f.interfaces()), names(roots), rootStatus(f), String.join(";", kinds), String.join(";", exts),
                        String.join(";", paths), String.join(";", filePaths), f.ancestry().depth(), String.join(" > ", f.ancestry().chain()),
                        String.join(";", candidates));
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
                    "root_ancestor_relative_path", "root_ancestor_file_path", "descendant_files", "descendant_extension_count", "descendant_extensions",
                    "max_depth", "examples");
            for (Agg a : sorted) {
                AncestorAnalyzer.JavaFile rf = a.root().status() == TypeResolver.Status.SOURCE ? fileOf(a.root()) : null;
                Set<String> exts = new TreeSet<>(), names = new TreeSet<>();
                for (AncestorAnalyzer.FileResult f : a.files()) {
                    exts.add(f.file().extension());
                    names.add(f.type().name());
                }
                Csv.row(out, a.root().name(), a.root().status(), rf == null ? "" : a.root().decl().kind(),
                        rf == null ? "" : rf.extension(), rf == null ? "" : rf.relativePath(), rf == null ? "" : rf.filePath(),
                        a.files().size(), exts.size(),
                        String.join(";", exts), a.files().stream().mapToInt(f -> f.ancestry().depth()).max().orElse(0),
                        names.stream().limit(MAX_EXAMPLES).collect(Collectors.joining(";")));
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
