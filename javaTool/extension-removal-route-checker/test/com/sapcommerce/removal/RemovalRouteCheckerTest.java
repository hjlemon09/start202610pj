package com.sapcommerce.removal;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Plain-Java test (no JUnit): a fake dependency-routes.csv and removal lists. */
public final class RemovalRouteCheckerTest {
    private RemovalRouteCheckerTest() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("removal-route-test-");
        Path reports = root.resolve("extension-dependency-tree-analyzer/reports");
        writeRoutes(reports.resolve("20250101_000000_1"), List.of(route("old", "LEAF")), "true");
        Path latest = reports.resolve("20261217_120000_2");
        List<String> deep = new ArrayList<>();
        deep.add("deep0");
        for (int i = 1; i <= 30; i++) deep.add("deep" + i);
        deep.add("DEPTH_LIMIT");
        writeRoutes(latest, List.of(
                route("shop", "shopfacades", "commerceservices", "core", "LEAF"),
                route("shop", "commerceservices", "core", "LEAF"),
                route("shop", "ghost", "NOT_FOUND"),
                route("oldaddon", "LEAF"),
                route(deep.toArray(String[]::new)),
                route("mstore (custom)", "acceleratorstorefrontcommons (standard, deprecated)", "commerceservices (standard)",
                        "core (standard)", "LEAF")), "true");
        Path out = root.resolve("out");

        // 1. UTF-8 list with a header: the name column matched case-insensitively, other columns kept.
        Path list = root.resolve("removal.csv");
        Files.writeString(list, "\uFEFFExtension,Removal Date,Replacement\r\n"
                + "AcceleratorStorefrontCommons,2028-05,Composable Storefront\r\n"
                + "oldaddon,2027-11,\r\n"
                + "neverused,2028-05,\r\n"
                + "\r\n"
                + "oldaddon,2027-11,\r\n", StandardCharsets.UTF_8);
        RemovalRouteChecker.Result r = RemovalRouteChecker.run(new RemovalRouteChecker.Options(list, "extension", true,
                reports, out));
        check(r.routesCsv().getParent().equals(latest.toAbsolutePath().normalize()), "latest routes");
        check(r.removals().size() == 3 && r.removalEncoding().equals("UTF-8")
                && r.warnings().stream().anyMatch(w -> w.contains("more than once")), "list: " + r.removals());
        check(r.routes() == 6 && r.warningRoutes() == 2 && r.complete(), "counts: " + r.routes() + " " + r.warningRoutes());
        check(r.warnings().stream().anyMatch(w -> w.startsWith("1 route(s) end at the level limit")), "depth limit warning");

        List<Map<String, String>> rows = Csv.read(r.reportDir().resolve("route-removal-check.csv"), "extension", "level1",
                "level30", "depth", "end_reason", "removal_warning", "removal_extensions", "removal_positions",
                "first_removal_level");
        List<String> marks = rows.stream().map(m -> m.get("extension") + "|" + m.get("removal_warning") + "|"
                + m.get("removal_positions") + "|" + m.get("first_removal_level")).toList();
        check(marks.equals(List.of("shop|||", "shop|||", "shop|||", "oldaddon|Removal Warning|extension:oldaddon|0",
                "deep0|||", "mstore (custom)|Removal Warning|level1:acceleratorstorefrontcommons (standard, deprecated)|1")),
                "marks: " + marks);
        check(rows.get(4).get("level30").equals("deep30") && rows.get(4).get("end_reason").equals("DEPTH_LIMIT"),
                "original columns kept");
        String header = Files.readString(r.reportDir().resolve("route-removal-check.csv"), StandardCharsets.UTF_8).lines()
                .findFirst().orElseThrow();
        check(header.startsWith("\uFEFF\"extension_no\",\"extension\",\"relative_path\",\"absolute_path\",\"level1\"")
                && header.endsWith("\"end_reason\",\"removal_warning\",\"removal_extensions\",\"removal_positions\","
                        + "\"first_removal_level\""), "header: " + header);

        Map<String, Map<String, String>> starts = byKey(Csv.read(r.reportDir().resolve("extension-removal-summary.csv"),
                "extension", "removal_warning", "start_is_removal_extension", "route_count", "warning_route_count",
                "removal_extensions", "depth_limit_routes_without_warning"), "extension");
        check(starts.get("shop").get("extension_no").equals("1") && starts.get("mstore (custom)").get("extension_no").equals("4"),
                "extension_no: " + starts.get("mstore (custom)"));
        check(starts.get("shop").get("removal_warning").isEmpty() && starts.get("shop").get("route_count").equals("3"), "shop");
        check(starts.get("mstore (custom)").get("removal_warning").equals("Removal Warning")
                && starts.get("mstore (custom)").get("removal_extensions").equals("acceleratorstorefrontcommons (standard, deprecated)"),
                "mstore: " + starts.get("mstore (custom)"));
        check(starts.get("oldaddon").get("start_is_removal_extension").equals("true"), "start itself");
        check(starts.get("deep0").get("depth_limit_routes_without_warning").equals("1"), "deep0");

        Map<String, Map<String, String>> removals = byKey(Csv.read(r.reportDir().resolve("removal-extensions.csv"),
                "removal_extension", "removal_info", "in_routes", "route_count", "is_start_extension", "min_level",
                "dependent_start_extensions", "extension_no", "dependent_start_extension_nos"), "removal_extension");
        Map<String, String> asc = removals.get("AcceleratorStorefrontCommons");
        check(asc.get("in_routes").equals("true") && asc.get("min_level").equals("1")
                && asc.get("dependent_start_extensions").equals("mstore (custom)")
                && asc.get("removal_info").equals("Removal Date=2028-05; Replacement=Composable Storefront"), "asc: " + asc);
        check(asc.get("extension_no").isEmpty() && asc.get("dependent_start_extension_nos").equals("4"), "asc numbers: " + asc);
        check(removals.get("oldaddon").get("extension_no").equals("2"), "oldaddon number: " + removals.get("oldaddon"));
        check(removals.get("oldaddon").get("is_start_extension").equals("true")
                && removals.get("oldaddon").get("min_level").equals("0"), "oldaddon");
        check(removals.get("neverused").get("in_routes").equals("false"), "not in routes");

        // 2. MS932 list without a header.
        Path sjis = root.resolve("removal-sjis.csv");
        Files.write(sjis, "acceleratorstorefrontcommons,\u524a\u9664\u4e88\u5b9a\r\nghost\r\n".getBytes(Charset.forName("MS932")));
        r = RemovalRouteChecker.run(new RemovalRouteChecker.Options(sjis, "extension", false, latest.resolve("dependency-routes.csv"), out));
        check(r.removalEncoding().equals("MS932") && r.removals().size() == 2 && r.warningRoutes() == 2,
                "no header, MS932: " + r.removals() + " " + r.warningRoutes());

        // 3. Errors: missing column, missing list, incomplete route result.
        try {
            RemovalRouteChecker.run(new RemovalRouteChecker.Options(list, "name", true, reports, out));
            check(false, "missing column must fail");
        } catch (IOException e) {
            check(e.getMessage().contains("column 'name' not found"), "column message: " + e.getMessage());
        }
        try {
            RemovalRouteChecker.run(new RemovalRouteChecker.Options(root.resolve("none.csv"), "extension", true, reports, out));
            check(false, "missing list must fail");
        } catch (IOException e) {
            check(e.getMessage().contains("removal list not found"), "list message");
        }
        writeRoutes(latest, List.of(route("shop", "LEAF")), "false");
        r = RemovalRouteChecker.run(new RemovalRouteChecker.Options(list, "extension", true, reports, out));
        check(!r.complete() && r.warnings().stream().anyMatch(w -> w.contains("complete=false")), "incomplete routes");
        System.out.println("PASS: header list (column case-insensitive, other columns kept, duplicates), MS932 list"
                + " without header, latest route result, Removal Warning on routes (start extension, level), original"
                + " columns, per extension and per removal extension summaries, unchecked depth-limit routes, errors."
                + " Fixtures: " + root);
    }

    /** extension, level1.., end_reason; depth = number of levels. */
    private static List<String> route(String... parts) {
        List<String> row = new ArrayList<>();
        row.add(parts[0]);
        row.add("bin/custom/" + parts[0]);
        row.add("C:/hybris/bin/custom/" + parts[0]);
        int levels = parts.length - 2;
        for (int i = 1; i <= 30; i++) row.add(i <= levels ? parts[i] : "");
        row.add(String.valueOf(levels));
        row.add(parts[parts.length - 1]);
        return row;
    }

    private static void writeRoutes(Path dir, List<List<String>> routes, String complete) throws Exception {
        List<String> header = new ArrayList<>(List.of("extension_no", "extension", "relative_path", "absolute_path"));
        for (int i = 1; i <= 30; i++) header.add("level" + i);
        header.add("depth");
        header.add("end_reason");
        List<List<String>> rows = new ArrayList<>();
        rows.add(header);
        List<String> seen = new ArrayList<>();
        for (List<String> route : routes) {
            if (!seen.contains(route.get(0))) seen.add(route.get(0));
            List<String> numbered = new ArrayList<>();
            numbered.add(String.valueOf(seen.indexOf(route.get(0)) + 1));
            numbered.addAll(route);
            rows.add(numbered);
        }
        write(dir.resolve("dependency-routes.csv"), rows);
        write(dir.resolve("summary.csv"), List.of(List.of("metric", "value"), List.of("complete", complete)));
    }

    private static Map<String, Map<String, String>> byKey(List<Map<String, String>> rows, String key) {
        return rows.stream().collect(Collectors.toMap(m -> m.get(key), m -> m, (a, b) -> a));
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
