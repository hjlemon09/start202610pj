package com.sapcommerce.databean;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * For the {@code *-beans.xml} files of extensions: every data bean (DTO), event and enum definition.
 * <p>
 * The file list comes from resource-files.csv of extension-resource-analyzer; each file is read from its
 * {@code file_path}.
 */
public final class DataBeanXmlAnalyzer {
    private static final Pattern REPORT_DIR = Pattern.compile("^\\d{8}_\\d{6}_.*");
    static final String RESOURCE_FILES = "resource-files.csv";
    /** File names (case-insensitive) read as candidates: SAP names them {@code <extension>-beans.xml}. */
    static final String FILE_SUFFIX = "beans.xml";

    /**
     * @param resourceReport resource-files.csv, one extension-resource-analyzer result folder, or its reports folder
     *                       (the latest result folder is used)
     * @param targets        extension names; empty = every extension in resource-files.csv
     * @param excludedDirs   folder names (case-insensitive) anywhere in relative_path whose files are ignored
     */
    public record Options(Path resourceReport, List<String> targets, Set<String> excludedDirs, Path outRoot) {
        public Options {
            targets = List.copyOf(new LinkedHashSet<>(targets.stream().map(String::trim).filter(s -> !s.isEmpty()).toList()));
            Set<String> lower = new LinkedHashSet<>();
            for (String d : excludedDirs) if (!d.isBlank()) lower.add(d.trim().toLowerCase(Locale.ROOT));
            excludedDirs = Collections.unmodifiableSet(lower);
        }
    }

    /** One {@code *beans.xml} row of resource-files.csv. */
    public record XmlFile(String extension, String extensionRelativeDir, String relativePath, String filePath,
            String generatedSource) {
    }

    /** {@code status}: FOUND, NO_BEANS_XML (extension in the report, no *beans.xml) or NOT_IN_REPORT. */
    public record Target(String name, String status, long reportFiles, int xmlFiles, int excludedXmlFiles) {
    }

    public record FileResult(XmlFile file, DataBeanXmlParser.Parsed parsed) {
        long count(String kind) {
            return parsed.definitions().stream().filter(d -> d.kind().equals(kind)).count();
        }
    }

    /** One definition with its file. */
    public record Bean(FileResult file, DataBeanXmlParser.Definition definition) {
    }

    public record Result(Path reportDir, Path resourceFilesCsv, Map<String, String> sourceSummary, Options options,
            List<Target> targets, List<FileResult> files, List<String> warnings) {
        public List<Bean> beans() {
            List<Bean> out = new ArrayList<>();
            for (FileResult f : files) for (DataBeanXmlParser.Definition d : f.parsed().definitions()) out.add(new Bean(f, d));
            return out;
        }

        /** Files that could not be read or parsed. */
        public long failedFiles() {
            return files.stream().filter(f -> !f.parsed().read()).count();
        }

        public boolean complete() {
            return targets.stream().noneMatch(t -> "NOT_IN_REPORT".equals(t.status())) && failedFiles() == 0
                    && !"false".equals(sourceSummary.get("scan_complete"));
        }
    }

    private DataBeanXmlAnalyzer() {
    }

    public static Result run(Options options) throws IOException {
        Path csv = resolve(options.resourceReport());
        if (csv == null)
            throw new IOException(RESOURCE_FILES + " not found for " + options.resourceReport().toAbsolutePath().normalize()
                    + " (run extension-resource-analyzer first)");
        List<String> warnings = new ArrayList<>();
        Map<String, String> summary = new LinkedHashMap<>();
        Path summaryFile = csv.resolveSibling("summary.csv");
        if (Files.isRegularFile(summaryFile)) {
            for (Map<String, String> r : Csv.read(summaryFile, "metric", "value")) summary.put(r.get("metric"), r.get("value"));
            if ("false".equals(summary.get("scan_complete")))
                warnings.add("extension-resource-analyzer summary.csv says scan_complete=false; some files may be missing"
                        + " (see its scan-failures.csv)");
        } else {
            warnings.add("summary.csv not found next to " + csv + "; completeness of the source report not checked");
        }

        Set<String> wanted = new LinkedHashSet<>(options.targets());
        Map<String, long[]> perExtension = new LinkedHashMap<>(); // {report files, xml files, excluded xml files}
        List<XmlFile> xmlFiles = new ArrayList<>();
        Csv.stream(csv, r -> {
            String ext = r.get("extension");
            if (!wanted.isEmpty() && !wanted.contains(ext)) return;
            long[] c = perExtension.computeIfAbsent(ext, k -> new long[3]);
            c[0]++;
            if (!r.get("file_name").toLowerCase(Locale.ROOT).endsWith(FILE_SUFFIX)) return;
            String rel = r.getOrDefault("relative_path", "");
            if (excluded(rel, options.excludedDirs())) {
                c[2]++;
                return;
            }
            c[1]++;
            xmlFiles.add(new XmlFile(ext, r.getOrDefault("extension_relative_dir", ""), rel, r.getOrDefault("file_path", ""),
                    r.getOrDefault("generated_source", "")));
        }, "extension", "file_name", "relative_path", "file_path");

        List<Target> targets = new ArrayList<>();
        for (String name : wanted.isEmpty() ? perExtension.keySet() : wanted) {
            long[] c = perExtension.get(name);
            if (c == null) targets.add(new Target(name, "NOT_IN_REPORT", 0, 0, 0));
            else targets.add(new Target(name, c[1] > 0 ? "FOUND" : "NO_BEANS_XML", c[0], (int) c[1], (int) c[2]));
        }
        for (Target t : targets)
            if ("NOT_IN_REPORT".equals(t.status()))
                warnings.add("extension '" + t.name() + "' has no row in " + csv
                        + " (not scanned by extension-resource-analyzer, or misspelled)");

        xmlFiles.sort(Comparator.comparing(XmlFile::extension).thenComparing(XmlFile::relativePath));
        List<FileResult> files = new ArrayList<>();
        for (XmlFile f : xmlFiles)
            files.add(new FileResult(f, f.filePath().isEmpty()
                    ? new DataBeanXmlParser.Parsed(DataBeanXmlParser.NOT_FOUND, "file_path is empty in resource-files.csv", List.of())
                    : DataBeanXmlParser.parse(Path.of(f.filePath()))));
        long failed = files.stream().filter(f -> !f.parsed().read()).count();
        if (failed > 0)
            warnings.add(failed + " *beans.xml file(s) could not be read or parsed (status NOT_FOUND / READ_ERROR /"
                    + " PARSE_ERROR in bean-xml-files.csv); their definitions are missing or partial");

        Path dir = ReportWriter.createDirectory(options.outRoot());
        Result result = new Result(dir, csv, summary, options, List.copyOf(targets), List.copyOf(files), List.copyOf(warnings));
        ReportWriter.write(dir, result);
        return result;
    }

    /** Extensions defining each class (raw class name), in file order. */
    static Map<String, Set<String>> extensionsByClass(List<Bean> beans) {
        Map<String, Set<String>> m = new TreeMap<>();
        for (Bean b : beans)
            m.computeIfAbsent(b.definition().rawClass(), k -> new LinkedHashSet<>()).add(b.file().file().extension());
        return m;
    }

    static boolean excluded(String relativePath, Set<String> excludedDirs) {
        if (excludedDirs.isEmpty()) return false;
        String[] parts = relativePath.split("/");
        for (int i = 0; i < parts.length - 1; i++)
            if (excludedDirs.contains(parts[i].toLowerCase(Locale.ROOT))) return true;
        return false;
    }

    /** resource-files.csv itself, a result folder that has one, or the latest result folder under a reports folder. */
    static Path resolve(Path spec) throws IOException {
        Path p = spec.toAbsolutePath().normalize();
        if (Files.isRegularFile(p)) return p;
        if (!Files.isDirectory(p)) return null;
        if (Files.isRegularFile(p.resolve(RESOURCE_FILES))) return p.resolve(RESOURCE_FILES);
        List<Path> candidates = new ArrayList<>();
        try (var s = Files.list(p)) {
            s.filter(d -> Files.isRegularFile(d.resolve(RESOURCE_FILES))).forEach(candidates::add);
        }
        if (candidates.isEmpty()) return null;
        // Result folders are named yyyyMMdd_HHmmss_<id>: the largest name is the latest run.
        List<Path> named = candidates.stream().filter(d -> REPORT_DIR.matcher(d.getFileName().toString()).matches()).toList();
        Path latest = !named.isEmpty() ? Collections.max(named, Comparator.comparing(d -> d.getFileName().toString()))
                : Collections.max(candidates, Comparator.comparing(d -> {
                    try {
                        return Files.getLastModifiedTime(d.resolve(RESOURCE_FILES)).toMillis();
                    } catch (IOException e) {
                        return 0L;
                    }
                }));
        return latest.resolve(RESOURCE_FILES);
    }
}
