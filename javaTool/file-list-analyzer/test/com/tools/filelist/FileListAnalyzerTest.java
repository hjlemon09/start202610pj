package com.tools.filelist;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/** Runs without JUnit: {@code test.cmd}. */
public final class FileListAnalyzerTest {
    private static int failures;

    public static void main(String[] args) throws Exception {
        extension();
        analyzer();
        hashAndDirs();
        if (failures > 0) {
            System.out.println(failures + " FAILED");
            System.exit(1);
        }
        System.out.println("ALL TESTS PASSED");
    }

    private static void extension() {
        eq(FileListAnalyzer.extension("A.java"), "java");
        eq(FileListAnalyzer.extension("a.tar.GZ"), "gz");
        eq(FileListAnalyzer.extension("README"), "");
        eq(FileListAnalyzer.extension(".gitignore"), "");
        eq(FileListAnalyzer.extension("name."), "");
    }

    private static void analyzer() throws Exception {
        Path tmp = Files.createTempDirectory("flt");
        Path root = tmp.resolve("root");
        Files.createDirectories(root.resolve("src/sub"));
        Files.createDirectories(root.resolve("node_modules/x"));
        Files.createDirectories(root.resolve("empty"));
        Files.writeString(root.resolve("README"), "abc");
        Files.writeString(root.resolve("src/A.java"), "12345");
        Files.writeString(root.resolve("src/sub/b.JAVA"), "1");
        Files.writeString(root.resolve("src/sub/c, d.txt"), "");
        Files.writeString(root.resolve("node_modules/x/skip.js"), "zz");

        FileListAnalyzer.Result r = FileListAnalyzer.run(
                new FileListAnalyzer.Options(root, Set.of("NODE_MODULES"), tmp.resolve("out")));
        eq(r.files().stream().map(FileListAnalyzer.FileInfo::relativePath).map(p -> p.replace('\\', '/')).toList(),
                List.of("README", "src/A.java", "src/sub/b.JAVA", "src/sub/c, d.txt"));
        eq(r.files().get(1).size(), 5L);
        eq(r.files().get(1).filePath(), root.toAbsolutePath().normalize().resolve("src/A.java").toString());
        eq(r.files().get(2).extension(), "java");
        eq(r.excludedDirCount(), 1);
        eq(r.totalSize(), 9L);
        eq(r.extensions().stream().map(s -> s.extension() + "=" + s.fileCount() + "/" + s.totalSize()).toList(),
                List.of("java=2/6", "=1/3", "txt=1/0"));

        List<String> csv = Files.readAllLines(r.reportDir().resolve("files.csv"), StandardCharsets.UTF_8);
        eq(csv.get(0), "﻿\"file_path\",\"size\",\"extension\",\"file_name\",\"relative_path\",\"last_modified\",\"last_modified_ms\",\"sha256\"");
        eq(csv.size(), 5);
        if (!csv.get(4).contains("\"c, d.txt\"")) fail("quote escaping: " + csv.get(4));
        if (!csv.get(2).startsWith("\"" + root.toAbsolutePath().normalize().resolve("src/A.java") + "\",\"5\",\"java\",\"A.java\","))
            fail("row: " + csv.get(2));
        String summary = Files.readString(r.reportDir().resolve("summary.csv"));
        if (!summary.contains("\"complete\",\"true\"")) fail("summary");
        if (!summary.contains("\"hashed\",\"false\"") || !summary.contains("\"include_dirs\",\"false\"")) fail("summary flags");
        if (!csv.get(2).endsWith(",\"\"")) fail("no hash without --hash: " + csv.get(2));
        if (Files.exists(r.reportDir().resolve("dirs.csv"))) fail("dirs.csv without --dirs");

        expectFail(() -> FileListAnalyzer.run(new FileListAnalyzer.Options(tmp.resolve("none"), Set.of(), tmp)), "missing root");
        expectFail(() -> FileListAnalyzer.run(new FileListAnalyzer.Options(Path.of(""), Set.of(), tmp)), "empty root");
    }

    private static void hashAndDirs() throws Exception {
        Path tmp = Files.createTempDirectory("flt");
        Path root = tmp.resolve("root");
        Files.createDirectories(root.resolve("src/sub"));
        Files.createDirectories(root.resolve("empty"));
        Files.createDirectories(root.resolve("log/x"));
        Files.writeString(root.resolve("src/abc.txt"), "abc");
        Files.writeString(root.resolve("src/sub/empty.txt"), "");
        Files.writeString(root.resolve("log/x/a.log"), "zz");

        FileListAnalyzer.Result r = FileListAnalyzer.run(
                new FileListAnalyzer.Options(root, Set.of("log"), tmp.resolve("out"), true, true, 2));
        eq(r.files().get(0).sha256(), "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        eq(r.files().get(1).sha256(), "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
        eq(r.dirs().stream().map(d -> d.relativePath().replace('\\', '/')).toList(), List.of("empty", "src", "src/sub"));
        eq(r.hashedCount(), 2L);
        if (r.files().get(0).lastModifiedMillis() <= 0) fail("last_modified_ms");
        List<String> dirs = Files.readAllLines(r.reportDir().resolve("dirs.csv"), StandardCharsets.UTF_8);
        eq(dirs.size(), 4);
        List<String> files = Files.readAllLines(r.reportDir().resolve("files.csv"), StandardCharsets.UTF_8);
        if (!files.get(1).endsWith(",\"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad\"")) fail("sha256 column: " + files.get(1));
        String summary = Files.readString(r.reportDir().resolve("summary.csv"));
        for (String s : List.of("\"hashed\",\"true\"", "\"include_dirs\",\"true\"", "\"dir_count\",\"3\"", "\"format_version\",\"2\"",
                "\"hashed_count\",\"2\"", "\"complete\",\"true\""))
            if (!summary.contains(s)) fail("summary missing " + s);
        expectFail(() -> FileListAnalyzer.run(new FileListAnalyzer.Options(root, Set.of(), tmp, true, false, -1)), "negative threads");
    }

    interface Action {
        void run() throws Exception;
    }

    private static void expectFail(Action a, String what) {
        try {
            a.run();
            fail("expected failure: " + what);
        } catch (Exception e) {
            // expected
        }
    }

    private static void eq(Object actual, Object expected) {
        if (!expected.equals(actual)) fail("expected <" + expected + "> but was <" + actual + ">");
    }

    private static void fail(String msg) {
        failures++;
        System.out.println("FAIL: " + msg);
    }
}
