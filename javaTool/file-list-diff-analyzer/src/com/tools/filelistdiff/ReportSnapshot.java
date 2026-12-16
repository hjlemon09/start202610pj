package com.tools.filelistdiff;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * One file-list-analyzer report read back: its files (files.csv), folders (dirs.csv, when listed) and settings
 * (summary.csv). Paths are keyed relative to the report root, or to {@code scope} inside it, with {@code /} separators.
 */
final class ReportSnapshot {
    static final String FILES = "files.csv", DIRS = "dirs.csv", SUMMARY = "summary.csv", ERRORS = "errors.csv";

    /** One listed file. {@code modifiedMillis} is -1 in reports without last_modified_ms; {@code sha256} may be empty. */
    record FileRow(long size, String modified, long modifiedMillis, String sha256, String filePath) {
    }

    /** A problem: copied from the report's errors.csv, or found while reading the report. */
    record Problem(String side, String path, String kind, String detail) {
    }

    final String side;
    /** The report folder and its files.csv. */
    final Path reportDir, filesCsv;
    /** summary.csv as key → value (empty when the report has none). */
    final Map<String, String> summary;
    final Map<String, FileRow> files = new HashMap<>();
    /** Folders, when the report lists them ({@link #hasDirs}). */
    final Set<String> dirs = new HashSet<>();
    final List<Problem> problems = new ArrayList<>();
    /** Lower-case folder names the report skipped while listing. */
    final Set<String> excludedDirs;
    final String root, createdAt;
    /** Every file has a SHA-256 in files.csv (or summary.csv says so). */
    final boolean hashed;
    final boolean hasDirs, hasMillis, complete, hasSummary;
    /** Rows left out: outside the scope, or under a folder excluded at comparison. */
    int filteredOut;

    private ReportSnapshot(String side, Path reportDir, Path filesCsv, Map<String, String> summary, boolean hashed,
                           boolean hasDirs, boolean hasMillis) {
        this.side = side;
        this.reportDir = reportDir;
        this.filesCsv = filesCsv;
        this.summary = summary;
        this.hasSummary = !summary.isEmpty();
        this.root = summary.getOrDefault("root", "");
        this.createdAt = summary.getOrDefault("created_at", "");
        this.excludedDirs = lowerSet(summary.getOrDefault("excluded_dirs", ""));
        this.complete = !"false".equalsIgnoreCase(summary.getOrDefault("complete", "true"));
        this.hashed = hashed;
        this.hasDirs = hasDirs;
        this.hasMillis = hasMillis;
    }

    /** The report folder of {@code path}: the folder itself, or the folder of a files.csv. */
    static Path locate(Path path) {
        if (path == null || path.toString().isBlank()) throw new IllegalArgumentException("report is not given");
        Path p = path.toAbsolutePath().normalize();
        if (Files.isDirectory(p)) {
            if (!Files.isRegularFile(p.resolve(FILES))) throw new IllegalArgumentException("no " + FILES + " in report folder: " + p);
            return p;
        }
        if (Files.isRegularFile(p) && p.getFileName().toString().equalsIgnoreCase(FILES)) return p.getParent();
        throw new IllegalArgumentException("report not found (give a report folder or its " + FILES + "): " + p);
    }

    /**
     * Reads the report at {@code path}.
     *
     * @param scope    sub folder to keep ({@code a/b}); empty: everything
     * @param excluded lower-case folder names whose contents are left out
     */
    static ReportSnapshot read(String side, Path path, String scope, Set<String> excluded, Consumer<String> progress)
            throws IOException {
        Path dir = locate(path);
        Map<String, String> summary = new LinkedHashMap<>();
        if (Files.isRegularFile(dir.resolve(SUMMARY)))
            for (Map<String, String> row : Csv.read(dir.resolve(SUMMARY), "key", "value")) summary.put(row.get("key"), row.get("value"));

        List<String> header = Csv.header(dir.resolve(FILES));
        for (String column : List.of("relative_path", "size"))
            if (!header.contains(column)) throw new IllegalArgumentException("column '" + column + "' missing in " + dir.resolve(FILES));
        boolean hasHashColumn = header.contains("sha256"), hasMillis = header.contains("last_modified_ms");
        boolean dirsListed = Files.isRegularFile(dir.resolve(DIRS)) && !"false".equalsIgnoreCase(summary.getOrDefault("include_dirs", "true"));

        List<Problem> problems = new ArrayList<>();
        Map<String, FileRow> files = new HashMap<>();
        long[] counts = {0, 0, 0}; // rows, rows with a hash, filtered out
        String prefix = scope.isEmpty() ? "" : scope + "/";
        progress.accept("[info] reading " + side + " report: " + dir);
        Csv.stream(dir.resolve(FILES), row -> {
            counts[0]++;
            String full = normalize(row.get("relative_path"));
            if (full.isEmpty()) {
                problems.add(new Problem(side, "", "BAD_ROW", "row " + counts[0] + ": empty relative_path"));
                return;
            }
            String rel = inScope(full, prefix);
            if (rel == null || underExcluded(rel, excluded, false)) {
                counts[2]++;
                return;
            }
            long size;
            try {
                size = Long.parseLong(row.get("size").trim());
            } catch (NumberFormatException e) {
                problems.add(new Problem(side, full, "BAD_ROW", "size is not a number: " + row.get("size")));
                return;
            }
            long millis = -1;
            if (hasMillis && !row.getOrDefault("last_modified_ms", "").isBlank()) {
                try {
                    millis = Long.parseLong(row.get("last_modified_ms").trim());
                } catch (NumberFormatException e) {
                    problems.add(new Problem(side, full, "BAD_ROW", "last_modified_ms is not a number: " + row.get("last_modified_ms")));
                }
            }
            String hash = row.getOrDefault("sha256", "").trim().toLowerCase(Locale.ROOT);
            if (!hash.isEmpty()) counts[1]++;
            FileRow previous = files.put(rel, new FileRow(size, row.getOrDefault("last_modified", ""), millis, hash,
                    row.getOrDefault("file_path", "")));
            if (previous != null) problems.add(new Problem(side, full, "DUPLICATE_PATH", "listed twice; the later row is used"));
            if (counts[0] % 100_000 == 0) progress.accept("[info] " + side + ": " + counts[0] + " rows read");
        }, "relative_path", "size");

        // Hashed: the summary says so, or (older summary without the key) every row has a hash.
        String hashedKey = summary.get("hashed");
        boolean hashed = hasHashColumn && (hashedKey != null ? hashedKey.equalsIgnoreCase("true") : counts[1] > 0 && counts[1] == files.size());
        ReportSnapshot s = new ReportSnapshot(side, dir, dir.resolve(FILES), summary, hashed, dirsListed, hasMillis);
        s.files.putAll(files);
        s.problems.addAll(problems);
        s.filteredOut = (int) counts[2];
        if (dirsListed) {
            Csv.stream(dir.resolve(DIRS), row -> {
                String full = normalize(row.get("relative_path"));
                String rel = full.isEmpty() ? null : inScope(full, prefix);
                if (rel != null && !rel.isEmpty() && !underExcluded(rel, excluded, true)) s.dirs.add(rel);
            }, "relative_path");
        }
        if (Files.isRegularFile(dir.resolve(ERRORS))) {
            Csv.stream(dir.resolve(ERRORS), row -> {
                String rel = row.getOrDefault("relative_path", "");
                s.problems.add(new Problem(side, rel.isEmpty() ? row.getOrDefault("path", "") : normalize(rel),
                        row.getOrDefault("kind", "").isEmpty() ? "READ_ERROR" : row.get("kind"), row.getOrDefault("error", "")));
            });
        }
        return s;
    }

    /** {@code \} to {@code /}, no leading {@code ./} or slashes. */
    static String normalize(String path) {
        if (path == null) return "";
        String p = path.trim().replace('\\', '/');
        while (p.startsWith("./")) p = p.substring(2);
        return p.replaceAll("^/+|/+$", "");
    }

    /** Path relative to the scope, null when outside it, "" for the scope folder itself. */
    private static String inScope(String path, String prefix) {
        if (prefix.isEmpty()) return path;
        if (path.equalsIgnoreCase(prefix.substring(0, prefix.length() - 1))) return "";
        return path.regionMatches(true, 0, prefix, 0, prefix.length()) ? path.substring(prefix.length()) : null;
    }

    /** A folder of the path (and the last part too, for a folder) is an excluded name. */
    static boolean underExcluded(String rel, Set<String> excluded, boolean isDir) {
        if (excluded.isEmpty()) return false;
        String[] parts = rel.split("/");
        int n = isDir ? parts.length : parts.length - 1;
        for (int i = 0; i < n; i++) if (excluded.contains(parts[i].toLowerCase(Locale.ROOT))) return true;
        return false;
    }

    static Set<String> lowerSet(String joined) {
        Set<String> out = new LinkedHashSet<>();
        for (String s : joined.split(";")) if (!s.isBlank()) out.add(s.trim().toLowerCase(Locale.ROOT));
        return Collections.unmodifiableSet(out);
    }
}
