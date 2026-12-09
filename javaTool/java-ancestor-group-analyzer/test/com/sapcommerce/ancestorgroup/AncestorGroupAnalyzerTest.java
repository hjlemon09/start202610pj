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
        eq(AncestorGroupAnalyzer.route("a.MyListController > b.AbstractPageController > c.AbstractController", "OK"),
                "b.AbstractPageController > c.AbstractController");
        eq(AncestorGroupAnalyzer.route("a.Foo", "OK"), AncestorGroupAnalyzer.NO_PARENT);
        eq(AncestorGroupAnalyzer.route("", "NO_TYPE"), "(NO_TYPE)");
    }

    private static void analyzer() throws Exception {
        Path tmp = Files.createTempDirectory("agt");
        Path reports = tmp.resolve("reports");
        Path oldDir = reports.resolve("20260101_000000_old");
        Path newDir = reports.resolve("20260202_000000_new");
        Files.createDirectories(oldDir);
        Files.createDirectories(newDir);
        String header = "\uFEFF\"extension\",\"file_path\",\"status\",\"chain\"\r\n";
        Files.writeString(oldDir.resolve("java-ancestors.csv"), header, StandardCharsets.UTF_8);
        String r = "x.AbstractPageController > y.AbstractController";
        Files.writeString(newDir.resolve("java-ancestors.csv"), header
                + line("store", "C:/h/MyPageController.java", "OK", "a.MyPageController > " + r)
                + line("store", "C:/h/MyPage2Controller.java", "OK", "a.MyPage2Controller > " + r)
                + line("store", "C:/h/HomeController.java", "OK", "a.HomeController > y.AbstractController")
                + line("store", "C:/h/AbcAdapter.java", "OK", "a.AbcAdapter")
                + line("store", "C:/h/AbbAdapter.java", "OK", "a.AbbAdapter > " + r)
                + line("store", "C:/h/AaaAdapter.java", "OK", "a.AaaAdapter")
                + line("store", "C:/h/package-info.java", "NO_TYPE", "")
                + line("other", "C:/h/OtherController.java", "OK", "o.OtherController > " + r),
                StandardCharsets.UTF_8);

        AncestorGroupAnalyzer.Result res = AncestorGroupAnalyzer.run(
                new AncestorGroupAnalyzer.Options(reports, "store", List.of("LogIn"), tmp.resolve("out")));
        eq(res.inputCsv(), newDir.resolve("java-ancestors.csv"));
        eq(res.rows().size(), 7);
        eq(res.nameGroups().stream().map(g -> g.key() + "=" + g.count()).toList(),
                List.of("Adapter=3", "Controller=3", "info=1"));
        eq(res.routeGroups().stream().map(g -> g.key() + "=" + g.count()).toList(),
                List.of(r + "=3", "(no parent)=2", "(NO_TYPE)=1", "y.AbstractController=1"));

        List<String> name = Files.readAllLines(res.reportDir().resolve("name-groups.csv"), StandardCharsets.UTF_8);
        eq(name.get(0), "\uFEFF\"file_path\",\"group\",\"count\",\"agg_flag\"");
        eq(name.get(1), "\"C:/h/AaaAdapter.java\",\"Adapter\",\"\",\"0\"");
        eq(name.get(4), "\"\",\"Adapter\",\"3\",\"1\"");
        eq(name.size(), 1 + 7 + 3);

        List<String> route = Files.readAllLines(res.reportDir().resolve("route-groups.csv"), StandardCharsets.UTF_8);
        eq(route.get(1), "\"C:/h/AbbAdapter.java\",\"" + r + "\",\"\",\"0\"");
        eq(route.get(4), "\"\",\"" + r + "\",\"3\",\"1\"");
        eq(route.size(), 1 + 7 + 4);

        List<String> nr = Files.readAllLines(res.reportDir().resolve("name-route-groups.csv"), StandardCharsets.UTF_8);
        eq(nr.get(0), "\uFEFF\"file_path\",\"name_group\",\"route_group\",\"name_count\",\"route_count\","
                + "\"name_agg_flag\",\"route_agg_flag\"");
        eq(nr.get(1), "\"C:/h/AaaAdapter.java\",\"Adapter\",\"(no parent)\",\"\",\"\",\"0\",\"0\"");
        eq(nr.get(2), "\"C:/h/AbcAdapter.java\",\"Adapter\",\"(no parent)\",\"\",\"\",\"0\",\"0\"");
        eq(nr.get(3), "\"\",\"Adapter\",\"(no parent)\",\"\",\"2\",\"0\",\"1\"");
        eq(nr.get(4), "\"C:/h/AbbAdapter.java\",\"Adapter\",\"" + r + "\",\"\",\"\",\"0\",\"0\"");
        eq(nr.get(5), "\"\",\"Adapter\",\"" + r + "\",\"\",\"1\",\"0\",\"1\"");
        eq(nr.get(6), "\"\",\"Adapter\",\"\",\"3\",\"\",\"1\",\"0\"");
        // 7 files + 5 route aggregates (Adapter 2, Controller 2, info 1) + 3 name aggregates
        eq(nr.size(), 1 + 7 + 5 + 3);
        eq(nr.get(nr.size() - 1), "\"\",\"info\",\"\",\"1\",\"\",\"1\",\"0\"");

        expectFail(() -> AncestorGroupAnalyzer.run(
                new AncestorGroupAnalyzer.Options(reports, "", List.of(), tmp.resolve("out"))), "empty extension");
        expectFail(() -> AncestorGroupAnalyzer.run(
                new AncestorGroupAnalyzer.Options(reports, "nope", List.of(), tmp.resolve("out"))), "unknown extension");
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
