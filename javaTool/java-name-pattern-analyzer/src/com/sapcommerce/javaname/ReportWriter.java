package com.sapcommerce.javaname;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Writes one timestamped report folder per run (UTF-8 BOM, CRLF, every value quoted). */
public final class ReportWriter {
    public static final List<String> FILES = List.of("name-groups.csv", "extension-groups.csv", "java-files.csv", "targets.csv", "summary.csv");
    /** Class names listed in the examples column of name-groups.csv. */
    static final int MAX_EXAMPLES = 5;

    private ReportWriter() {
    }

    static Path createDirectory(Path outRoot) throws IOException {
        Files.createDirectories(outRoot);
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        return Files.createTempDirectory(outRoot, timestamp + "_").toAbsolutePath().normalize();
    }

    static void write(Path dir, NamePatternAnalyzer.Result r) throws IOException {
        try {
            groups(dir.resolve("name-groups.csv"), r);
            extensionGroups(dir.resolve("extension-groups.csv"), r);
            files(dir.resolve("java-files.csv"), r);
            targets(dir.resolve("targets.csv"), r);
            summary(dir.resolve("summary.csv"), r);
        } catch (IOException e) {
            throw new IOException("Report write failed; partial files may exist at " + dir + ": " + e.getMessage(), e);
        }
    }

    private static void groups(Path file, NamePatternAnalyzer.Result r) throws IOException {
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "group_id", "parent_group_id", "level", "tree", "suffix", "suffix_words", "added_word",
                    "file_count", "class_name_count", "exact_name_count", "subgroup_count", "extension_count", "extensions",
                    "examples");
            for (NamePatternAnalyzer.Group g : r.groupsInOrder()) {
                List<String> examples = g.classNames().stream().limit(MAX_EXAMPLES).toList();
                Csv.row(out, g.id(), g.parent() == null ? "" : g.parent().id(), g.level(),
                        "    ".repeat(g.level() - 1) + g.suffix(), g.suffix(), String.join(" ", g.words()), g.addedWord(),
                        g.fileCount(), g.classNames().size(), g.exactCount(), g.subgroups().size(), g.extensions().size(),
                        String.join(";", g.extensions()), String.join(";", examples));
            }
        }
    }

    /**
     * One row per (extension, group, file): every file of the extension in every group it belongs to, with the group's
     * counts for that extension repeated on each row. Extensions in targets order, groups in tree order, files by path.
     */
    private static void extensionGroups(Path file, NamePatternAnalyzer.Result r) throws IOException {
        List<NamePatternAnalyzer.Group> groups = r.groupsInOrder();
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "extension", "extension_relative_dir", "group_id", "parent_group_id", "level", "tree", "suffix",
                    "file_count", "class_name_count", "group_file_count", "extension_share_percent", "class_name",
                    "relative_path", "file_path");
            for (NamePatternAnalyzer.Target t : r.targets()) {
                if (!"FOUND".equals(t.status())) continue;
                for (NamePatternAnalyzer.Group g : groups) {
                    List<NamePatternAnalyzer.JavaFile> mine = g.files().stream()
                            .filter(f -> f.extension().equals(t.name()))
                            .sorted(java.util.Comparator.comparing(NamePatternAnalyzer.JavaFile::relativePath)).toList();
                    if (mine.isEmpty()) continue;
                    long names = mine.stream().map(NamePatternAnalyzer.JavaFile::className).distinct().count();
                    double share = Math.round(mine.size() * 1000.0 / g.fileCount()) / 10.0;
                    for (NamePatternAnalyzer.JavaFile f : mine)
                        Csv.row(out, t.name(), f.extensionRelativeDir(), g.id(), g.parent() == null ? "" : g.parent().id(),
                                g.level(), "    ".repeat(g.level() - 1) + g.suffix(), g.suffix(), mine.size(), names,
                                g.fileCount(), share, f.className(), f.relativePath(), f.filePath());
                }
            }
        }
    }

    private static void files(Path file, NamePatternAnalyzer.Result r) throws IOException {
        Map<List<String>, NamePatternAnalyzer.Group> index = NamePatternAnalyzer.index(r);
        try (BufferedWriter out = Csv.writer(file)) {
            List<Object> header = new ArrayList<>(List.of("extension", "extension_relative_dir", "relative_path", "file_path",
                    "class_name", "words", "word_count", "deepest_group_id", "deepest_group_suffix", "deepest_group_level",
                    "deepest_group_file_count"));
            for (int i = 1; i <= r.maxWords(); i++) header.add("suffix_level_" + i);
            Csv.row(out, header);
            for (NamePatternAnalyzer.JavaFile f : r.files()) {
                NamePatternAnalyzer.Group g = r.deepestGroup(f, index);
                List<Object> row = new ArrayList<>(List.of(f.extension(), f.extensionRelativeDir(), f.relativePath(),
                        f.filePath(), f.className(), String.join(" ", f.words()), f.words().size(),
                        g == null ? "" : g.id(), g == null ? "" : g.suffix(), g == null ? "" : g.level(),
                        g == null ? "" : g.fileCount()));
                int n = f.words().size();
                for (int i = 1; i <= r.maxWords(); i++)
                    row.add(i <= n ? String.join("", f.words().subList(n - i, n)) : "");
                Csv.row(out, row);
            }
        }
    }

    private static void targets(Path file, NamePatternAnalyzer.Result r) throws IOException {
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "extension", "status", "report_files", "java_files", "excluded_java_files");
            for (NamePatternAnalyzer.Target t : r.targets())
                Csv.row(out, t.name(), t.status(), t.reportFiles(), t.javaFiles(), t.excludedJavaFiles());
        }
    }

    private static void summary(Path file, NamePatternAnalyzer.Result r) throws IOException {
        NamePatternAnalyzer.Options o = r.options();
        List<NamePatternAnalyzer.Group> groups = r.groupsInOrder();
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "metric", "value");
            Csv.row(out, "resource_files_csv", r.resourceFilesCsv());
            Csv.row(out, "source_scan_complete", r.sourceSummary().getOrDefault("scan_complete", ""));
            Csv.row(out, "target_mode", o.targets().isEmpty() ? "ALL_IN_REPORT" : "SPECIFIED");
            Csv.row(out, "target_count", r.targets().size());
            Csv.row(out, "targets_not_in_report", r.targets().stream().filter(t -> "NOT_IN_REPORT".equals(t.status())).count());
            Csv.row(out, "java_files", r.files().size());
            Csv.row(out, "distinct_class_names", r.files().stream().map(NamePatternAnalyzer.JavaFile::className).distinct().count());
            Csv.row(out, "excluded_java_files", r.targets().stream().mapToLong(NamePatternAnalyzer.Target::excludedJavaFiles).sum());
            Csv.row(out, "excluded_dir_names", String.join(";", o.excludedDirs()));
            Csv.row(out, "min_group_size", o.minGroupSize());
            Csv.row(out, "groups", groups.size());
            Csv.row(out, "level1_groups", r.topGroups().size());
            Csv.row(out, "max_group_level", groups.stream().mapToInt(NamePatternAnalyzer.Group::level).max().orElse(0));
            Csv.row(out, "max_word_count", r.maxWords());
            Csv.row(out, "complete", r.complete());
            for (String w : r.warnings()) Csv.row(out, "warning", w);
        }
    }
}
