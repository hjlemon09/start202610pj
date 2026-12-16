package com.tools.filelistdiff;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compares two file-list-analyzer reports (before and after a build step) by relative path, without reading the
 * folders again. A file only in the after report is CREATED, only in the before report DELETED; a file in both is
 * MODIFIED when its size differs, or (by {@link Compatibility.Basis}) its SHA-256 or modified time, otherwise UNCHANGED.
 */
public final class FileListDiffAnalyzer {
    public static final String CREATED = "CREATED", DELETED = "DELETED", MODIFIED = "MODIFIED", UNCHANGED = "UNCHANGED",
            UNKNOWN = "UNKNOWN";
    static final List<String> CHANGES = List.of(CREATED, MODIFIED, DELETED, UNCHANGED, UNKNOWN);
    /** Before paths listed in same_content_in_before (the count column has them all). */
    static final int MAX_SAME_CONTENT_PATHS = 5;

    private FileListDiffAnalyzer() {
    }

    /**
     * @param before           before report: a report folder of file-list-analyzer, or its files.csv
     * @param after            after report: the same
     * @param resultName       name of the main CSV without {@code .csv}
     * @param scope            sub folder compared in both reports (e.g. {@code bin/custom}); empty: everything
     * @param excludedDirs     folder names (case-insensitive) left out of both reports
     * @param includeUnchanged also write UNCHANGED files to the main CSV
     * @param findCopies       for created files, look for before files with the same SHA-256
     * @param hybrisRoot       optional folder the reports were made from, to read extension names from extensioninfo.xml
     * @param outRoot          reports folder; one yyyyMMdd_HHmmss_xxx folder is created per run
     */
    public record Options(Path before, Path after, String resultName, String scope, Set<String> excludedDirs,
                          boolean includeUnchanged, boolean findCopies, Path hybrisRoot, Path outRoot) {
        public Options {
            scope = ReportSnapshot.normalize(scope);
            if (resultName == null || resultName.isBlank()) resultName = "report_diff_result";
            resultName = resultName.endsWith(".csv") ? resultName.substring(0, resultName.length() - 4) : resultName;
            Set<String> lower = new LinkedHashSet<>();
            for (String d : excludedDirs) if (!d.isBlank()) lower.add(d.trim().toLowerCase(Locale.ROOT));
            excludedDirs = Collections.unmodifiableSet(lower);
        }
    }

    /** The SAP Commerce extension a path belongs to: the nearest folder with an extensioninfo.xml. */
    public record Extension(String name, String relativeDir) {
        static final Extension NONE = new Extension("", "");
    }

    /** One compared file. */
    public record Entry(String change, String relativePath, ReportSnapshot.FileRow before, ReportSnapshot.FileRow after,
                        boolean rewritten, List<String> sameContentInBefore, Extension extension, String detail) {
        public String fileName() {
            return relativePath.substring(relativePath.lastIndexOf('/') + 1);
        }

        public String fileExtension() {
            String n = fileName();
            int dot = n.lastIndexOf('.');
            return dot <= 0 || dot == n.length() - 1 ? "" : n.substring(dot + 1).toLowerCase(Locale.ROOT);
        }

        public String parentDir() {
            int slash = relativePath.lastIndexOf('/');
            return slash < 0 ? "" : relativePath.substring(0, slash);
        }

        /** Path inside the extension folder, or the relative path when it is in none. */
        public String pathInExtension() {
            return extension.relativeDir().isEmpty() ? relativePath : relativePath.substring(extension.relativeDir().length() + 1);
        }

        /** First folder inside the extension ({@code gensrc}, {@code web}, ...), "." for a file directly in it. */
        public String area() {
            if (extension.name().isEmpty() && extension.relativeDir().isEmpty()) {
                // Not in an extension: the first two folders (e.g. hybris/config, hybris/data).
                String[] parts = parentDir().split("/");
                return parentDir().isEmpty() ? "." : parts.length == 1 ? parts[0] : parts[0] + "/" + parts[1];
            }
            String in = pathInExtension();
            int slash = in.indexOf('/');
            return slash < 0 ? "." : in.substring(0, slash);
        }

        long sizeDiff() {
            return (after == null ? 0 : after.size()) - (before == null ? 0 : before.size());
        }
    }

    public record Result(Options options, Path reportDir, ReportSnapshot before, ReportSnapshot after, Compatibility compatibility,
                         List<Entry> entries, Map<String, Long> counts, long rewritten, Set<String> createdDirs,
                         Set<String> deletedDirs, List<ReportSnapshot.Problem> problems, long elapsedMillis) {
        public long count(String change) {
            return counts.getOrDefault(change, 0L);
        }

        public List<String> warnings() {
            return compatibility.warnings;
        }

        public String basis() {
            return compatibility.basis.label();
        }

        public boolean compareDirs() {
            return compatibility.compareDirs;
        }

        public Path beforeReport() {
            return before.reportDir;
        }

        public Path afterReport() {
            return after.reportDir;
        }

        /** Root folder the before report lists ("" when the report has no summary.csv). */
        public String beforeRoot() {
            return before.root;
        }

        public String afterRoot() {
            return after.root;
        }

        /** Problems found while reading the reports (bad or duplicate rows), not those copied from errors.csv. */
        public long readProblems() {
            return problems.stream().filter(p -> p.kind().equals("BAD_ROW") || p.kind().equals("DUPLICATE_PATH")).count();
        }

        /** Both reports complete, read without problems, and every file judged. */
        public boolean complete() {
            return before.complete && after.complete && readProblems() == 0 && count(UNKNOWN) == 0;
        }
    }

    public static Result run(Options o, Consumer<String> progress) throws IOException {
        long start = System.currentTimeMillis();
        Compatibility.checkDistinct(o.before(), o.after());
        if (o.hybrisRoot() != null && !o.hybrisRoot().toString().isBlank() && !Files.isDirectory(o.hybrisRoot()))
            throw new IllegalArgumentException("hybris root folder not found: " + o.hybrisRoot().toAbsolutePath().normalize());
        ReportSnapshot before = ReportSnapshot.read("before", o.before(), o.scope(), o.excludedDirs(), progress);
        ReportSnapshot after = ReportSnapshot.read("after", o.after(), o.scope(), o.excludedDirs(), progress);
        Compatibility c = Compatibility.check(before, after, o.excludedDirs());
        progress.accept("[info] files: before " + before.files.size() + ", after " + after.files.size() + ", basis: " + c.basis.label());

        // Created files: before files with the same SHA-256 (e.g. sources copied by reinstall_addons). Empty files are skipped.
        Map<String, List<String>> beforeByHash = new HashMap<>();
        if (o.findCopies())
            for (Map.Entry<String, ReportSnapshot.FileRow> e : before.files.entrySet())
                if (e.getValue().size() > 0 && !e.getValue().sha256().isEmpty())
                    beforeByHash.computeIfAbsent(e.getValue().sha256(), k -> new ArrayList<>()).add(e.getKey());

        ExtensionLocator ext = new ExtensionLocator(before, after, o.hybrisRoot(), o.scope());
        TreeSet<String> paths = new TreeSet<>(before.files.keySet());
        paths.addAll(after.files.keySet());
        List<Entry> entries = new ArrayList<>(paths.size());
        Map<String, Long> counts = new TreeMap<>();
        long rewritten = 0;
        for (String p : paths) {
            ReportSnapshot.FileRow b = before.files.get(p), a = after.files.get(p);
            String change, detail = "";
            if (b == null) change = CREATED;
            else if (a == null) change = DELETED;
            else if (b.size() != a.size()) change = MODIFIED;
            else change = switch (c.basis) {
                case SHA256 -> {
                    if (b.sha256().isEmpty() || a.sha256().isEmpty()) {
                        detail = "no SHA-256 in the " + (b.sha256().isEmpty() ? a.sha256().isEmpty() ? "before and after" : "before" : "after")
                                + " report (the file could not be read when the report was made)";
                        yield UNKNOWN;
                    }
                    yield b.sha256().equals(a.sha256()) ? UNCHANGED : MODIFIED;
                }
                case SIZE_TIME -> timeDiffers(b, a) ? MODIFIED : UNCHANGED;
                case SIZE -> UNCHANGED;
            };
            boolean rw = change.equals(UNCHANGED) && c.sameRoot && timeDiffers(b, a);
            if (rw) rewritten++;
            List<String> same = List.of();
            if (change.equals(CREATED) && a.size() > 0 && !a.sha256().isEmpty()) {
                List<String> candidates = beforeByHash.get(a.sha256());
                if (candidates != null) same = sameNameFirst(p, candidates);
            }
            counts.merge(change, 1L, Long::sum);
            entries.add(new Entry(change, p, b, a, rw, same, ext.of(p), detail));
        }

        Set<String> createdDirs = new TreeSet<>(), deletedDirs = new TreeSet<>();
        if (c.compareDirs) {
            createdDirs.addAll(after.dirs);
            createdDirs.removeAll(before.dirs);
            deletedDirs.addAll(before.dirs);
            deletedDirs.removeAll(after.dirs);
        }

        List<ReportSnapshot.Problem> problems = new ArrayList<>(before.problems);
        problems.addAll(after.problems);
        problems.sort(Comparator.comparing(ReportSnapshot.Problem::side).thenComparing(ReportSnapshot.Problem::path)
                .thenComparing(ReportSnapshot.Problem::kind));
        Path reportDir = ReportWriter.createDirectory(o.outRoot());
        Result r = new Result(o, reportDir, before, after, c, entries, counts, rewritten, createdDirs, deletedDirs,
                List.copyOf(problems), System.currentTimeMillis() - start);
        ReportWriter.write(reportDir, r, ext);
        return r;
    }

    /** Both have epoch milliseconds: compare those; otherwise the second-resolution text. */
    static boolean timeDiffers(ReportSnapshot.FileRow b, ReportSnapshot.FileRow a) {
        if (b.modifiedMillis() >= 0 && a.modifiedMillis() >= 0) return b.modifiedMillis() != a.modifiedMillis();
        return !b.modified().equals(a.modified());
    }

    /** Candidates with the same file name first, then by path. */
    static List<String> sameNameFirst(String path, List<String> candidates) {
        String name = path.substring(path.lastIndexOf('/') + 1);
        List<String> sorted = new ArrayList<>(candidates);
        sorted.sort(Comparator.comparing((String s) -> !s.substring(s.lastIndexOf('/') + 1).equals(name))
                .thenComparing(Comparator.naturalOrder()));
        return sorted;
    }

    /**
     * Finds the extension of a path from the extensioninfo.xml files listed in the reports. The name is the folder
     * name, or the {@code name} attribute of extensioninfo.xml when a hybris root folder is given and the file is there.
     */
    static final class ExtensionLocator {
        private static final Pattern NAME = Pattern.compile("<extension\\b[^>]*?\\bname\\s*=\\s*[\"']([^\"']+)[\"']");
        private final ReportSnapshot before, after;
        private final Path hybrisRoot;
        private final Map<String, Extension> byDir = new HashMap<>();
        int namesRead;

        ExtensionLocator(ReportSnapshot before, ReportSnapshot after, Path hybrisRoot, String scope) {
            this.before = before;
            this.after = after;
            Path h = hybrisRoot == null || hybrisRoot.toString().isBlank() ? null : hybrisRoot.toAbsolutePath().normalize();
            this.hybrisRoot = h == null || scope.isEmpty() ? h : h.resolve(scope);
        }

        Extension of(String relativePath) {
            int slash = relativePath.lastIndexOf('/');
            return dir(slash < 0 ? "" : relativePath.substring(0, slash));
        }

        Extension dir(String dir) {
            Extension known = byDir.get(dir);
            if (known != null) return known;
            String info = dir.isEmpty() ? "extensioninfo.xml" : dir + "/extensioninfo.xml";
            Extension e;
            if (after.files.containsKey(info) || before.files.containsKey(info)) e = new Extension(name(info, dir), dir);
            else if (dir.isEmpty()) e = Extension.NONE;
            else e = dir(dir.contains("/") ? dir.substring(0, dir.lastIndexOf('/')) : "");
            byDir.put(dir, e);
            return e;
        }

        private String name(String info, String dir) {
            String folder = dir.isEmpty() ? "" : dir.substring(dir.lastIndexOf('/') + 1);
            if (hybrisRoot != null) {
                Path file = hybrisRoot.resolve(info);
                if (Files.isRegularFile(file)) {
                    try {
                        Matcher m = NAME.matcher(Files.readString(file, StandardCharsets.ISO_8859_1));
                        if (m.find()) {
                            namesRead++;
                            return m.group(1);
                        }
                    } catch (IOException | RuntimeException e) {
                        // fall back to the folder name
                    }
                }
            }
            return folder;
        }
    }
}
