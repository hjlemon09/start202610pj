package com.sapcommerce.annotation;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/** Writes one timestamped report folder per run (UTF-8 BOM, CRLF, every value quoted). */
public final class ReportWriter {
    public static final List<String> FILES = List.of("java-files.csv", "annotations.csv", "extension-annotations.csv",
            "annotation-usages.csv", "targets.csv", "summary.csv");
    /** Type kinds counted in targets.csv and summary.csv, in this order. */
    static final List<String> KINDS = List.of("class", "interface", "enum", "record", "annotation", "package-info",
            "module-info", "NONE");
    /** Usage locations listed in the examples column of annotations.csv. */
    static final int MAX_EXAMPLES = 3;

    private ReportWriter() {
    }

    static Path createDirectory(Path outRoot) throws IOException {
        Files.createDirectories(outRoot);
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        return Files.createTempDirectory(outRoot, timestamp + "_").toAbsolutePath().normalize();
    }

    static void write(Path dir, AnnotationAnalyzer.Result r) throws IOException {
        try {
            javaFiles(dir.resolve("java-files.csv"), r);
            annotations(dir.resolve("annotations.csv"), r);
            extensionAnnotations(dir.resolve("extension-annotations.csv"), r);
            usages(dir.resolve("annotation-usages.csv"), r);
            targets(dir.resolve("targets.csv"), r);
            summary(dir.resolve("summary.csv"), r);
        } catch (IOException e) {
            throw new IOException("Report write failed; partial files may exist at " + dir + ": " + e.getMessage(), e);
        }
    }

    private static void javaFiles(Path file, AnnotationAnalyzer.Result r) throws IOException {
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "extension", "extension_relative_dir", "relative_path", "file_path", "generated_source",
                    "read_status", "package", "type_kind", "type_name", "type_fqn", "type_modifiers",
                    "type_name_matches_file", "top_level_types", "nested_type_count", "annotation_count",
                    "distinct_annotation_count", "type_annotations", "annotations", "read_message");
            for (AnnotationAnalyzer.FileResult f : r.files()) {
                AnnotationAnalyzer.JavaFile jf = f.file();
                JavaAnnotationScanner.TypeDecl primary = f.primaryType();
                List<JavaAnnotationScanner.TypeDecl> top = f.topLevelTypes();
                long nested = f.read() ? f.parsed().types().stream().filter(d -> !d.topLevel()).count() : 0;
                Set<String> distinct = new TreeSet<>();
                Set<String> onType = new LinkedHashSet<>();
                for (AnnotationAnalyzer.Usage u : f.usages()) {
                    distinct.add(u.annotation());
                    if (primary != null && JavaAnnotationScanner.TYPE.equals(u.found().target())
                            && primary.fqn().equals(u.found().enclosingType()))
                        onType.add(u.annotation());
                }
                Csv.row(out, jf.extension(), jf.extensionRelativeDir(), jf.relativePath(), jf.filePath(),
                        jf.generatedSource(), f.status(), f.read() ? f.parsed().packageName() : "", f.typeKind(),
                        primary == null ? "" : primary.name(), primary == null ? "" : primary.fqn(),
                        primary == null ? "" : primary.modifiers(),
                        primary == null ? "" : String.valueOf(primary.name().equals(jf.baseName())),
                        top.stream().map(d -> d.name() + ":" + d.kind()).collect(Collectors.joining(";")),
                        f.read() ? nested : "", f.read() ? f.usages().size() : "", f.read() ? distinct.size() : "",
                        String.join(";", onType), String.join(";", distinct), f.message());
            }
        }
    }

    /** Per annotation over all targets: counts, where it is used, what it is put on. Most used first. */
    private static void annotations(Path file, AnnotationAnalyzer.Result r) throws IOException {
        Map<String, List<AnnotationAnalyzer.Usage>> byName = group(r.usages());
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "annotation", "simple_name", "resolution", "declared_in", "usage_count", "file_count",
                    "extension_count", "extensions", "target_counts", "examples");
            for (Map.Entry<String, List<AnnotationAnalyzer.Usage>> e : sortedByCount(byName)) {
                List<AnnotationAnalyzer.Usage> us = e.getValue();
                Set<String> extensions = new LinkedHashSet<>();
                for (AnnotationAnalyzer.Usage u : us) extensions.add(u.file().file().extension());
                List<String> examples = us.stream().limit(MAX_EXAMPLES)
                        .map(u -> u.file().file().extension() + ":" + u.file().file().relativePath() + ":" + u.found().line())
                        .toList();
                Csv.row(out, e.getKey(), us.get(0).simpleName(), resolutions(us),
                        String.join(";", r.declaredAnnotations().getOrDefault(e.getKey(), List.of())), us.size(),
                        fileCount(us), extensions.size(), String.join(";", extensions), targetCounts(us),
                        String.join(";", examples));
            }
        }
    }

    /** Per extension and annotation. Extensions in targets order, then most used first. */
    private static void extensionAnnotations(Path file, AnnotationAnalyzer.Result r) throws IOException {
        Map<String, List<AnnotationAnalyzer.Usage>> byExtension = new LinkedHashMap<>();
        for (AnnotationAnalyzer.Usage u : r.usages())
            byExtension.computeIfAbsent(u.file().file().extension(), k -> new ArrayList<>()).add(u);
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "extension", "extension_relative_dir", "annotation", "simple_name", "resolution", "usage_count",
                    "file_count", "target_counts");
            for (AnnotationAnalyzer.Target t : r.targets()) {
                List<AnnotationAnalyzer.Usage> mine = byExtension.get(t.name());
                if (mine == null) continue;
                for (Map.Entry<String, List<AnnotationAnalyzer.Usage>> e : sortedByCount(group(mine))) {
                    List<AnnotationAnalyzer.Usage> us = e.getValue();
                    Csv.row(out, t.name(), us.get(0).file().file().extensionRelativeDir(), e.getKey(),
                            us.get(0).simpleName(), resolutions(us), us.size(), fileCount(us), targetCounts(us));
                }
            }
        }
    }

    private static void usages(Path file, AnnotationAnalyzer.Result r) throws IOException {
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "extension", "extension_relative_dir", "relative_path", "file_path", "generated_source",
                    "file_type_kind", "line", "annotation", "simple_name", "written", "resolution", "candidates", "target",
                    "member", "enclosing_type", "arguments");
            for (AnnotationAnalyzer.FileResult f : r.files()) {
                AnnotationAnalyzer.JavaFile jf = f.file();
                for (AnnotationAnalyzer.Usage u : f.usages()) {
                    JavaAnnotationScanner.Annotation a = u.found();
                    Csv.row(out, jf.extension(), jf.extensionRelativeDir(), jf.relativePath(), jf.filePath(),
                            jf.generatedSource(), f.typeKind(), a.line(), u.annotation(), u.simpleName(), a.written(),
                            u.resolution(), u.candidates(), a.target(), a.member(), a.enclosingType(), a.arguments());
                }
            }
        }
    }

    private static void targets(Path file, AnnotationAnalyzer.Result r) throws IOException {
        Map<String, List<AnnotationAnalyzer.FileResult>> byExtension = new LinkedHashMap<>();
        for (AnnotationAnalyzer.FileResult f : r.files())
            byExtension.computeIfAbsent(f.file().extension(), k -> new ArrayList<>()).add(f);
        try (BufferedWriter out = Csv.writer(file)) {
            List<Object> header = new ArrayList<>(List.of("extension", "status", "report_files", "java_files",
                    "excluded_java_files", "unread_files"));
            header.addAll(KINDS);
            header.addAll(List.of("annotation_usages", "distinct_annotations"));
            Csv.row(out, header);
            for (AnnotationAnalyzer.Target t : r.targets()) {
                List<AnnotationAnalyzer.FileResult> fs = byExtension.getOrDefault(t.name(), List.of());
                Map<String, Long> kinds = kindCounts(fs);
                List<Object> row = new ArrayList<>(List.of(t.name(), t.status(), t.reportFiles(), t.javaFiles(),
                        t.excludedJavaFiles(), fs.stream().filter(f -> !f.read()).count()));
                for (String k : KINDS) row.add(kinds.getOrDefault(k, 0L));
                row.add(fs.stream().mapToLong(f -> f.usages().size()).sum());
                row.add(fs.stream().flatMap(f -> f.usages().stream()).map(AnnotationAnalyzer.Usage::annotation).distinct().count());
                Csv.row(out, row);
            }
        }
    }

    private static void summary(Path file, AnnotationAnalyzer.Result r) throws IOException {
        AnnotationAnalyzer.Options o = r.options();
        List<AnnotationAnalyzer.Usage> usages = r.usages();
        Map<String, Long> kinds = kindCounts(r.files());
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "metric", "value");
            Csv.row(out, "resource_files_csv", r.resourceFilesCsv());
            Csv.row(out, "source_scan_complete", r.sourceSummary().getOrDefault("scan_complete", ""));
            Csv.row(out, "target_mode", o.targets().isEmpty() ? "ALL_IN_REPORT" : "SPECIFIED");
            Csv.row(out, "target_count", r.targets().size());
            Csv.row(out, "targets_not_in_report", r.targets().stream().filter(t -> "NOT_IN_REPORT".equals(t.status())).count());
            Csv.row(out, "java_files", r.files().size());
            Csv.row(out, "excluded_java_files", r.targets().stream().mapToLong(AnnotationAnalyzer.Target::excludedJavaFiles).sum());
            Csv.row(out, "excluded_dir_names", String.join(";", o.excludedDirs()));
            Csv.row(out, "unread_files", r.unreadFiles());
            Csv.row(out, "non_utf8_files", r.files().stream().filter(f -> AnnotationAnalyzer.NON_UTF8.equals(f.status())).count());
            for (String k : KINDS) Csv.row(out, "type_kind_" + k, kinds.getOrDefault(k, 0L));
            Csv.row(out, "annotation_usages", usages.size());
            Csv.row(out, "distinct_annotations", usages.stream().map(AnnotationAnalyzer.Usage::annotation).distinct().count());
            Csv.row(out, "unresolved_usages", usages.stream().filter(u -> AnnotationAnalyzer.UNRESOLVED.equals(u.resolution())).count());
            Csv.row(out, "declared_annotation_types", r.declaredAnnotations().size());
            Csv.row(out, "complete", r.complete());
            for (String w : r.warnings()) Csv.row(out, "warning", w);
        }
    }

    static Map<String, List<AnnotationAnalyzer.Usage>> group(List<AnnotationAnalyzer.Usage> usages) {
        Map<String, List<AnnotationAnalyzer.Usage>> m = new TreeMap<>();
        for (AnnotationAnalyzer.Usage u : usages) m.computeIfAbsent(u.annotation(), k -> new ArrayList<>()).add(u);
        return m;
    }

    /** Most usages first, then by name. */
    static List<Map.Entry<String, List<AnnotationAnalyzer.Usage>>> sortedByCount(Map<String, List<AnnotationAnalyzer.Usage>> m) {
        return m.entrySet().stream().sorted(Comparator.<Map.Entry<String, List<AnnotationAnalyzer.Usage>>>comparingInt(
                e -> e.getValue().size()).reversed().thenComparing(Map.Entry::getKey)).toList();
    }

    private static String resolutions(List<AnnotationAnalyzer.Usage> us) {
        return us.stream().map(AnnotationAnalyzer.Usage::resolution).distinct().sorted().collect(Collectors.joining(";"));
    }

    private static long fileCount(List<AnnotationAnalyzer.Usage> us) {
        return us.stream().map(AnnotationAnalyzer.Usage::file).distinct().count();
    }

    /** "METHOD:12;TYPE:3": most first, then by name. */
    static String targetCounts(List<AnnotationAnalyzer.Usage> us) {
        Map<String, Long> c = us.stream().collect(Collectors.groupingBy(u -> u.found().target(), TreeMap::new, Collectors.counting()));
        return c.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry::getKey))
                .map(e -> e.getKey() + ":" + e.getValue()).collect(Collectors.joining(";"));
    }

    private static Map<String, Long> kindCounts(List<AnnotationAnalyzer.FileResult> fs) {
        return fs.stream().filter(AnnotationAnalyzer.FileResult::read)
                .collect(Collectors.groupingBy(AnnotationAnalyzer.FileResult::typeKind, Collectors.counting()));
    }
}
