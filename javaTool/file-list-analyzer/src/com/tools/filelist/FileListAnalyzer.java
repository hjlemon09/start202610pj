package com.tools.filelist;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

/** Lists every file under a root folder and writes it as CSV. Symbolic links to folders are not followed. */
public final class FileListAnalyzer {
    static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private FileListAnalyzer() {
    }

    /** {@code excludedDirs}: folder names (case-insensitive) whose contents are skipped. */
    public record Options(Path root, Set<String> excludedDirs, Path outRoot) {
    }

    public record FileInfo(String filePath, long size, String extension, String fileName, String relativePath,
                           String lastModified) {
    }

    public record Failure(String path, String error) {
    }

    /** Per-extension totals. */
    public record ExtensionStat(String extension, int fileCount, long totalSize) {
    }

    public record Result(Path root, List<FileInfo> files, List<ExtensionStat> extensions, List<Failure> failures,
                         int excludedDirCount, Path reportDir) {
        public long totalSize() {
            return files.stream().mapToLong(FileInfo::size).sum();
        }
    }

    public static Result run(Options o) throws IOException {
        if (o.root() == null || o.root().toString().isBlank())
            throw new IllegalArgumentException("Root folder is not set (ROOT_DIR / --root).");
        Path root = o.root().toAbsolutePath().normalize();
        if (!Files.isDirectory(root)) throw new IllegalArgumentException("Root folder not found: " + root);
        Set<String> excluded = o.excludedDirs().stream().map(s -> s.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());

        List<FileInfo> files = new ArrayList<>();
        List<Failure> failures = new ArrayList<>();
        int[] excludedDirs = {0};
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (!dir.equals(root) && dir.getFileName() != null
                        && excluded.contains(dir.getFileName().toString().toLowerCase(Locale.ROOT))) {
                    excludedDirs[0]++;
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (attrs.isDirectory()) return FileVisitResult.CONTINUE; // link to a folder (not followed)
                String name = file.getFileName().toString();
                files.add(new FileInfo(file.toString(), attrs.size(), extension(name), name,
                        root.relativize(file).toString(),
                        LocalDateTime.ofInstant(attrs.lastModifiedTime().toInstant(), ZoneId.systemDefault()).format(TIME)));
                if (files.size() % 100_000 == 0) System.err.println("[info] " + files.size() + " files ...");
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException e) {
                failures.add(new Failure(file.toString(), e.getClass().getSimpleName() + ": " + e.getMessage()));
                return FileVisitResult.CONTINUE;
            }
        });
        files.sort(Comparator.comparing(FileInfo::relativePath, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(FileInfo::relativePath));

        Map<String, long[]> byExt = new TreeMap<>();
        for (FileInfo f : files) {
            long[] a = byExt.computeIfAbsent(f.extension(), k -> new long[2]);
            a[0]++;
            a[1] += f.size();
        }
        List<ExtensionStat> stats = new ArrayList<>();
        byExt.forEach((k, v) -> stats.add(new ExtensionStat(k, (int) v[0], v[1])));
        stats.sort(Comparator.comparingInt(ExtensionStat::fileCount).reversed().thenComparing(ExtensionStat::extension));

        Path dir = o.outRoot().resolve(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + "_"
                + UUID.randomUUID().toString().substring(0, 8));
        Files.createDirectories(dir);
        Result r = new Result(root, files, stats, failures, excludedDirs[0], dir);
        write(r, o);
        return r;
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
            Csv.row(out, "file_path", "size", "extension", "file_name", "relative_path", "last_modified");
            for (FileInfo f : r.files())
                Csv.row(out, f.filePath(), f.size(), f.extension(), f.fileName(), f.relativePath(), f.lastModified());
        }
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("extensions.csv"))) {
            Csv.row(out, "extension", "file_count", "total_size");
            for (ExtensionStat s : r.extensions()) Csv.row(out, s.extension(), s.fileCount(), s.totalSize());
        }
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("errors.csv"))) {
            Csv.row(out, "path", "error");
            for (Failure f : r.failures()) Csv.row(out, f.path(), f.error());
        }
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("summary.csv"))) {
            Csv.row(out, "key", "value");
            Csv.row(out, "root", r.root());
            Csv.row(out, "excluded_dirs", String.join(";", o.excludedDirs()));
            Csv.row(out, "excluded_dir_count", r.excludedDirCount());
            Csv.row(out, "file_count", r.files().size());
            Csv.row(out, "total_size", r.totalSize());
            Csv.row(out, "extension_count", r.extensions().size());
            Csv.row(out, "error_count", r.failures().size());
            Csv.row(out, "complete", r.failures().isEmpty());
        }
    }
}
