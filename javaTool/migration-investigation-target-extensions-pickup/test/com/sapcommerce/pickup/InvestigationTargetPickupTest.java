package com.sapcommerce.pickup;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Plain-Java test (no JUnit): fake results of the two tools, then the joined list. */
public final class InvestigationTargetPickupTest {
    private static final List<String> HEADER = List.of("extension", "is-deprecated-effected", "is-storefront-related",
            "is-investigation-needed", "migration-method");

    private InvestigationTargetPickupTest() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("investigation-target-pickup-test-");
        Path dep = root.resolve("dep/reports/20261224_090000_1/deprecated_related_extensions.csv");
        Path sf = root.resolve("sf/reports/20261224_100000_1/storefront_related_extensions.csv");
        List<String> dh = List.of("extension", "is-deprecated-effected"), sh = List.of("extension", "is-storefront-related");
        InvestigationTargetPickup.Options options = new InvestigationTargetPickup.Options(root.resolve("dep/reports"),
                root.resolve("sf/reports"), new InvestigationTargetPickup.Methods("line1\nline2", "?", "m3", "m4", "none"), root.resolve("out"));

        // 1. The four combinations and a not active extension; other row order and case; an older result is not used.
        write(root.resolve("dep/reports/20261223_090000_1/deprecated_related_extensions.csv"), List.of(dh, List.of("old", "TRUE")));
        write(dep, List.of(dh, List.of("a", "TRUE"), List.of("b", "TRUE"), List.of("c", "FALSE"), List.of("d", "FALSE"),
                List.of("e", "(Not activated)")));
        write(sf, List.of(sh, List.of("e", "(Not Active)"), List.of("D", "FALSE"), List.of("C", "TRUE"),
                List.of("b", "FALSE"), List.of("a", "TRUE")));
        InvestigationTargetPickup.Result r = InvestigationTargetPickup.run(options);
        equal(r, List.of(HEADER, List.of("a", "TRUE", "TRUE", "TRUE", "line1\nline2"), List.of("b", "TRUE", "FALSE", "TRUE", "?"),
                List.of("c", "FALSE", "TRUE", "TRUE", "m3"), List.of("d", "FALSE", "FALSE", "FALSE", "m4"),
                List.of("e", "(Not activated)", "(Not Active)", "(Not Active)", "none")));
        check(r.complete() && r.warnings().isEmpty(), "warnings " + r.warnings());

        // 2. Inputs that do not match.
        write(dep, List.of(dh, List.of("a", "TRUE"), List.of("b", "TRUE"), List.of("c", "x")));
        write(sf, List.of(sh, List.of("a", "(Not Active)"), List.of("c", "TRUE"), List.of("z", "TRUE")));
        r = InvestigationTargetPickup.run(options);
        equal(r, List.of(HEADER, List.of("a", "TRUE", "(Not Active)", "(Not Active)", "none"), List.of("b", "TRUE", "", "", ""),
                List.of("c", "x", "TRUE", "", ""), List.of("z", "", "TRUE", "", "")));
        check(!r.complete() && r.warnings().size() == 4, "warnings " + r.warnings());

        // 3. The summaries of the inputs.
        write(dep, List.of(dh, List.of("a", "TRUE")));
        write(sf, List.of(sh, List.of("a", "TRUE")));
        write(dep.resolveSibling("summary.csv"), List.of(List.of("metric", "value"),
                List.of("extension_activation_csv", "C:/1.csv"), List.of("complete", "false")));
        write(sf.resolveSibling("summary.csv"), List.of(List.of("metric", "value"),
                List.of("extension_activation_csv", "C:/2.csv"), List.of("complete", "true")));
        r = InvestigationTargetPickup.run(options);
        check(!r.complete() && r.warnings().size() == 2 && r.warnings().get(0).contains("different extension-analyzer")
                && r.warnings().get(1).contains("complete=false"), "warnings " + r.warnings());

        // 4. A missing column.
        write(sf, List.of(List.of("extension")));
        try {
            InvestigationTargetPickup.run(options);
        } catch (IOException e) {
            check(e.getMessage().contains("Column 'is-storefront-related' missing"), e.getMessage());
            System.out.println("OK");
            return;
        }
        throw new AssertionError("a missing column must fail");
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

    private static void equal(InvestigationTargetPickup.Result r, List<List<String>> expected) throws Exception {
        String actual = Files.readString(r.reportDir().resolve("investigation_target_extensions.csv"), StandardCharsets.UTF_8);
        check(actual.equals("\uFEFF" + lines(expected)), "expected:\n" + lines(expected) + "actual:\n" + actual);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
