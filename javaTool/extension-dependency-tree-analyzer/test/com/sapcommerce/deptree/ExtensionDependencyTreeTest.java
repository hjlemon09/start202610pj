package com.sapcommerce.deptree;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Plain-Java test (no JUnit): writes a fake extension-analyzer result, then checks the tree and the routes. */
public final class ExtensionDependencyTreeTest {
    private ExtensionDependencyTreeTest() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("extension-dependency-tree-test-");
        Path reports = root.resolve("extension-analyzer/reports");
        write(reports.resolve("20250101_000000_1/extension-activation.csv"), List.of(header(), ext("old", "EXPLICIT", "bin/custom/old")));
        write(reports.resolve("20250101_000000_1/dependencies.csv"), List.of(depHeader()));
        Path ext = reports.resolve("20261217_100000_2");
        List<List<String>> act = new ArrayList<>(List.of(header(),
                ext("shop", "EXPLICIT", "bin/custom/shop"),
                ext("shopfacades", "EXPLICIT", "bin/custom/deprecated/shopfacades"),
                ext("commerceservices", "DEPENDENCY", "bin/modules/commerce/commerceservices"),
                ext("core", "PLATFORM", "bin/platform/ext/core"),
                ext("cyc1", "EXPLICIT", "bin/custom/cyc1"),
                ext("cyc2", "EXPLICIT", "bin/custom/cyc2"),
                ext("unsel", "NOT_SELECTED", "bin/custom/unsel")));
        for (int i = 0; i <= 31; i++) act.add(ext("deep" + i, "EXPLICIT", "bin/custom/deep/deep" + i));
        write(ext.resolve("extension-activation.csv"), act);
        List<List<String>> deps = new ArrayList<>(List.of(depHeader(),
                dep("shop", "shopfacades", "FOUND"), dep("shop", "commerceservices", "FOUND"),
                dep("shop", "commerceservices", "FOUND"), dep("shop", "ghost", "NOT_FOUND"),
                dep("shopfacades", "commerceservices", "FOUND"), dep("commerceservices", "core", "FOUND"),
                dep("cyc1", "cyc2", "FOUND"), dep("cyc2", "cyc1", "FOUND")));
        for (int i = 0; i < 31; i++) deps.add(dep("deep" + i, "deep" + (i + 1), "FOUND"));
        write(ext.resolve("dependencies.csv"), deps);
        write(ext.resolve("summary.csv"), List.of(List.of("metric", "value"), List.of("scan_complete", "true")));
        Path out = root.resolve("out");

        // 1. Names: shop, and a name that is not in the report.
        ExtensionDependencyTree.Result r = ExtensionDependencyTree.run(new ExtensionDependencyTree.Options(reports,
                List.of("shop", "nothere"), Set.of(), false, out));
        check(r.activationCsv().getParent().getFileName().toString().equals("20261217_100000_2"), "latest report");
        check(!r.complete() && r.targets().size() == 2 && r.targets().get(1).status().equals("NOT_IN_REPORT"), "not in report");
        String tree = Files.readString(r.reportDir().resolve("dependency-tree.txt"), StandardCharsets.UTF_8);
        String expected = String.join("\r\n",
                "1. shop (custom)  bin/custom/shop  [EXPLICIT]",
                "    ├── shopfacades (custom, deprecated)",
                "    │   └── commerceservices (standard)",
                "    │       └── core (standard)",
                "    ├── commerceservices (standard)",
                "    │   └── core (standard)",
                "    └── ghost  [NOT_FOUND]",
                "", "");
        check(tree.equals(expected), "tree:\n" + tree);
        List<Map<String, String>> routes = Csv.read(r.reportDir().resolve("dependency-routes.csv"), "extension",
                "relative_path", "absolute_path", "level1", "level30", "depth", "end_reason");
        check(routes.stream().map(ExtensionDependencyTreeTest::route).toList().equals(List.of(
                "shop (custom)>shopfacades (custom, deprecated)>commerceservices (standard)>core (standard)|3|LEAF",
                "shop (custom)>commerceservices (standard)>core (standard)|2|LEAF", "shop (custom)>ghost|1|NOT_FOUND")), "routes: " + routes.stream().map(ExtensionDependencyTreeTest::route).toList());
        check(routes.get(0).get("relative_path").equals("bin/custom/shop")
                && Path.of(routes.get(0).get("absolute_path")).equals(Path.of("C:/hybris/bin/custom/shop")), "paths: " + routes.get(0));
        String header = Files.readString(r.reportDir().resolve("dependency-routes.csv"), StandardCharsets.UTF_8).lines()
                .findFirst().orElseThrow();
        check(header.startsWith("\uFEFF\"extension_no\",\"extension\",\"relative_path\",\"absolute_path\",\"level1\","
                + "\"level1_relative_path\",\"level1_absolute_path\",\"level2\",")
                && header.endsWith("\"level30\",\"level30_relative_path\",\"level30_absolute_path\",\"depth\",\"end_reason\""),
                "header: " + header);
        // Paths of every level; empty for a dependency that was not found and for levels after the end.
        List<Map<String, String>> paths = Csv.read(r.reportDir().resolve("dependency-routes.csv"), "level1_relative_path",
                "level1_absolute_path", "level3_relative_path", "level3_absolute_path", "level4_relative_path");
        check(paths.get(0).get("level1_relative_path").equals("bin/custom/deprecated/shopfacades")
                && Path.of(paths.get(0).get("level1_absolute_path")).equals(Path.of("C:/hybris/bin/custom/deprecated/shopfacades"))
                && paths.get(0).get("level3_relative_path").equals("bin/platform/ext/core")
                && Path.of(paths.get(0).get("level3_absolute_path")).equals(Path.of("C:/hybris/bin/platform/ext/core"))
                && paths.get(0).get("level4_relative_path").isEmpty()
                && paths.get(2).get("level1_relative_path").isEmpty() && paths.get(2).get("level1_absolute_path").isEmpty(),
                "level paths: " + paths);
        // route-ends.csv: one row per route, in the same order, with the start, the whole route and its last extension.
        List<String> ends = Csv.read(r.reportDir().resolve("route-ends.csv"), "extension_no", "extension", "route", "route_end",
                "end_reason").stream().map(m -> m.get("extension_no") + "|" + m.get("extension") + "|" + m.get("route") + "|"
                + m.get("route_end") + "|" + m.get("end_reason")).toList();
        check(ends.equals(List.of(
                "1|shop (custom)|shop (custom) > shopfacades (custom, deprecated) > commerceservices (standard) > core (standard)|core (standard)|LEAF",
                "1|shop (custom)|shop (custom) > commerceservices (standard) > core (standard)|core (standard)|LEAF",
                "1|shop (custom)|shop (custom) > ghost|ghost|NOT_FOUND")), "route-ends: " + ends);
        List<Map<String, String>> endPaths = Csv.read(r.reportDir().resolve("route-ends.csv"), "relative_path", "absolute_path",
                "route_end_relative_path", "route_end_absolute_path");
        check(endPaths.get(0).get("relative_path").equals("bin/custom/shop")
                && Path.of(endPaths.get(0).get("absolute_path")).equals(Path.of("C:/hybris/bin/custom/shop"))
                && endPaths.get(0).get("route_end_relative_path").equals("bin/platform/ext/core")
                && Path.of(endPaths.get(0).get("route_end_absolute_path")).equals(Path.of("C:/hybris/bin/platform/ext/core"))
                && endPaths.get(2).get("route_end_relative_path").isEmpty(), "route-ends paths: " + endPaths);
        // route-related-custom.csv: the row of route-ends.csv once per bin/custom extension on the route other than the start.
        check(related(r).equals(List.of(
                "shop (custom) > shopfacades (custom, deprecated) > commerceservices (standard) > core (standard)|LEAF|TRUE|shopfacades|bin/custom/deprecated/shopfacades",
                "shop (custom) > commerceservices (standard) > core (standard)|LEAF|TRUE||",
                "shop (custom) > ghost|NOT_FOUND|TRUE||")), "route-related-custom: " + related(r));
        List<String> relatedLines = Files.readAllLines(r.reportDir().resolve("route-related-custom.csv"), StandardCharsets.UTF_8);
        check(relatedLines.get(0).equals("\uFEFF\"extension_no\",\"extension\",\"relative_path\",\"absolute_path\",\"selection_status\","
                + "\"is-related-to-custom(per original extension)\",\"route\",\"route_end\",\"route_end_relative_path\",\"route_end_absolute_path\","
                + "\"end_reason\",\"related_extension\",\"related_route\",\"related_extension_relative_path\",\"related_extension_absolute_path\""),
                "route-related-custom header: " + relatedLines.get(0));
        check(relatedLines.get(1).contains("shop\",\"EXPLICIT\",\"TRUE\",\"shop (custom) > ")
                && relatedLines.get(3).endsWith(",\"NOT_FOUND\",\"\",\"\",\"\",\"\""), "route-related-custom rows: " + relatedLines);
        // The other columns are those of route-ends.csv.
        List<Map<String, String>> endRows = Csv.read(r.reportDir().resolve("route-ends.csv"));
        List<Map<String, String>> relatedRows = Csv.read(r.reportDir().resolve("route-related-custom.csv"));
        check(endRows.size() == 3 && relatedRows.size() == 3, "one related extension at most per route here");
        for (int i = 0; i < endRows.size(); i++)
            check(relatedRows.get(i).entrySet().containsAll(endRows.get(i).entrySet()), "values of route-ends, row " + i);

        // tree-extensions.csv: every extension of the tree once (nearest first) with its shortest route.
        check(members(r).equals(List.of(
                "1|shop (custom)|bin/custom/shop|shopfacades (custom, deprecated)|EXPLICIT|bin/custom/deprecated/shopfacades|1|shop > shopfacades",
                "1|shop (custom)|bin/custom/shop|commerceservices (standard)|DEPENDENCY|bin/modules/commerce/commerceservices|1|shop > commerceservices",
                "1|shop (custom)|bin/custom/shop|ghost|NOT_FOUND||1|shop > ghost",
                "1|shop (custom)|bin/custom/shop|core (standard)|PLATFORM|bin/platform/ext/core|2|shop > commerceservices > core")),
                "tree-extensions: " + members(r));
        String membersHeader = Files.readAllLines(r.reportDir().resolve("tree-extensions.csv"), StandardCharsets.UTF_8).get(0);
        check(membersHeader.equals("\uFEFF\"extension_no\",\"extension\",\"relative_path\",\"absolute_path\",\"tree_extension\","
                + "\"selection_status\",\"tree_extension_relative_path\",\"tree_extension_absolute_path\",\"min_depth\",\"shortest_route\""), "tree-extensions header: " + membersHeader);
        Map<String, String> firstMember = Csv.read(r.reportDir().resolve("tree-extensions.csv")).get(0);
        check(firstMember.get("absolute_path").replace('\\', '/').endsWith("bin/custom/shop")
                && firstMember.get("tree_extension_absolute_path").replace('\\', '/').endsWith("bin/custom/deprecated/shopfacades"),
                "tree-extensions absolute paths: " + firstMember);

        // all-routes.csv: one row per route with the start, the route, its end and the depth.
        String allHeader = Files.readAllLines(r.reportDir().resolve("all-routes.csv"), StandardCharsets.UTF_8).get(0);
        check(allHeader.equals("\uFEFF\"extension_no\",\"route_start\",\"route_start_relative_path\",\"route_start_absolute_path\","
                + "\"route_start_selection_status\",\"route\",\"route_end\",\"route_end_relative_path\",\"route_end_absolute_path\","
                + "\"route_end_selection_status\",\"depth\",\"end_reason\""), "all-routes header: " + allHeader);
        check(allRoutes(r).equals(List.of(
                "1|shop (custom)|bin/custom/shop|EXPLICIT|shop (custom) > shopfacades (custom, deprecated) > commerceservices (standard) > core (standard)|core (standard)|bin/platform/ext/core|PLATFORM|3|LEAF",
                "1|shop (custom)|bin/custom/shop|EXPLICIT|shop (custom) > commerceservices (standard) > core (standard)|core (standard)|bin/platform/ext/core|PLATFORM|2|LEAF",
                "1|shop (custom)|bin/custom/shop|EXPLICIT|shop (custom) > ghost|ghost||NOT_FOUND|1|NOT_FOUND")), "all-routes: " + allRoutes(r));
        List<Map<String, String>> allRows = Csv.read(r.reportDir().resolve("all-routes.csv"));
        check(Path.of(allRows.get(0).get("route_start_absolute_path")).equals(Path.of("C:/hybris/bin/custom/shop"))
                && Path.of(allRows.get(0).get("route_end_absolute_path")).equals(Path.of("C:/hybris/bin/platform/ext/core"))
                && allRows.get(2).get("route_end_absolute_path").isEmpty(), "all-routes absolute paths: " + allRows);

        // 2. Scope bin/custom (written without "bin/"), active only: unsel is left out; cycles and the depth limit.
        r = ExtensionDependencyTree.run(new ExtensionDependencyTree.Options(reports, List.of(), Set.of("custom"), true, out));
        Map<String, ExtensionDependencyTree.Target> by = r.targets().stream()
                .collect(Collectors.toMap(ExtensionDependencyTree.Target::name, t -> t));
        check(by.keySet().containsAll(List.of("shop", "shopfacades", "cyc1", "cyc2", "deep0")) && !by.containsKey("unsel")
                && !by.containsKey("core") && !by.containsKey("commerceservices") && r.complete(), "scope custom: " + by.keySet());
        routes = Csv.read(r.reportDir().resolve("dependency-routes.csv"), "extension", "level1", "level30", "depth", "end_reason");
        Map<String, List<String>> byExt = routes.stream().collect(Collectors.groupingBy(m -> m.get("extension"),
                Collectors.mapping(ExtensionDependencyTreeTest::route, Collectors.toList())));
        // The number column matches the numbered lines of the tree and targets.csv.
        Map<String, String> noByExt = new java.util.HashMap<>();
        for (Map<String, String> m : Csv.read(r.reportDir().resolve("dependency-routes.csv"), "extension_no", "extension"))
            noByExt.put(m.get("extension"), m.get("extension_no"));
        for (Map<String, String> m : Csv.read(r.reportDir().resolve("targets.csv"), "extension_no", "extension", "label")) {
            String shown = m.get("label").isEmpty() ? m.get("extension") : m.get("extension") + " (" + m.get("label") + ")";
            check(m.get("extension_no").equals(noByExt.get(shown)), "number of " + shown);
        }
        String treeText = Files.readString(r.reportDir().resolve("dependency-tree.txt"), StandardCharsets.UTF_8);
        check(treeText.contains("\r\n" + noByExt.get("cyc1 (custom)") + ". cyc1 (custom)  "), "tree number of cyc1");
        check(byExt.get("cyc1 (custom)").equals(List.of("cyc1 (custom)>cyc2 (custom)>cyc1 (custom)|2|CYCLE")),
                "cycle: " + byExt.get("cyc1 (custom)"));
        check(allRoutes(r).stream().filter(l -> l.contains("|cyc1 (custom)|bin/custom/cyc1|EXPLICIT|")).map(l -> l.substring(l.indexOf('|') + 1)).toList()
                .equals(List.of("cyc1 (custom)|bin/custom/cyc1|EXPLICIT|cyc1 (custom) > cyc2 (custom) > cyc1 (custom)|cyc1 (custom)|bin/custom/cyc1|EXPLICIT|2|CYCLE")),
                "all-routes cycle");
        check(allRoutes(r).size() == r.routes() && allRoutes(r).stream().anyMatch(l -> l.contains("|deep0 (custom)|")
                && l.endsWith("|deep30 (custom)|bin/custom/deep/deep30|EXPLICIT|30|DEPTH_LIMIT")), "all-routes count and depth limit");
        // The start of a cycle is not in its own list; the list ends at level30, like the tree.
        check(members(r).stream().filter(l -> l.contains("|cyc1 (custom)|bin/custom/cyc1|")).map(l -> l.substring(l.indexOf('|') + 1)).toList()
                .equals(List.of("cyc1 (custom)|bin/custom/cyc1|cyc2 (custom)|EXPLICIT|bin/custom/cyc2|1|cyc1 > cyc2")), "tree-extensions cycle");
        List<String> deep0 = members(r).stream().filter(l -> l.contains("|deep0 (custom)|")).toList();
        check(deep0.size() == 30 && deep0.get(29).contains("|deep30 (custom)|") && deep0.get(29).contains("|30|deep0 > deep1 > "),
                "tree-extensions depth limit: " + deep0);
        // The start extension that appears again at the end of a cycle is not a related one.
        check(related(r).stream().filter(l -> l.startsWith("cyc1 ")).toList().equals(List.of(
                "cyc1 (custom) > cyc2 (custom) > cyc1 (custom)|CYCLE|TRUE|cyc2|bin/custom/cyc2")), "related cycle");
        // related_route: the route cut after related_extension; several rows of one route get longer ones.
        List<Map<String, String>> deep29 = Csv.read(r.reportDir().resolve("route-related-custom.csv")).stream()
                .filter(m -> m.get("extension").equals("deep29 (custom)")).toList();
        check(deep29.stream().map(m -> m.get("route") + "|" + m.get("related_extension") + "|" + m.get("related_route")).toList().equals(List.of(
                "deep29 (custom) > deep30 (custom) > deep31 (custom)|deep30|deep29 (custom) > deep30 (custom)",
                "deep29 (custom) > deep30 (custom) > deep31 (custom)|deep31|deep29 (custom) > deep30 (custom) > deep31 (custom)")),
                "related_route: " + deep29);
        check(Csv.read(r.reportDir().resolve("route-related-custom.csv")).stream().allMatch(m -> m.get("related_extension").isEmpty()
                ? m.get("related_route").isEmpty() : m.get("route").startsWith(m.get("related_route"))), "related_route is the start of route");
        // is-related-to-custom: one value per start extension, TRUE exactly when one of its rows has a related_extension.
        Map<String, Set<String>> values = new java.util.HashMap<>();
        Set<String> withRelated = new java.util.HashSet<>(), starts = new java.util.HashSet<>();
        for (Map<String, String> m : Csv.read(r.reportDir().resolve("route-related-custom.csv"), "extension", ExtensionDependencyTree.IS_RELATED_COLUMN,
                "related_extension")) {
            starts.add(m.get("extension"));
            values.computeIfAbsent(m.get("extension"), k -> new java.util.HashSet<>()).add(m.get(ExtensionDependencyTree.IS_RELATED_COLUMN));
            if (!m.get("related_extension").isEmpty()) withRelated.add(m.get("extension"));
        }
        for (String s : starts)
            check(values.get(s).equals(Set.of(withRelated.contains(s) ? "TRUE" : "FALSE")), "is-related-to of " + s + ": " + values.get(s));
        check(!withRelated.contains("shopfacades (custom, deprecated)") && !withRelated.contains("deep31 (custom)")
                && withRelated.contains("shop (custom)"), "both values are covered: " + withRelated);
        Map<String, String> deep = routes.stream().filter(m -> m.get("extension").equals("deep0 (custom)")).findFirst().orElseThrow();
        check(deep.get("level1").equals("deep1 (custom)") && deep.get("level30").equals("deep30 (custom)") && deep.get("depth").equals("30")
                && deep.get("end_reason").equals("DEPTH_LIMIT"), "depth limit: " + deep);
        check(by.get("deep0").maxDepth() == 30 && by.get("deep0").depthLimitRoutes() == 1 && by.get("deep2").routes() == 1
                && byExt.get("deep2 (custom)").get(0).endsWith("|29|LEAF"), "deep2 reaches deep31 at level 29");
        tree = Files.readString(r.reportDir().resolve("dependency-tree.txt"), StandardCharsets.UTF_8);
        check(tree.lines().filter(l -> l.matches("^\\d+\\. .*")).map(l -> l.substring(0, l.indexOf(". "))).toList()
                .equals(java.util.stream.IntStream.rangeClosed(1, by.size()).mapToObj(String::valueOf).toList()),
                "start extensions numbered 1.." + by.size());
        check(tree.contains("└── cyc1 (custom)  [CYCLE]") && tree.contains("└── deep30 (custom)  [DEPTH_LIMIT]"), "tree markers");

        // 3. Names and scope together: only core (shop is not under bin/platform). No dependencies: one empty route.
        r = ExtensionDependencyTree.run(new ExtensionDependencyTree.Options(reports, List.of("shop", "core"),
                Set.of("bin/platform/"), false, out));
        check(r.targets().size() == 1 && r.targets().get(0).name().equals("core"), "names and scope");
        routes = Csv.read(r.reportDir().resolve("dependency-routes.csv"), "extension", "level1", "level30", "depth", "end_reason");
        check(routes.size() == 1 && routes.get(0).get("level1").isEmpty() && routes.get(0).get("end_reason").equals("LEAF"),
                "no dependencies: " + routes);
        check(related(r).equals(List.of("core (standard)|LEAF|FALSE||")), "no custom extension on the route: " + related(r));
        check(allRoutes(r).equals(List.of("1|core (standard)|bin/platform/ext/core|PLATFORM|core (standard)|core (standard)|bin/platform/ext/core|PLATFORM|0|LEAF")),
                "all-routes without dependencies: " + allRoutes(r));
        check(members(r).isEmpty(), "tree-extensions without dependencies: " + members(r));
        check(Csv.read(r.reportDir().resolve("route-related-custom.csv"), "selection_status").get(0).get("selection_status")
                .equals("PLATFORM"), "selection_status of the start extension");
        Map<String, String> end = Csv.read(r.reportDir().resolve("route-ends.csv"), "route", "route_end").get(0);
        end.putAll(Csv.read(r.reportDir().resolve("route-ends.csv"), "route_end_relative_path").get(0));
        check(end.get("route").equals("core (standard)") && end.get("route_end").equals("core (standard)")
                && end.get("route_end_relative_path").equals("bin/platform/ext/core"),
                "route-ends without dependencies: " + end);
        Map<String, String> summary = Csv.read(r.reportDir().resolve("summary.csv"), "metric", "value").stream()
                .filter(m -> !m.get("metric").equals("warning")).collect(Collectors.toMap(m -> m.get("metric"), m -> m.get("value")));
        check(summary.get("routes").equals("1") && summary.get("condition_scopes").equals("bin/platform"), "summary: " + summary);

        // Labels from the absolute path (Windows separators, case, neither custom nor standard).
        check(new ExtensionDependencyTree.Extension("a", "", "", "C:\\Hybris\\BIN\\platform\\ext\\a").label().equals("standard")
                && new ExtensionDependencyTree.Extension("b", "", "", "D:/old/Deprecated/b").display().equals("b (deprecated)")
                && new ExtensionDependencyTree.Extension("c", "", "", "D:/other/c").display().equals("c")
                && new ExtensionDependencyTree.Extension("d", "", "", "").display().equals("d"), "labels");
        Map<String, String> targetRow = Csv.read(r.reportDir().resolve("targets.csv"), "extension", "label").get(0);
        check(targetRow.get("label").equals("standard"), "targets label: " + targetRow);

        try {
            new ExtensionDependencyTree.Options(reports, List.of(), Set.of("bin/ext"), false, out);
            check(false, "unknown scope must fail");
        } catch (IllegalArgumentException e) {
            check(e.getMessage().contains("bin/ext"), "scope message");
        }
        System.out.println("PASS: latest report, names, scopes (bin/custom, bin/platform, names and scopes together),"
                + " active only, tree text, one row per route (LEAF, NOT_FOUND, CYCLE, DEPTH_LIMIT at 30 levels),"
                + " duplicate edges, extension without dependencies, paths, header, summary. Fixtures: " + root);
    }

    private static List<String> members(ExtensionDependencyTree.Result r) throws Exception {
        List<String> columns = List.of("extension_no", "extension", "relative_path", "tree_extension", "selection_status",
                "tree_extension_relative_path", "min_depth", "shortest_route");
        return Csv.read(r.reportDir().resolve("tree-extensions.csv")).stream()
                .map(m -> columns.stream().map(m::get).collect(Collectors.joining("|"))).toList();
    }

    private static List<String> allRoutes(ExtensionDependencyTree.Result r) throws Exception {
        List<String> columns = List.of("extension_no", "route_start", "route_start_relative_path", "route_start_selection_status",
                "route", "route_end", "route_end_relative_path", "route_end_selection_status", "depth", "end_reason");
        return Csv.read(r.reportDir().resolve("all-routes.csv")).stream()
                .map(m -> columns.stream().map(m::get).collect(Collectors.joining("|"))).toList();
    }

    private static List<String> related(ExtensionDependencyTree.Result r) throws Exception {
        return Csv.read(r.reportDir().resolve("route-related-custom.csv"), "route", "end_reason", ExtensionDependencyTree.IS_RELATED_COLUMN, "related_extension",
                "related_extension_relative_path").stream().map(m -> m.get("route") + "|" + m.get("end_reason") + "|"
                + m.get(ExtensionDependencyTree.IS_RELATED_COLUMN) + "|" + m.get("related_extension") + "|" + m.get("related_extension_relative_path")).toList();
    }

    private static String route(Map<String, String> m) {
        StringBuilder s = new StringBuilder(m.get("extension"));
        for (int i = 1; i <= ExtensionDependencyTree.MAX_LEVELS; i++) {
            String v = m.getOrDefault("level" + i, "");
            if (!v.isEmpty()) s.append('>').append(v);
        }
        return s + "|" + m.get("depth") + "|" + m.get("end_reason");
    }

    private static List<String> header() {
        return List.of("extension", "selection_status", "reason", "selected_by", "relative_dir", "xml_path");
    }

    private static List<String> ext(String name, String status, String dir) {
        return List.of(name, status, "", "", dir, "C:/hybris/" + dir + "/extensioninfo.xml");
    }

    private static List<String> depHeader() {
        return List.of("source_extension", "source_relative_dir", "source_selection_status", "dependency_extension",
                "dependency_relative_dir", "status", "cycle_group");
    }

    private static List<String> dep(String source, String target, String status) {
        return List.of(source, "", "", target, "", status, "0");
    }

    private static void write(Path file, List<List<String>> rows) throws Exception {
        Files.createDirectories(file.getParent());
        StringBuilder sb = new StringBuilder("\uFEFF");
        for (List<String> row : rows) {
            for (int i = 0; i < row.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append('"').append(row.get(i).replace("\"", "\"\"")).append('"');
            }
            sb.append("\r\n");
        }
        Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
