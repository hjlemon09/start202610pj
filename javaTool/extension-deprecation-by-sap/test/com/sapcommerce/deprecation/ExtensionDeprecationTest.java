package com.sapcommerce.deprecation;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Plain-Java test (no JUnit): writes fake route-ends.csv / dependency-routes.csv files and a deprecation list, then
 * checks the reports.
 */
public final class ExtensionDeprecationTest {
    private ExtensionDeprecationTest() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("extension-deprecation-test-");
        Path reports = root.resolve("extension-dependency-tree-analyzer/reports");
        Files.createDirectories(reports.resolve("20250101_000000_1"));
        Files.writeString(reports.resolve("20250101_000000_1/dependency-routes.csv"),
                "\uFEFF\"extension_no\",\"extension\",\"level1\",\"depth\",\"end_reason\"\r\n\"1\",\"old (custom)\",\"\",\"0\",\"LEAF\"\r\n",
                StandardCharsets.UTF_8);
        Path latest = reports.resolve("20261218_100000_2");
        Files.createDirectories(latest);
        List<String> header = new ArrayList<>(List.of("extension_no", "extension", "relative_path", "absolute_path"));
        for (int i = 1; i <= 30; i++) header.add("level" + i);
        header.addAll(List.of("depth", "end_reason"));
        StringBuilder routes = new StringBuilder("\uFEFF").append(line(header));
        routes.append(line(route("1", "shop (custom)", "LEAF", "shopfacades (custom, deprecated)", "commerceservices (standard)", "core (standard)")));
        routes.append(line(route("1", "shop (custom)", "NOT_FOUND", "ghost")));
        routes.append(line(route("1", "shop (custom)", "LEAF", "commerceservices (standard)", "core (standard)")));
        routes.append(line(route("2", "lonely (custom)", "LEAF")));
        routes.append(line(route("3", "b2bext (standard, deprecated)", "LEAF", "b2bcommerce (standard)")));
        Files.writeString(latest.resolve("dependency-routes.csv"), routes.toString(), StandardCharsets.UTF_8);
        Files.writeString(latest.resolve("summary.csv"), "\uFEFF\"metric\",\"value\"\r\n\"inputs_complete\",\"true\"\r\n"
                + "\"routes_DEPTH_LIMIT\",\"0\"\r\n", StandardCharsets.UTF_8);
        // Newest result: route-ends.csv (same routes) is read; its dependency-routes.csv is wrong on purpose and must
        // not be read.
        Path newest = reports.resolve("20261218_110000_3");
        Files.createDirectories(newest);
        StringBuilder ends = new StringBuilder("\uFEFF").append(line(List.of("extension_no", "extension", "route", "route_end", "end_reason")));
        ends.append(line(List.of("1", "shop (custom)", "shop (custom) > shopfacades (custom, deprecated) > commerceservices (standard) > core (standard)", "core (standard)", "LEAF")));
        ends.append(line(List.of("1", "shop (custom)", "shop (custom) > ghost", "ghost", "NOT_FOUND")));
        ends.append(line(List.of("1", "shop (custom)", "shop (custom) > commerceservices (standard) > core (standard)", "core (standard)", "LEAF")));
        ends.append(line(List.of("2", "lonely (custom)", "lonely (custom)", "lonely (custom)", "LEAF")));
        ends.append(line(List.of("3", "b2bext (standard, deprecated)", "b2bext (standard, deprecated) > b2bcommerce (standard)", "b2bcommerce (standard)", "LEAF")));
        Files.writeString(newest.resolve("route-ends.csv"), ends.toString(), StandardCharsets.UTF_8);
        Files.writeString(newest.resolve("dependency-routes.csv"), "\uFEFF" + line(header)
                + line(route("1", "wrong (custom)", "LEAF")), StandardCharsets.UTF_8);

        // Deprecation list as Excel saves it: MS932, no BOM, unquoted fields, other column order, an extra column.
        Path input = root.resolve("input");
        Files.createDirectories(input);
        String list = String.join("\r\n",
                "Module,Deprecated Component , Planned deletion,Announced deprecation with,Reason for deprecation,Mitigation plan,Note",
                "Commerce,commerceservices,2211.40,2211.20,\"replaced, see \"\"new\"\"\",use X,n1",
                "Core,Ghost,2211.40,2211.20,unused,remove,n2",
                "Core,somethingelse,2211.40,2211.20,other,none,n3",
                ",,,,,,",
                "B2B,b2bcommerce,2211.50,2211.30,\u65E7\u6A5F\u80FD,\u79FB\u884C,n4",
                "Commerce,commerceservices,2211.60,2211.40,second row,use Y,n5",
                "");
        Files.write(input.resolve("deprecations.csv"), list.getBytes(Csv.MS932));
        Path out = root.resolve("out");

        // extension-analyzer: ghost is not in it.
        Path activation = root.resolve("extension-analyzer/reports");
        Path act = activation.resolve("20261218_090000_1");
        Files.createDirectories(act);
        Files.writeString(act.resolve("extension-activation.csv"), "\uFEFF" + line(List.of("extension", "selection_status", "reason", "relative_dir", "xml_path"))
                + line(List.of("shop", "EXPLICIT", "", "bin/custom/shop", "C:/h/bin/custom/shop/extensioninfo.xml")) + line(List.of("CommerceServices", "DEPENDENCY", "", "bin\\modules\\cs", "C:/h/bin/modules/cs/extensioninfo.xml"))
                + line(List.of("b2bcommerce", "NOT_SELECTED", "")) + line(List.of("core", "UNKNOWN", ""))
                + line(List.of("lonely", "NOT_SELECTED", "")) + line(List.of("a", "AUTOLOAD", "")) + line(List.of("p", "PLATFORM", "")), StandardCharsets.UTF_8);
        Files.writeString(act.resolve("summary.csv"), line(List.of("metric", "value")) + line(List.of("scan_complete", "true")));
        Files.writeString(newest.resolve("summary.csv"), line(List.of("metric", "value"))
                + line(List.of("extension_activation_csv", act.resolve("extension-activation.csv").toString())));

        // 1. No names: every start extension of the latest report (route-ends.csv).
        ExtensionDeprecation.Result r = ExtensionDeprecation.run(new ExtensionDeprecation.Options(input, reports, activation, List.of(), out));
        check(r.routesCsv().equals(newest.resolve("route-ends.csv").toAbsolutePath().normalize()), "latest report " + r.routesCsv());
        check(r.warnings().stream().noneMatch(w -> w.contains("older")), "no fallback warning " + r.warnings());
        check(r.inputCharset().name().equals("windows-31j"), "charset " + r.inputCharset());
        check(r.inputRows() == 5 && r.complete(), "rows " + r.inputRows());
        check(r.targets().stream().map(ExtensionDeprecation.Target::name).toList().equals(List.of("shop", "lonely", "b2bext")),
                "targets " + r.targets());
        String head = "\uFEFF\"Investigation target extension\",\"in_route\",\"route\",\"depth\",\"Deprecated Component Type\",\"extension_status\",\"Deprecated Component\",\"Module\",\"Announced deprecation with\","
                + "\"Planned deletion\",\"Reason for deprecation\",\"Reason for deprecation (ja)\",\"Mitigation plan\",\"Mitigation plan (ja)\"\r\n";
        String shop = Files.readString(r.reportDir().resolve("shop.csv"), StandardCharsets.UTF_8);
        check(shop.equals(head + rows("shop", "shop > commerceservices", "shop > ghost", "")), "shop:\n" + shop);
        String lonely = Files.readString(r.reportDir().resolve("lonely.csv"), StandardCharsets.UTF_8);
        check(lonely.equals(head + rows("lonely", "", "", "")), "lonely: nothing on its route\n" + lonely);
        String b2b = Files.readString(r.reportDir().resolve("b2bext.csv"), StandardCharsets.UTF_8);
        check(b2b.equals(head + rows("b2bext", "", "", "b2bext > b2bcommerce")), "b2bext:\n" + b2b);
        check(r.activationCsv().equals(act.resolve("extension-activation.csv").toAbsolutePath().normalize()), "activation " + r.activationCsv());
        check(r.warnings().stream().noneMatch(w -> w.contains("another extension-analyzer") || w.contains("scan_complete")),
                "activation warnings " + r.warnings());
        // agg_extension_result.csv: the rows of every target's report in one file, in the order of the targets, with the
        // folder and the state of the target after its name (b2bext is not in extension-activation.csv).
        String agg = Files.readString(r.reportDir().resolve("agg_extension_result.csv"), StandardCharsets.UTF_8);
        check(agg.equals(withTargetInfo(head, "Investigation target extension", "investigation_target_relative_path",
                "investigation_target_absolute_path", "investigation_target_extension_status")
                + withTargetInfo(shop.substring(head.length()), "shop", "bin/custom/shop", Path.of("C:/h/bin/custom/shop").toString(), "ACTIVE (EXPLICIT)")
                + withTargetInfo(lonely.substring(head.length()), "lonely", "", "", "INACTIVE")
                + withTargetInfo(b2b.substring(head.length()), "b2bext", "", "", "NOT_FOUND")), "agg_extension_result:\n" + agg);
        check(!Files.exists(r.reportDir().resolve("agg_result.csv")), "no agg_result.csv");
        // No row of another type: agg_other_reason.csv has only its header.
        String otherHead = "\uFEFF\"Deprecated Component Type\"," + head.substring(head.indexOf("\"Deprecated Component\""));
        check(Files.readString(r.reportDir().resolve("agg_other_reason.csv"), StandardCharsets.UTF_8).equals(otherHead)
                && r.otherRows() == 0, "empty agg_other_reason.csv");
        String targets = Files.readString(r.reportDir().resolve("targets.csv"), StandardCharsets.UTF_8);
        check(targets.contains("\"shop\",\"FOUND\",\"4\",\"3\",\"commerceservices;Ghost\",\"shop.csv\""), "targets.csv:\n" + targets);

        // all_routes.csv: every route to its end; core, lonely, b2bext and b2bcommerce have no folder here,
        // lonely is not selected, and b2bext is not in extension-activation.csv.
        String shopDir = Path.of("C:/h/bin/custom/shop").toString();
        String allRoutes = "\uFEFF" + line(List.of("route_start", "route_start_relative_path", "route_start_absolute_path",
                "route_start_selection_status", "route_end", "route_end_relative_path", "route_end_absolute_path", "route", "is_active_route", "is_deprecated_in_route",
                "deprecated_extensions", "deprecated_depths", "route_brokable_connections"))
                + line(List.of("shop", "bin/custom/shop", shopDir, "EXPLICIT", "core", "", "", "shop > shopfacades > commerceservices > core", "TRUE", "TRUE", "commerceservices", "2", "core"))
                + line(List.of("shop", "bin/custom/shop", shopDir, "EXPLICIT", "ghost", "", "", "shop > ghost", "TRUE", "TRUE", "ghost", "1", ""))
                + line(List.of("shop", "bin/custom/shop", shopDir, "EXPLICIT", "core", "", "", "shop > commerceservices > core", "TRUE", "TRUE", "commerceservices", "1", "core"))
                + line(List.of("lonely", "", "", "NOT_SELECTED", "lonely", "", "", "lonely", "FALSE", "FALSE", "", "", ""))
                + line(List.of("b2bext", "", "", "NOT_FOUND", "b2bcommerce", "", "", "b2bext > b2bcommerce", "TRUE", "TRUE", "b2bcommerce", "1", ""));
        String written = Files.readString(r.reportDir().resolve("all_routes.csv"), StandardCharsets.UTF_8);
        check(written.equals(allRoutes), "all_routes:\n" + written);
        check(r.routeCounts().equals(new ExtensionDeprecation.RouteCounts(5, 4, 4, 4, 2, 3)), "counts " + r.routeCounts());
        check(r.warnings().stream().anyMatch(w -> w.contains("is_active_route=TRUE") && w.endsWith("[b2bext]")), "undecided " + r.warnings());
        check(ExtensionDeprecation.readInstalled(act.resolve("extension-activation.csv")).get("commerceservices")
                .equals(new ExtensionDeprecation.Installed("bin/modules/cs", Path.of("C:/h/bin/modules/cs").toString(), "DEPENDENCY")), "folder");
        allRoutes(root, act);

        // 1b. A result folder without route-ends.csv (older version): dependency-routes.csv gives the same reports.
        ExtensionDeprecation.Result old = ExtensionDeprecation.run(new ExtensionDeprecation.Options(input, latest, activation, List.of(), out));
        check(old.routesCsv().getFileName().toString().equals("dependency-routes.csv")
                && old.warnings().stream().anyMatch(w -> w.contains("has no route-ends.csv")), "fallback " + old.warnings());
        for (String f : List.of("shop.csv", "lonely.csv", "b2bext.csv", "targets.csv", "all_routes.csv"))
            check(Files.readString(old.reportDir().resolve(f), StandardCharsets.UTF_8)
                    .equals(Files.readString(r.reportDir().resolve(f), StandardCharsets.UTF_8)), "same " + f);

        // 2. Names: the target itself matches; a name that is not in the report is compared by itself.
        r = ExtensionDeprecation.run(new ExtensionDeprecation.Options(input.resolve("deprecations.csv"),
                newest.resolve("route-ends.csv"), activation, List.of("COMMERCESERVICES", "Shop", "ghost"), out));
        check(!r.complete(), "not complete");
        check(Files.readString(r.reportDir().resolve("all_routes.csv"), StandardCharsets.UTF_8).equals(allRoutes),
                "all_routes.csv does not depend on the names");
        check(r.targets().get(0).status().equals("NOT_IN_REPORT") && r.targets().get(0).matchedRows() == 2,
                "commerceservices " + r.targets().get(0));
        check(r.targets().get(1).name().equals("shop") && r.targets().get(1).matchedRows() == 3, "shop " + r.targets().get(1));
        check(Files.readString(r.reportDir().resolve("ghost.csv"), StandardCharsets.UTF_8).contains("\"ghost\",\"TRUE\",\"ghost\",\"0\",\"EXTENSION\",\"NOT_FOUND\",\"Ghost\""), "ghost");

        // 2b. "(legacy)" after the name is ignored when comparing, but written as it is; other labels still differ.
        Path legacy = root.resolve("legacy.csv");
        Files.writeString(legacy, String.join("\r\n",
                "Deprecated Component,Module,Announced deprecation with,Planned deletion,Reason for deprecation,Mitigation plan",
                "core (legacy),base-commerce,2211-jdk21.18,TBD,The extension might NO longer\u00A0be  supported.,Please use POST /{baseSiteId}/x/{userId} instead.",
                "commerceservices (other),x,1,2,r,m",
                "GET /core,x,1,2,r,m", ""));
        r = ExtensionDeprecation.run(new ExtensionDeprecation.Options(legacy, newest, act, List.of("shop", "lonely", "agg_other_reason"), out));
        String legacyShop = Files.readString(r.reportDir().resolve("shop.csv"), StandardCharsets.UTF_8);
        String[] legacyRows = legacyShop.substring(head.length()).split("\r\n");
        check(legacyRows.length == 2 && legacyRows[0].equals("\"shop\",\"TRUE\",\"shop > commerceservices > core\",\"2\",\"EXTENSION\",\"UNKNOWN\",\"core (legacy)\","
                + "\"base-commerce\",\"2211-jdk21.18\",\"TBD\",\"The extension might NO longer\u00A0be  supported.\",\""
                + JapaneseTranslations.REASONS.get(5).japanese() + "\",\"Please use POST /{baseSiteId}/x/{userId} instead.\",\""
                + JapaneseTranslations.USE_ENDPOINT.formatted("POST /{baseSiteId}/x/{userId}") + "\""), "legacy:\n" + legacyShop);
        check(legacyRows[1].startsWith("\"shop\",\"FALSE\",\"\",\"\",\"EXTENSION\",\"NOT_FOUND\",\"commerceservices (other)\""), "other label " + legacyRows[1]);
        // The API endpoint is in no target report, and only once in agg_other_reason.csv although there are 3 targets.
        for (String f : List.of("shop.csv", "lonely.csv", "_agg_other_reason.csv", "agg_extension_result.csv"))
            check(!Files.readString(r.reportDir().resolve(f), StandardCharsets.UTF_8).contains("API_ENDPOINT"), "no endpoint in " + f);
        String other = Files.readString(r.reportDir().resolve("agg_other_reason.csv"), StandardCharsets.UTF_8);
        check(other.equals(otherHead + line(List.of("API_ENDPOINT", "GET /core", "x", "1", "2", "r", "(\u672A\u7FFB\u8A33)", "m",
                "(\u672A\u7FFB\u8A33)"))) && r.otherRows() == 1 && r.inputRows() == 3, "agg_other_reason:\n" + other);
        check(r.targets().get(0).matchedRows() == 1 && r.targets().get(0).matchedComponents().equals(List.of("core (legacy)")),
                "only in_route rows are counted " + r.targets());

        // 2c. selection_status -> extension_status; another or an incomplete extension-analyzer result is warned about.
        java.util.Map<String, String> statuses = ExtensionDeprecation.readStatuses(act.resolve("extension-activation.csv"));
        check(statuses.equals(java.util.Map.of("shop", "ACTIVE (EXPLICIT)", "commerceservices", "ACTIVE (DEPENDENCY)", "b2bcommerce", "INACTIVE", "lonely", "INACTIVE",
                "core", "UNKNOWN", "a", "ACTIVE (AUTOLOAD)", "p", "ACTIVE (PLATFORM)")), "statuses " + statuses);
        Path act2 = root.resolve("act2");
        Files.createDirectories(act2);
        Files.copy(act.resolve("extension-activation.csv"), act2.resolve("extension-activation.csv"));
        Files.writeString(act2.resolve("summary.csv"), line(List.of("metric", "value")) + line(List.of("scan_complete", "false")));
        r = ExtensionDeprecation.run(new ExtensionDeprecation.Options(legacy, newest, act2, List.of("shop"), out));
        check(r.warnings().stream().anyMatch(w -> w.contains("another extension-analyzer"))
                && r.warnings().stream().anyMatch(w -> w.contains("scan_complete=false")), "warnings " + r.warnings());
        expectFailure(() -> ExtensionDeprecation.run(new ExtensionDeprecation.Options(legacy, newest, root.resolve("none"), List.of(), out)),
                "extension-activation.csv not found");

        // 3. Errors: two CSVs in the input folder, a missing column.
        Files.writeString(input.resolve("other.csv"), "Deprecated Component,Module\r\nx,y\r\n");
        expectFailure(() -> ExtensionDeprecation.run(new ExtensionDeprecation.Options(input, latest, activation, List.of(), out)), "2 CSV files");
        expectFailure(() -> ExtensionDeprecation.run(new ExtensionDeprecation.Options(input.resolve("other.csv"), latest, activation, List.of(), out)),
                "missing");

        check(ExtensionDeprecation.name("oldaddon (standard, deprecated)").equals("oldaddon"), "label");
        for (String c : List.of("GET /{baseSiteId}/vouchers/{code}", " delete  /{baseSiteId}/users/{userId}/mobilenumber ",
                "PATCH /{baseSiteId}/users/{userId}/carts/{cartId}/save"))
            check(ExtensionDeprecation.componentType(c).equals("API_ENDPOINT"), "endpoint " + c);
        for (String c : List.of("addonsupport", "promotions (legacy)", "getextension", "y2ysync"))
            check(ExtensionDeprecation.componentType(c).equals("EXTENSION"), "extension " + c);
        translations();
        System.out.println("OK");
    }

    /**
     * all_routes.csv: several deprecated extensions on a route, a deprecated start (depth 0, always FALSE), cycles, and
     * routes without any. Its (start, deprecated extension) pairs are the in_route = TRUE pairs of
     * agg_extension_result.csv, without the targets that are deprecated themselves.
     */
    private static void allRoutes(Path root, Path act) throws Exception {
        Path csv = root.resolve("cycle/route-ends.csv");
        Files.createDirectories(csv.getParent());
        StringBuilder routes = new StringBuilder(line(List.of("extension", "route")));
        for (String route : List.of("s > d1 > x > d2", "s > d1 > x > y", "s > d1 > z", "s > d1 > d2 > y", "s > d1 > d2", "s > x > d1 > y > x", "s > d1 > y > s", "s > d2", "d1 > x > d2", "d1 > x > d1", "d1 > x", "s2 > d2", "free > x"))
            routes.append(line(List.of(route.split(" > ")[0] + " (custom)", route.replace("x", "x (standard)"))));
        Files.writeString(csv, routes.toString(), StandardCharsets.UTF_8);
        Path list = root.resolve("d.csv");
        Files.writeString(list, String.join(",", ExtensionDeprecation.INPUT_COLUMNS) + "\r\nD1 (legacy),,,,,\r\nd2,,,,,\r\nd2,,,,,\r\nunused,,,,,\r\n");
        ExtensionDeprecation.Result r = ExtensionDeprecation.run(new ExtensionDeprecation.Options(list, csv, act,
                List.of(), root.resolve("out")));
        List<String> found = new ArrayList<>();
        java.util.Set<String> pairs = new java.util.TreeSet<>(), inRoute = new java.util.TreeSet<>();
        try (Csv.Reader in = Csv.open(r.reportDir().resolve("all_routes.csv"))) {
            in.next();
            for (List<String> row; (row = in.next()) != null; ) {
                found.add(row.get(7) + "|" + row.get(9) + "|" + row.get(10) + "|" + row.get(11) + "|" + row.get(12));
                if (row.get(9).equals("TRUE")) for (String d : row.get(10).split(";")) pairs.add(row.get(0) + "/" + d);
            }
        }
        check(found.equals(List.of("s > d1 > x > d2|TRUE|d1;d2|1;3|x", "s > d1 > x > y|TRUE|d1|1|x;y", "s > d1 > z|TRUE|d1|1|z",
                "s > d1 > d2 > y|TRUE|d1;d2|1;2|y", "s > d1 > d2|TRUE|d1;d2|1;2|", "s > x > d1 > y > x|TRUE|d1|2|y", "s > d1 > y > s|TRUE|d1|1|y",
                "s > d2|TRUE|d2|1|", "d1 > x > d2|FALSE|d1;d2|0;2|", "d1 > x > d1|FALSE|d1|0|", "d1 > x|FALSE|d1|0|", "s2 > d2|TRUE|d2|1|",
                "free > x|FALSE|||")), "routes " + found);
        try (Csv.Reader in = Csv.open(r.reportDir().resolve("agg_extension_result.csv"))) {
            in.next();
            for (List<String> row; (row = in.next()) != null; )
                if (row.get(4).equals("TRUE") && !row.get(0).equals("d1")) inRoute.add(row.get(0) + "/" + row.get(9).toLowerCase().replace(" (legacy)", ""));
        }
        check(r.routeCounts().deprecatedRoutes() == 9 && r.routeCounts().affectedStarts() == 2
                && r.routeCounts().deprecatedExtensions() == 2, "affected counts " + r.routeCounts());
        check(pairs.equals(inRoute), "pairs " + pairs + " in_route " + inRoute);
    }

    /** Japanese translation blocks: each is found by its own keywords and length, and is in the team document. */
    private static void translations() throws Exception {
        String doc = Files.readString(Path.of("teamShare/deprecation_status_ja.md"), StandardCharsets.UTF_8);
        for (JapaneseTranslations.Block b : JapaneseTranslations.REASONS) {
            check(JapaneseTranslations.reason(sample(b, 0)).equals(b.japanese()), b.id());
            check(JapaneseTranslations.reason(sample(b, 50)).equals(JapaneseTranslations.UNTRANSLATED), b.id() + " changed text");
            check(doc.contains(b.japanese()), b.id() + " differs from teamShare/deprecation_status_ja.md");
        }
        for (JapaneseTranslations.Block b : JapaneseTranslations.PLANS) {
            check(JapaneseTranslations.plan(sample(b, 0)).equals(b.japanese()), b.id());
            check(JapaneseTranslations.plan(sample(b, 50)).equals(JapaneseTranslations.UNTRANSLATED), b.id() + " changed text");
            check(doc.contains(b.japanese()), b.id() + " differs from teamShare/deprecation_status_ja.md");
        }
        check(JapaneseTranslations.reason(" ").isEmpty() && JapaneseTranslations.plan("").isEmpty(), "empty text");
    }

    /** The keywords of the block, filled up to its length + extra. */
    private static String sample(JapaneseTranslations.Block b, int extra) {
        String text = String.join(" ", b.keywords());
        return text + " " + "x".repeat(b.length() + extra - JapaneseTranslations.length(text));
    }

    /** Expected rows of a target for the 5 rows of the test list; an empty route means that it is not on a route. */
    private static String rows(String target, String commerceservices, String ghost, String b2bcommerce) {
        return row(target, commerceservices, "ACTIVE (DEPENDENCY)", "commerceservices", "Commerce", "2211.20", "2211.40", "replaced, see \"new\"", "use X")
                + row(target, ghost, "NOT_FOUND", "Ghost", "Core", "2211.20", "2211.40", "unused", "remove")
                + row(target, "", "NOT_FOUND", "somethingelse", "Core", "2211.20", "2211.40", "other", "none")
                + row(target, b2bcommerce, "INACTIVE", "b2bcommerce", "B2B", "2211.30", "2211.50", "\u65E7\u6A5F\u80FD", "\u79FB\u884C")
                + row(target, commerceservices, "ACTIVE (DEPENDENCY)", "commerceservices", "Commerce", "2211.40", "2211.60", "second row", "use Y");
    }

    /** The lines of a target's report with three more values after the first one, as in agg_extension_result.csv. */
    private static String withTargetInfo(String lines, String target, String relativePath, String absolutePath, String status) {
        String first = "\"" + target + "\",";
        String added = line(List.of(target, relativePath, absolutePath, status)).stripTrailing() + ",";
        return lines.startsWith("\uFEFF") ? "\uFEFF" + lines.substring(1).replace(first, added)
                : lines.lines().map(l -> added + l.substring(first.length()) + "\r\n").collect(java.util.stream.Collectors.joining());
    }

    private static String row(String target, String route, String status, String component, String module, String announced,
                              String deletion, String reason, String plan) {
        String untranslated = "(\u672A\u7FFB\u8A33)";
        return line(List.of(target, route.isEmpty() ? "FALSE" : "TRUE", route, route.isEmpty() ? "" : "1", "EXTENSION", status,
                component, module, announced, deletion, reason, untranslated, plan, untranslated));
    }

    private interface Action {
        void run() throws Exception;
    }

    private static void expectFailure(Action action, String text) {
        try {
            action.run();
        } catch (Exception e) {
            check(e.getMessage().contains(text), "message: " + e.getMessage());
            return;
        }
        throw new AssertionError("no failure: " + text);
    }

    private static List<String> route(String no, String extension, String endReason, String... levels) {
        List<String> row = new ArrayList<>(List.of(no, extension, "bin/x", "C:/x"));
        for (int i = 0; i < 30; i++) row.add(i < levels.length ? levels[i] : "");
        row.add(String.valueOf(levels.length));
        row.add(endReason);
        return row;
    }

    private static String line(List<String> values) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (i != 0) b.append(',');
            b.append('"').append(values.get(i).replace("\"", "\"\"")).append('"');
        }
        return b.append("\r\n").toString();
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
