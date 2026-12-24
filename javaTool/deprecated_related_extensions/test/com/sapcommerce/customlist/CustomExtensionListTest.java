package com.sapcommerce.customlist;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Plain-Java test (no JUnit): fake results of the two tools, then the list. */
public final class CustomExtensionListTest {
    private static final String REASON = "The deprecation of the Accelerator UI is aligned with the vision.";

    private CustomExtensionListTest() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("deprecated_related_extensions-test-");
        Path act = root.resolve("extension-analyzer/reports/20261223_090000_1/extension-activation.csv");
        write(act, List.of(List.of("extension", "selection_status", "reason", "relative_dir"),
                List.of("backoffice", "EXPLICIT", "", "bin/modules/backoffice"),
                List.of("customtools", "EXPLICIT", "", "bin/customtools/customtools"),
                List.of("shopA", "EXPLICIT", "", "bin/custom/shopA"),
                List.of("shopB", "DEPENDENCY", "", "bin/custom/group/shopB"),
                List.of("shopC", "NOT_SELECTED", "", "bin\\custom\\shopC"),
                List.of("shopD", "NOT_SELECTED", "", "bin/custom/shopD"),
                List.of("shopE", "UNKNOWN", "", "bin/custom/shopE"),
                List.of("shopF", "AUTOLOAD", "", "bin/custom/shopF")));
        write(act.resolveSibling("summary.csv"), List.of(List.of("metric", "value"), List.of("scan_complete", "true"),
                List.of("selection_complete", "true")));

        List<String> head = List.of("Investigation target extension", "investigation_target_relative_path", "investigation_target_extension_status",
                "in_route", "route", "extension_status",
                "Deprecated Component", "Reason for deprecation", "Reason for deprecation (ja)");
        List<String> hit1 = List.of("SHOPA", "bin/custom/shopA", "ACTIVE (EXPLICIT)", "TRUE", "x", "ACTIVE (EXPLICIT)", "addonsupport", REASON, "ja, \"q\"");
        List<String> hit2 = List.of("shopF", "bin\\custom\\shopF", "ACTIVE (AUTOLOAD)", "TRUE", "x", "INACTIVE", "addonsupport",
                "the deprecation of the\r\nAccelerator UI is  aligned\u00A0with the vision. ", "");
        List<String> outside = List.of("backoffice", "bin/modules/backoffice", "ACTIVE (EXPLICIT)", "TRUE", "x", "ACTIVE (PLATFORM)", "addonsupport", REASON, "");
        Path agg = root.resolve("extension-deprecation-by-sap/reports/20261223_100000_1/agg_extension_result.csv");
        write(agg, List.of(head, hit1,
                List.of("shopA", "bin/custom/shopA", "ACTIVE (EXPLICIT)", "TRUE", "x", "ACTIVE (EXPLICIT)", "promotions", "Other reason", ""),
                // each row misses one condition
                List.of("shopB", "bin/custom/group/shopB", "ACTIVE (DEPENDENCY)", "FALSE", "", "ACTIVE (EXPLICIT)", "addonsupport", REASON, ""),
                List.of("shopC", "bin/custom/shopC", "INACTIVE", "TRUE", "x", "ACTIVE (EXPLICIT)", "addonsupport", REASON, ""),
                List.of("shopB", "bin/custom/group/shopB", "ACTIVE (DEPENDENCY)", "TRUE", "x", "ACTIVE (EXPLICIT)", "captcha", REASON + " A CAPTCHA plug-in point is provided.", ""),
                // targets outside bin/custom
                outside, List.of("customtools", "bin/customtools/customtools", "ACTIVE (EXPLICIT)", "TRUE", "x", "ACTIVE (EXPLICIT)", "addonsupport", REASON, ""),
                List.of("backoffice", "bin/modules/backoffice", "ACTIVE (EXPLICIT)", "TRUE", "x", "ACTIVE (EXPLICIT)", "promotions", "Reason outside bin/custom", ""),
                hit2,
                List.of("shopE", "bin/custom/shopE", "UNKNOWN", "TRUE", "x", "ACTIVE (EXPLICIT)", "addonsupport", REASON, "")));
        write(agg.resolveSibling("summary.csv"), List.of(List.of("metric", "value"),
                List.of("extension_activation_csv", act.toString()), List.of("complete", "true")));
        Path out = root.resolve("out");

        // 1. The latest results of both reports folders.
        CustomExtensionList.Result r = CustomExtensionList.run(new CustomExtensionList.Options(
                root.resolve("extension-deprecation-by-sap/reports"), root.resolve("extension-analyzer/reports"), REASON, out));
        String list = read(r, "deprecated_related_extensions.csv");
        check(list.equals("\uFEFF" + lines(List.of(List.of("extension", "is-deprecated-effected"),
                List.of("shopA", "TRUE"), List.of("shopB", "FALSE"), List.of("shopC", "(Not activated)"),
                List.of("shopD", "(Not activated)"), List.of("shopE", "FALSE"), List.of("shopF", "TRUE")))),
                "list:\n" + list);
        check(read(r, "filtered-deprecations.csv").equals("\uFEFF" + lines(List.of(head, hit1, hit2))), "filtered");
        check(r.complete() && r.aggRows() == 10 && r.filteredRows() == 2 && r.otherReasons().size() == 2, "result " + r);
        check(r.warnings().size() == 1 && r.warnings().get(0).contains("UNKNOWN") && r.warnings().get(0).contains("[shopE]"), "warnings " + r.warnings());

        // 2. No row with the reason; an active extension that was not investigated; results of different runs.
        Path agg2 = root.resolve("other/agg_extension_result.csv");
        write(agg2, List.of(head, hit1));
        write(agg2.resolveSibling("summary.csv"), List.of(List.of("metric", "value"),
                List.of("extension_activation_csv", "C:/other/extension-activation.csv"), List.of("complete", "false")));
        r = CustomExtensionList.run(new CustomExtensionList.Options(agg2, act, "typo", out));
        check(!r.complete() && r.extensions().stream().noneMatch(CustomExtensionList.Extension::effected), "nothing " + r);
        for (String w : List.of("used another", "complete=false", "no row of", "3 active extension(s)"))
            check(r.warnings().stream().anyMatch(x -> x.contains(w)), w + " in " + r.warnings());
        check(read(r, "summary.csv").contains("\"other_reason\",\"1 rows: " + REASON + "\""), "other_reason");

        // 2b. Results of different runs: extracted, but NOT_SELECTED in extension-activation.csv.
        write(agg2, List.of(head, List.of("shopC", "bin/custom/shopC", "ACTIVE (EXPLICIT)", "TRUE", "x", "INACTIVE", "addonsupport", REASON, "")));
        r = CustomExtensionList.run(new CustomExtensionList.Options(agg2, act, REASON, out));
        check(read(r, "deprecated_related_extensions.csv").contains("\"shopC\",\"TRUE\"") && r.warnings().stream()
                .anyMatch(w -> w.contains("different runs") && w.contains("[shopC]")), "conflict " + r.warnings());

        // 3. A missing column; without the folder of the target (older extension-deprecation-by-sap) the message says so.
        write(agg2, List.of(List.of("Investigation target extension", "in_route", "extension_status", "Reason for deprecation")));
        String message = "";
        try {
            CustomExtensionList.run(new CustomExtensionList.Options(agg2, act, REASON, out));
        } catch (java.io.IOException e) {
            message = e.getMessage();
        }
        check(message.contains("investigation_target_relative_path") && message.contains("run it again"), "old result: " + message);
        write(agg2, List.of(List.of("Investigation target extension", "route")));
        try {
            CustomExtensionList.run(new CustomExtensionList.Options(agg2, act, REASON, out));
        } catch (java.io.IOException e) {
            check(e.getMessage().contains("Column 'in_route' missing"), e.getMessage());
            System.out.println("OK");
            return;
        }
        throw new AssertionError("a missing column must fail");
    }

    private static String read(CustomExtensionList.Result r, String file) throws Exception {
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

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
