package com.sapcommerce.brokeconnections;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Plain-Java test (no JUnit): writes a fake all_routes.csv and checks broke-connections.csv. */
public final class BrokeConnectionsTest {
    private static final String HEADER = "\"route_start\",\"route_start_relative_path\",\"is_active_route\",\"route\","
            + "\"is_deprecated_in_route\",\"deprecated_extensions\",\"route_brokable_connections\"\r\n";

    private BrokeConnectionsTest() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("broke-connections-test-");
        Path reports = root.resolve("reports"), out = root.resolve("out");
        write(reports.resolve("20260101_000000_1/all_routes.csv"), HEADER);
        write(reports.resolve("20260102_000000_1/all_routes.csv"), "\uFEFF" + HEADER
                + row("s > d1 > x > y", true, "d1", "x;y")
                + row("s > d1 > d2 > z", true, "d1;d2", "z")
                + row("s > d2", true, "d2", "")
                + row("s > a > b > X > y", false, "", "")
                + row("s > a > x > y", false, "", "")
                + row("s > xx", false, "", "")
                // z is before d2 here: it stays connected without d2 and d1
                + row("s > a > z > d2 > d1", true, "d2;d1", "")
                // q is after a deprecated extension on both of its routes, and t's routes are no alternatives of s
                + row("s > d1 > q", true, "d1", "q")
                + row("s > a > d2 > q", true, "d2", "q")
                + row("t > z", false, "", "")
                + row("t > d1 > w", true, "d1", "w")
                // a start that is deprecated itself
                + row("d1 > x", false, "d1", ""));

        BrokeConnections.Result r = BrokeConnections.run(new BrokeConnections.Options(reports, BrokeConnections.EXCEL_CELL, out));
        String head = "\uFEFF\"route_start\",\"route_start_relative_path\",\"is_active_route\",\"route\",\"deprecated_extensions\","
                + "\"breakable-connections\",\"has-alternative-route\",\"alternative-route-count\",\"alternative-routes\"\r\n";
        String expected = head
                + line("s", "bin/custom/s", "TRUE", "s > d1 > x > y", "d1", "x", "TRUE", "2", "s > a > x > y;s > a > b > X > y")
                + line("s", "bin/custom/s", "TRUE", "s > d1 > x > y", "d1", "y", "TRUE", "2", "s > a > x > y;s > a > b > X > y")
                + line("s", "bin/custom/s", "TRUE", "s > d1 > d2 > z", "d1;d2", "z", "TRUE", "1", "s > a > z > d2 (deprecated) > d1 (deprecated)")
                + line("s", "bin/custom/s", "TRUE", "s > d1 > q", "d1", "q", "FALSE", "0", "")
                + line("s", "bin/custom/s", "TRUE", "s > a > d2 > q", "d2", "q", "FALSE", "0", "")
                + line("t", "bin/custom/t", "TRUE", "t > d1 > w", "d1", "w", "FALSE", "0", "");
        String written = read(r, "broke-connections.csv");
        check(written.equals(expected), "broke-connections:\n" + written);
        check(r.inputRows() == 12 && r.deprecatedRoutes() == 7 && r.routesWithoutBreak() == 2 && r.rows() == 6
                && r.rowsWithAlternative() == 3 && r.pairs() == 5 && r.pairsWithAlternative() == 3, "counts " + r);
        check(read(r, "summary.csv").contains("\"start_and_connection_without_alternative\",\"2\""), "summary");

        // A cell limit: the shortest route only; the count is still that of all routes.
        r = BrokeConnections.run(new BrokeConnections.Options(reports, 20, out));
        check(read(r, "broke-connections.csv").contains("\"x\",\"TRUE\",\"2\",\"s > a > x > y\"\r\n")
                && r.warnings().stream().anyMatch(w -> w.contains("fit in 20 characters")), "limit " + r.warnings());
        r = BrokeConnections.run(new BrokeConnections.Options(reports, 0, out));
        check(read(r, "broke-connections.csv").equals(expected), "no limit");

        // Result of an older version of extension-deprecation-by-sap
        write(root.resolve("old/all_routes.csv"), "\"route_start\",\"route\"\r\n");
        try {
            BrokeConnections.run(new BrokeConnections.Options(root.resolve("old"), 0, out));
            throw new AssertionError("no failure");
        } catch (java.io.IOException e) {
            check(e.getMessage().contains("route_brokable_connections"), e.getMessage());
        }
        System.out.println("OK");
    }

    private static String row(String route, boolean deprecated, String extensions, String breakable) {
        String start = route.split(" > ")[0];
        return line(start, "bin/custom/" + start, "TRUE", route, deprecated ? "TRUE" : "FALSE", extensions, breakable);
    }

    private static String line(String... values) {
        List<String> quoted = new ArrayList<>();
        for (String v : values) quoted.add('"' + v + '"');
        return String.join(",", quoted) + "\r\n";
    }

    private static void write(Path file, String text) throws Exception {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, StandardCharsets.UTF_8);
    }

    private static String read(BrokeConnections.Result r, String file) throws Exception {
        return Files.readString(r.reportDir().resolve(file), StandardCharsets.UTF_8);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
