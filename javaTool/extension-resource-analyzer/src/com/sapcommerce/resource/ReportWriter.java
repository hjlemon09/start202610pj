package com.sapcommerce.resource;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Writes one timestamped result folder per run (UTF-8 BOM, CRLF, every value quoted). */
public final class ReportWriter {
    public static final List<String> FILES = List.of("resource-files.csv", "target-extensions.csv",
            "file-extension-counts.csv", "file-extension-totals.csv", "skipped-paths.csv", "scan-failures.csv",
            "summary.csv");

    private ReportWriter() {
    }

    static Path createDirectory(Path reportRoot) throws IOException {
        Files.createDirectories(reportRoot);
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        return Files.createTempDirectory(reportRoot, timestamp + "_").toAbsolutePath().normalize();
    }

    /** Opens resource-files.csv; rows are streamed into it while scanning. */
    static BufferedWriter openFiles(Path dir) throws IOException {
        BufferedWriter out = Csv.writer(dir.resolve(FILES.get(0)));
        Csv.row(out, "extension", "extension_relative_dir", "selection_status", "reason", "selected_by", "core_module",
                "web_module", "platform_extension", "file_path", "relative_path", "file_name", "file_extension", "top_dir", "size_bytes",
                "generated_source", "original_extension");
        return out;
    }

    static void writeRest(Path dir, ResourceInventory.Result result) throws IOException {
        try {
            targets(dir.resolve(FILES.get(1)), result);
            counts(dir.resolve(FILES.get(2)), result);
            totals(dir.resolve(FILES.get(3)), result);
            skipped(dir.resolve(FILES.get(4)), result);
            failures(dir.resolve(FILES.get(5)), result);
            summary(dir.resolve(FILES.get(6)), result);
        } catch (IOException e) {
            throw new IOException("Report write failed; partial files may exist at " + dir + ": " + e.getMessage(), e);
        }
    }

    private static void targets(Path file, ResourceInventory.Result result) throws IOException {
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "extension", "status", "detail", "selection_status", "relative_dir", "extension_dir", "file_count",
                    "total_bytes", "skipped_path_count", "failure_count", "accelerator_file_count", "accelerator_file_extensions");
            for (ResourceInventory.Target t : result.targets())
                Csv.row(out, t.name(), t.status(), t.detail(), t.selectionStatus(), t.relativeDir(),
                        t.dir() == null ? "" : t.dir(), t.files(), t.bytes(), t.skipped(), t.failures(),
                        t.acceleratorFiles(), t.acceleratorExtensions());
        }
    }

    private static void counts(Path file, ResourceInventory.Result result) throws IOException {
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "extension", "file_extension", "file_count", "total_bytes");
            for (Map.Entry<String, Map<String, long[]>> e : result.counts().entrySet())
                for (Map.Entry<String, long[]> c : e.getValue().entrySet())
                    Csv.row(out, e.getKey(), c.getKey(), c.getValue()[0], c.getValue()[1]);
        }
    }

    private static void totals(Path file, ResourceInventory.Result result) throws IOException {
        Map<String, long[]> totals = new TreeMap<>();
        for (Map<String, long[]> perExtension : result.counts().values())
            for (Map.Entry<String, long[]> c : perExtension.entrySet()) {
                long[] t = totals.computeIfAbsent(c.getKey(), k -> new long[3]);
                t[0] += c.getValue()[0];
                t[1]++;
                t[2] += c.getValue()[1];
            }
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "file_extension", "file_count", "extension_count", "total_bytes");
            for (Map.Entry<String, long[]> t : totals.entrySet())
                Csv.row(out, t.getKey(), t.getValue()[0], t.getValue()[1], t.getValue()[2]);
        }
    }

    /** Scanned extension folders by extension name. */
    private static Map<String, Path> extensionDirs(ResourceInventory.Result result) {
        Map<String, Path> dirs = new TreeMap<>();
        for (ResourceInventory.Target t : result.targets()) if (t.dir() != null) dirs.putIfAbsent(t.name(), t.dir());
        return dirs;
    }

    private static void skipped(Path file, ResourceInventory.Result result) throws IOException {
        Map<String, Path> dirs = extensionDirs(result);
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "extension", "path", "kind", "detail", "generated_source", "original_extension");
            for (ResourceInventory.Skipped s : result.skipped()) {
                String[] g = ResourceInventory.generatedColumns(dirs.get(s.extension()), s.path());
                Csv.row(out, s.extension(), s.path(), s.kind(), s.detail(), g[0], g[1]);
            }
        }
    }

    private static void failures(Path file, ResourceInventory.Result result) throws IOException {
        Map<String, Path> dirs = extensionDirs(result);
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "extension", "path", "message", "generated_source", "original_extension");
            for (ResourceInventory.Failure f : result.failures()) {
                String[] g = ResourceInventory.generatedColumns(dirs.get(f.extension()), f.path());
                Csv.row(out, f.extension(), f.path(), f.message(), g[0], g[1]);
            }
        }
    }

    private static void summary(Path file, ResourceInventory.Result result) throws IOException {
        ResourceInventory.Options o = result.options();
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "metric", "value");
            Csv.row(out, "extensions_csv", result.extensionsCsv());
            Csv.row(out, "hybris_home", result.hybrisHome() == null ? "" : result.hybrisHome());
            Csv.row(out, "extension_analyzer_selection_complete", result.selectionComplete());
            Csv.row(out, "target_mode", !result.allActive() ? "SPECIFIED"
                    : o.activeOnly() ? "ALL_ACTIVE" : "ALL_EXTENSIONS");
            Csv.row(out, "only_active_extensions", o.activeOnly());
            Csv.row(out, "target_count", result.targets().size());
            Csv.row(out, "scanned_extensions", result.scanned());
            Csv.row(out, "not_scanned_targets", result.notScanned());
            Csv.row(out, "files", result.files());
            Csv.row(out, "total_bytes", result.bytes());
            Csv.row(out, "skipped_paths", result.skipped().size());
            Csv.row(out, "scan_failures", result.failures().size());
            Csv.row(out, "scan_complete", result.failures().isEmpty());
            Csv.row(out, "include_nested_extensions", o.includeNested());
            Csv.row(out, "excluded_dir_names", String.join(";", o.excludedDirs()));
            Csv.row(out, "links_followed", false);
            Csv.row(out, "accelerator_resource_only", o.acceleratorOnly());
            Csv.row(out, "accelerator_file_extensions", String.join(";", AcceleratorFileExtensions.EXTENSIONS));
            Csv.row(out, "no_accelerator_resource_extensions", result.noAcceleratorResource());
        }
    }
}
