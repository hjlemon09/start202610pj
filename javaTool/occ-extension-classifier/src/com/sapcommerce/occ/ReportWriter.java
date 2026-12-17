package com.sapcommerce.occ;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/** Writes one timestamped result folder per run (UTF-8 BOM, CRLF, every value quoted). */
public final class ReportWriter {
    public static final List<String> FILES = List.of("occ-extensions.csv", "occ-evidence.csv", "summary.csv");

    private ReportWriter() {
    }

    static Path createDirectory(Path reportRoot) throws IOException {
        Files.createDirectories(reportRoot);
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        return Files.createTempDirectory(reportRoot, timestamp + "_").toAbsolutePath().normalize();
    }

    static void write(OccClassifier.Result result) throws IOException {
        Path dir = result.reportDir();
        try {
            extensions(dir.resolve(FILES.get(0)), result);
            evidence(dir.resolve(FILES.get(1)), result);
            summary(dir.resolve(FILES.get(2)), result);
        } catch (IOException e) {
            throw new IOException("Report write failed; partial files may exist at " + dir + ": " + e.getMessage(), e);
        }
    }

    private static void extensions(Path file, OccClassifier.Result result) throws IOException {
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "extension", "occ_label", "reason_codes", "official_role", "official_deprecated", "official_source",
                    "selection_status", "selection_reason", "selected_by", "relative_dir", "platform_extension",
                    "dependencies", "dependents", "dependent_count", "occ_dependents", "resource_report_status",
                    "evidence_count");
            for (OccClassifier.Classified c : result.extensions()) {
                Map<String, String> a = c.activation();
                Csv.row(out, c.name(), c.label(), String.join(";", c.reasonCodes()),
                        c.official() == null ? "" : c.official().role(),
                        c.official() == null ? "" : c.official().deprecated(),
                        c.official() == null ? "" : c.official().source(),
                        a.get("selection_status"), a.getOrDefault("reason", ""), a.getOrDefault("selected_by", ""),
                        folder(a), a.getOrDefault("platform_extension", ""), String.join(";", c.dependencies()),
                        String.join(";", c.dependents()), c.dependents().size(), String.join(";", c.occDependents()),
                        c.resourceStatus(), c.evidence().size());
            }
        }
    }

    /** relative_dir of extension-analyzer; older results without it give the folder of xml_path. */
    private static String folder(Map<String, String> a) {
        String rel = a.getOrDefault("relative_dir", "");
        if (!rel.isEmpty()) return rel;
        String xml = a.getOrDefault("xml_path", "");
        int slash = Math.max(xml.lastIndexOf('/'), xml.lastIndexOf('\\'));
        return slash < 0 ? "" : xml.substring(0, slash);
    }

    private static void evidence(Path file, OccClassifier.Result result) throws IOException {
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "extension", "occ_label", "reason_code", "detail", "path_or_source");
            for (OccClassifier.Classified c : result.extensions())
                for (OccClassifier.Evidence e : c.evidence())
                    Csv.row(out, c.name(), c.label(), e.reasonCode(), e.detail(), e.path());
        }
    }

    private static void summary(Path file, OccClassifier.Result result) throws IOException {
        OccClassifier.Options o = result.options();
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "metric", "value");
            Csv.row(out, "extension_activation_csv", result.extensionCsv());
            Csv.row(out, "dependencies_csv", result.dependenciesCsv());
            Csv.row(out, "resource_files_csv", result.resourceCsv());
            Csv.row(out, "java_ancestors_csv", result.ancestorCsv() == null ? "" : result.ancestorCsv());
            Csv.row(out, "spring_beans_csv", result.springBeanCsv() == null ? "" : result.springBeanCsv());
            Csv.row(out, "annotation_usages_csv", result.annotationCsv() == null ? "" : result.annotationCsv());
            Csv.row(out, "imports_csv", result.importsCsv() == null ? "" : result.importsCsv());
            Csv.row(out, "data_beans_csv", result.dataBeanCsv() == null ? "" : result.dataBeanCsv());
            Csv.row(out, "only_active_extensions", o.activeOnly());
            Csv.row(out, "occ_web_extensions", String.join(";", result.occWebExtensions()));
            Csv.row(out, "occ_modules", String.join(";", new java.util.TreeSet<>(OccClassifier.OCC_MODULES)));
            Csv.row(out, "official_extensions", String.join(";", OfficialOccExtensions.ENTRIES.keySet()));
            Csv.row(out, "extensions", result.extensions().size());
            for (String label : List.of(OccClassifier.OCC_OFFICIAL, OccClassifier.OCC_STRUCTURE, OccClassifier.OCC_RELATED,
                    OccClassifier.NOT_OCC, OccClassifier.UNDETERMINED))
                Csv.row(out, "label_" + label, result.count(label));
            Csv.row(out, "inputs_complete", result.inputsComplete());
            Csv.row(out, "complete", result.complete());
            Csv.row(out, "warnings", String.join(" | ", result.warnings()));
        }
    }
}
