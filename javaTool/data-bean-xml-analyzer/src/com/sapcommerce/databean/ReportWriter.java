package com.sapcommerce.databean;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Writes one timestamped report folder per run (UTF-8 BOM, CRLF, every value quoted). */
public final class ReportWriter {
    public static final List<String> FILES = List.of("bean-xml-files.csv", "data-beans.csv", "data-bean-classes.csv",
            "targets.csv", "summary.csv");
    static final List<String> KINDS = List.of("bean", "event", "enum");
    static final int MAX_EXAMPLES = 3;

    private ReportWriter() {
    }

    static Path createDirectory(Path outRoot) throws IOException {
        Files.createDirectories(outRoot);
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        return Files.createTempDirectory(outRoot, timestamp + "_").toAbsolutePath().normalize();
    }

    static void write(Path dir, DataBeanXmlAnalyzer.Result r) throws IOException {
        try {
            xmlFiles(dir.resolve("bean-xml-files.csv"), r);
            beans(dir.resolve("data-beans.csv"), r);
            classes(dir.resolve("data-bean-classes.csv"), r);
            targets(dir.resolve("targets.csv"), r);
            summary(dir.resolve("summary.csv"), r);
        } catch (IOException e) {
            throw new IOException("Report write failed; partial files may exist at " + dir + ": " + e.getMessage(), e);
        }
    }

    private static void xmlFiles(Path file, DataBeanXmlAnalyzer.Result r) throws IOException {
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "extension", "extension_relative_dir", "relative_path", "file_path", "generated_source",
                    "status", "bean_count", "event_count", "enum_count", "message");
            for (DataBeanXmlAnalyzer.FileResult f : r.files()) {
                DataBeanXmlAnalyzer.XmlFile x = f.file();
                Csv.row(out, x.extension(), x.extensionRelativeDir(), x.relativePath(), x.filePath(), x.generatedSource(),
                        f.parsed().status(), f.count("bean"), f.count("event"), f.count("enum"), f.parsed().message());
            }
        }
    }

    private static void beans(Path file, DataBeanXmlAnalyzer.Result r) throws IOException {
        List<DataBeanXmlAnalyzer.Bean> beans = r.beans();
        Map<String, Set<String>> byClass = DataBeanXmlAnalyzer.extensionsByClass(beans);
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "extension", "extension_relative_dir", "relative_path", "file_path", "generated_source", "line",
                    "kind", "class", "raw_class", "simple_name", "extends", "template", "abstract", "deprecated",
                    "member_count", "members", "other_extensions", "description");
            for (DataBeanXmlAnalyzer.Bean b : beans) {
                DataBeanXmlAnalyzer.XmlFile x = b.file().file();
                DataBeanXmlParser.Definition d = b.definition();
                List<String> others = new ArrayList<>(byClass.getOrDefault(d.rawClass(), Set.of()));
                others.remove(x.extension());
                Csv.row(out, x.extension(), x.extensionRelativeDir(), x.relativePath(), x.filePath(), x.generatedSource(),
                        d.line(), d.kind(), d.className(), d.rawClass(), d.simpleName(), d.extendsClass(), d.template(),
                        d.isAbstract(), d.deprecated(), d.members().size(), String.join(";", d.members()),
                        String.join(";", others), d.description());
            }
        }
    }

    /** Per class over all targets: where it is defined (merged definitions). Defined by the most extensions first. */
    private static void classes(Path file, DataBeanXmlAnalyzer.Result r) throws IOException {
        Map<String, List<DataBeanXmlAnalyzer.Bean>> byClass = new TreeMap<>();
        for (DataBeanXmlAnalyzer.Bean b : r.beans())
            byClass.computeIfAbsent(b.definition().rawClass(), k -> new ArrayList<>()).add(b);
        List<Map.Entry<String, List<DataBeanXmlAnalyzer.Bean>>> sorted = new ArrayList<>(byClass.entrySet());
        sorted.sort(Comparator.<Map.Entry<String, List<DataBeanXmlAnalyzer.Bean>>>comparingLong(e -> extensions(e.getValue()).size())
                .reversed().thenComparing(Map.Entry::getKey));
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "raw_class", "simple_name", "kinds", "definition_count", "extension_count", "extensions",
                    "extends", "member_count", "examples");
            for (Map.Entry<String, List<DataBeanXmlAnalyzer.Bean>> e : sorted) {
                List<DataBeanXmlAnalyzer.Bean> bs = e.getValue();
                Set<String> members = new LinkedHashSet<>();
                for (DataBeanXmlAnalyzer.Bean b : bs) members.addAll(b.definition().members());
                Csv.row(out, e.getKey(), bs.get(0).definition().simpleName(),
                        bs.stream().map(b -> b.definition().kind()).distinct().sorted().collect(Collectors.joining(";")),
                        bs.size(), extensions(bs).size(), String.join(";", extensions(bs)),
                        bs.stream().map(b -> b.definition().extendsClass()).filter(s -> !s.isEmpty()).distinct()
                                .collect(Collectors.joining(";")),
                        members.size(),
                        bs.stream().limit(MAX_EXAMPLES).map(b -> b.file().file().extension() + ":"
                                + b.file().file().relativePath() + ":" + b.definition().line()).collect(Collectors.joining(";")));
            }
        }
    }

    private static Set<String> extensions(List<DataBeanXmlAnalyzer.Bean> bs) {
        Set<String> s = new LinkedHashSet<>();
        for (DataBeanXmlAnalyzer.Bean b : bs) s.add(b.file().file().extension());
        return s;
    }

    private static void targets(Path file, DataBeanXmlAnalyzer.Result r) throws IOException {
        Map<String, List<DataBeanXmlAnalyzer.FileResult>> byExtension = new LinkedHashMap<>();
        for (DataBeanXmlAnalyzer.FileResult f : r.files())
            byExtension.computeIfAbsent(f.file().extension(), k -> new ArrayList<>()).add(f);
        try (BufferedWriter out = Csv.writer(file)) {
            List<Object> header = new ArrayList<>(List.of("extension", "status", "report_files", "beans_xml_files",
                    "excluded_beans_xml_files", "data_bean_xml_files", "failed_files"));
            header.addAll(KINDS);
            Csv.row(out, header);
            for (DataBeanXmlAnalyzer.Target t : r.targets()) {
                List<DataBeanXmlAnalyzer.FileResult> fs = byExtension.getOrDefault(t.name(), List.of());
                List<Object> row = new ArrayList<>(List.of(t.name(), t.status(), t.reportFiles(), t.xmlFiles(),
                        t.excludedXmlFiles(),
                        fs.stream().filter(f -> DataBeanXmlParser.DATA_BEAN_XML.equals(f.parsed().status())).count(),
                        fs.stream().filter(f -> !f.parsed().read()).count()));
                for (String k : KINDS) row.add(fs.stream().mapToLong(f -> f.count(k)).sum());
                Csv.row(out, row);
            }
        }
    }

    private static void summary(Path file, DataBeanXmlAnalyzer.Result r) throws IOException {
        DataBeanXmlAnalyzer.Options o = r.options();
        List<DataBeanXmlAnalyzer.Bean> beans = r.beans();
        try (BufferedWriter out = Csv.writer(file)) {
            Csv.row(out, "metric", "value");
            Csv.row(out, "resource_files_csv", r.resourceFilesCsv());
            Csv.row(out, "source_scan_complete", r.sourceSummary().getOrDefault("scan_complete", ""));
            Csv.row(out, "target_mode", o.targets().isEmpty() ? "ALL_IN_REPORT" : "SPECIFIED");
            Csv.row(out, "target_count", r.targets().size());
            Csv.row(out, "targets_not_in_report", r.targets().stream().filter(t -> "NOT_IN_REPORT".equals(t.status())).count());
            Csv.row(out, "excluded_dir_names", String.join(";", o.excludedDirs()));
            Csv.row(out, "beans_xml_files", r.files().size());
            for (String status : List.of(DataBeanXmlParser.DATA_BEAN_XML, DataBeanXmlParser.NOT_DATA_BEAN_XML,
                    DataBeanXmlParser.NOT_FOUND, DataBeanXmlParser.READ_ERROR, DataBeanXmlParser.PARSE_ERROR))
                Csv.row(out, "files_" + status, r.files().stream().filter(f -> f.parsed().status().equals(status)).count());
            for (String k : KINDS) Csv.row(out, "definitions_" + k, beans.stream().filter(b -> b.definition().kind().equals(k)).count());
            Map<String, Set<String>> byClass = DataBeanXmlAnalyzer.extensionsByClass(beans);
            Csv.row(out, "distinct_classes", byClass.size());
            Csv.row(out, "classes_defined_in_several_extensions", byClass.values().stream().filter(s -> s.size() > 1).count());
            Csv.row(out, "complete", r.complete());
            for (String w : r.warnings()) Csv.row(out, "warning", w);
        }
    }
}
