package com.sapcommerce.accelerator;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Writes the result folder: accelerator-extensions.csv, accelerator-evidence.csv, controllers.csv, summary.csv. */
final class ReportWriter {
    private ReportWriter() {
    }

    static Path write(AcceleratorClassifier.Result r) throws IOException {
        Path root = r.options().outRoot();
        Files.createDirectories(root);
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Path dir = Files.createTempDirectory(root, timestamp + "_").toAbsolutePath().normalize();

        try (BufferedWriter out = Csv.writer(dir.resolve("accelerator-extensions.csv"))) {
            Csv.row(out, "extension", "accelerator_label", "reason_codes", "occ_label", "selection_status",
                    "extension_relative_dir", "platform_extension", "web_module", "jsp_files", "less_files", "css_js_files",
                    "accelerator_mvc_controllers", "mvc_controllers", "rest_controllers", "addon_copies", "copied_into",
                    "requires", "dependents", "resource_report_status", "evidence_count");
            for (AcceleratorClassifier.Classified c : r.extensions())
                Csv.row(out, c.name(), c.label(), String.join(";", c.reasonCodes()), c.occLabel(),
                        c.info().getOrDefault("selection_status", ""), c.info().getOrDefault("extension_relative_dir", ""),
                        c.info().getOrDefault("platform_extension", ""), c.info().getOrDefault("web_module", ""),
                        c.jspFiles(), c.lessFiles(), c.staticFiles(), c.acceleratorControllers(), c.mvcControllers(),
                        c.restControllers(), String.join(";", c.addonCopies()), String.join(";", c.copiedInto()),
                        String.join(";", c.requires()), String.join(";", c.dependents()), c.resourceStatus(),
                        c.evidence().size());
        }
        try (BufferedWriter out = Csv.writer(dir.resolve("accelerator-evidence.csv"))) {
            Csv.row(out, "extension", "accelerator_label", "reason_code", "tier", "detail", "path_or_source");
            for (AcceleratorClassifier.Classified c : r.extensions())
                for (AcceleratorClassifier.Evidence e : c.evidence())
                    Csv.row(out, c.name(), c.label(), e.reasonCode(), e.tier(), e.detail(), e.path());
        }
        try (BufferedWriter out = Csv.writer(dir.resolve("controllers.csv"))) {
            Csv.row(out, "extension", "relative_path", "class_name", "controller_type", "extends", "accelerator_ties",
                    "occ_extension", "counted_as_evidence");
            for (AcceleratorClassifier.Controller c : r.controllers())
                Csv.row(out, c.extension(), c.path(), c.className(), c.type(), c.superClass(),
                        String.join(";", c.acceleratorTies()), c.occExtension(), c.counted());
        }
        try (BufferedWriter out = Csv.writer(dir.resolve("read-failures.csv"))) {
            Csv.row(out, "failure");
            for (String f : r.readFailures()) Csv.row(out, f);
        }
        try (BufferedWriter out = Csv.writer(dir.resolve("summary.csv"))) {
            Csv.row(out, "metric", "value");
            Csv.row(out, "resource_files_csv", r.resourceCsv());
            Csv.row(out, "occ_extensions_csv", r.occCsv() == null ? "" : r.occCsv());
            Csv.row(out, "occ_source", r.occSource());
            Csv.row(out, "condition_names", String.join(";", r.options().names()));
            Csv.row(out, "extensions", r.extensions().size());
            for (String label : AcceleratorClassifier.LABELS) Csv.row(out, "label_" + label, r.count(label));
            Csv.row(out, "controllers", r.controllers().size());
            Csv.row(out, "read_failures", r.readFailures().size());
            Csv.row(out, "inputs_complete", r.inputsComplete());
            Csv.row(out, "complete", r.complete());
            for (String w : r.warnings()) Csv.row(out, "warning", w);
        }
        return dir;
    }
}
