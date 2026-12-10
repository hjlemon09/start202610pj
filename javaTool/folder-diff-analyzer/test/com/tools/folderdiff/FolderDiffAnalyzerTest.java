package com.tools.folderdiff;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Set;

/** Plain-Java test (no JUnit): builds a left and a right folder and checks the reports. */
public final class FolderDiffAnalyzerTest {
    private FolderDiffAnalyzerTest() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("folder-diff-test");
        Path left = root.resolve("left"), right = root.resolve("right");
        for (Path p : List.of(left, right)) {
            write(p, "same.txt", "same");
            write(p, "src/a/Same.java", "class Same {}");
            Files.createDirectories(p.resolve("emptyBoth"));
        }
        write(left, "src/a/Content.java", "class A {}");   // same size, other content
        write(right, "src/a/Content.java", "class B {}");
        write(left, "src/a/Size.java", "class S {}");
        write(right, "src/a/Size.java", "class S { int x; }");
        write(left, "src/old/Gone.java", "gone");           // folder only on the left
        write(right, "src/new/Added.java", "added");        // folder only on the right
        write(right, "src/new/deep/More.java", "more");
        Files.createDirectories(left.resolve("emptyLeft"));
        write(left, "kind", "a file on the left");          // file on the left, folder on the right
        write(right, "kind/inside.txt", "inside");
        write(left, ".git/config", "x");                     // excluded
        write(right, ".git/config", "y");
        Files.setLastModifiedTime(right.resolve("same.txt"), FileTime.fromMillis(1_000_000_000_000L));

        FolderDiffAnalyzer.Result r = FolderDiffAnalyzer.run(options(left, right, FolderDiffAnalyzer.Mode.CONTENT, false,
                false, root), s -> { });
        check(r.fileCount("SAME") == 2 && r.fileCount("DIFFERENT") == 2 && r.fileCount("LEFT_ONLY") == 1
                && r.fileCount("RIGHT_ONLY") == 3 && r.fileCount("TYPE_DIFFERENT") == 1 && r.fileCount("UNKNOWN") == 0,
                "file counts: " + counts(r));
        check(r.dirCount("LEFT_ONLY") == 2 && r.dirCount("RIGHT_ONLY") == 2, "dir counts: " + counts(r));
        check(r.sameWithDifferentTime() == 1 && r.hashedFiles() == 6, "time / hashed: " + r.hashedFiles());
        check(r.leftExcludedDirs() == 1 && r.rightExcludedDirs() == 1 && r.complete() && !r.identical(), "excluded, complete");

        String diff = read(r.reportDir().resolve("diff.csv"));
        check(diff.startsWith("﻿\"status\",\"relative_path\",\"parent_dir\",\"name\""), "header");
        check(diff.contains("\"DIFFERENT\",\"src/a/Content.java\",\"src/a\",\"Content.java\",\"java\",\"FILE\",\"FILE\","
                + "\"10\",\"10\",\"0\""), "same size different:\n" + diff);
        check(diff.contains("\"DIFFERENT\",\"src/a/Size.java\",\"src/a\",\"Size.java\",\"java\",\"FILE\",\"FILE\",\"10\",\"18\",\"8\""),
                "size different");
        check(diff.contains("\"TYPE_DIFFERENT\",\"kind\",\"\",\"kind\",\"\",\"FILE\",\"DIR\""), "type different");
        check(diff.contains("\"RIGHT_ONLY\",\"kind/inside.txt\"") && diff.contains("\"LEFT_ONLY\",\"src/old\",\"src\",\"old\",\"\",\"DIR\",\"\"")
                && diff.contains("\"LEFT_ONLY\",\"emptyLeft\""), "one side only");
        check(!diff.contains("\"SAME\"") && !diff.contains(".git"), "same and excluded not written");
        check(diff.indexOf("\"src/new\"") < diff.indexOf("\"src/new/Added.java\"")
                && diff.indexOf("\"src/new/deep/More.java\"") < diff.indexOf("\"src/old\""), "order:\n" + diff);
        check(diff.contains(left.toAbsolutePath().normalize().resolve("src/a/Content.java").toString()), "left path");

        String dirs = read(r.reportDir().resolve("directory-summary.csv"));
        // directory, depth, dir_status, left_type, right_type, same, different, left_only, right_only, type_diff, unknown,
        // differing, dirs_left_only, dirs_right_only, left_size, right_size
        check(dirs.contains("\".\",\"0\",\"SAME\",\"DIR\",\"DIR\",\"2\",\"2\",\"1\",\"3\",\"1\",\"0\",\"7\",\"2\",\"2\"")
                && dirs.contains("\"src\",\"1\",\"SAME\",\"DIR\",\"DIR\",\"1\",\"2\",\"1\",\"2\",\"0\",\"0\",\"5\",\"1\",\"2\"")
                && dirs.contains("\"src/new\",\"2\",\"RIGHT_ONLY\",\"\",\"DIR\",\"0\",\"0\",\"0\",\"2\"")
                && dirs.contains("\"kind\",\"1\",\"TYPE_DIFFERENT\",\"FILE\",\"DIR\",\"0\",\"0\",\"0\",\"1\"")
                && dirs.contains("\"emptyLeft\",\"1\",\"LEFT_ONLY\",\"DIR\",\"\",\"0\"")
                && !dirs.contains("\"emptyBoth\""), "directory summary:\n" + dirs);
        String ext = read(r.reportDir().resolve("extension-summary.csv"));
        check(ext.contains("\"java\",\"1\",\"2\",\"1\",\"2\",\"0\",\"0\",\"5\"")
                && ext.contains("\"txt\",\"1\",\"0\",\"0\",\"1\",\"0\",\"0\",\"1\""), "extension summary:\n" + ext);
        String summary = read(r.reportDir().resolve("summary.csv"));
        check(summary.contains("\"mode\",\"CONTENT\"") && summary.contains("\"different_files\",\"2\"")
                && summary.contains("\"identical\",\"false\"") && summary.contains("\"complete\",\"true\""), "summary:\n" + summary);

        // size mode: same-size files with other content are SAME and nothing is read
        r = FolderDiffAnalyzer.run(options(left, right, FolderDiffAnalyzer.Mode.SIZE, true, false, root), s -> { });
        check(r.fileCount("DIFFERENT") == 1 && r.hashedFiles() == 0, "size mode: " + counts(r));
        diff = read(r.reportDir().resolve("diff.csv"));
        check(diff.contains("\"SAME\",\"src/a/Content.java\"") && diff.contains("\"SAME\",\"emptyBoth\""), "include same");
        // size-time mode: same.txt has another time
        r = FolderDiffAnalyzer.run(options(left, right, FolderDiffAnalyzer.Mode.SIZE_TIME, false, false, root), s -> { });
        diff = read(r.reportDir().resolve("diff.csv"));
        check(r.hashedFiles() == 0 && diff.contains("\"DIFFERENT\",\"same.txt\"") && diff.contains("\"DIFFERENT\",\"src/a/Size.java\""),
                "size-time mode: " + counts(r));

        // identical folders, ignore case
        Path a = root.resolve("a"), b = root.resolve("b");
        write(a, "Dir/File.TXT", "x");
        write(b, "dir/file.txt", "x");
        r = FolderDiffAnalyzer.run(options(a, b, FolderDiffAnalyzer.Mode.CONTENT, false, false, root), s -> { });
        check(!r.identical() && r.fileCount("LEFT_ONLY") == 1 && r.fileCount("RIGHT_ONLY") == 1, "case sensitive: " + counts(r));
        r = FolderDiffAnalyzer.run(options(a, b, FolderDiffAnalyzer.Mode.CONTENT, false, true, root), s -> { });
        check(r.identical() && r.fileCount("SAME") == 1 && r.dirCount("SAME") == 1, "ignore case: " + counts(r));
        check(r.entries().stream().anyMatch(e -> e.detail().contains("right is dir/file.txt")), "case detail");
        check(read(r.reportDir().resolve("summary.csv")).contains("\"identical\",\"true\""), "identical summary");

        // argument errors
        expectError(() -> FolderDiffAnalyzer.run(options(left, left, FolderDiffAnalyzer.Mode.CONTENT, false, false, root), s -> { }),
                "same folder");
        expectError(() -> FolderDiffAnalyzer.run(options(left, left.resolve("src"), FolderDiffAnalyzer.Mode.CONTENT, false, false,
                root), s -> { }), "contains");
        expectError(() -> FolderDiffAnalyzer.run(options(left, root.resolve("nothing"), FolderDiffAnalyzer.Mode.CONTENT, false,
                false, root), s -> { }), "not found");
        expectError(() -> FolderDiffAnalyzer.Mode.parse("fast"), "mode");
        check(FolderDiffAnalyzer.Mode.parse("size-time") == FolderDiffAnalyzer.Mode.SIZE_TIME, "parse size-time");
        System.out.println("OK: all folder-diff-analyzer tests passed (" + root + ")");
    }

    private static FolderDiffAnalyzer.Options options(Path left, Path right, FolderDiffAnalyzer.Mode mode, boolean same,
                                                      boolean ignoreCase, Path root) {
        return new FolderDiffAnalyzer.Options(left, right, Set.of(".GIT"), mode, ignoreCase, same, 2, root.resolve("reports"));
    }

    private static String counts(FolderDiffAnalyzer.Result r) {
        StringBuilder sb = new StringBuilder();
        for (String s : FolderDiffAnalyzer.STATUSES) sb.append(s).append(" files=").append(r.fileCount(s)).append(" dirs=")
                .append(r.dirCount(s)).append("; ");
        return sb.toString();
    }

    interface Call {
        void run() throws Exception;
    }

    private static void expectError(Call c, String message) throws Exception {
        try {
            c.run();
        } catch (IllegalArgumentException e) {
            check(e.getMessage().contains(message), "error message: " + e.getMessage());
            return;
        }
        throw new AssertionError("FAIL: no error for " + message);
    }

    private static void write(Path root, String rel, String content) throws Exception {
        Path f = root.resolve(rel);
        Files.createDirectories(f.getParent());
        Files.writeString(f, content, StandardCharsets.UTF_8);
    }

    private static String read(Path p) throws Exception {
        return Files.readString(p, StandardCharsets.UTF_8);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError("FAIL: " + message);
    }
}
