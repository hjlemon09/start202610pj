package com.javatool.jardecompile;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Writes one timestamped report folder per run (UTF-8 BOM, CRLF, every value quoted). */
public final class ReportWriter {
    public static final List<String> FILES = List.of("jars.csv", "failures.csv", "summary.csv");

    private ReportWriter() {
    }

    static Path createDirectory(Path reportRoot) throws IOException {
        Files.createDirectories(reportRoot);
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        return Files.createTempDirectory(reportRoot, timestamp + "_").toAbsolutePath().normalize();
    }

    static void write(Path dir, JarDecompiler.Result r) throws IOException {
        try (BufferedWriter out = Csv.writer(dir.resolve("jars.csv"))) {
            Csv.row(out, "jar_relative_path", "jar_path", "output_dir", "status", "detail", "entries", "extracted_files",
                    "extracted_bytes", "nested_jars", "class_files", "decompiled_java_files", "inner_classes_merged",
                    "partial_decompilations", "decompile_failures");
            for (JarDecompiler.JarResult j : r.jars())
                Csv.row(out, j.relativePath(), j.jar(), j.outputDir(), j.status(), j.detail(), j.entries(), j.files(),
                        j.bytes(), j.nestedJars(), j.classes(), j.decompiled(), j.innerMerged(), j.partial(), j.failed());
        }
        try (BufferedWriter out = Csv.writer(dir.resolve("failures.csv"))) {
            Csv.row(out, "jar_path", "entry", "kind", "message");
            for (JarDecompiler.Failure f : r.failures()) Csv.row(out, f.jar(), f.entry(), f.kind(), f.message());
        }
        JarDecompiler.Options o = r.options();
        try (BufferedWriter out = Csv.writer(dir.resolve("summary.csv"))) {
            Csv.row(out, "metric", "value");
            Csv.row(out, "source_root", r.sourceRoot());
            Csv.row(out, "output_root", r.outputRoot());
            Csv.row(out, "target_sub_paths", String.join(";", o.targetSubPaths()));
            Csv.row(out, "excluded_dir_names", String.join(";", o.excludedDirs()));
            Csv.row(out, "decompile", o.decompile());
            Csv.row(out, "jars", r.jars().size());
            Csv.row(out, "jars_done", r.doneJars());
            Csv.row(out, "jars_not_done", r.jars().size() - r.doneJars());
            Csv.row(out, "extracted_files", r.sum(JarDecompiler.JarResult::files));
            Csv.row(out, "extracted_bytes", r.sum(JarDecompiler.JarResult::bytes));
            Csv.row(out, "class_files", r.sum(JarDecompiler.JarResult::classes));
            Csv.row(out, "decompiled_java_files", r.sum(JarDecompiler.JarResult::decompiled));
            Csv.row(out, "inner_classes_merged", r.sum(JarDecompiler.JarResult::innerMerged));
            Csv.row(out, "partial_decompilations", r.sum(JarDecompiler.JarResult::partial));
            Csv.row(out, "decompile_failures", r.sum(JarDecompiler.JarResult::failed));
            Csv.row(out, "failures_csv_rows", r.failures().size());
            Csv.row(out, "complete", r.complete());
            Csv.row(out, "elapsed_seconds", r.elapsedMillis() / 1000);
            Csv.row(out, "decompiler", "CFR 0.152");
            Csv.row(out, "links_followed", false);
            for (String w : r.warnings()) Csv.row(out, "warning", w);
        }
    }
}
