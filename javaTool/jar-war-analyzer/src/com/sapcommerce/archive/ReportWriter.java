package com.sapcommerce.archive;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Repository CSV convention: UTF-8 BOM, CRLF and every value quoted. */
public final class ReportWriter {
    private ReportWriter() { }

    public static Path write(Path reportRoot, ArchiveScanner.Result result) throws IOException {
        Files.createDirectories(reportRoot);
        Path dir = Files.createTempDirectory(reportRoot,
                LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + "_");
        try {
            try (BufferedWriter out = writer(dir.resolve("archives.csv"))) {
                row(out, "absolute_path", "relative_path", "file_name", "type", "size_bytes", "last_modified_utc",
                        "entry_count", "implementation_title", "implementation_version", "implementation_vendor",
                        "main_class", "status", "error");
                for (ArchiveScanner.Archive a : result.archives())
                    row(out, ArchiveScanner.slash(a.path()), a.relativePath(), a.path().getFileName(), a.type(),
                            a.sizeBytes(), a.modifiedUtc(), a.entryCount(), a.title(), a.version(), a.vendor(),
                            a.mainClass(), a.status(), a.error());
            }
            try (BufferedWriter out = writer(dir.resolve("issues.csv"))) {
                row(out, "path", "operation", "detail");
                for (ArchiveScanner.Issue i : result.issues())
                    row(out, ArchiveScanner.slash(i.path()), i.operation(), i.detail());
            }
            // Written last so interrupted report creation cannot leave a successful summary.
            try (BufferedWriter out = writer(dir.resolve("summary.csv"))) {
                row(out, "metric", "value");
                row(out, "root", ArchiveScanner.slash(result.root()));
                row(out, "started_utc", result.started());
                row(out, "finished_utc", result.finished());
                row(out, "scan_complete", result.complete());
                row(out, "archive_metadata_complete", result.metadataComplete());
                row(out, "visited_files", result.visitedFiles());
                row(out, "archives", result.archives().size());
                for (String type : new String[]{"JAR", "WAR"}) {
                    row(out, "archives." + type, result.archives().stream().filter(a -> a.type().equals(type)).count());
                    row(out, "size_bytes." + type, result.archives().stream().filter(a -> a.type().equals(type))
                            .mapToLong(ArchiveScanner.Archive::sizeBytes).sum());
                }
                row(out, "total_size_bytes", result.archives().stream().mapToLong(ArchiveScanner.Archive::sizeBytes).sum());
                row(out, "archive_read_errors", result.archives().stream().filter(a -> a.status().equals("READ_ERROR")).count());
                row(out, "issues", result.issues().size());
            }
        } catch (IOException e) {
            throw new IOException("Report write failed; partial files may exist at " + dir.toAbsolutePath(), e);
        }
        return dir.toAbsolutePath().normalize();
    }

    private static BufferedWriter writer(Path file) throws IOException {
        BufferedWriter out = Files.newBufferedWriter(file, StandardCharsets.UTF_8);
        out.write('\uFEFF');
        return out;
    }

    static void row(BufferedWriter out, Object... values) throws IOException {
        for (int i = 0; i < values.length; i++) {
            if (i > 0) out.write(',');
            out.write('"');
            out.write(values[i] == null ? "" : values[i].toString().replace("\"", "\"\""));
            out.write('"');
        }
        out.write("\r\n");
    }
}
