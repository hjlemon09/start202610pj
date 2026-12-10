package com.tools.folderdiff;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Files and folders under one root, keyed by path relative to the root ({@code /} separated; lower-cased when the
 * comparison ignores case). Symbolic links and junctions are not followed; folders whose name is in the excluded set
 * are not entered.
 */
final class Snapshot {
    /** One file or folder: its relative path as it is on disk, and for files the size and last modified time. */
    record Node(String path, boolean dir, long size, long modified) {
    }

    /** A path that could not be read, or was not followed. */
    record Problem(String side, String path, String kind, String detail) {
    }

    final Path root;
    final Map<String, Node> nodes = new HashMap<>();
    final List<Problem> problems = new ArrayList<>();
    int files;
    int dirs;
    int excludedDirs;
    int links;

    private Snapshot(Path root) {
        this.root = root;
    }

    static Snapshot scan(String side, Path root, Set<String> excludedLower, boolean ignoreCase, Consumer<String> progress)
            throws IOException {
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
                if (excludedLower.contains(dir.getFileName().toString().toLowerCase(Locale.ROOT))) {
                    s.excludedDirs++;
                    return FileVisitResult.SKIP_SUBTREE;
                }
                if (!s.add(side, rel, new Node(rel, true, 0, attrs.lastModifiedTime().toMillis()), ignoreCase))
                    return FileVisitResult.SKIP_SUBTREE;
                s.dirs++;
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                String rel = rel(root, file);
                if (isLink(file, attrs)) {
                    s.links++;
                    s.problems.add(new Problem(side, rel, "LINK", "symbolic link or junction (not followed)"));
                } else if (attrs.isRegularFile()) {
                    if (s.add(side, rel, new Node(rel, false, attrs.size(), attrs.lastModifiedTime().toMillis()), ignoreCase)) {
                        s.files++;
                        if (s.files % 100_000 == 0) progress.accept("[info] " + side + ": " + s.files + " files listed");
                    }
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

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException e) {
                if (e != null) s.problems.add(new Problem(side, rel(root, dir), "READ_ERROR", String.valueOf(e)));
                return FileVisitResult.CONTINUE;
            }
        });
        return s;
    }

    /** False when another path differing only in case is already there (only when case is ignored). */
    private boolean add(String side, String rel, Node node, boolean ignoreCase) {
        String key = ignoreCase ? rel.toLowerCase(Locale.ROOT) : rel;
        Node old = nodes.putIfAbsent(key, node);
        if (old == null) return true;
        problems.add(new Problem(side, rel, "CASE_COLLISION", "same path as " + old.path() + " when case is ignored (skipped)"));
        return false;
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
