package com.sapcommerce.accelerator;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Finds a report file of another tool. The spec may be the file itself, one result folder that contains it, or the
 * reports folder of that tool: then the latest result folder (yyyyMMdd_HHmmss_... name, largest name; else the most
 * recently modified file) that contains the file is used.
 */
final class ReportLocator {
    private static final Pattern REPORT_DIR = Pattern.compile("^\\d{8}_\\d{6}_.*");

    private ReportLocator() {
    }

    static Path locate(Path spec, String fileName, String tool) throws IOException {
        if (Files.isRegularFile(spec)) return spec.toAbsolutePath().normalize();
        if (!Files.isDirectory(spec))
            throw new IOException(tool + " " + fileName + " not found: " + spec.toAbsolutePath().normalize());
        if (Files.isRegularFile(spec.resolve(fileName))) return spec.resolve(fileName).toAbsolutePath().normalize();
        List<Path> named = new ArrayList<>(), other = new ArrayList<>();
        try (DirectoryStream<Path> children = Files.newDirectoryStream(spec, Files::isDirectory)) {
            for (Path child : children) {
                if (!Files.isRegularFile(child.resolve(fileName))) continue;
                (REPORT_DIR.matcher(child.getFileName().toString()).matches() ? named : other).add(child);
            }
        }
        Path latest;
        if (!named.isEmpty()) {
            latest = Collections.max(named, Comparator.comparing(d -> d.getFileName().toString()));
        } else if (!other.isEmpty()) {
            latest = Collections.max(other, Comparator.comparing(d -> modified(d.resolve(fileName))));
        } else {
            throw new IOException(tool + " " + fileName + " not found in " + spec.toAbsolutePath().normalize()
                    + " or its result folders");
        }
        return latest.resolve(fileName).toAbsolutePath().normalize();
    }

    private static FileTime modified(Path p) {
        try {
            return Files.getLastModifiedTime(p);
        } catch (IOException e) {
            return FileTime.fromMillis(0);
        }
    }

    /** key/value rows of a summary.csv (columns metric,value); empty when the file does not exist. */
    static java.util.Map<String, String> summary(Path dir) throws IOException {
        java.util.Map<String, String> values = new java.util.LinkedHashMap<>();
        Path file = dir.resolve("summary.csv");
        if (!Files.isRegularFile(file)) return values;
        try (Csv.Reader reader = new Csv.Reader(file)) {
            List<String> header = reader.header();
            if (header.size() < 2) return values;
            java.util.Map<String, String> row;
            while ((row = reader.next()) != null) values.put(row.get(header.get(0)), row.get(header.get(1)));
        }
        return values;
    }
}
