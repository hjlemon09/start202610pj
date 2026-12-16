package com.tools.filelistdiff;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Runs without JUnit: {@code test.cmd}. Writes report CSVs into a temp folder and compares them. */
public final class FileListDiffAnalyzerTest {
    private static int failures;
    private static Path tmp;
    private static final String H1 = "a".repeat(64), H2 = "b".repeat(64), H3 = "c".repeat(64), H4 = "d".repeat(64),
            EMPTY = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

    public static void main(String[] args) throws Exception {
        tmp = Files.createTempDirectory("fldt");
        judging();
        withoutHash();
        excludedDirsDiffer();
        scopeAndExclude();
        extensionNames();
        inputs();
        errors();
        if (failures > 0) {
            System.out.println(failures + " FAILED");
            System.exit(1);
        }
        System.out.println("ALL TESTS PASSED");
    }

    // ---------------------------------------------------------------- report builder

    /** relative_path, size, last_modified_ms, sha256 */
    record Row(String path, long size, long millis, String hash) {
    }

    static final class Report {
        final List<Row> rows = new ArrayList<>();
        final List<String> dirs = new ArrayList<>();
        final Map<String, String> summary = new LinkedHashMap<>();
        boolean withDirs = true, withMillis = true, withHashColumn = true, withSummary = true;
        final List<String[]> errors = new ArrayList<>();

        Report(String root) {
            summary.put("root", root);
            summary.put("excluded_dirs", "");
            summary.put("complete", "true");
            summary.put("format_version", "2");
            summary.put("created_at", "2026-12-16 10:00:00");
            summary.put("hashed", "true");
            summary.put("include_dirs", "true");
        }

        Report file(String path, long size, long millis, String hash) {
            rows.add(new Row(path, size, millis, hash));
            return this;
        }

        Report dir(String... paths) {
            dirs.addAll(List.of(paths));
            return this;
        }

        Report set(String key, String value) {
            summary.put(key, value);
            return this;
        }

        Path write(String name) throws Exception {
            Path d = tmp.resolve(name);
            Files.createDirectories(d);
            List<String> header = new ArrayList<>(List.of("file_path", "size", "extension", "file_name", "relative_path", "last_modified"));
            if (withMillis) header.add("last_modified_ms");
            if (withHashColumn) header.add("sha256");
            StringBuilder sb = new StringBuilder("\uFEFF").append(line(header));
            for (Row r : rows) {
                List<String> v = new ArrayList<>(List.of(summary.get("root") + "\\" + r.path().replace('/', '\\'),
                        Long.toString(r.size()), "", r.path().substring(r.path().lastIndexOf('/') + 1),
                        r.path().replace('/', '\\'), "2026-12-16 10:00:" + String.format("%02d", (r.millis() / 1000) % 60)));
                if (withMillis) v.add(Long.toString(r.millis()));
                if (withHashColumn) v.add(r.hash());
                sb.append(line(v));
            }
            Files.writeString(d.resolve("files.csv"), sb.toString(), StandardCharsets.UTF_8);
            if (withDirs) {
                StringBuilder ds = new StringBuilder("\uFEFF").append(line(List.of("relative_path", "last_modified")));
                for (String p : dirs) ds.append(line(List.of(p.replace('/', '\\'), "")));
                Files.writeString(d.resolve("dirs.csv"), ds.toString(), StandardCharsets.UTF_8);
            } else summary.put("include_dirs", "false");
            if (withSummary) {
                StringBuilder ss = new StringBuilder("\uFEFF").append(line(List.of("key", "value")));
                summary.forEach((k, v) -> ss.append(line(List.of(k, v))));
                Files.writeString(d.resolve("summary.csv"), ss.toString(), StandardCharsets.UTF_8);
            }
            StringBuilder es = new StringBuilder("\uFEFF").append(line(List.of("path", "error", "kind", "relative_path")));
            for (String[] e : errors) es.append(line(List.of(e)));
            Files.writeString(d.resolve("errors.csv"), es.toString(), StandardCharsets.UTF_8);
            return d;
        }

        private static String line(List<String> values) {
            return values.stream().map(v -> "\"" + v.replace("\"", "\"\"") + "\"").collect(Collectors.joining(",")) + "\r\n";
        }
    }

    static FileListDiffAnalyzer.Result diff(Path before, Path after) throws Exception {
        return diff(before, after, "", Set.of(), null);
    }

    static FileListDiffAnalyzer.Result diff(Path before, Path after, String scope, Set<String> excluded, Path hybrisRoot)
            throws Exception {
        return FileListDiffAnalyzer.run(new FileListDiffAnalyzer.Options(before, after, "result", scope, excluded, true, true,
                hybrisRoot, tmp.resolve("out")), s -> { });
    }

    static Map<String, FileListDiffAnalyzer.Entry> byPath(FileListDiffAnalyzer.Result r) {
        return r.entries().stream().collect(Collectors.toMap(FileListDiffAnalyzer.Entry::relativePath, Function.identity()));
    }

    // ---------------------------------------------------------------- tests

    private static void judging() throws Exception {
        Path b = new Report("C:\\h").dir("bin", "bin/ext", "bin/ext/src", "bin/ext/old", "empty")
                .file("bin/ext/extensioninfo.xml", 10, 1000, H1)
                .file("bin/ext/src/Same.java", 5, 1000, H2)
                .file("bin/ext/src/Rewritten.java", 5, 1000, H3)
                .file("bin/ext/src/SameSize.java", 5, 1000, H3)
                .file("bin/ext/src/Grown.java", 5, 1000, H2)
                .file("bin/ext/old/Gone.java", 7, 1000, H4)
                .file("bin/ext/src/Unreadable.java", 3, 1000, "")
                .file("bin/ext/src/Blank.txt", 0, 1000, EMPTY)
                .file("bin/other/web/src/Copy.java", 9, 1000, H4)
                .write("j-before");
        Path a = new Report("c:\\h").dir("bin", "bin/ext", "bin/ext/src", "bin/ext/gensrc", "newdir")
                .file("bin/ext/extensioninfo.xml", 10, 1000, H1)
                .file("bin/ext/src/Same.java", 5, 1000, H2)
                .file("bin/ext/src/Rewritten.java", 5, 2000, H3)
                .file("bin/ext/src/SameSize.java", 5, 1000, H1)
                .file("bin/ext/src/Grown.java", 6, 1000, H2)
                .file("bin/ext/src/Unreadable.java", 3, 1000, H1)
                .file("bin/ext/src/Blank.txt", 0, 1000, EMPTY)
                .file("bin/ext/gensrc/New.java", 1, 1000, H2)
                .file("bin/ext/gensrc/Empty.txt", 0, 1000, EMPTY)
                .file("bin/ext/web/addonsrc/Copy.java", 9, 1000, H4)
                .file("bin/other/web/src/Copy.java", 9, 1000, H4)
                .write("j-after");
        FileListDiffAnalyzer.Result r = diff(b, a);
        Map<String, FileListDiffAnalyzer.Entry> e = byPath(r);
        eq(r.basis(), "sha256");
        eq(r.compatibility().sameRoot, true);
        eq(e.get("bin/ext/src/Same.java").change(), "UNCHANGED");
        eq(e.get("bin/ext/src/Same.java").rewritten(), false);
        eq(e.get("bin/ext/src/Rewritten.java").change(), "UNCHANGED");
        eq(e.get("bin/ext/src/Rewritten.java").rewritten(), true);
        eq(e.get("bin/ext/src/SameSize.java").change(), "MODIFIED");
        eq(e.get("bin/ext/src/Grown.java").change(), "MODIFIED");
        eq(e.get("bin/ext/src/Grown.java").sizeDiff(), 1L);
        eq(e.get("bin/ext/old/Gone.java").change(), "DELETED");
        eq(e.get("bin/ext/gensrc/New.java").change(), "CREATED");
        eq(e.get("bin/ext/src/Unreadable.java").change(), "UNKNOWN");
        eq(e.get("bin/ext/src/Blank.txt").change(), "UNCHANGED");
        // copies: by hash, same name first; empty files are not matched
        eq(e.get("bin/ext/web/addonsrc/Copy.java").sameContentInBefore(), List.of("bin/other/web/src/Copy.java", "bin/ext/old/Gone.java"));
        eq(e.get("bin/ext/gensrc/New.java").sameContentInBefore(), List.of("bin/ext/src/Grown.java", "bin/ext/src/Same.java"));
        eq(e.get("bin/ext/gensrc/Empty.txt").sameContentInBefore(), List.of());
        // extension and area
        eq(e.get("bin/ext/gensrc/New.java").extension().name(), "ext");
        eq(e.get("bin/ext/gensrc/New.java").area(), "gensrc");
        eq(e.get("bin/ext/gensrc/New.java").pathInExtension(), "gensrc/New.java");
        eq(e.get("bin/other/web/src/Copy.java").extension().name(), "");
        eq(e.get("bin/other/web/src/Copy.java").area(), "bin/other");
        eq(e.get("bin/ext/extensioninfo.xml").area(), ".");
        // folders
        eq(List.copyOf(r.createdDirs()), List.of("bin/ext/gensrc", "newdir"));
        eq(List.copyOf(r.deletedDirs()), List.of("bin/ext/old", "empty"));
        eq(r.count("CREATED"), 3L);
        eq(r.rewritten(), 1L);
        eq(r.complete(), false); // one UNKNOWN
        eq(r.warnings(), List.of());

        List<String> main = Files.readAllLines(r.reportDir().resolve("result.csv"), StandardCharsets.UTF_8);
        if (!main.get(0).startsWith("\uFEFF\"change\",\"relative_path\"")) fail("main header: " + main.get(0));
        eq(main.size(), 1 + 12); // every path in either report, UNCHANGED included
        String ext = Files.readString(r.reportDir().resolve("extension-summary.csv"));
        if (!ext.contains("\"ext\",\"bin/ext\",\"gensrc\",\"2\",\"0\",\"0\",\"0\",\"0\",\"1\",\"0\",\"1\"")) fail("extension-summary: " + ext);
        String dirs = Files.readString(r.reportDir().resolve("directory-summary.csv"));
        if (!dirs.contains("\"newdir\",\"CREATED\"") || !dirs.contains("\"empty\",\"DELETED\"")) fail("directory-summary: " + dirs);
        String summary = Files.readString(r.reportDir().resolve("summary.csv"));
        for (String s : List.of("\"basis\",\"sha256\"", "\"rewritten_files\",\"1\"", "\"unknown_files\",\"1\"", "\"created_dirs\",\"2\"",
                "\"created_files_with_same_content_in_before\",\"2\"", "\"complete\",\"false\""))
            if (!summary.contains(s)) fail("summary missing " + s);
    }

    private static void withoutHash() throws Exception {
        // same root, no hash: size and modified time
        Report b = new Report("C:\\h").set("hashed", "false").file("a.txt", 5, 1000, "").file("b.txt", 5, 1000, "");
        Report a = new Report("C:\\h").set("hashed", "false").file("a.txt", 5, 1000, "").file("b.txt", 5, 3000, "");
        FileListDiffAnalyzer.Result r = diff(b.write("t-before"), a.write("t-after"));
        eq(r.basis(), "size-time");
        eq(byPath(r).get("a.txt").change(), "UNCHANGED");
        eq(byPath(r).get("b.txt").change(), "MODIFIED");
        if (r.warnings().stream().noneMatch(w -> w.contains("SHA-256"))) fail("warning about hash: " + r.warnings());

        // different roots, no hash: size only
        Report b2 = new Report("C:\\base").set("hashed", "false").file("b.txt", 5, 1000, "");
        Report a2 = new Report("C:\\after1").set("hashed", "false").file("b.txt", 5, 9000, "");
        FileListDiffAnalyzer.Result r2 = diff(b2.write("s-before"), a2.write("s-after"));
        eq(r2.basis(), "size");
        eq(byPath(r2).get("b.txt").change(), "UNCHANGED");
        eq(byPath(r2).get("b.txt").rewritten(), false);

        // one report hashed only: no sha256 basis
        Report b3 = new Report("C:\\h").file("b.txt", 5, 1000, H1);
        Report a3 = new Report("C:\\h").set("hashed", "false").file("b.txt", 5, 1000, "");
        eq(diff(b3.write("o-before"), a3.write("o-after")).basis(), "size-time");

        // old report format (no last_modified_ms, no sha256 column, no dirs.csv): seconds; folders not compared
        Report b4 = new Report("C:\\h").file("x.txt", 1, 1000, "");
        b4.withMillis = false;
        b4.withHashColumn = false;
        b4.withDirs = false;
        b4.summary.remove("hashed");
        Report a4 = new Report("C:\\h").file("x.txt", 1, 1400, "");
        a4.withMillis = false;
        a4.withHashColumn = false;
        a4.withDirs = false;
        a4.summary.remove("hashed");
        FileListDiffAnalyzer.Result r4 = diff(b4.write("v-before"), a4.write("v-after"));
        eq(r4.basis(), "size-time");
        eq(byPath(r4).get("x.txt").change(), "UNCHANGED"); // same second
        eq(r4.compatibility().compareDirs, false);
        if (r4.warnings().stream().noneMatch(w -> w.contains("folder creation"))) fail("warning about folders: " + r4.warnings());

        // hashed key missing, but every row has a hash: treated as hashed
        Report b5 = new Report("C:\\h").file("x.txt", 1, 1000, H1);
        b5.summary.remove("hashed");
        Report a5 = new Report("C:\\h").file("x.txt", 1, 1000, H2);
        a5.summary.remove("hashed");
        FileListDiffAnalyzer.Result r5 = diff(b5.write("w-before"), a5.write("w-after"));
        eq(r5.basis(), "sha256");
        eq(byPath(r5).get("x.txt").change(), "MODIFIED");
    }

    private static void excludedDirsDiffer() throws Exception {
        Report b = new Report("C:\\h").set("excluded_dirs", "log").file("a.txt", 1, 1000, H1);
        Report a = new Report("C:\\h").set("excluded_dirs", "").file("a.txt", 1, 1000, H1).file("log/x.log", 1, 1000, H2);
        FileListDiffAnalyzer.Result r = diff(b.write("e-before"), a.write("e-after"));
        if (r.warnings().stream().noneMatch(w -> w.contains("skipped different folders"))) fail("excluded warning: " + r.warnings());
        eq(List.copyOf(r.compatibility().excludedOnlyInBefore), List.of("log"));
        eq(byPath(r).get("log/x.log").change(), "CREATED");
        // excluding it at comparison removes both the rows and the warning
        FileListDiffAnalyzer.Result r2 = diff(tmp.resolve("e-before"), tmp.resolve("e-after"), "", Set.of("LOG"), null);
        eq(r2.warnings(), List.of());
        eq(byPath(r2).containsKey("log/x.log"), false);
        eq(r2.after().filteredOut, 1);

        // before made later than after: warning
        Report b3 = new Report("C:\\h").set("created_at", "2026-12-16 12:00:00").file("a.txt", 1, 1000, H1);
        Report a3 = new Report("C:\\h").set("created_at", "2026-12-16 11:00:00").file("a.txt", 1, 1000, H1);
        if (diff(b3.write("x-before"), a3.write("x-after")).warnings().stream().noneMatch(w -> w.contains("swapped")))
            fail("swapped warning");
    }

    private static void scopeAndExclude() throws Exception {
        Report b = new Report("C:\\h").dir("hybris", "hybris/bin", "hybris/bin/x", "other")
                .file("hybris/bin/x/a.txt", 1, 1000, H1).file("other/b.txt", 1, 1000, H1)
                .file("hybris/bin/temp/t.txt", 1, 1000, H1);
        Report a = new Report("C:\\h").dir("hybris", "hybris/bin", "hybris/bin/x", "hybris/bin/y")
                .file("hybris/bin/x/a.txt", 2, 1000, H2).file("hybris/bin/y/c.txt", 1, 1000, H1);
        FileListDiffAnalyzer.Result r = diff(b.write("c-before"), a.write("c-after"), "Hybris/bin", Set.of("temp"), null);
        Map<String, FileListDiffAnalyzer.Entry> e = byPath(r);
        eq(e.keySet().stream().sorted().toList(), List.of("x/a.txt", "y/c.txt"));
        eq(e.get("x/a.txt").change(), "MODIFIED");
        eq(List.copyOf(r.createdDirs()), List.of("y"));
        eq(List.copyOf(r.deletedDirs()), List.of());
    }

    private static void extensionNames() throws Exception {
        Path hybris = tmp.resolve("hybris-root");
        Files.createDirectories(hybris.resolve("bin/folder"));
        Files.writeString(hybris.resolve("bin/folder/extensioninfo.xml"), "<extensioninfo><extension abstractclassprefix=\"G\" name=\"realname\"/></extensioninfo>");
        Report b = new Report("C:\\h").file("bin/folder/extensioninfo.xml", 1, 1000, H1).file("bin/gone/extensioninfo.xml", 1, 1000, H1)
                .file("bin/gone/src/A.java", 1, 1000, H1);
        Report a = new Report("C:\\h").file("bin/folder/extensioninfo.xml", 1, 1000, H1).file("bin/folder/web/x.jsp", 1, 1000, H1);
        Path bp = b.write("n-before"), ap = a.write("n-after");
        eq(byPath(diff(bp, ap)).get("bin/folder/web/x.jsp").extension().name(), "folder");
        FileListDiffAnalyzer.Result r = diff(bp, ap, "", Set.of(), hybris);
        eq(byPath(r).get("bin/folder/web/x.jsp").extension().name(), "realname");
        eq(byPath(r).get("bin/gone/src/A.java").extension().name(), "gone"); // only in before, no file on disk
        eq(byPath(r).get("bin/gone/src/A.java").area(), "src");
        // with a scope, the hybris root is the folder the reports were made from
        FileListDiffAnalyzer.Result rs = diff(bp, ap, "bin", Set.of(), hybris);
        eq(byPath(rs).get("folder/web/x.jsp").extension().name(), "realname");
    }

    private static void inputs() throws Exception {
        // files.csv path as input; paths with commas and quotes; '\' and '/' match
        Report b = new Report("C:\\h").file("dir/a, \"b\".txt", 1, 1000, H1);
        Report a = new Report("C:\\h").file("dir/a, \"b\".txt", 1, 1000, H1);
        Path bp = b.write("i-before"), ap = a.write("i-after");
        FileListDiffAnalyzer.Result r = diff(bp.resolve("files.csv"), ap);
        eq(byPath(r).get("dir/a, \"b\".txt").change(), "UNCHANGED");
        eq(r.before().reportDir, bp.toAbsolutePath().normalize());

        // no summary.csv: warning, still compared by size
        Report b2 = new Report("");
        b2.withSummary = false;
        b2.file("a.txt", 1, 1000, H1);
        FileListDiffAnalyzer.Result r2 = diff(b2.write("m-before"), ap);
        if (r2.warnings().stream().noneMatch(w -> w.contains("no summary.csv"))) fail("no summary warning: " + r2.warnings());

        // duplicate rows and bad sizes: problems, comparison not complete
        Path dup = tmp.resolve("d-before");
        Files.createDirectories(dup);
        Files.writeString(dup.resolve("files.csv"), "\uFEFF\"relative_path\",\"size\"\r\n\"a.txt\",\"1\"\r\n\"a.txt\",\"1\"\r\n\"b.txt\",\"x\"\r\n");
        FileListDiffAnalyzer.Result r3 = diff(dup, ap);
        eq(r3.readProblems(), 2L);
        eq(r3.complete(), false);

        // incomplete report and its errors.csv
        Report b4 = new Report("C:\\h").set("complete", "false").file("a.txt", 1, 1000, H1);
        b4.errors.add(new String[] {"C:\\h\\locked", "AccessDeniedException: locked", "READ_ERROR", "locked"});
        FileListDiffAnalyzer.Result r4 = diff(b4.write("k-before"), ap);
        eq(r4.complete(), false);
        eq(r4.problems().get(0).kind(), "READ_ERROR");
        eq(r4.problems().get(0).path(), "locked");
    }

    private static void errors() throws Exception {
        Path ap = tmp.resolve("i-after");
        expectFail(() -> diff(ap, ap), "same report");
        expectFail(() -> diff(ap, ap.resolve("files.csv")), "same report via files.csv");
        expectFail(() -> diff(tmp.resolve("none"), ap), "missing report");
        Path noFiles = tmp.resolve("no-files");
        Files.createDirectories(noFiles);
        expectFail(() -> diff(noFiles, ap), "folder without files.csv");
        Path noColumn = tmp.resolve("no-column");
        Files.createDirectories(noColumn);
        Files.writeString(noColumn.resolve("files.csv"), "\"file_path\",\"size\"\r\n");
        expectFail(() -> diff(noColumn, ap), "missing relative_path column");
        expectFail(() -> diff(tmp.resolve("i-before"), ap, "", Set.of(), tmp.resolve("no-hybris")), "missing hybris root");
    }

    // ---------------------------------------------------------------- helpers

    interface Action {
        void run() throws Exception;
    }

    private static void expectFail(Action a, String what) {
        try {
            a.run();
            fail("expected failure: " + what);
        } catch (IllegalArgumentException e) {
            // expected
        } catch (Exception e) {
            fail("expected IllegalArgumentException for " + what + " but got " + e);
        }
    }

    private static void eq(Object actual, Object expected) {
        if (!expected.equals(actual)) fail("expected <" + expected + "> but was <" + actual + ">");
    }

    private static void fail(String msg) {
        failures++;
        System.out.println("FAIL: " + msg);
        StackTraceElement[] st = new Throwable().getStackTrace();
        if (st.length > 2) System.out.println("      at " + st[2]);
    }
}
