package com.sapcommerce.investigation;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/** Plain-Java test (no JUnit): fake results of the three tools, then the total list. */
public final class InvestigationTotalListTest {
    private InvestigationTotalListTest() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("extension-investigation-total-list-test-");
        Path tree = root.resolve("extension-dependency-tree-analyzer/reports/20261218_100000_1");
        Files.createDirectories(tree);
        write(tree.resolve("route-ends.csv"), List.of(
                List.of("extension_no", "extension", "route", "route_end", "end_reason"),
                List.of("1", "shop (custom)", "shop (custom) > shopfacades (custom) > commerceservices (standard) > core (standard)", "core (standard)", "LEAF"),
                List.of("1", "shop (custom)", "shop (custom) > commerceservices (standard) > core (standard)", "core (standard)", "LEAF"),
                List.of("1", "shop (custom)", "shop (custom) > ghost", "ghost", "NOT_FOUND"),
                List.of("2", "lonely (custom)", "lonely (custom)", "lonely (custom)", "LEAF"),
                List.of("3", "core (standard)", "core (standard)", "core (standard)", "LEAF")));
        write(tree.resolve("targets.csv"), List.of(List.of("extension_no", "extension", "label", "status", "relative_path"),
                List.of("1", "shop", "custom", "FOUND", "bin/custom/shop"),
                List.of("2", "lonely", "custom", "FOUND", "bin/custom/lonely"),
                List.of("3", "core", "standard", "FOUND", "bin/platform/ext/core")));
        write(tree.resolve("summary.csv"), List.of(List.of("metric", "value"), List.of("inputs_complete", "true"),
                List.of("routes_DEPTH_LIMIT", "0")));

        Path dep = root.resolve("extension-deprecation-by-sap/reports/20261218_110000_1");
        Files.createDirectories(dep);
        write(dep.resolve("targets.csv"), List.of(
                List.of("investigation_target_extension", "status", "route_extensions", "matched_rows", "matched_components", "report_file"),
                List.of("shop", "FOUND", "4", "3", "commerceservices;Ghost", "shop.csv"),
                List.of("lonely", "FOUND", "0", "0", "", "lonely.csv"),
                List.of("nothere", "NOT_IN_REPORT", "0", "0", "", "nothere.csv")));
        List<String> depHeader = List.of("Investigation target extension", "route", "Deprecated Component", "Module",
                "Announced deprecation with", "Planned deletion", "Reason for deprecation", "Mitigation plan");
        write(dep.resolve("shop.csv"), List.of(depHeader,
                List.of("shop", "shop > commerceservices", "commerceservices", "Commerce", "2211.20", "2211.40", "r1", "m1"),
                List.of("shop", "shop > ghost", "Ghost", "Core", "2211.20", "2211.40", "r2", "m2"),
                List.of("shop", "shop > commerceservices", "commerceservices", "Commerce", "2211.40", "2211.60", "r3", "m3")));
        // in_route = FALSE: a row of the deprecation list that is not on a route of the target, must be ignored.
        write(dep.resolve("lonely.csv"), List.of(List.of("Investigation target extension", "in_route", "route", "Deprecated Component",
                        "Module", "Announced deprecation with", "Planned deletion", "Reason for deprecation", "Mitigation plan"),
                List.of("lonely", "FALSE", "", "commerceservices", "Commerce", "2211.20", "2211.40", "r1", "m1")));
        write(dep.resolve("nothere.csv"), List.of(depHeader));
        write(dep.resolve("summary.csv"), List.of(List.of("metric", "value"),
                List.of("routes_csv", tree.resolve("route-ends.csv").toString())));

        Path acc = root.resolve("accelerator-extension-classifier/reports/20261218_120000_1");
        Files.createDirectories(acc);
        write(acc.resolve("accelerator-extensions.csv"), List.of(List.of("extension", "accelerator_label", "reason_codes"),
                List.of("shop", "NOT_ACCELERATOR_UI", ""),
                List.of("shopfacades", "FRONTEND_CANDIDATE", "MVC_CONTROLLER"),
                List.of("commerceservices", "ACCELERATOR_UI", "JSP_VIEW_RESOURCE;ACCELERATOR_UI_FOLDER"),
                List.of("core", "NOT_ACCELERATOR_UI", ""),
                List.of("lonely", "ACCELERATOR_UI_DEPENDENT", "DEPENDS_ON_ACCELERATOR_UI")));
        write(acc.resolve("summary.csv"), List.of(List.of("metric", "value"), List.of("complete", "true")));
        Path out = root.resolve("out");

        // 1. Scope bin/custom (written without "bin/"): shop and lonely.
        InvestigationTotalList.Result r = InvestigationTotalList.run(new InvestigationTotalList.Options(
                root.resolve("extension-dependency-tree-analyzer/reports"), root.resolve("extension-deprecation-by-sap/reports"),
                root.resolve("accelerator-extension-classifier/reports"), List.of(), Set.of("custom"), out));
        check(r.targets().stream().map(InvestigationTotalList.Target::name).toList().equals(List.of("shop", "lonely")),
                "targets " + r.targets());
        check(r.complete(), "complete " + r.warnings());
        String head = "\uFEFF\"Investigation target extension\",\"target_relative_path\",\"impacted_extension\",\"route\","
                + "\"depth\",\"impact_source\",\"accelerator_label\",\"accelerator_reason_codes\",\"Deprecated Component\","
                + "\"Module\",\"Announced deprecation with\",\"Planned deletion\",\"Reason for deprecation\",\"Mitigation plan\"\r\n";
        String list = Files.readString(r.reportDir().resolve("total-list.csv"), StandardCharsets.UTF_8);
        check(list.equals(head
                + "\"shop\",\"bin/custom/shop\",\"shopfacades\",\"shop > shopfacades\",\"1\",\"CODE_ANALYSIS\",\"FRONTEND_CANDIDATE\",\"MVC_CONTROLLER\",\"\",\"\",\"\",\"\",\"\",\"\"\r\n"
                + "\"shop\",\"bin/custom/shop\",\"commerceservices\",\"shop > commerceservices\",\"1\",\"BOTH\",\"ACCELERATOR_UI\",\"JSP_VIEW_RESOURCE;ACCELERATOR_UI_FOLDER\",\"commerceservices\",\"Commerce\",\"2211.20\",\"2211.40\",\"r1\",\"m1\"\r\n"
                + "\"shop\",\"bin/custom/shop\",\"commerceservices\",\"shop > commerceservices\",\"1\",\"BOTH\",\"ACCELERATOR_UI\",\"JSP_VIEW_RESOURCE;ACCELERATOR_UI_FOLDER\",\"commerceservices\",\"Commerce\",\"2211.40\",\"2211.60\",\"r3\",\"m3\"\r\n"
                + "\"shop\",\"bin/custom/shop\",\"ghost\",\"shop > ghost\",\"1\",\"OFFICIAL_DEPRECATION\",\"\",\"\",\"Ghost\",\"Core\",\"2211.20\",\"2211.40\",\"r2\",\"m2\"\r\n"),
                "total-list:\n" + list);
        String targets = Files.readString(r.reportDir().resolve("targets.csv"), StandardCharsets.UTF_8);
        check(targets.contains("\"shop\",\"bin/custom/shop\",\"FOUND\",\"FOUND\",\"4\",\"3\",\"1\",\"1\",\"1\",\"1\",\"ghost\"")
                && targets.contains("\"lonely\",\"bin/custom/lonely\",\"FOUND\",\"FOUND\",\"0\",\"0\",\"0\",\"0\",\"0\",\"0\",\"\""),
                "targets.csv:\n" + targets);
        check(r.warnings().stream().anyMatch(w -> w.contains("no code analysis result")), "unclassified warning");

        // 2. Names: core is missing in extension-deprecation-by-sap, nothere is not in the tree.
        r = InvestigationTotalList.run(new InvestigationTotalList.Options(tree.resolve("route-ends.csv"), dep, acc,
                List.of("CORE", "nothere"), Set.of(), out));
        check(!r.complete() && r.targets().get(0).name().equals("core")
                && r.targets().get(0).deprecationStatus().equals("NOT_IN_REPORT")
                && r.targets().get(1).status().equals("NOT_IN_TREE") && r.targets().get(1).deprecationStatus().equals("FOUND"),
                "names " + r.targets());

        // 3. Names and scope together: shop is not under bin/platform.
        r = InvestigationTotalList.run(new InvestigationTotalList.Options(tree, dep, acc, List.of("shop", "core"),
                Set.of("bin/platform/"), out));
        check(r.targets().size() == 1 && r.targets().get(0).name().equals("core"), "names and scope " + r.targets());

        // 4. Another tree result in extension-deprecation-by-sap is warned about.
        write(dep.resolve("summary.csv"), List.of(List.of("metric", "value"), List.of("routes_csv", "C:/other/route-ends.csv")));
        r = InvestigationTotalList.run(new InvestigationTotalList.Options(tree, dep, acc, List.of("shop"), Set.of(), out));
        check(r.warnings().stream().anyMatch(w -> w.contains("used another")), "other tree warning " + r.warnings());

        try {
            new InvestigationTotalList.Options(tree, dep, acc, List.of(), Set.of("bin/ext"), out);
            check(false, "unknown scope must fail");
        } catch (IllegalArgumentException e) {
            check(e.getMessage().contains("bin/ext"), "scope message");
        }
        System.out.println("OK");
    }

    private static void write(Path file, List<List<String>> rows) throws Exception {
        StringBuilder b = new StringBuilder("\uFEFF");
        for (List<String> row : rows) {
            for (int i = 0; i < row.size(); i++) {
                if (i != 0) b.append(',');
                b.append('"').append(row.get(i).replace("\"", "\"\"")).append('"');
            }
            b.append("\r\n");
        }
        Files.writeString(file, b.toString(), StandardCharsets.UTF_8);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
