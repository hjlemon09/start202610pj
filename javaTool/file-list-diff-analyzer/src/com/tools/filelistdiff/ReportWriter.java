package com.tools.filelistdiff;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** Writes one timestamped report folder per run (UTF-8 BOM, CRLF, every value quoted). */
final class ReportWriter {
    /** Files written besides the main CSV ({@code <result name>.csv}). */
    static final List<String> FILES = List.of("extension-summary.csv", "directory-summary.csv", "problems.csv", "summary.csv");
    private static final List<String> CHANGES = FileListDiffAnalyzer.CHANGES;

    private ReportWriter() {
    }

    static Path createDirectory(Path outRoot) throws IOException {
        Files.createDirectories(outRoot);
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        return Files.createTempDirectory(outRoot, timestamp + "_").toAbsolutePath().normalize();
    }

    static void write(Path dir, FileListDiffAnalyzer.Result r, FileListDiffAnalyzer.ExtensionLocator ext) throws IOException {
        try {
            entries(dir.resolve(r.options().resultName() + ".csv"), r);
            extensions(dir.resolve("extension-summary.csv"), r);
            directories(dir.resolve("directory-summary.csv"), r, ext);
            problems(dir.resolve("problems.csv"), r);
            summary(dir.resolve("summary.csv"), r, ext);
        } catch (IOException e) {
            throw new IOException("Report write failed; partial files may exist at " + dir + ": " + e.getMessage(), e);
        }
    }

    private static String size(ReportSnapshot.FileRow f) {
        return f == null ? "" : Long.toString(f.size());
    }

    private static void entries(Path file, FileListDiffAnalyzer.Result r) throws IOException {
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "change", "relative_path", "parent_dir", "file_name", "file_extension", "extension",
                    "extension_relative_dir", "path_in_extension", "area", "before_size", "after_size", "size_diff",
                    "before_modified", "after_modified", "rewritten", "before_sha256", "after_sha256",
                    "same_content_in_before_count", "same_content_in_before", "before_path", "after_path", "detail");
            for (FileListDiffAnalyzer.Entry e : r.entries()) {
                if (e.change().equals(FileListDiffAnalyzer.UNCHANGED) && !r.options().includeUnchanged()) continue;
                ReportSnapshot.FileRow b = e.before(), a = e.after();
                List<String> same = e.sameContentInBefore();
                Csv.row(out, e.change(), e.relativePath(), e.parentDir(), e.fileName(), e.fileExtension(), e.extension().name(),
                        e.extension().relativeDir(), e.pathInExtension(), e.area(), size(b), size(a), e.sizeDiff(),
                        b == null ? "" : b.modified(), a == null ? "" : a.modified(), e.rewritten(),
                        b == null ? "" : b.sha256(), a == null ? "" : a.sha256(), same.size(),
                        String.join(";", same.subList(0, Math.min(FileListDiffAnalyzer.MAX_SAME_CONTENT_PATHS, same.size()))),
                        b == null ? "" : b.filePath(), a == null ? "" : a.filePath(), e.detail());
            }
        }
    }

    /** Per (extension, area): {created, modified, deleted, unchanged, unknown, copies, rewritten, size diff}. */
    private static void extensions(Path file, FileListDiffAnalyzer.Result r) throws IOException {
        Map<String, long[]> counts = new TreeMap<>();
        Map<String, String[]> keys = new TreeMap<>();
        for (FileListDiffAnalyzer.Entry e : r.entries()) {
            String k = e.extension().name() + "\u0000" + e.extension().relativeDir() + "\u0000" + e.area();
            keys.putIfAbsent(k, new String[] {e.extension().name(), e.extension().relativeDir(), e.area()});
            long[] c = counts.computeIfAbsent(k, x -> new long[8]);
            c[CHANGES.indexOf(e.change())]++;
            if (!e.sameContentInBefore().isEmpty()) c[5]++;
            if (e.rewritten()) c[6]++;
            c[7] += e.sizeDiff();
        }
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "extension", "extension_relative_dir", "area", "created_files", "modified_files", "deleted_files",
                    "unchanged_files", "unknown_files", "created_with_same_content_in_before", "rewritten_files", "size_diff");
            for (Map.Entry<String, long[]> e : counts.entrySet()) {
                long[] c = e.getValue();
                if (c[0] + c[1] + c[2] + c[4] + c[6] == 0) continue; // nothing changed or rewritten here
                String[] k = keys.get(e.getKey());
                Csv.row(out, k[0], k[1], k[2], c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7]);
            }
        }
    }

    /** Folders with a change: the folder itself created or deleted, or files directly in it changed or rewritten. */
    private static void directories(Path file, FileListDiffAnalyzer.Result r, FileListDiffAnalyzer.ExtensionLocator ext)
            throws IOException {
        Map<String, long[]> counts = new TreeMap<>();
        for (FileListDiffAnalyzer.Entry e : r.entries()) {
            long[] c = counts.computeIfAbsent(e.parentDir(), x -> new long[6]);
            c[CHANGES.indexOf(e.change())]++;
            if (e.rewritten()) c[5]++;
        }
        for (String d : r.createdDirs()) counts.computeIfAbsent(d, x -> new long[6]);
        for (String d : r.deletedDirs()) counts.computeIfAbsent(d, x -> new long[6]);
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "relative_dir", "dir_change", "extension", "extension_relative_dir", "created_files", "modified_files",
                    "deleted_files", "unchanged_files", "unknown_files", "rewritten_files");
            for (Map.Entry<String, long[]> e : counts.entrySet()) {
                long[] c = e.getValue();
                String d = e.getKey();
                String dirChange = r.createdDirs().contains(d) ? FileListDiffAnalyzer.CREATED
                        : r.deletedDirs().contains(d) ? FileListDiffAnalyzer.DELETED : "";
                if (dirChange.isEmpty() && c[0] + c[1] + c[2] + c[4] + c[5] == 0) continue;
                FileListDiffAnalyzer.Extension x = ext.dir(d);
                Csv.row(out, d, dirChange, x.name(), x.relativeDir(), c[0], c[1], c[2], c[3], c[4], c[5]);
            }
        }
    }

    private static void problems(Path file, FileListDiffAnalyzer.Result r) throws IOException {
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "side", "relative_path", "kind", "detail");
            for (ReportSnapshot.Problem p : r.problems()) Csv.row(out, p.side(), p.path(), p.kind(), p.detail());
        }
    }

    private static void summary(Path file, FileListDiffAnalyzer.Result r, FileListDiffAnalyzer.ExtensionLocator ext)
            throws IOException {
        FileListDiffAnalyzer.Options o = r.options();
        ReportSnapshot b = r.before(), a = r.after();
        Compatibility c = r.compatibility();
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "metric", "value");
            Csv.row(out, "before_report", b.reportDir);
            Csv.row(out, "after_report", a.reportDir);
            Csv.row(out, "before_root", b.root);
            Csv.row(out, "after_root", a.root);
            Csv.row(out, "before_created_at", b.createdAt);
            Csv.row(out, "after_created_at", a.createdAt);
            Csv.row(out, "before_hashed", b.hashed);
            Csv.row(out, "after_hashed", a.hashed);
            Csv.row(out, "before_complete", b.complete);
            Csv.row(out, "after_complete", a.complete);
            Csv.row(out, "scope", o.scope());
            Csv.row(out, "result_file", o.resultName() + ".csv");
            Csv.row(out, "include_unchanged", o.includeUnchanged());
            Csv.row(out, "find_copies", o.findCopies());
            Csv.row(out, "excluded_dir_names", String.join(";", o.excludedDirs()));
            Csv.row(out, "excluded_dirs_only_in_before_report", String.join(";", c.excludedOnlyInBefore));
            Csv.row(out, "excluded_dirs_only_in_after_report", String.join(";", c.excludedOnlyInAfter));
            Csv.row(out, "hybris_root", o.hybrisRoot() == null ? "" : o.hybrisRoot().toAbsolutePath().normalize());
            Csv.row(out, "extension_names_read", ext.namesRead);
            Csv.row(out, "basis", c.basis.label());
            Csv.row(out, "same_root", c.sameRoot);
            Csv.row(out, "compare_dirs", c.compareDirs);
            Csv.row(out, "warning_count", c.warnings.size());
            Csv.row(out, "warnings", String.join(" | ", c.warnings));
            Csv.row(out, "before_files", b.files.size());
            Csv.row(out, "after_files", a.files.size());
            Csv.row(out, "before_dirs", c.compareDirs ? Integer.toString(b.dirs.size()) : "");
            Csv.row(out, "after_dirs", c.compareDirs ? Integer.toString(a.dirs.size()) : "");
            Csv.row(out, "rows_filtered_out_before", b.filteredOut);
            Csv.row(out, "rows_filtered_out_after", a.filteredOut);
            for (String change : CHANGES) Csv.row(out, change.toLowerCase(Locale.ROOT) + "_files", r.count(change));
            Csv.row(out, "rewritten_files", r.rewritten());
            Csv.row(out, "created_files_with_same_content_in_before",
                    r.entries().stream().filter(e -> !e.sameContentInBefore().isEmpty()).count());
            Csv.row(out, "created_dirs", c.compareDirs ? Integer.toString(r.createdDirs().size()) : "");
            Csv.row(out, "deleted_dirs", c.compareDirs ? Integer.toString(r.deletedDirs().size()) : "");
            Csv.row(out, "before_total_size", b.files.values().stream().mapToLong(ReportSnapshot.FileRow::size).sum());
            Csv.row(out, "after_total_size", a.files.values().stream().mapToLong(ReportSnapshot.FileRow::size).sum());
            Csv.row(out, "problems", r.problems().size());
            Csv.row(out, "read_problems", r.readProblems());
            Csv.row(out, "elapsed_seconds", r.elapsedMillis() / 1000);
            Csv.row(out, "complete", r.complete());
        }
    }
}
