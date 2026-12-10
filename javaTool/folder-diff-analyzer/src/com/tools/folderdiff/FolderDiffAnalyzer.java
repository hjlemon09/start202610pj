package com.tools.folderdiff;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Compares every file and folder under two root folders (left and right) by relative path.
 * <ul>
 * <li>{@code LEFT_ONLY} / {@code RIGHT_ONLY}: the path is only on one side</li>
 * <li>{@code TYPE_DIFFERENT}: a file on one side, a folder on the other</li>
 * <li>{@code DIFFERENT} / {@code SAME}: a file on both sides, compared by the chosen {@link Mode}. A folder on both
 * sides is {@code SAME} (what is inside it is compared path by path)</li>
 * <li>{@code UNKNOWN}: the content could not be read</li>
 * </ul>
 */
public final class FolderDiffAnalyzer {
    public static final String SAME = "SAME";
    public static final String DIFFERENT = "DIFFERENT";
    public static final String LEFT_ONLY = "LEFT_ONLY";
    public static final String RIGHT_ONLY = "RIGHT_ONLY";
    public static final String TYPE_DIFFERENT = "TYPE_DIFFERENT";
    public static final String UNKNOWN = "UNKNOWN";
    static final List<String> STATUSES = List.of(SAME, DIFFERENT, LEFT_ONLY, RIGHT_ONLY, TYPE_DIFFERENT, UNKNOWN);

    /** How two files at the same path are compared. */
    public enum Mode {
        /** Size, then SHA-256 of the content when the sizes are equal. Modified times are only recorded. */
        CONTENT,
        /** Size only (fast; files of equal size but other content are SAME). */
        SIZE,
        /** Size and last modified time (fast; does not read the content). */
        SIZE_TIME;

        public static Mode parse(String s) {
            try {
                return valueOf(s.trim().toUpperCase(Locale.ROOT).replace('-', '_'));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("mode must be content, size or size-time: " + s);
            }
        }
    }

    public record Options(Path left, Path right, Set<String> excludedDirs, Mode mode, boolean ignoreCase,
                          boolean includeSame, int threads, Path outRoot) {
    }

    /** One compared path. Sizes, times and hashes are null when not on that side or not computed. */
    public record Entry(String status, String path, String leftType, String rightType, Long leftSize, Long rightSize,
                        Long leftModified, Long rightModified, String leftSha256, String rightSha256, String detail) {
        public boolean isFile() {
            return "FILE".equals(leftType) || "FILE".equals(rightType);
        }

        public boolean isDirOnly() {
            return !isFile();
        }
    }

    public record Result(Path leftRoot, Path rightRoot, List<Entry> entries, List<Snapshot.Problem> problems,
                         int leftFiles, int rightFiles, int leftDirs, int rightDirs, int leftExcludedDirs,
                         int rightExcludedDirs, int links, int hashedFiles, long elapsedMillis, Path reportDir) {
        /** Number of file entries (a TYPE_DIFFERENT path counts once) with the status. */
        public int fileCount(String status) {
            return (int) entries.stream().filter(e -> e.status().equals(status) && e.isFile()).count();
        }

        /** Number of folder entries (on one or both sides, never a file) with the status. */
        public int dirCount(String status) {
            return (int) entries.stream().filter(e -> e.status().equals(status) && e.isDirOnly()).count();
        }

        public long sameWithDifferentTime() {
            return entries.stream().filter(e -> e.status().equals(SAME) && e.isFile()
                    && !e.leftModified().equals(e.rightModified())).count();
        }

        public boolean readErrors() {
            return problems.stream().anyMatch(p -> !p.kind().equals("LINK"));
        }

        /** True when every path could be read (links are skipped on purpose and do not count). */
        public boolean complete() {
            return !readErrors() && entries.stream().noneMatch(e -> e.status().equals(UNKNOWN));
        }

        /** True when nothing differs. */
        public boolean identical() {
            return entries.stream().allMatch(e -> e.status().equals(SAME));
        }
    }

    private FolderDiffAnalyzer() {
    }

    public static Result run(Options o, Consumer<String> progress) throws Exception {
        long start = System.currentTimeMillis();
        Path left = o.left().toAbsolutePath().normalize(), right = o.right().toAbsolutePath().normalize();
        if (!Files.isDirectory(left)) throw new IllegalArgumentException("left folder not found: " + left);
        if (!Files.isDirectory(right)) throw new IllegalArgumentException("right folder not found: " + right);
        Path lr = left.toRealPath(), rr = right.toRealPath();
        if (lr.equals(rr)) throw new IllegalArgumentException("left and right are the same folder: " + lr);
        if (lr.startsWith(rr) || rr.startsWith(lr))
            throw new IllegalArgumentException("one folder contains the other: " + lr + " , " + rr);
        if (o.threads() < 0) throw new IllegalArgumentException("threads must be 0 or more: " + o.threads());

        Set<String> excluded = new HashSet<>();
        for (String d : o.excludedDirs()) if (!d.isBlank()) excluded.add(d.trim().toLowerCase(Locale.ROOT));
        progress.accept("[info] listing left: " + left);
        Snapshot l = Snapshot.scan("left", left, excluded, o.ignoreCase(), progress);
        progress.accept("[info] listing right: " + right);
        Snapshot r = Snapshot.scan("right", right, excluded, o.ignoreCase(), progress);
        progress.accept("[info] left " + l.files + " files, " + l.dirs + " folders; right " + r.files + " files, "
                + r.dirs + " folders");

        Set<String> keys = new HashSet<>(l.nodes.keySet());
        keys.addAll(r.nodes.keySet());
        List<Entry> entries = new ArrayList<>(keys.size());
        List<String> toHash = new ArrayList<>(); // keys of same-size files (CONTENT mode)
        for (String key : keys) {
            Snapshot.Node a = l.nodes.get(key), b = r.nodes.get(key);
            if (a != null && b != null && !a.dir() && !b.dir() && o.mode() == Mode.CONTENT && a.size() == b.size()) {
                toHash.add(key);
                continue;
            }
            String status;
            if (b == null) status = LEFT_ONLY;
            else if (a == null) status = RIGHT_ONLY;
            else if (a.dir() != b.dir()) status = TYPE_DIFFERENT;
            else if (a.dir()) status = SAME;
            else if (a.size() != b.size()) status = DIFFERENT;
            else if (o.mode() == Mode.SIZE_TIME && a.modified() != b.modified()) status = DIFFERENT;
            else status = SAME;
            entries.add(entry(status, a, b, null, null, ""));
        }

        int hashed = hash(l, r, toHash, entries, o.threads(), progress);
        entries.sort(Comparator.comparing(Entry::path, FolderDiffAnalyzer::comparePaths));

        List<Snapshot.Problem> problems = new ArrayList<>(l.problems);
        problems.addAll(r.problems);
        problems.sort(Comparator.comparing(Snapshot.Problem::side).thenComparing(Snapshot.Problem::path,
                FolderDiffAnalyzer::comparePaths));

        Path dir = o.outRoot().resolve(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + "_"
                + UUID.randomUUID().toString().substring(0, 8));
        Files.createDirectories(dir);
        Result result = new Result(left, right, Collections.unmodifiableList(entries), problems, l.files, r.files, l.dirs,
                r.dirs, l.excludedDirs, r.excludedDirs, l.links + r.links, hashed, System.currentTimeMillis() - start, dir);
        ReportWriter.write(result, o);
        return result;
    }

    private static Entry entry(String status, Snapshot.Node a, Snapshot.Node b, String ha, String hb, String detail) {
        Snapshot.Node any = a != null ? a : b;
        if (a != null && b != null && !a.path().equals(b.path())) // only when case is ignored
            detail = (detail.isEmpty() ? "" : detail + "; ") + "name case differs: right is " + b.path();
        return new Entry(status, any.path(), type(a), type(b), size(a), size(b), modified(a), modified(b), ha, hb, detail);
    }

    private static String type(Snapshot.Node n) {
        return n == null ? "" : n.dir() ? "DIR" : "FILE";
    }

    private static Long size(Snapshot.Node n) {
        return n == null || n.dir() ? null : n.size();
    }

    private static Long modified(Snapshot.Node n) {
        return n == null ? null : n.modified();
    }

    /** Hashes both sides of every pair in parallel and adds SAME, DIFFERENT or UNKNOWN entries. */
    private static int hash(Snapshot l, Snapshot r, List<String> keys, List<Entry> entries, int threads,
                            Consumer<String> progress) throws Exception {
        if (keys.isEmpty()) return 0;
        int n = threads == 0 ? Runtime.getRuntime().availableProcessors() : threads;
        progress.accept("[info] comparing the content of " + keys.size() + " same-size file pairs (" + n + " threads)");
        AtomicInteger done = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, n));
        try {
            List<Future<Entry>> futures = new ArrayList<>(keys.size());
            for (String k : keys) {
                Snapshot.Node a = l.nodes.get(k), b = r.nodes.get(k);
                futures.add(pool.submit(() -> {
                    String ha = null, hb = null, detail = "";
                    try {
                        ha = sha256(l.root.resolve(a.path()));
                    } catch (IOException e) {
                        detail = "left: " + e;
                    }
                    try {
                        hb = sha256(r.root.resolve(b.path()));
                    } catch (IOException e) {
                        detail = (detail.isEmpty() ? "" : detail + "; ") + "right: " + e;
                    }
                    int c = done.incrementAndGet();
                    if (c % 10_000 == 0) progress.accept("[info] compared " + c + " / " + keys.size());
                    String status = ha == null || hb == null ? UNKNOWN : ha.equals(hb) ? SAME : DIFFERENT;
                    return entry(status, a, b, ha, hb, detail);
                }));
            }
            for (Future<Entry> f : futures) entries.add(f.get());
        } finally {
            pool.shutdownNow();
        }
        return keys.size() * 2;
    }

    static String sha256(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[1 << 16];
            for (int len; (len = in.read(buf)) > 0; ) md.update(buf, 0, len);
            return HexFormat.of().formatHex(md.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Folder by folder, case ignored first, so that what is inside a folder comes right after it. */
    static int comparePaths(String a, String b) {
        String[] x = a.split("/", -1), y = b.split("/", -1);
        for (int i = 0; i < Math.min(x.length, y.length); i++) {
            int c = String.CASE_INSENSITIVE_ORDER.compare(x[i], y[i]);
            if (c == 0) c = x[i].compareTo(y[i]);
            if (c != 0) return c;
        }
        return Integer.compare(x.length, y.length);
    }

    /** Lower-case text after the last dot; empty without a dot or when the dot is first or last. */
    static String extension(String name) {
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot == name.length() - 1) return "";
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    static String fileName(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    static String parent(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? "" : path.substring(0, slash);
    }

    /** Status counts in {@link #STATUSES} order. */
    static Map<String, Integer> emptyCounts() {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (String s : STATUSES) m.put(s, 0);
        return m;
    }
}
