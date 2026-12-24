package com.sapcommerce.storefront;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Plain-Java test (no JUnit): fake results of the two tools, then the three lists. */
public final class StorefrontRelatedExtensionsTest {
    private StorefrontRelatedExtensionsTest() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("storefront-related-extensions-test-");
        Path act = root.resolve("extension-analyzer/reports/20261224_090000_1/extension-activation.csv");
        write(act, List.of(List.of("extension", "selection_status", "reason", "relative_dir"),
                List.of("core", "PLATFORM", "", "bin/platform/ext/core"),
                List.of("mmmstorefront", "EXPLICIT", "", "bin/custom/mmm/mmmstorefront"),
                List.of("OldStorefront", "NOT_SELECTED", "", "bin/modules/old/OldStorefront"),
                List.of("mmmfacades", "DEPENDENCY", "", "bin\\custom\\mmm\\mmmfacades"),
                List.of("oldhelper", "NOT_SELECTED", "", "bin/custom/oldhelper"),
                List.of("tools", "EXPLICIT", "", "bin/customtools/tools"),
                List.of("addonA", "EXPLICIT", "", "bin/custom/addonA"),
                List.of("addonB", "AUTOLOAD", "", "bin/modules/addonB"),
                List.of("addonC", "NOT_SELECTED", "", "bin/custom/addonC"),
                List.of("addonD", "UNKNOWN", "", "bin/custom/addonD"),
                List.of("mmmstorefrontcommons", "EXPLICIT", "", "bin/custom/mmmstorefrontcommons")));
        write(act.resolveSibling("summary.csv"), List.of(List.of("metric", "value"), List.of("scan_complete", "true")));

        Path routes = root.resolve("tree/reports/20261224_100000_1/all-routes.csv");
        List<List<String>> rows = new ArrayList<>(List.of(
                List.of("extension_no", "route_start", "route", "end_reason"),
                route("core (standard)"),
                route("mmmstorefront (custom)", "mmmfacades (custom)", "core (standard)"),
                route("mmmstorefront (custom)", "tools", "core (standard)"),
                route("mmmstorefront (custom)", "ghost"),
                route("OldStorefront (standard, deprecated)", "oldhelper (custom, deprecated)", "mmmfacades (custom)"),
                route("mmmfacades (custom)", "core (standard)"),
                route("oldhelper (custom, deprecated)", "mmmfacades (custom)"),
                route("tools", "core (standard)"),
                // addonA: indirect first, then the shorter route, then a second storefront
                route("addonA (custom)", "addonB (standard)", "mmmstorefront (custom)", "mmmfacades (custom)"),
                route("addonA (custom)", "mmmstorefront (custom)", "mmmfacades (custom)"),
                route("addonA (custom)", "addonB (standard)", "OldStorefront (standard, deprecated)"),
                route("addonB (standard)", "mmmstorefront (custom)", "core (standard)"),
                route("addonC (custom)", "mmmstorefront (custom)"),
                route("addonD (custom)", "mmmstorefront (custom)"),
                // only similar to a storefront name
                route("mmmstorefrontcommons (custom)", "core (standard)")));
        write(routes, rows);
        write(routes.resolveSibling("summary.csv"), List.of(List.of("metric", "value"),
                List.of("extension_activation_csv", act.toString())));
        Path out = root.resolve("out");

        // 1. The latest results of both reports folders.
        StorefrontRelatedExtensions.Result r = StorefrontRelatedExtensions.run(new StorefrontRelatedExtensions.Options(
                root.resolve("tree/reports"), root.resolve("extension-analyzer/reports"), out));
        equal(read(r, "dependent_on_storefront.csv"), List.of(
                List.of("extension", "relative_path", "selection_status", "storefronts", "shortest_route"),
                List.of("addonA", "bin/custom/addonA", "EXPLICIT", "mmmstorefront;OldStorefront", "addonA > mmmstorefront"),
                List.of("addonB", "bin/modules/addonB", "AUTOLOAD", "mmmstorefront", "addonB > mmmstorefront")));
        equal(read(r, "storefront dependencies.csv"), List.of(
                List.of("extension", "relative_path", "selection_status", "is_storefront", "storefronts", "shortest_route"),
                List.of("mmmstorefront", "bin/custom/mmm/mmmstorefront", "EXPLICIT", "TRUE", "mmmstorefront", "mmmstorefront"),
                List.of("mmmfacades", "bin\\custom\\mmm\\mmmfacades", "DEPENDENCY", "FALSE", "mmmstorefront;OldStorefront",
                        "mmmstorefront > mmmfacades"),
                List.of("oldhelper", "bin/custom/oldhelper", "NOT_SELECTED", "FALSE", "OldStorefront", "OldStorefront > oldhelper")));
        // oldhelper is extracted but NOT_SELECTED; addonB, OldStorefront and tools are outside bin/custom
        equal(read(r, "storefront_related_extensions.csv"), List.of(List.of("extension", "is-storefront-related"),
                List.of("mmmstorefront", "TRUE"), List.of("mmmfacades", "TRUE"), List.of("oldhelper", "(Not Active)"),
                List.of("addonA", "TRUE"), List.of("addonC", "(Not Active)"), List.of("addonD", "FALSE"),
                List.of("mmmstorefrontcommons", "FALSE")));
        check(r.complete() && r.routes() == rows.size() - 1 && r.storefronts().size() == 2, "result " + r);
        check(r.warnings().size() == 2 && r.warnings().get(0).contains("[ghost]")
                && r.warnings().get(1).contains("[addonD]"), "warnings " + r.warnings());

        // 2. A partial tree result of another run, with a route that was cut.
        write(routes, List.of(rows.get(0), route("mmmstorefront (custom)", "mmmfacades (custom)"),
                List.of("2", "addonA (custom)", "addonA (custom) > core (standard)", "DEPTH_LIMIT")));
        write(routes.resolveSibling("summary.csv"), List.of(List.of("metric", "value"),
                List.of("extension_activation_csv", "C:/other/extension-activation.csv")));
        r = StorefrontRelatedExtensions.run(new StorefrontRelatedExtensions.Options(routes, act, out));
        check(!r.complete() && r.missingStarts().contains("OldStorefront") && r.missingStarts().contains("addonB")
                && !r.missingStarts().contains("addonC"), "missing " + r.missingStarts());
        for (String w : List.of("used another", "have no route", "DEPTH_LIMIT"))
            check(r.warnings().stream().anyMatch(x -> x.contains(w)), w + " in " + r.warnings());

        // 3. A missing column.
        write(routes, List.of(List.of("extension_no", "route")));
        try {
            StorefrontRelatedExtensions.run(new StorefrontRelatedExtensions.Options(routes, act, out));
        } catch (IOException e) {
            check(e.getMessage().contains("Column 'route_start' missing"), e.getMessage());
            System.out.println("OK");
            return;
        }
        throw new AssertionError("a missing column must fail");
    }

    private static List<String> route(String... names) {
        return List.of("1", names[0], String.join(" > ", names), "LEAF");
    }

    private static String read(StorefrontRelatedExtensions.Result r, String file) throws Exception {
        return Files.readString(r.reportDir().resolve(file), StandardCharsets.UTF_8);
    }

    private static void write(Path file, List<List<String>> rows) throws Exception {
        Files.createDirectories(file.getParent());
        Files.writeString(file, "\uFEFF" + lines(rows), StandardCharsets.UTF_8);
    }

    private static String lines(List<List<String>> rows) {
        StringBuilder b = new StringBuilder();
        for (List<String> row : rows)
            b.append(String.join(",", row.stream().map(v -> "\"" + v.replace("\"", "\"\"") + "\"").toList())).append("\r\n");
        return b.toString();
    }

    private static void equal(String actual, List<List<String>> expected) {
        check(actual.equals("\uFEFF" + lines(expected)), "expected:\n" + lines(expected) + "actual:\n" + actual);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
