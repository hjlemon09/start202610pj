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
                "b.AbstractPageController > c.AbstractController");
        eq(AncestorGroupAnalyzer.route("a.Foo", "OK"), "a.Foo");
        eq(AncestorGroupAnalyzer.routeLength("a.Foo"), 1);
        eq(AncestorGroupAnalyzer.routeLength("b.A > c.B"), 2);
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
        String abs = "C:/h/AbstractController.java";
        String auth = "C:/h/AuthenticationController.java";
        Files.writeString(newDir.resolve("java-ancestors.csv"), header
                + line("store", "C:/h/MyPageController.java", "OK", "a.MyPageController > " + r, "y.AbstractController", abs)
                + line("store", "C:/h/MyPage2Controller.java", "OK", "a.MyPage2Controller > " + r, "y.AbstractController", abs)
                + line("store", "C:/h/HomeController.java", "OK", "a.HomeController > y.AbstractController", "y.AbstractController", abs)
                + line("store", "C:/h/LoginController.java", "OK", "a.LoginController > z.BaseController > y.AbstractController", "y.AbstractController", abs)
                + line("store", auth, "OK", "a.AuthenticationController", "a.AuthenticationController", auth)
                + line("store", "C:/h/AbbAdapter.java", "OK", "a.AbbAdapter > j.ServletAdapter", "j.ServletAdapter", "")
                + line("store", "C:/h/package-info.java", "NO_TYPE", "", "", "")
                + line("other", "C:/h/OtherController.java", "OK", "o.OtherController > " + r, "y.AbstractController", abs),
                StandardCharsets.UTF_8);

        AncestorGroupAnalyzer.Result res = AncestorGroupAnalyzer.run(
                new AncestorGroupAnalyzer.Options(reports, "store", List.of("LogIn"), tmp.resolve("out")));
        eq(res.inputCsv(), newDir.resolve("java-ancestors.csv"));
        eq(res.rows().size(), 7);
        eq(res.rootAncestorGroupCount(), 4L);
        eq(res.routeGroupCount(), 6L);

        eq(read(res, "name-groups.csv"), List.of(
                q("group", "count"),
                q("Controller", "5"),
                q("Adapter", "1"),
                q("info", "1")));

        eq(read(res, "name-ra-groups.csv"), List.of(
                q("group_name", "group_ra", "count_name", "count_ra", "agg_flg_name", "agg_flg_ra"),
                q("Controller", abs, "", "4", "0", "1"),
                q("Controller", auth, "", "1", "0", "1"),
                q("Controller", "", "5", "", "1", "0"),
                q("Adapter", "j.ServletAdapter", "", "1", "0", "1"),
                q("Adapter", "", "1", "", "1", "0"),
                q("info", "(NO_TYPE)", "", "1", "0", "1"),
                q("info", "", "1", "", "1", "0")));

        eq(read(res, "name-ra-route-groups.csv"), List.of(
                q("group_name", "group_ra", "group_rt", "count_name", "count_ra", "count_rt",
                        "agg_flg_name", "agg_flg_ra", "agg_flg_rt"),
                q("Controller", abs, "y.AbstractController", "", "", "1", "0", "0", "1"),
                q("Controller", abs, r, "", "", "2", "0", "0", "1"),
                q("Controller", abs, "z.BaseController > y.AbstractController", "", "", "1", "0", "0", "1"),
                q("Controller", abs, "", "", "4", "", "0", "1", "0"),
                q("Controller", auth, "a.AuthenticationController", "", "", "1", "0", "0", "1"),
                q("Controller", auth, "", "", "1", "", "0", "1", "0"),
                q("Controller", "", "", "5", "", "", "1", "0", "0"),
                q("Adapter", "j.ServletAdapter", "j.ServletAdapter", "", "", "1", "0", "0", "1"),
                q("Adapter", "j.ServletAdapter", "", "", "1", "", "0", "1", "0"),
                q("Adapter", "", "", "1", "", "", "1", "0", "0"),
                q("info", "(NO_TYPE)", "(NO_TYPE)", "", "", "1", "0", "0", "1"),
                q("info", "(NO_TYPE)", "", "", "1", "", "0", "1", "0"),
                q("info", "", "", "1", "", "", "1", "0", "0")));

        List<String> files = read(res, "name-ra-route-files.csv");
        eq(files.get(0), q("file_name", "group_name", "group_ra", "group_rt", "count_name", "count_ra", "count_rt",
                "agg_flg_name", "agg_flg_ra", "agg_flg_rt", "file_path"));
        eq(files.get(1), q("HomeController.java", "Controller", abs, "y.AbstractController", "", "", "", "0", "0", "0", "C:/h/HomeController.java"));
        eq(files.get(2), q("", "Controller", abs, "y.AbstractController", "", "", "1", "0", "0", "1", ""));
        eq(files.get(3), q("MyPage2Controller.java", "Controller", abs, r, "", "", "", "0", "0", "0", "C:/h/MyPage2Controller.java"));
        eq(files.get(4), q("MyPageController.java", "Controller", abs, r, "", "", "", "0", "0", "0", "C:/h/MyPageController.java"));
        eq(files.get(5), q("", "Controller", abs, r, "", "", "2", "0", "0", "1", ""));
        eq(files.get(6), q("LoginController.java", "Controller", abs, "z.BaseController > y.AbstractController", "", "", "", "0", "0", "0", "C:/h/LoginController.java"));
        eq(files.get(7), q("", "Controller", abs, "z.BaseController > y.AbstractController", "", "", "1", "0", "0", "1", ""));
        eq(files.get(8), q("", "Controller", abs, "", "", "4", "", "0", "1", "0", ""));
        // 7 files + 6 route + 4 root-ancestor + 3 name aggregates
        eq(files.size(), 1 + 7 + 6 + 4 + 3);
        eq(files.get(files.size() - 1), q("", "info", "", "", "1", "", "", "1", "0", "0", ""));

        expectFail(() -> AncestorGroupAnalyzer.run(
                new AncestorGroupAnalyzer.Options(reports, "", List.of(), tmp.resolve("out"))), "empty extension");
        expectFail(() -> AncestorGroupAnalyzer.run(
                new AncestorGroupAnalyzer.Options(reports, "nope", List.of(), tmp.resolve("out"))), "unknown extension");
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
