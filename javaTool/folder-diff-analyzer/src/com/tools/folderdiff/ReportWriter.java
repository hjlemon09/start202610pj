package com.tools.folderdiff;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static com.tools.folderdiff.FolderDiffAnalyzer.DIFFERENT;
import static com.tools.folderdiff.FolderDiffAnalyzer.LEFT_ONLY;
import static com.tools.folderdiff.FolderDiffAnalyzer.RIGHT_ONLY;
import static com.tools.folderdiff.FolderDiffAnalyzer.SAME;
import static com.tools.folderdiff.FolderDiffAnalyzer.STATUSES;
import static com.tools.folderdiff.FolderDiffAnalyzer.TYPE_DIFFERENT;
import static com.tools.folderdiff.FolderDiffAnalyzer.UNKNOWN;

/** Writes the CSV reports of one comparison. */
final class ReportWriter {
    static final String DIFF_FILE = "diff.csv";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private ReportWriter() {
    }

    static void write(FolderDiffAnalyzer.Result r, FolderDiffAnalyzer.Options o) throws IOException {
        writeDiff(r, o);
        writeDirectories(r);
        writeExtensions(r);
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("problems.csv"))) {
            Csv.row(out, "side", "relative_path", "kind", "detail");
            for (Snapshot.Problem p : r.problems()) Csv.row(out, p.side(), p.path(), p.kind(), p.detail());
        }
        writeSummary(r, o);
    }

    private static void writeDiff(FolderDiffAnalyzer.Result r, FolderDiffAnalyzer.Options o) throws IOException {
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve(DIFF_FILE))) {
            Csv.row(out, "status", "relative_path", "parent_dir", "name", "file_extension", "left_type", "right_type",
                    "left_size", "right_size", "size_diff", "left_modified", "right_modified", "left_sha256", "right_sha256",
                    "left_path", "right_path", "detail");
            for (FolderDiffAnalyzer.Entry e : r.entries()) {
                if (e.status().equals(SAME) && !o.includeSame()) continue;
                String name = FolderDiffAnalyzer.fileName(e.path());
                Long diff = e.leftSize() != null && e.rightSize() != null ? e.rightSize() - e.leftSize() : null;
                Csv.row(out, e.status(), e.path(), FolderDiffAnalyzer.parent(e.path()), name,
                        e.isFile() ? FolderDiffAnalyzer.extension(name) : "", e.leftType(), e.rightType(), e.leftSize(),
                        e.rightSize(), diff, time(e.leftModified()), time(e.rightModified()), e.leftSha256(), e.rightSha256(),
                        e.leftType().isEmpty() ? "" : r.leftRoot().resolve(e.path()),
                        e.rightType().isEmpty() ? "" : r.rightRoot().resolve(e.path()), e.detail());
            }
        }
    }

    /** Per folder (the root is "."): what differs anywhere under it. Only folders with a difference. */
    private static void writeDirectories(FolderDiffAnalyzer.Result r) throws IOException {
        Map<String, int[]> files = new HashMap<>(); // status counts, STATUSES order
        Map<String, int[]> dirs = new HashMap<>();  // [left only, right only]
        Map<String, long[]> sizes = new HashMap<>(); // [left, right]
        Map<String, FolderDiffAnalyzer.Entry> self = new HashMap<>();
        for (FolderDiffAnalyzer.Entry e : r.entries()) {
            self.put(e.path(), e);
            int idx = STATUSES.indexOf(e.status());
            for (String d = FolderDiffAnalyzer.parent(e.path()); ; d = FolderDiffAnalyzer.parent(d)) {
                if (e.isFile()) {
                    files.computeIfAbsent(d, k -> new int[STATUSES.size()])[idx]++;
                    long[] s = sizes.computeIfAbsent(d, k -> new long[2]);
                    if (e.leftSize() != null) s[0] += e.leftSize();
                    if (e.rightSize() != null) s[1] += e.rightSize();
                } else if (!e.status().equals(SAME)) {
                    int[] c = dirs.computeIfAbsent(d, k -> new int[2]);
                    if (e.status().equals(LEFT_ONLY)) c[0]++;
                    else c[1]++;
                }
                if (d.isEmpty()) break;
            }
        }
        List<String> keys = new ArrayList<>(files.keySet());
        for (String d : dirs.keySet()) if (!files.containsKey(d)) keys.add(d);
        for (FolderDiffAnalyzer.Entry e : self.values())
            if (e.isDirOnly() && !e.status().equals(SAME) && !files.containsKey(e.path()) && !dirs.containsKey(e.path())) keys.add(e.path());
        keys.sort(FolderDiffAnalyzer::comparePaths);
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("directory-summary.csv"))) {
            List<Object> header = new ArrayList<>(List.of("directory", "depth", "dir_status", "left_type", "right_type"));
            for (String s : STATUSES) header.add("files_" + s.toLowerCase(java.util.Locale.ROOT));
            header.addAll(List.of("files_differing", "dirs_left_only", "dirs_right_only", "left_size", "right_size"));
            Csv.row(out, header);
            for (String d : keys) {
                int[] f = files.getOrDefault(d, new int[STATUSES.size()]);
                int[] c = dirs.getOrDefault(d, new int[2]);
                FolderDiffAnalyzer.Entry e = self.get(d);
                int differing = 0;
                for (int i = 0; i < f.length; i++) if (!STATUSES.get(i).equals(SAME)) differing += f[i];
                boolean dirDiffers = e != null && !e.status().equals(SAME);
                if (differing == 0 && c[0] == 0 && c[1] == 0 && !dirDiffers) continue;
                long[] s = sizes.getOrDefault(d, new long[2]);
                List<Object> row = new ArrayList<>(List.of(d.isEmpty() ? "." : d, d.isEmpty() ? 0 : d.split("/").length,
                        d.isEmpty() ? SAME : e == null ? "" : e.status(),
                        d.isEmpty() ? "DIR" : e == null ? "" : e.leftType(), d.isEmpty() ? "DIR" : e == null ? "" : e.rightType()));
                for (int v : f) row.add(v);
                row.addAll(List.of(differing, c[0], c[1], s[0], s[1]));
                Csv.row(out, row);
            }
        }
    }

    /** Per file extension: file counts by status and total sizes, most differing first. */
    private static void writeExtensions(FolderDiffAnalyzer.Result r) throws IOException {
        Map<String, long[]> byExt = new TreeMap<>(); // status counts, then left size, right size
        for (FolderDiffAnalyzer.Entry e : r.entries()) {
            if (!e.isFile()) continue;
            long[] a = byExt.computeIfAbsent(FolderDiffAnalyzer.extension(FolderDiffAnalyzer.fileName(e.path())),
                    k -> new long[STATUSES.size() + 2]);
            a[STATUSES.indexOf(e.status())]++;
            if (e.leftSize() != null) a[STATUSES.size()] += e.leftSize();
            if (e.rightSize() != null) a[STATUSES.size() + 1] += e.rightSize();
        }
        int same = STATUSES.indexOf(SAME);
        List<Map.Entry<String, long[]>> rows = new ArrayList<>(byExt.entrySet());
        rows.sort(Comparator.comparingLong((Map.Entry<String, long[]> m) -> differing(m.getValue(), same)).reversed()
                .thenComparing(Map.Entry::getKey));
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("extension-summary.csv"))) {
            List<Object> header = new ArrayList<>(List.of("file_extension"));
            for (String s : STATUSES) header.add("files_" + s.toLowerCase(java.util.Locale.ROOT));
            header.addAll(List.of("files_differing", "left_size", "right_size"));
            Csv.row(out, header);
            for (Map.Entry<String, long[]> m : rows) {
                List<Object> row = new ArrayList<>();
                row.add(m.getKey());
                for (int i = 0; i < STATUSES.size(); i++) row.add(m.getValue()[i]);
                row.add(differing(m.getValue(), same));
                row.add(m.getValue()[STATUSES.size()]);
                row.add(m.getValue()[STATUSES.size() + 1]);
                Csv.row(out, row);
            }
        }
    }

    private static long differing(long[] counts, int same) {
        long n = 0;
        for (int i = 0; i < STATUSES.size(); i++) if (i != same) n += counts[i];
        return n;
    }

    private static void writeSummary(FolderDiffAnalyzer.Result r, FolderDiffAnalyzer.Options o) throws IOException {
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("summary.csv"))) {
            Csv.row(out, "key", "value");
            Csv.row(out, "left_root", r.leftRoot());
            Csv.row(out, "right_root", r.rightRoot());
            Csv.row(out, "mode", o.mode());
            Csv.row(out, "ignore_case", o.ignoreCase());
            Csv.row(out, "include_same", o.includeSame());
            Csv.row(out, "excluded_dirs", String.join(";", o.excludedDirs()));
            Csv.row(out, "left_files", r.leftFiles());
            Csv.row(out, "right_files", r.rightFiles());
            Csv.row(out, "left_dirs", r.leftDirs());
            Csv.row(out, "right_dirs", r.rightDirs());
            Csv.row(out, "same_files", r.fileCount(SAME));
            Csv.row(out, "different_files", r.fileCount(DIFFERENT));
            Csv.row(out, "left_only_files", r.fileCount(LEFT_ONLY));
            Csv.row(out, "right_only_files", r.fileCount(RIGHT_ONLY));
            Csv.row(out, "type_different_paths", r.fileCount(TYPE_DIFFERENT));
            Csv.row(out, "unknown_files", r.fileCount(UNKNOWN));
            Csv.row(out, "same_dirs", r.dirCount(SAME));
            Csv.row(out, "left_only_dirs", r.dirCount(LEFT_ONLY));
            Csv.row(out, "right_only_dirs", r.dirCount(RIGHT_ONLY));
            Csv.row(out, "same_files_with_different_modified_time", r.sameWithDifferentTime());
            Csv.row(out, "hashed_files", r.hashedFiles());
            Csv.row(out, "left_excluded_dirs_skipped", r.leftExcludedDirs());
            Csv.row(out, "right_excluded_dirs_skipped", r.rightExcludedDirs());
            Csv.row(out, "links_not_followed", r.links());
            Csv.row(out, "problems", r.problems().size());
            Csv.row(out, "elapsed_ms", r.elapsedMillis());
            Csv.row(out, "identical", r.identical());
            Csv.row(out, "complete", r.complete());
        }
    }

    private static String time(Long millis) {
        return millis == null ? "" : TIME.format(Instant.ofEpochMilli(millis));
    }
}
