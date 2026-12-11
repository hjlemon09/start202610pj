package com.sapcommerce.ancestorgroup;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Runs without JUnit: {@code test.cmd}. */
public final class AncestorGroupAnalyzerTest {
    private static int failures;

    public static void main(String[] args) throws Exception {
        camelCase();
        helpers();
        analyzer();
        if (failures > 0) {
            System.out.println(failures + " FAILED");
            System.exit(1);
        }
        System.out.println("ALL TESTS PASSED");
    }

    private static void camelCase() {
        List<String> c = List.of("LogIn");
        eq(CamelCase.lastWord("AaaBbbController", c), "Controller");
        eq(CamelCase.split("BeforeAAAController", c), List.of("Before", "AAA", "Controller"));
        eq(CamelCase.lastWord("MyDAO", c), "DAO");
        eq(CamelCase.lastWord("UserLogIn", c), "LogIn");
        eq(CamelCase.split("LogInPageController", c), List.of("LogIn", "Page", "Controller"));
        eq(CamelCase.split("LogInLogIn", c), List.of("LogIn", "LogIn"));
        eq(CamelCase.lastWord("UserLogIn", List.of()), "In");
        eq(CamelCase.lastWord("Base64Encoder", c), "Encoder");
        eq(CamelCase.lastWord("package-info", c), "info");
    }


    private static void helpers() {
        eq(AncestorGroupAnalyzer.className("C:\\hybris\\x\\AaaBbbController.java"), "AaaBbbController");
        eq(AncestorGroupAnalyzer.className("/a/b/AbcAdapter.java"), "AbcAdapter");
        eq(AncestorGroupAnalyzer.fileName("C:\\hybris\\x\\AaaBbbController.java"), "AaaBbbController.java");
        eq(AncestorGroupAnalyzer.route("a.MyListController > b.AbstractPageController > c.AbstractController", "OK"),
                "c.AbstractController < b.AbstractPageController");
        eq(AncestorGroupAnalyzer.route("a.Foo", "OK"), "a.Foo");
        eq(AncestorGroupAnalyzer.pathFromRoot("a.Foo"), List.of("a.Foo"));
        eq(AncestorGroupAnalyzer.pathFromRoot("c.B < b.A"), List.of("c.B", "b.A"));
        eq(AncestorGroupAnalyzer.routeTree(List.of(g("r.Root < q.Big", 1), g("r.Root < b.Small", 1), g("r.Root", 1),
                g("r.Root < q.Big < x.Leaf", 2), g("r.Root < b.Small < y.Leaf", 1), g("r.Root < c.Mid", 2)))
                .stream().map(AncestorGroupAnalyzer.Group::key).toList(),
                List.of("r.Root", "r.Root < q.Big", "r.Root < q.Big < x.Leaf", "r.Root < b.Small",
                        "r.Root < b.Small < y.Leaf", "r.Root < c.Mid")); // q: 3 files, b and c: 2 files each (name order)
        eq(AncestorGroupAnalyzer.route("", "NO_TYPE"), "(NO_TYPE)");
        eq(AncestorGroupAnalyzer.rootAncestor("C:/h/A.java", "x.A", "OK"), "C:/h/A.java");
        eq(AncestorGroupAnalyzer.rootAncestor("", "x.A", "OK"), "x.A");
        eq(AncestorGroupAnalyzer.rootAncestor("", "", "READ_ERROR"), "(READ_ERROR)");
    }

    private static void analyzer() throws Exception {
        Path tmp = Files.createTempDirectory("agt");
        Path reports = tmp.resolve("reports");
        Path oldDir = reports.resolve("20260101_000000_old");
        Path newDir = reports.resolve("20260202_000000_new");
        Files.createDirectories(oldDir);
        Files.createDirectories(newDir);
        String header = "\uFEFF\"extension\",\"file_path\",\"status\",\"chain\",\"root_ancestor\",\"root_ancestor_file_path\"\r\n";
        Files.writeString(oldDir.resolve("java-ancestors.csv"), header, StandardCharsets.UTF_8);
        String r = "x.AbstractPageController > y.AbstractController";
        String w = "w.ListPageController > " + r;
        String rtR = "y.AbstractController < x.AbstractPageController";
        String rtW = rtR + " < w.ListPageController";
        String abs = "C:/h/AbstractController.java";
        String auth = "C:/h/AuthenticationController.java";
        Files.writeString(newDir.resolve("java-ancestors.csv"), header
                + line("store", "C:/h/MyPageController.java", "OK", "a.MyPageController > " + r, "y.AbstractController", abs)
                + line("store", "C:/h/MyPage2Controller.java", "OK", "a.MyPage2Controller > " + r, "y.AbstractController", abs)
                + line("store", "C:/h/HomeController.java", "OK", "a.HomeController > y.AbstractController", "y.AbstractController", abs)
                + line("store", "C:/h/LoginController.java", "OK", "a.LoginController > z.BaseController > y.AbstractController", "y.AbstractController", abs)
                + line("store", "C:/h/ListController.java", "OK", "a.ListController > " + w, "y.AbstractController", abs)
                + line("store", auth, "OK", "a.AuthenticationController", "a.AuthenticationController", auth)
                + line("store", "C:/h/AbbAdapter.java", "OK", "a.AbbAdapter > j.ServletAdapter", "j.ServletAdapter", "")
                + line("store", "C:/h/package-info.java", "NO_TYPE", "", "", "")
                + line("other", "C:/h/OtherController.java", "OK", "o.OtherController > " + r, "y.AbstractController", abs),
                StandardCharsets.UTF_8);

        AncestorGroupAnalyzer.Result res = AncestorGroupAnalyzer.run(
                new AncestorGroupAnalyzer.Options(reports, "store", List.of("LogIn"), tmp.resolve("out")));
        eq(res.inputCsv(), newDir.resolve("java-ancestors.csv"));
        eq(res.rows().size(), 8);
        eq(res.rootAncestorGroupCount(), 4L);
        eq(res.routeGroupCount(), 7L);

        eq(read(res, "name-groups.csv"), List.of(
                q("group", "count"),
                q("Controller", "6"),
                q("Adapter", "1"),
                q("info", "1")));

        eq(read(res, "name-ra-groups.csv"), List.of(
                q("group_name", "group_ra", "count_name", "count_ra", "agg_flg_name", "agg_flg_ra"),
                q("Controller", abs, "", "5", "0", "1"),
                q("Controller", auth, "", "1", "0", "1"),
                q("Controller", "", "6", "", "1", "0"),
                q("Adapter", "j.ServletAdapter", "", "1", "0", "1"),
                q("Adapter", "", "1", "", "1", "0"),
                q("info", "(NO_TYPE)", "", "1", "0", "1"),
                q("info", "", "1", "", "1", "0")));

        eq(read(res, "name-ra-route-groups.csv"), List.of(
                q("group_name", "group_ra", "group_rt", "count_name", "count_ra", "count_rt",
                        "agg_flg_name", "agg_flg_ra", "agg_flg_rt"),
                q("Controller", abs, "y.AbstractController", "", "", "1", "0", "0", "1"),
                q("Controller", abs, rtR, "", "", "2", "0", "0", "1"),
                q("Controller", abs, rtW, "", "", "1", "0", "0", "1"),
                q("Controller", abs, "y.AbstractController < z.BaseController", "", "", "1", "0", "0", "1"),
                q("Controller", abs, "", "", "5", "", "0", "1", "0"),
                q("Controller", auth, "a.AuthenticationController", "", "", "1", "0", "0", "1"),
                q("Controller", auth, "", "", "1", "", "0", "1", "0"),
                q("Controller", "", "", "6", "", "", "1", "0", "0"),
                q("Adapter", "j.ServletAdapter", "j.ServletAdapter", "", "", "1", "0", "0", "1"),
                q("Adapter", "j.ServletAdapter", "", "", "1", "", "0", "1", "0"),
                q("Adapter", "", "", "1", "", "", "1", "0", "0"),
                q("info", "(NO_TYPE)", "(NO_TYPE)", "", "", "1", "0", "0", "1"),
                q("info", "(NO_TYPE)", "", "", "1", "", "0", "1", "0"),
                q("info", "", "", "1", "", "", "1", "0", "0")));

        List<String> files = read(res, "name-ra-route-files.csv");
        eq(files.get(0), q("file_name", "group_name", "group_ra", "group_rt", "count_name", "count_ra", "count_rt",
                "agg_flg_name", "agg_flg_ra", "agg_flg_rt", "file_path", "generated_source", "original_extension"));
        eq(files.get(1), q("HomeController.java", "Controller", abs, "y.AbstractController", "", "", "", "0", "0", "0", "C:/h/HomeController.java", "", ""));
        eq(files.get(2), q("", "Controller", abs, "y.AbstractController", "", "", "1", "0", "0", "1", "", "", ""));
        eq(files.get(3), q("MyPage2Controller.java", "Controller", abs, rtR, "", "", "", "0", "0", "0", "C:/h/MyPage2Controller.java", "", ""));
        eq(files.get(4), q("MyPageController.java", "Controller", abs, rtR, "", "", "", "0", "0", "0", "C:/h/MyPageController.java", "", ""));
        eq(files.get(5), q("", "Controller", abs, rtR, "", "", "2", "0", "0", "1", "", "", ""));
        eq(files.get(6), q("ListController.java", "Controller", abs, rtW, "", "", "", "0", "0", "0", "C:/h/ListController.java", "", ""));
        eq(files.get(7), q("", "Controller", abs, rtW, "", "", "1", "0", "0", "1", "", "", ""));
        eq(files.get(8), q("LoginController.java", "Controller", abs, "y.AbstractController < z.BaseController", "", "", "", "0", "0", "0", "C:/h/LoginController.java", "", ""));
        eq(files.get(9), q("", "Controller", abs, "y.AbstractController < z.BaseController", "", "", "1", "0", "0", "1", "", "", ""));
        eq(files.get(10), q("", "Controller", abs, "", "", "5", "", "0", "1", "0", "", "", ""));
        // 8 files + 7 route + 4 root-ancestor + 3 name aggregates
        eq(files.size(), 1 + 8 + 7 + 4 + 3);
        eq(files.get(files.size() - 1), q("", "info", "", "", "1", "", "", "1", "0", "0", "", "", ""));

        // generated_source / original_extension: taken from java-ancestors.csv, else computed from relative_path.
        Path genDir = tmp.resolve("gen/20260303_000000_gen");
        Files.createDirectories(genDir);
        Files.writeString(genDir.resolve("java-ancestors.csv"), "﻿" + line("extension", "file_path", "relative_path", "status", "chain", "root_ancestor",
                "root_ancestor_file_path", "generated_source", "original_extension")
                + line("sf", "C:/h/AController.java", "web/addonsrc/myaddon/AController.java", "OK", "a.AController", "a.AController", "C:/h/AController.java", "TRUE", "myaddon")
                + line("sf", "C:/h/BController.java", "src/BController.java", "OK", "b.BController", "b.BController", "C:/h/BController.java", "FALSE", ""),
                StandardCharsets.UTF_8);
        List<String> gen = read(AncestorGroupAnalyzer.run(new AncestorGroupAnalyzer.Options(genDir, "sf", List.of(), tmp.resolve("out"))),
                "name-ra-route-files.csv");
        eq(gen.get(1), q("AController.java", "Controller", "C:/h/AController.java", "a.AController", "", "", "", "0", "0", "0",
                "C:/h/AController.java", "TRUE", "myaddon"));
        eq(gen.get(2), q("", "Controller", "C:/h/AController.java", "a.AController", "", "", "1", "0", "0", "1", "", "", ""));
        eq(gen.get(4), q("BController.java", "Controller", "C:/h/BController.java", "b.BController", "", "", "", "0", "0", "0",
                "C:/h/BController.java", "FALSE", ""));
        eq(String.join("|", AncestorGroupAnalyzer.generatedColumns(java.util.Map.of("relative_path", "web/commonwebsrc/acc/x/Y.java"))), "TRUE|acc");
        eq(String.join("|", AncestorGroupAnalyzer.generatedColumns(java.util.Map.of("relative_path", "src/x/Y.java"))), "FALSE|");
        eq(String.join("|", AncestorGroupAnalyzer.generatedColumns(java.util.Map.of())), "|");

        expectFail(() -> AncestorGroupAnalyzer.run(
                new AncestorGroupAnalyzer.Options(reports, "", List.of(), tmp.resolve("out"))), "empty extension");
        expectFail(() -> AncestorGroupAnalyzer.run(
                new AncestorGroupAnalyzer.Options(reports, "nope", List.of(), tmp.resolve("out"))), "unknown extension");
    }

    private static AncestorGroupAnalyzer.Group g(String key, int count) {
        List<AncestorGroupAnalyzer.Row> rows = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) rows.add(new AncestorGroupAnalyzer.Row("f" + i, "f" + i, "n", "ra", key));
        return new AncestorGroupAnalyzer.Group(key, rows, List.of());
    }

    private static List<String> read(AncestorGroupAnalyzer.Result res, String file) throws Exception {
        List<String> lines = Files.readAllLines(res.reportDir().resolve(file), StandardCharsets.UTF_8);
        lines.set(0, lines.get(0).replace("\uFEFF", ""));
        return lines;
    }

    /** One CSV line, every value quoted. */
    private static String q(String... v) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < v.length; i++) b.append(i > 0 ? "," : "").append('"').append(v[i]).append('"');
        return b.toString();
    }

    private static String line(String... v) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < v.length; i++) b.append(i > 0 ? "," : "").append('"').append(v[i]).append('"');
        return b.append("\r\n").toString();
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
