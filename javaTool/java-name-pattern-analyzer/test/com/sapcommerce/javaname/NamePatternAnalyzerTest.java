package com.sapcommerce.javaname;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Plain-Java test (no JUnit): writes a fake extension-resource-analyzer report, then checks the groups and CSVs. */
public final class NamePatternAnalyzerTest {
    private NamePatternAnalyzerTest() {
    }

    public static void main(String[] args) throws Exception {
        // Camel-case words.
        check(CamelCase.split("DefaultProductFacade").equals(List.of("Default", "Product", "Facade")), "plain camel case");
        check(CamelCase.split("HTTPRequestHandler").equals(List.of("HTTP", "Request", "Handler")), "acronym then word");
        check(CamelCase.split("IOUtils").equals(List.of("IO", "Utils")), "two-letter acronym");
        check(CamelCase.split("MyDAO").equals(List.of("My", "DAO")), "acronym at the end");
        check(CamelCase.split("Base64Encoder").equals(List.of("Base64", "Encoder")), "digits stay with the word before");
        check(CamelCase.split("MD5Hash").equals(List.of("MD5", "Hash")), "digits after an acronym");
        check(CamelCase.split("package-info").equals(List.of("package", "info")), "separator");
        check(CamelCase.split("My_Constants").equals(List.of("My", "Constants")), "underscore");
        check(CamelCase.split("lowercase").equals(List.of("lowercase")), "single word");

        Path root = Files.createTempDirectory("java-name-pattern-test-");
        Path reports = root.resolve("resource-reports");
        Path older = reports.resolve("20261201_090000_1");
        report(older, "true", List.of(List.of("shop", "src/Old.java", "Old.java", "java")));
        Path latest = reports.resolve("20261202_090000_2");
        report(latest, "true", List.of(
                List.of("shop", "src/com/x/DefaultProductFacade.java", "DefaultProductFacade.java", "java"),
                List.of("shop", "src/com/x/ProductFacade.java", "ProductFacade.java", "java"),
                List.of("shop", "src/com/x/DefaultCartFacade.java", "DefaultCartFacade.java", "java"),
                List.of("shop", "src/com/x/CartFacade.java", "CartFacade.java", "java"),
                List.of("shop", "src/com/x/Facade.java", "Facade.java", "java"),
                List.of("shop", "src/com/x/ProductService.java", "ProductService.java", "java"),
                List.of("shop", "src/com/x/DefaultProductService.java", "DefaultProductService.java", "java"),
                List.of("shop", "src/com/x/HTTPRequestHandler.java", "HTTPRequestHandler.java", "java"),
                List.of("shop", "gensrc/com/x/GeneratedProductFacade.java", "GeneratedProductFacade.java", "java"),
                List.of("shop", "resources/readme.txt", "readme.txt", "txt"),
                List.of("core", "src/com/y/DefaultProductFacade.java", "DefaultProductFacade.java", "java"),
                List.of("docs", "index.html", "index.html", "html"),
                List.of("other", "src/Other.java", "Other.java", "java")));
        Path out = root.resolve("out");

        // 1) Named targets from the reports folder (latest result), gensrc excluded, groups of 2 or more.
        NamePatternAnalyzer.Result r = NamePatternAnalyzer.run(new NamePatternAnalyzer.Options(reports,
                List.of("shop", "core", "docs", "nothere"), Set.of("GenSrc"), 2, out));
        check(r.resourceFilesCsv().equals(latest.resolve("resource-files.csv").toAbsolutePath().normalize()), "latest report used");
        Map<String, String> status = r.targets().stream()
                .collect(Collectors.toMap(NamePatternAnalyzer.Target::name, NamePatternAnalyzer.Target::status));
        check(status.equals(Map.of("shop", "FOUND", "core", "FOUND", "docs", "NO_JAVA_FILES", "nothere", "NOT_IN_REPORT")),
                "target statuses: " + status);
        check(r.files().size() == 9 && r.files().stream().noneMatch(f -> f.className().equals("Other")), "only targets' .java");
        check(r.targets().stream().filter(t -> t.name().equals("shop")).findFirst().orElseThrow().excludedJavaFiles() == 1,
                "gensrc excluded (case-insensitive)");
        check(!r.complete(), "a target not in the report makes the run incomplete");

        List<String> ids = r.groupsInOrder().stream().map(g -> g.id() + "=" + g.suffix() + ":" + g.fileCount()).toList();
        check(ids.equals(List.of("1=Facade:6", "1.1=ProductFacade:3", "1.1.1=DefaultProductFacade:2", "1.2=CartFacade:2",
                "2=Service:2", "2.1=ProductService:2")), "recursive suffix groups in tree order: " + ids);
        NamePatternAnalyzer.Group facade = r.topGroups().get(0);
        check(facade.exactCount() == 1 && facade.classNames().size() == 5 && facade.extensions().equals(Set.of("core", "shop")),
                "Facade group details");
        check(facade.subgroups().get(0).subgroups().get(0).parent() == facade.subgroups().get(0), "parent link");

        String groups = Files.readString(r.reportDir().resolve("name-groups.csv"), StandardCharsets.UTF_8);
        check(groups.startsWith("\uFEFF\"group_id\",\"parent_group_id\",\"level\",\"tree\",\"suffix\""), "groups header");
        check(groups.contains("\"1.1.1\",\"1.1\",\"3\",\"        DefaultProductFacade\",\"DefaultProductFacade\","
                + "\"Default Product Facade\",\"Default\",\"2\",\"1\",\"2\",\"0\",\"2\",\"core;shop\",\"DefaultProductFacade\""),
                "group row: " + groups);
        check(groups.contains("\"1\",\"\",\"1\",\"Facade\",\"Facade\",\"Facade\",\"Facade\",\"6\",\"5\",\"1\",\"2\",\"2\",\"core;shop\","
                + "\"CartFacade;DefaultCartFacade;DefaultProductFacade;Facade;ProductFacade\""), "top group row");

        List<Map<String, String>> perExt = Csv.read(r.reportDir().resolve("extension-groups.csv"), "extension", "group_id",
                "file_count", "class_name", "relative_path", "file_path");
        List<String> keys = perExt.stream().map(m -> m.get("extension") + ":" + m.get("group_id") + ":" + m.get("class_name"))
                .toList();
        check(keys.equals(List.of(
                "shop:1:CartFacade", "shop:1:DefaultCartFacade", "shop:1:DefaultProductFacade", "shop:1:Facade",
                "shop:1:ProductFacade",
                "shop:1.1:DefaultProductFacade", "shop:1.1:ProductFacade", "shop:1.1.1:DefaultProductFacade",
                "shop:1.2:CartFacade", "shop:1.2:DefaultCartFacade",
                "shop:2:DefaultProductService", "shop:2:ProductService", "shop:2.1:DefaultProductService",
                "shop:2.1:ProductService",
                "core:1:DefaultProductFacade", "core:1.1:DefaultProductFacade", "core:1.1.1:DefaultProductFacade")),
                "one row per extension, group and file (tree order, files by path): " + keys);
        Map<String, String> first = perExt.get(0);
        check(first.get("file_count").equals("5") && first.get("class_name_count").equals("5")
                && first.get("group_file_count").equals("6") && first.get("extension_share_percent").equals("83.3")
                && first.get("extension_relative_dir").equals("bin/custom/shop")
                && first.get("relative_path").equals("src/com/x/CartFacade.java")
                && first.get("file_path").equals("C:/hybris/bin/custom/shop/src/com/x/CartFacade.java"),
                "extension group row: " + first);
        check(perExt.get(16).get("tree").equals("        DefaultProductFacade")
                && perExt.get(16).get("file_count").equals("1"), "core deepest row");

        List<Map<String, String>> files = Csv.read(r.reportDir().resolve("java-files.csv"), "class_name", "suffix_level_3");
        Map<String, Map<String, String>> byPath = files.stream().collect(Collectors.toMap(m -> m.get("relative_path"), m -> m));
        Map<String, String> dpf = byPath.get("src/com/x/DefaultProductFacade.java");
        check(dpf.get("words").equals("Default Product Facade") && dpf.get("deepest_group_id").equals("1.1.1")
                && dpf.get("suffix_level_1").equals("Facade") && dpf.get("suffix_level_2").equals("ProductFacade")
                && dpf.get("suffix_level_3").equals("DefaultProductFacade") && dpf.get("extension_relative_dir").equals("bin/custom/shop"),
                "file row: " + dpf);
        Map<String, String> dcf = byPath.get("src/com/x/DefaultCartFacade.java");
        check(dcf.get("deepest_group_id").equals("1.2") && dcf.get("deepest_group_file_count").equals("2"),
                "deepest written group of a file whose own suffix is alone");
        check(byPath.get("src/com/x/HTTPRequestHandler.java").get("deepest_group_id").isEmpty(), "no group for a lone last word");
        check(byPath.get("src/com/x/Facade.java").get("suffix_level_2").isEmpty(), "shorter names leave later levels empty");
        for (String f : ReportWriter.FILES) check(Files.isRegularFile(r.reportDir().resolve(f)), f + " written");
        String summary = Files.readString(r.reportDir().resolve("summary.csv"), StandardCharsets.UTF_8);
        check(summary.contains("\"groups\",\"6\"") && summary.contains("\"max_word_count\",\"3\"")
                && summary.contains("\"target_mode\",\"SPECIFIED\""), "summary: " + summary);

        // 2) Every extension, every suffix (MIN_GROUP_SIZE = 1), from a result folder.
        r = NamePatternAnalyzer.run(new NamePatternAnalyzer.Options(latest, List.of(), Set.of(), 1, out));
        check(r.complete() && r.targets().size() == 4 && r.files().size() == 11, "all extensions in the report");
        check(r.topGroups().stream().map(g -> g.suffix() + ":" + g.fileCount()).toList()
                .equals(List.of("Facade:7", "Service:2", "Handler:1", "Other:1")), "level 1 incl. singletons and gensrc");
        check(r.groupsInOrder().stream().anyMatch(g -> g.suffix().equals("HTTPRequestHandler") && g.id().equals("3.1.1")),
                "singleton chains written with MIN_GROUP_SIZE 1");

        // 3) Source report with scan_complete=false is a warning and makes the run incomplete.
        Path broken = root.resolve("broken");
        report(broken, "false", List.of(List.of("shop", "src/A.java", "A.java", "java")));
        r = NamePatternAnalyzer.run(new NamePatternAnalyzer.Options(broken.resolve("resource-files.csv"), List.of(), Set.of(), 2, out));
        check(!r.complete() && r.warnings().stream().anyMatch(w -> w.contains("scan_complete=false")), "incomplete source");

        // 4) No report.
        try {
            NamePatternAnalyzer.run(new NamePatternAnalyzer.Options(root.resolve("none"), List.of(), Set.of(), 2, out));
            check(false, "missing report must fail");
        } catch (java.io.IOException expected) {
            check(expected.getMessage().contains("resource-files.csv not found"), "missing report message");
        }
        try {
            new NamePatternAnalyzer.Options(reports, List.of(), Set.of(), 0, out);
            check(false, "min group size 0 must fail");
        } catch (IllegalArgumentException expected) {
            // ok
        }
        System.out.println("PASS: camel-case split (acronyms, digits, separators), latest report selection, target statuses,"
                + " excluded dirs, recursive suffix groups and ids, min group size, java-files suffix levels, CSVs."
                + " Fixtures: " + root);
    }

    /** resource-files.csv rows: extension, relative_path, file_name, file_extension; plus summary.csv. */
    private static void report(Path dir, String scanComplete, List<List<String>> rows) throws Exception {
        Files.createDirectories(dir);
        StringBuilder s = new StringBuilder("\uFEFF\"extension\",\"extension_relative_dir\",\"selection_status\",\"file_path\","
                + "\"relative_path\",\"file_name\",\"file_extension\",\"top_dir\",\"size_bytes\"\r\n");
        for (List<String> r : rows)
            s.append(q(r.get(0))).append(',').append(q("bin/custom/" + r.get(0))).append(",\"EXPLICIT\",")
                    .append(q("C:/hybris/bin/custom/" + r.get(0) + "/" + r.get(1))).append(',').append(q(r.get(1))).append(',')
                    .append(q(r.get(2))).append(',').append(q(r.get(3))).append(",\"\",\"1\"\r\n");
        Files.writeString(dir.resolve("resource-files.csv"), s, StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("summary.csv"), "\uFEFF\"metric\",\"value\"\r\n\"scan_complete\"," + q(scanComplete) + "\r\n",
                StandardCharsets.UTF_8);
    }

    private static String q(String v) {
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
