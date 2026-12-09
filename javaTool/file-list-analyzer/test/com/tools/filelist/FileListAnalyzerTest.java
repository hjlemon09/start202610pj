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
        eq(csv.get(0), "﻿\"file_path\",\"size\",\"extension\",\"file_name\",\"relative_path\",\"last_modified\"");
        eq(csv.size(), 5);
        if (!csv.get(4).contains("\"c, d.txt\"")) fail("quote escaping: " + csv.get(4));
        if (!csv.get(2).startsWith("\"" + root.toAbsolutePath().normalize().resolve("src/A.java") + "\",\"5\",\"java\",\"A.java\","))
            fail("row: " + csv.get(2));
        if (!Files.readString(r.reportDir().resolve("summary.csv")).contains("\"complete\",\"true\"")) fail("summary");

        expectFail(() -> FileListAnalyzer.run(new FileListAnalyzer.Options(tmp.resolve("none"), Set.of(), tmp)), "missing root");
        expectFail(() -> FileListAnalyzer.run(new FileListAnalyzer.Options(Path.of(""), Set.of(), tmp)), "empty root");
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
