package com.sapcommerce.builddiff;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compares two folders (before and after a build step) by relative path. A file only in the after folder is CREATED,
 * only in the before folder DELETED; a file in both is MODIFIED when its size or SHA-256 differs, otherwise UNCHANGED.
 * Modified times are recorded but not used: the folders are set up separately, so their times differ anyway.
 */
public final class BuildDiffAnalyzer {
    public static final String CREATED = "CREATED", DELETED = "DELETED", MODIFIED = "MODIFIED", UNCHANGED = "UNCHANGED",
            UNKNOWN = "UNKNOWN";
    /** Before paths listed in same_content_in_before (the count column has them all). */
    static final int MAX_SAME_CONTENT_PATHS = 5;
    /** Candidates (same name and size in the before folder) hashed per created file at most. */
    static final int MAX_COPY_CANDIDATES = 50;

    /**
     * @param before           folder before the build step (e.g. base)
     * @param after            folder after the build step (e.g. after1)
     * @param scope            sub folder compared in both (e.g. {@code hybris}); empty: the whole folders
     * @param resultName       name of the main CSV without {@code .csv} (e.g. {@code reinstall_addons_result})
     * @param excludedDirs     folder names (case-insensitive) not entered in either folder
     * @param includeUnchanged also write UNCHANGED files to the main CSV
     * @param findCopies       for created files, look for before files with the same content (copied sources)
     * @param threads          hashing threads; 0: number of processors
     * @param outRoot          reports folder; one yyyyMMdd_HHmmss_xxx folder is created per run
     */
    public record Options(Path before, Path after, String scope, String resultName, Set<String> excludedDirs,
            boolean includeUnchanged, boolean findCopies, int threads, Path outRoot) {
        public Options {
            scope = scope == null ? "" : scope.replace('\\', '/').replaceAll("^/+|/+$", "");
            if (resultName == null || resultName.isBlank()) resultName = "build_diff_result";
            resultName = resultName.endsWith(".csv") ? resultName.substring(0, resultName.length() - 4) : resultName;
            Set<String> lower = new LinkedHashSet<>();
            for (String d : excludedDirs) if (!d.isBlank()) lower.add(d.trim().toLowerCase(Locale.ROOT));
            excludedDirs = Collections.unmodifiableSet(lower);
        }

        Path beforeRoot() {
            return (scope.isEmpty() ? before : before.resolve(scope)).toAbsolutePath().normalize();
        }

        Path afterRoot() {
            return (scope.isEmpty() ? after : after.resolve(scope)).toAbsolutePath().normalize();
        }
    }

    /** The SAP Commerce extension a path belongs to: the nearest folder with an extensioninfo.xml. */
    public record Extension(String name, String relativeDir) {
        static final Extension NONE = new Extension("", "");
    }

    /** One compared file. Hashes are empty when they were not needed (sizes differ, or no copy search). */
    public record Entry(String change, String relativePath, Snapshot.FileInfo before, Snapshot.FileInfo after,
            String beforeHash, String afterHash, List<String> sameContentInBefore, Extension extension, String detail) {
        public String fileName() {
            return relativePath.substring(relativePath.lastIndexOf('/') + 1);
        }

        public String fileExtension() {
            String n = fileName();
            int dot = n.lastIndexOf('.');
            return dot <= 0 ? "" : n.substring(dot + 1).toLowerCase(Locale.ROOT);
        }

        public String parentDir() {
            int slash = relativePath.lastIndexOf('/');
            return slash < 0 ? "" : relativePath.substring(0, slash);
        }

        /** Path inside the extension folder, or the relative path when it is in none. */
        public String pathInExtension() {
            return extension.relativeDir().isEmpty() ? relativePath : relativePath.substring(extension.relativeDir().length() + 1);
        }
    }

    public record Result(Options options, Path reportDir, Path beforeRoot, Path afterRoot, int beforeFiles, int afterFiles,
            int beforeDirs, int afterDirs, Set<String> createdDirs, Set<String> deletedDirs, List<Entry> entries,
            Map<String, Long> counts, long unchangedWithDifferentTime, long hashedFiles, int excludedDirs, int links,
            List<Snapshot.Problem> problems, long elapsedMillis, BuildStep.Outcome build, boolean compared) {
        public long count(String change) {
            return counts.getOrDefault(change, 0L);
        }

        /** Some file or folder could not be read (problems.csv); links not followed are not counted. */
        public boolean readErrors() {
            return problems.stream().anyMatch(p -> !p.kind().equals("LINK"));
        }

        /** The build (if any) succeeded, the folders were compared and no file or folder failed to be read (links are fine). */
        public boolean complete() {
            return compared && (build == null || build.ok()) && problems.stream().noneMatch(p -> !p.kind().equals("LINK"));
        }
    }

    private BuildDiffAnalyzer() {
    }

    public static Result run(Options o, Consumer<String> progress) throws IOException {
        return run(o, progress, null, () -> false);
    }

    /**
     * Runs the build command {@code bat} (null: none) in the after folder, then compares the folders. When the build
     * fails, {@code compareAfterFailure} decides whether to compare anyway; if not, only summary.csv and the build log
     * are written ({@link Result#compared()} false).
     */
    public static Result run(Options o, Consumer<String> progress, Path bat, java.util.function.BooleanSupplier compareAfterFailure)
            throws IOException {
        long start = System.currentTimeMillis();
        Path beforeRoot = o.beforeRoot(), afterRoot = o.afterRoot();
        if (!Files.isDirectory(beforeRoot)) throw new IllegalArgumentException("before folder not found: " + beforeRoot);
        if (!Files.isDirectory(afterRoot)) throw new IllegalArgumentException("after folder not found: " + afterRoot);
        if (beforeRoot.equals(afterRoot)) throw new IllegalArgumentException("before and after are the same folder: " + beforeRoot);
        if (beforeRoot.startsWith(afterRoot) || afterRoot.startsWith(beforeRoot))
            throw new IllegalArgumentException("before and after must not contain each other: " + beforeRoot + ", " + afterRoot);

        Path reportDir = null;
        BuildStep.Outcome build = null;
        if (bat != null) {
            reportDir = ReportWriter.createDirectory(o.outRoot());
            Path afterFolder = o.after().toAbsolutePath().normalize(), beforeFolder = o.before().toAbsolutePath().normalize();
            build = BuildStep.run(bat, afterFolder, beforeFolder, reportDir.resolve(BuildStep.LOG), progress);
            if (!build.ok() && !compareAfterFailure.getAsBoolean()) {
                progress.accept("[info] the folders are not compared");
                Result r = new Result(o, reportDir, beforeRoot, afterRoot, 0, 0, 0, 0, Set.of(), Set.of(), List.of(), Map.of(), 0,
                        0, 0, 0, List.of(), System.currentTimeMillis() - start, build, false);
                ReportWriter.writeSummary(reportDir, r);
                return r;
            }
        }

        progress.accept("[info] listing before: " + beforeRoot);
        Snapshot before = Snapshot.scan("before", beforeRoot, o.excludedDirs(), progress);
        progress.accept("[info] listing after: " + afterRoot);
        Snapshot after = Snapshot.scan("after", afterRoot, o.excludedDirs(), progress);
        progress.accept("[info] files: before " + before.files.size() + ", after " + after.files.size());

        List<Snapshot.Problem> problems = Collections.synchronizedList(new ArrayList<>(before.problems));
        problems.addAll(after.problems);
        Hasher hasher = new Hasher(problems);
        TreeSet<String> paths = new TreeSet<>(before.files.keySet());
        paths.addAll(after.files.keySet());

        // Files in both with the same size: compare their contents.
        List<String> sameSize = new ArrayList<>();
        for (String p : paths) {
            Snapshot.FileInfo b = before.files.get(p), a = after.files.get(p);
            if (b != null && a != null && b.size() == a.size()) sameSize.add(p);
        }
        int threads = o.threads() > 0 ? o.threads() : Runtime.getRuntime().availableProcessors();
        progress.accept("[info] comparing contents of " + sameSize.size() + " files of the same size (" + threads + " threads)");
        AtomicLong done = new AtomicLong();
        parallel(threads, sameSize, p -> {
            hasher.hash("before", beforeRoot, p);
            hasher.hash("after", afterRoot, p);
            long n = done.incrementAndGet();
            if (n % 20_000 == 0) progress.accept("[info] compared " + n + " / " + sameSize.size());
        });

        // Created files: before files with the same content (e.g. sources copied by reinstall_addons).
        Map<String, List<String>> copies = new ConcurrentHashMap<>();
        if (o.findCopies()) {
            Map<String, List<String>> byNameSize = new HashMap<>();
            for (Map.Entry<String, Snapshot.FileInfo> e : before.files.entrySet())
                byNameSize.computeIfAbsent(nameSize(e.getKey(), e.getValue()), k -> new ArrayList<>()).add(e.getKey());
            List<String> created = new ArrayList<>();
            for (String p : paths)
                if (!before.files.containsKey(p) && after.files.get(p).size() > 0
                        && byNameSize.containsKey(nameSize(p, after.files.get(p)))) created.add(p);
            progress.accept("[info] looking for the source of " + created.size() + " created files (same name and size)");
            parallel(threads, created, p -> {
                String h = hasher.hash("after", afterRoot, p);
                if (h == null) return;
                List<String> candidates = new ArrayList<>(byNameSize.get(nameSize(p, after.files.get(p))));
                Collections.sort(candidates);
                List<String> same = new ArrayList<>();
                for (String c : candidates.subList(0, Math.min(MAX_COPY_CANDIDATES, candidates.size())))
                    if (h.equals(hasher.hash("before", beforeRoot, c))) same.add(c);
                if (!same.isEmpty()) copies.put(p, same);
            });
        }

        ExtensionLocator ext = new ExtensionLocator(before, after);
        List<Entry> entries = new ArrayList<>();
        Map<String, Long> counts = new TreeMap<>();
        long touched = 0;
        for (String p : paths) {
            Snapshot.FileInfo b = before.files.get(p), a = after.files.get(p);
            String bh = b == null ? "" : hasher.known("before", p), ah = a == null ? "" : hasher.known("after", p);
            String change, detail = "";
            if (b == null) change = CREATED;
            else if (a == null) change = DELETED;
            else if (b.size() != a.size()) change = MODIFIED;
            else if (bh.isEmpty() || ah.isEmpty()) {
                change = UNKNOWN;
                detail = "content could not be read";
            } else change = bh.equals(ah) ? UNCHANGED : MODIFIED;
            if (change.equals(UNCHANGED) && b.modified() != a.modified()) touched++;
            counts.merge(change, 1L, Long::sum);
            entries.add(new Entry(change, p, b, a, bh, ah, copies.getOrDefault(p, List.of()), ext.of(p), detail));
        }

        Set<String> createdDirs = new TreeSet<>(after.dirs), deletedDirs = new TreeSet<>(before.dirs);
        createdDirs.removeAll(before.dirs);
        deletedDirs.removeAll(after.dirs);
        if (reportDir == null) reportDir = ReportWriter.createDirectory(o.outRoot());
        List<Snapshot.Problem> sortedProblems = new ArrayList<>(problems);
        sortedProblems.sort(java.util.Comparator.comparing(Snapshot.Problem::side).thenComparing(Snapshot.Problem::path));
        Result r = new Result(o, reportDir, beforeRoot, afterRoot, before.files.size(), after.files.size(), before.dirs.size(),
                after.dirs.size(), createdDirs, deletedDirs, entries, counts, touched, hasher.count(),
                before.excludedDirs + after.excludedDirs, before.links + after.links, List.copyOf(sortedProblems),
                System.currentTimeMillis() - start, build, true);
        ReportWriter.write(reportDir, r, ext);
        return r;
    }

    private static String nameSize(String rel, Snapshot.FileInfo f) {
        return rel.substring(rel.lastIndexOf('/') + 1) + "|" + f.size();
    }

    private interface Task {
        void run(String path);
    }

    private static void parallel(int threads, List<String> items, Task task) throws IOException {
        if (items.isEmpty()) return;
        ForkJoinPool pool = new ForkJoinPool(threads);
        try {
            pool.submit(() -> items.parallelStream().forEach(task::run)).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        } catch (ExecutionException e) {
            throw new IOException("comparison failed: " + e.getCause(), e.getCause());
        } finally {
            pool.shutdown();
        }
    }

    /** SHA-256 of files, computed once per (side, path). A file that cannot be read is recorded as a problem. */
    private static final class Hasher {
        private final Map<String, String> hashes = new ConcurrentHashMap<>();
        private final List<Snapshot.Problem> problems;

        Hasher(List<Snapshot.Problem> problems) {
            this.problems = problems;
        }

        String hash(String side, Path root, String rel) {
            String h = hashes.computeIfAbsent(side + "|" + rel, k -> {
                try {
                    return sha256(root.resolve(rel));
                } catch (IOException | RuntimeException e) {
                    problems.add(new Snapshot.Problem(side, rel, "READ_ERROR", String.valueOf(e)));
                    return "";
                }
            });
            return h.isEmpty() ? null : h;
        }

        String known(String side, String rel) {
            return hashes.getOrDefault(side + "|" + rel, "");
        }

        long count() {
            return hashes.values().stream().filter(h -> !h.isEmpty()).count();
        }

        static String sha256(Path file) throws IOException {
            MessageDigest md;
            try {
                md = MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
            byte[] buf = new byte[1 << 16];
            try (InputStream in = Files.newInputStream(file)) {
                for (int n; (n = in.read(buf)) > 0; ) md.update(buf, 0, n);
            }
            return HexFormat.of().formatHex(md.digest());
        }
    }

    /** Finds the extension of a path from the extensioninfo.xml files of both folders (the after one first). */
    static final class ExtensionLocator {
        private static final Pattern NAME = Pattern.compile("<extension\\b[^>]*?\\bname\\s*=\\s*[\"']([^\"']+)[\"']");
        private final Snapshot before, after;
        private final Map<String, Extension> byDir = new HashMap<>();

        ExtensionLocator(Snapshot before, Snapshot after) {
            this.before = before;
            this.after = after;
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
            if (after.files.containsKey(info)) e = new Extension(name(after.root.resolve(info), dir), dir);
            else if (before.files.containsKey(info)) e = new Extension(name(before.root.resolve(info), dir), dir);
            else if (dir.isEmpty()) e = Extension.NONE;
            else e = dir(dir.contains("/") ? dir.substring(0, dir.lastIndexOf('/')) : "");
            byDir.put(dir, e);
            return e;
        }

        private static String name(Path info, String dir) {
            try {
                Matcher m = NAME.matcher(Files.readString(info, StandardCharsets.ISO_8859_1));
                if (m.find()) return m.group(1);
            } catch (IOException | RuntimeException e) {
                // fall back to the folder name
            }
            return dir.substring(dir.lastIndexOf('/') + 1);
        }
    }
}
