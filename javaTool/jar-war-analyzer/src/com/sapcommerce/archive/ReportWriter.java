package com.sapcommerce.archive;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Repository CSV convention: UTF-8 BOM, CRLF and every value quoted. */
public final class ReportWriter {
    private ReportWriter() { }

    public static Path write(Path reportRoot, ArchiveScanner.Result result) throws IOException {
        return write(reportRoot, result, null);
    }

    /** {@code nested}: result of {@link NestedArchiveScanner}, or null when the nested scan was not run. */
    public static Path write(Path reportRoot, ArchiveScanner.Result result, NestedArchiveScanner.Result nested)
            throws IOException {
        Files.createDirectories(reportRoot);
        Path dir = Files.createTempDirectory(reportRoot,
                LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + "_");
        try {
            try (BufferedWriter out = writer(dir.resolve("archives.csv"))) {
                row(out, "absolute_path", "relative_path", "file_name", "type", "size_bytes", "last_modified_utc",
                        "entry_count", "implementation_title", "implementation_version", "implementation_vendor",
                        "main_class", "status", "error", "nested_archives_direct", "nested_archives_total");
                for (ArchiveScanner.Archive a : result.archives()) {
                    NestedArchiveScanner.Tree t = nested == null ? null : nested.treeOf(a);
                    row(out, ArchiveScanner.slash(a.path()), a.relativePath(), a.path().getFileName(), a.type(),
                            a.sizeBytes(), a.modifiedUtc(), a.entryCount(), a.title(), a.version(), a.vendor(),
                            a.mainClass(), a.status(), a.error(), t == null ? "" : t.root().children().size(),
                            t == null ? "" : t.root().totalDescendants());
                }
            }
            try (BufferedWriter out = writer(dir.resolve("issues.csv"))) {
                row(out, "path", "operation", "detail");
                List<ArchiveScanner.Issue> issues = new ArrayList<>(result.issues());
                if (nested != null) issues.addAll(nested.issues());
                issues.sort(Comparator.comparing(i -> i.path().toString()));
                for (ArchiveScanner.Issue i : issues)
                    row(out, ArchiveScanner.slash(i.path()), i.operation(), i.detail());
            }
            if (nested != null) {
                // One row per archive found inside another archive, in tree order (parent before children).
                try (BufferedWriter out = writer(dir.resolve("nested-archives.csv"))) {
                    row(out, "root_archive_path", "root_relative_path", "depth", "archive_path", "parent_archive_path",
                            "entry_name", "file_name", "type", "size_bytes", "nested_archives_direct",
                            "nested_archives_total", "status", "error");
                    for (NestedArchiveScanner.Tree t : nested.withNested()) {
                        List<NestedArchiveScanner.Node> nodes = t.root().flatten();
                        java.util.Map<NestedArchiveScanner.Node, NestedArchiveScanner.Node> parents = new java.util.HashMap<>();
                        for (NestedArchiveScanner.Node n : nodes) for (NestedArchiveScanner.Node c : n.children()) parents.put(c, n);
                        for (NestedArchiveScanner.Node n : nodes.subList(1, nodes.size()))
                            row(out, t.root().archivePath(), t.archive().relativePath(), n.depth(), n.archivePath(),
                                    parents.get(n).archivePath(), n.entryName(), n.fileName(), n.type(),
                                    n.sizeBytes() < 0 ? "" : n.sizeBytes(), n.children().size(), n.totalDescendants(),
                                    n.status(), n.error());
                    }
                }
                try (BufferedWriter out = writer(dir.resolve("nested-archive-tree.txt"))) {
                    for (NestedArchiveScanner.Tree t : nested.withNested()) {
                        out.write(t.root().archivePath() + "  (" + t.root().type() + ")\r\n");
                        tree(out, t.root().children(), "");
                        out.write("\r\n");
                    }
                }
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
                row(out, "nested_scan", nested != null);
                if (nested != null) {
                    row(out, "archives_with_nested", nested.withNested().size());
                    row(out, "nested_archives_total", nested.nestedTotal());
                    row(out, "nested_max_depth", nested.maxDepth());
                    row(out, "nested_depth_limit", NestedArchiveScanner.MAX_DEPTH);
                    row(out, "nested_read_errors", nested.issues().stream()
                            .filter(i -> i.operation().equals("READ_NESTED_ARCHIVE")).count());
                }
                row(out, "issues", result.issues().size() + (nested == null ? 0 : nested.issues().size()));
            }
        } catch (IOException e) {
            throw new IOException("Report write failed; partial files may exist at " + dir.toAbsolutePath(), e);
        }
        return dir.toAbsolutePath().normalize();
    }

    /** Draws children with ├── / └── branches; errors and the depth limit are shown after the entry name. */
    private static void tree(BufferedWriter out, List<NestedArchiveScanner.Node> nodes, String indent) throws IOException {
        for (int i = 0; i < nodes.size(); i++) {
            NestedArchiveScanner.Node n = nodes.get(i);
            boolean last = i == nodes.size() - 1;
            out.write(indent + (last ? "└── " : "├── ") + n.entryName() + "  (" + n.type() + ")"
                    + ("OK".equals(n.status()) ? "" : "  [" + n.status() + ": " + n.error() + "]") + "\r\n");
            tree(out, n.children(), indent + (last ? "    " : "│   "));
        }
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
