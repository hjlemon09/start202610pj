package com.sapcommerce.builddiff;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Files and folders under one root, keyed by path relative to the root ({@code /} separated). Symbolic links and
 * junctions are not followed; folders whose name is in the excluded set are not entered.
 */
final class Snapshot {
    /** One regular file: size and last modified time (epoch milliseconds). */
    record FileInfo(long size, long modified) {
    }

    /** A path that could not be read, or was not followed. */
    record Problem(String side, String path, String kind, String detail) {
    }

    final Path root;
    final Map<String, FileInfo> files = new HashMap<>();
    final Set<String> dirs = new HashSet<>();
    final List<Problem> problems = new ArrayList<>();
    int excludedDirs;
    int links;

    private Snapshot(Path root) {
        this.root = root;
    }

    static Snapshot scan(String side, Path root, Set<String> excluded, Consumer<String> progress) throws IOException {
        Snapshot s = new Snapshot(root);
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (dir.equals(root)) return FileVisitResult.CONTINUE;
                String rel = rel(root, dir);
                if (isLink(dir, attrs)) {
                    s.links++;
                    s.problems.add(new Problem(side, rel, "LINK", "symbolic link or junction (not followed)"));
                    return FileVisitResult.SKIP_SUBTREE;
                }
                if (excluded.contains(dir.getFileName().toString().toLowerCase(Locale.ROOT))) {
                    s.excludedDirs++;
                    return FileVisitResult.SKIP_SUBTREE;
                }
                s.dirs.add(rel);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                String rel = rel(root, file);
                if (isLink(file, attrs)) {
                    s.links++;
                    s.problems.add(new Problem(side, rel, "LINK", "symbolic link or junction (not followed)"));
                } else if (attrs.isRegularFile()) {
                    s.files.put(rel, new FileInfo(attrs.size(), attrs.lastModifiedTime().toMillis()));
                    if (s.files.size() % 100_000 == 0) progress.accept("[info] " + side + ": " + s.files.size() + " files listed");
                } else {
                    s.problems.add(new Problem(side, rel, "OTHER", "not a regular file"));
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException e) {
                s.problems.add(new Problem(side, rel(root, file), "READ_ERROR", String.valueOf(e)));
                return FileVisitResult.CONTINUE;
            }
        });
        return s;
    }

    private static boolean isLink(Path p, BasicFileAttributes attrs) {
        if (attrs.isSymbolicLink() || attrs.isOther()) return true; // Windows junctions report isOther
        try {
            return Files.readAttributes(p, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isSymbolicLink();
        } catch (IOException e) {
            return false;
        }
    }

    static String rel(Path root, Path p) {
        return root.relativize(p).toString().replace('\\', '/');
    }
}
