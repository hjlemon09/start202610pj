package com.tools.filelist;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Lists every file under a root folder and writes it as CSV. Symbolic links and junctions are not followed (they are
 * recorded in errors.csv as LINK). Optionally computes the SHA-256 of every file ({@code hash}) and lists the folders
 * ({@code includeDirs}), so that two reports can be compared later (file-list-diff-analyzer).
 */
public final class FileListAnalyzer {
    static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /** Version of the report format, written to summary.csv. 2: last_modified_ms, sha256, dirs.csv, error kinds. */
    public static final int FORMAT_VERSION = 2;
    public static final String READ_ERROR = "READ_ERROR", HASH_ERROR = "HASH_ERROR", LINK = "LINK";

    private FileListAnalyzer() {
    }

    /**
     * @param excludedDirs folder names (case-insensitive) whose contents are skipped
     * @param hash         compute the SHA-256 of every file
     * @param includeDirs  also list the folders (dirs.csv)
     * @param threads      hashing threads; 0: number of processors
     */
    public record Options(Path root, Set<String> excludedDirs, Path outRoot, boolean hash, boolean includeDirs, int threads) {
        public Options(Path root, Set<String> excludedDirs, Path outRoot) {
            this(root, excludedDirs, outRoot, false, false, 0);
        }
    }

    /** {@code sha256} is empty when hashing is off or the file could not be read. */
    public record FileInfo(String filePath, long size, String extension, String fileName, String relativePath,
                           String lastModified, long lastModifiedMillis, String sha256) {
    }

    public record DirInfo(String relativePath, String lastModified) {
    }

    /** {@code kind}: READ_ERROR, HASH_ERROR or LINK (not followed; not an error). */
    public record Failure(String kind, String path, String relativePath, String error) {
    }

    /** Per-extension totals. */
    public record ExtensionStat(String extension, int fileCount, long totalSize) {
    }

    public record Result(Path root, List<FileInfo> files, List<DirInfo> dirs, List<ExtensionStat> extensions,
                         List<Failure> failures, int excludedDirCount, Path reportDir, String createdAt, boolean hashed,
                         boolean includeDirs) {
        public long totalSize() {
            return files.stream().mapToLong(FileInfo::size).sum();
        }

        /** Failures other than links not followed. */
        public long errorCount() {
            return failures.stream().filter(f -> !f.kind().equals(LINK)).count();
        }

        public long count(String kind) {
            return failures.stream().filter(f -> f.kind().equals(kind)).count();
        }

        public long hashedCount() {
            return files.stream().filter(f -> !f.sha256().isEmpty()).count();
        }
    }

    public static Result run(Options o) throws IOException {
        if (o.root() == null || o.root().toString().isBlank())
            throw new IllegalArgumentException("Root folder is not set (ROOT_DIR / --root).");
        Path root = o.root().toAbsolutePath().normalize();
        if (!Files.isDirectory(root)) throw new IllegalArgumentException("Root folder not found: " + root);
        if (o.threads() < 0) throw new IllegalArgumentException("threads must be 0 or more: " + o.threads());
        Set<String> excluded = o.excludedDirs().stream().map(s -> s.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        String createdAt = LocalDateTime.now().format(TIME);

        List<FileInfo> listed = new ArrayList<>();
        List<DirInfo> dirs = new ArrayList<>();
        List<Failure> failures = Collections.synchronizedList(new ArrayList<>());
        int[] excludedDirs = {0};
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (dir.equals(root)) return FileVisitResult.CONTINUE;
                if (isLink(dir, attrs)) {
                    failures.add(new Failure(LINK, dir.toString(), root.relativize(dir).toString(),
                            "symbolic link or junction (not followed)"));
                    return FileVisitResult.SKIP_SUBTREE;
                }
                if (dir.getFileName() != null && excluded.contains(dir.getFileName().toString().toLowerCase(Locale.ROOT))) {
                    excludedDirs[0]++;
                    return FileVisitResult.SKIP_SUBTREE;
                }
                if (o.includeDirs()) dirs.add(new DirInfo(root.relativize(dir).toString(), time(attrs.lastModifiedTime().toMillis())));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (attrs.isDirectory() || isLink(file, attrs)) { // link to a folder or a file (not followed)
                    failures.add(new Failure(LINK, file.toString(), root.relativize(file).toString(),
                            "symbolic link or junction (not followed)"));
                    return FileVisitResult.CONTINUE;
                }
                String name = file.getFileName().toString();
                long millis = attrs.lastModifiedTime().toMillis();
                listed.add(new FileInfo(file.toString(), attrs.size(), extension(name), name, root.relativize(file).toString(),
                        time(millis), millis, ""));
                if (listed.size() % 100_000 == 0) System.err.println("[info] " + listed.size() + " files ...");
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException e) {
                failures.add(new Failure(READ_ERROR, file.toString(), root.relativize(file).toString(),
                        e.getClass().getSimpleName() + ": " + e.getMessage()));
                return FileVisitResult.CONTINUE;
            }
        });
        Comparator<String> pathOrder = Comparator.<String, String>comparing(s -> s, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Comparator.naturalOrder());
        listed.sort(Comparator.comparing(FileInfo::relativePath, pathOrder));
        dirs.sort(Comparator.comparing(DirInfo::relativePath, pathOrder));
        List<FileInfo> files = o.hash() ? hash(listed, o.threads(), failures) : listed;

        Map<String, long[]> byExt = new TreeMap<>();
        for (FileInfo f : files) {
            long[] a = byExt.computeIfAbsent(f.extension(), k -> new long[2]);
            a[0]++;
            a[1] += f.size();
        }
        List<ExtensionStat> stats = new ArrayList<>();
        byExt.forEach((k, v) -> stats.add(new ExtensionStat(k, (int) v[0], v[1])));
        stats.sort(Comparator.comparingInt(ExtensionStat::fileCount).reversed().thenComparing(ExtensionStat::extension));

        List<Failure> sortedFailures = new ArrayList<>(failures);
        sortedFailures.sort(Comparator.comparing(Failure::relativePath, pathOrder).thenComparing(Failure::kind));
        Path dir = o.outRoot().resolve(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + "_"
                + UUID.randomUUID().toString().substring(0, 8));
        Files.createDirectories(dir);
        Result r = new Result(root, files, dirs, stats, List.copyOf(sortedFailures), excludedDirs[0], dir, createdAt,
                o.hash(), o.includeDirs());
        write(r, o);
        return r;
    }

    /** SHA-256 of every file, in parallel. A file that cannot be read keeps an empty hash and is recorded as HASH_ERROR. */
    private static List<FileInfo> hash(List<FileInfo> files, int threads, List<Failure> failures) throws IOException {
        int n = threads > 0 ? threads : Runtime.getRuntime().availableProcessors();
        System.err.println("[info] hashing " + files.size() + " files (" + n + " threads)");
        FileInfo[] out = new FileInfo[files.size()];
        AtomicLong done = new AtomicLong();
        ForkJoinPool pool = new ForkJoinPool(n);
        try {
            pool.submit(() -> IntStream.range(0, files.size()).parallel().forEach(i -> {
                FileInfo f = files.get(i);
                String h = "";
                try {
                    h = sha256(Path.of(f.filePath()));
                } catch (IOException | RuntimeException e) {
                    failures.add(new Failure(HASH_ERROR, f.filePath(), f.relativePath(),
                            e.getClass().getSimpleName() + ": " + e.getMessage()));
                }
                out[i] = new FileInfo(f.filePath(), f.size(), f.extension(), f.fileName(), f.relativePath(),
                        f.lastModified(), f.lastModifiedMillis(), h);
                long d = done.incrementAndGet();
                if (d % 10_000 == 0) System.err.println("[info] hashed " + d + " / " + files.size());
            })).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted", e);
        } catch (ExecutionException e) {
            throw new IOException("hashing failed: " + e.getCause(), e.getCause());
        } finally {
            pool.shutdown();
        }
        return List.of(out);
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

    private static boolean isLink(Path p, BasicFileAttributes attrs) {
        if (attrs.isSymbolicLink() || attrs.isOther()) return true; // Windows junctions report isOther
        try {
            return Files.readAttributes(p, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isSymbolicLink();
        } catch (IOException e) {
            return false;
        }
    }

    private static String time(long millis) {
        return LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(millis), ZoneId.systemDefault()).format(TIME);
    }

    /**
     * Lower-case text after the last dot, without the dot. Empty when there is no dot, or the only dot is the first
     * character ({@code .gitignore}) or the last one ({@code name.}).
     */
    public static String extension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot <= 0 || dot == fileName.length() - 1) return "";
        return fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static void write(Result r, Options o) throws IOException {
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("files.csv"))) {
            Csv.row(out, "file_path", "size", "extension", "file_name", "relative_path", "last_modified",
                    "last_modified_ms", "sha256");
            for (FileInfo f : r.files())
                Csv.row(out, f.filePath(), f.size(), f.extension(), f.fileName(), f.relativePath(), f.lastModified(),
                        f.lastModifiedMillis(), f.sha256());
        }
        if (r.includeDirs()) {
            try (BufferedWriter out = Csv.writer(r.reportDir().resolve("dirs.csv"))) {
                Csv.row(out, "relative_path", "last_modified");
                for (DirInfo d : r.dirs()) Csv.row(out, d.relativePath(), d.lastModified());
            }
        }
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("extensions.csv"))) {
            Csv.row(out, "extension", "file_count", "total_size");
            for (ExtensionStat s : r.extensions()) Csv.row(out, s.extension(), s.fileCount(), s.totalSize());
        }
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("errors.csv"))) {
            Csv.row(out, "path", "error", "kind", "relative_path");
            for (Failure f : r.failures()) Csv.row(out, f.path(), f.error(), f.kind(), f.relativePath());
        }
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("summary.csv"))) {
            Csv.row(out, "key", "value");
            Csv.row(out, "root", r.root());
            Csv.row(out, "excluded_dirs", String.join(";", o.excludedDirs()));
            Csv.row(out, "excluded_dir_count", r.excludedDirCount());
            Csv.row(out, "file_count", r.files().size());
            Csv.row(out, "total_size", r.totalSize());
            Csv.row(out, "extension_count", r.extensions().size());
            Csv.row(out, "error_count", r.errorCount());
            Csv.row(out, "complete", r.errorCount() == 0);
            Csv.row(out, "format_version", FORMAT_VERSION);
            Csv.row(out, "created_at", r.createdAt());
            Csv.row(out, "hashed", r.hashed());
            Csv.row(out, "hashed_count", r.hashedCount());
            Csv.row(out, "hash_error_count", r.count(HASH_ERROR));
            Csv.row(out, "include_dirs", r.includeDirs());
            Csv.row(out, "dir_count", r.includeDirs() ? Integer.toString(r.dirs().size()) : "");
            Csv.row(out, "link_count", r.count(LINK));
        }
    }
}
