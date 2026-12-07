package com.sapcommerce.builddiff;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Writes one timestamped report folder per run (UTF-8 BOM, CRLF, every value quoted). */
public final class ReportWriter {
    /** Files written besides the main CSV ({@code <result name>.csv}). */
    public static final List<String> FILES = List.of("extension-summary.csv", "directory-summary.csv", "problems.csv", "summary.csv");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final List<String> CHANGES = List.of(BuildDiffAnalyzer.CREATED, BuildDiffAnalyzer.MODIFIED,
            BuildDiffAnalyzer.DELETED, BuildDiffAnalyzer.UNCHANGED, BuildDiffAnalyzer.UNKNOWN);

    private ReportWriter() {
    }

    static Path createDirectory(Path outRoot) throws IOException {
        Files.createDirectories(outRoot);
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        return Files.createTempDirectory(outRoot, timestamp + "_").toAbsolutePath().normalize();
    }

    static void write(Path dir, BuildDiffAnalyzer.Result r, BuildDiffAnalyzer.ExtensionLocator ext) throws IOException {
        try {
            entries(dir.resolve(r.options().resultName() + ".csv"), r);
            extensions(dir.resolve("extension-summary.csv"), r);
            directories(dir.resolve("directory-summary.csv"), r, ext);
            problems(dir.resolve("problems.csv"), r);
            summary(dir.resolve("summary.csv"), r);
        } catch (IOException e) {
            throw new IOException("Report write failed; partial files may exist at " + dir + ": " + e.getMessage(), e);
        }
    }

    private static String time(Snapshot.FileInfo f) {
        return f == null ? "" : LocalDateTime.ofInstant(Instant.ofEpochMilli(f.modified()), ZoneId.systemDefault()).format(TIME);
    }

    private static String size(Snapshot.FileInfo f) {
        return f == null ? "" : Long.toString(f.size());
    }

    /** First folder of the path inside its extension ({@code gensrc}, {@code web}, ...), "." for a file directly in it. */
    static String area(BuildDiffAnalyzer.Entry e) {
        String in = e.pathInExtension();
        if (e.extension().relativeDir().isEmpty() && e.extension().name().isEmpty()) {
            // Not in an extension: the first two folders (e.g. hybris/config, hybris/data).
            String[] parts = e.parentDir().split("/");
            return e.parentDir().isEmpty() ? "." : parts.length == 1 ? parts[0] : parts[0] + "/" + parts[1];
        }
        int slash = in.indexOf('/');
        return slash < 0 ? "." : in.substring(0, slash);
    }

    private static void entries(Path file, BuildDiffAnalyzer.Result r) throws IOException {
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "change", "relative_path", "parent_dir", "file_name", "file_extension", "extension",
                    "extension_relative_dir", "path_in_extension", "area", "before_size", "after_size", "before_modified",
                    "after_modified", "before_sha256", "after_sha256", "same_content_in_before_count", "same_content_in_before",
                    "before_path", "after_path", "detail");
            for (BuildDiffAnalyzer.Entry e : r.entries()) {
                if (e.change().equals(BuildDiffAnalyzer.UNCHANGED) && !r.options().includeUnchanged()) continue;
                List<String> same = e.sameContentInBefore();
                Csv.row(out, e.change(), e.relativePath(), e.parentDir(), e.fileName(), e.fileExtension(), e.extension().name(),
                        e.extension().relativeDir(), e.pathInExtension(), area(e), size(e.before()), size(e.after()),
                        time(e.before()), time(e.after()), e.beforeHash(), e.afterHash(), same.size(),
                        String.join(";", same.subList(0, Math.min(BuildDiffAnalyzer.MAX_SAME_CONTENT_PATHS, same.size()))),
                        e.before() == null ? "" : r.beforeRoot().resolve(e.relativePath()),
                        e.after() == null ? "" : r.afterRoot().resolve(e.relativePath()), e.detail());
            }
        }
    }

    /** Counts per (extension, area): {created, modified, deleted, unchanged, unknown, copies}. */
    private static void extensions(Path file, BuildDiffAnalyzer.Result r) throws IOException {
        Map<String, long[]> counts = new TreeMap<>();
        Map<String, String[]> keys = new TreeMap<>();
        for (BuildDiffAnalyzer.Entry e : r.entries()) {
            String k = e.extension().name() + "\u0000" + e.extension().relativeDir() + "\u0000" + area(e);
            keys.putIfAbsent(k, new String[] {e.extension().name(), e.extension().relativeDir(), area(e)});
            long[] c = counts.computeIfAbsent(k, x -> new long[6]);
            c[CHANGES.indexOf(e.change())]++;
            if (!e.sameContentInBefore().isEmpty()) c[5]++;
        }
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "extension", "extension_relative_dir", "area", "created_files", "modified_files", "deleted_files",
                    "unchanged_files", "unknown_files", "created_with_same_content_in_before");
            for (Map.Entry<String, long[]> e : counts.entrySet()) {
                long[] c = e.getValue();
                if (c[0] + c[1] + c[2] + c[4] == 0) continue; // nothing changed here
                String[] k = keys.get(e.getKey());
                Csv.row(out, k[0], k[1], k[2], c[0], c[1], c[2], c[3], c[4], c[5]);
            }
        }
    }

    /** Folders with a change: the folder itself created or deleted, or files directly in it changed. */
    private static void directories(Path file, BuildDiffAnalyzer.Result r, BuildDiffAnalyzer.ExtensionLocator ext)
            throws IOException {
        Map<String, long[]> counts = new TreeMap<>();
        for (BuildDiffAnalyzer.Entry e : r.entries()) counts.computeIfAbsent(e.parentDir(), x -> new long[5])[CHANGES.indexOf(e.change())]++;
        for (String d : r.createdDirs()) counts.computeIfAbsent(d, x -> new long[5]);
        for (String d : r.deletedDirs()) counts.computeIfAbsent(d, x -> new long[5]);
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "relative_dir", "dir_change", "extension", "extension_relative_dir", "created_files", "modified_files",
                    "deleted_files", "unchanged_files", "unknown_files");
            for (Map.Entry<String, long[]> e : counts.entrySet()) {
                long[] c = e.getValue();
                String d = e.getKey();
                String dirChange = r.createdDirs().contains(d) ? BuildDiffAnalyzer.CREATED
                        : r.deletedDirs().contains(d) ? BuildDiffAnalyzer.DELETED : "";
                if (dirChange.isEmpty() && c[0] + c[1] + c[2] + c[4] == 0) continue;
                BuildDiffAnalyzer.Extension x = ext.dir(d);
                Csv.row(out, d, dirChange, x.name(), x.relativeDir(), c[0], c[1], c[2], c[3], c[4]);
            }
        }
    }

    private static void problems(Path file, BuildDiffAnalyzer.Result r) throws IOException {
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "side", "relative_path", "kind", "detail");
            for (Snapshot.Problem p : r.problems()) Csv.row(out, p.side(), p.path(), p.kind(), p.detail());
        }
    }

    /** Only summary.csv: the build failed and the folders were not compared. */
    static void writeSummary(Path dir, BuildDiffAnalyzer.Result r) throws IOException {
        summary(dir.resolve("summary.csv"), r);
    }

    private static void summary(Path file, BuildDiffAnalyzer.Result r) throws IOException {
        BuildDiffAnalyzer.Options o = r.options();
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "metric", "value");
            Csv.row(out, "before_dir", r.beforeRoot());
            Csv.row(out, "after_dir", r.afterRoot());
            Csv.row(out, "scope", o.scope());
            Csv.row(out, "result_file", o.resultName() + ".csv");
            Csv.row(out, "include_unchanged", o.includeUnchanged());
            Csv.row(out, "find_copies", o.findCopies());
            Csv.row(out, "excluded_dir_names", String.join(";", o.excludedDirs()));
            BuildStep.Outcome b = r.build();
            Csv.row(out, "build_bat", b == null ? "" : b.bat());
            Csv.row(out, "build_status", b == null ? "" : b.status());
            Csv.row(out, "build_exit_code", b == null ? "" : b.exitCode());
            Csv.row(out, "build_detail", b == null ? "" : b.detail());
            Csv.row(out, "build_started_at", b == null ? "" : b.startedAt());
            Csv.row(out, "build_ended_at", b == null ? "" : b.endedAt());
            Csv.row(out, "build_seconds", b == null ? "" : b.millis() / 1000);
            Csv.row(out, "build_log", b == null ? "" : b.log());
            Csv.row(out, "compared", r.compared());
            Csv.row(out, "before_files", r.beforeFiles());
            Csv.row(out, "after_files", r.afterFiles());
            Csv.row(out, "before_dirs", r.beforeDirs());
            Csv.row(out, "after_dirs", r.afterDirs());
            for (String c : CHANGES) Csv.row(out, c.toLowerCase(java.util.Locale.ROOT) + "_files", r.count(c));
            Csv.row(out, "unchanged_files_with_different_modified_time", r.unchangedWithDifferentTime());
            Csv.row(out, "created_files_with_same_content_in_before",
                    r.entries().stream().filter(e -> !e.sameContentInBefore().isEmpty()).count());
            Csv.row(out, "created_dirs", r.createdDirs().size());
            Csv.row(out, "deleted_dirs", r.deletedDirs().size());
            Csv.row(out, "hashed_files", r.hashedFiles());
            Csv.row(out, "excluded_dirs_skipped", r.excludedDirs());
            Csv.row(out, "links_not_followed", r.links());
            Csv.row(out, "read_errors", r.problems().stream().filter(p -> !p.kind().equals("LINK")).count());
            Csv.row(out, "elapsed_seconds", r.elapsedMillis() / 1000);
            Csv.row(out, "complete", r.complete());
        }
    }
}
