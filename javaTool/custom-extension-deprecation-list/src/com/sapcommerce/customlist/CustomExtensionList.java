package com.sapcommerce.customlist;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Lists every extension under bin/custom (extension-activation.csv of extension-analyzer) with
 * <ul>
 * <li>is-active: FALSE only when its selection_status is NOT_SELECTED</li>
 * <li>is-deprecated-effected: TRUE when it is an "Investigation target extension" of a row of agg_extension_result.csv
 * (extension-deprecation-by-sap) with in_route = TRUE, an extension_status that starts with ACTIVE, and the given
 * "Reason for deprecation"</li>
 * <li>is-investigation-needed: TRUE only when both are TRUE</li>
 * </ul>
 */
public final class CustomExtensionList {
    public static final String LIST_CSV = "custom-extensions.csv", FILTERED_CSV = "filtered-deprecations.csv";
    static final String AGG_CSV = "agg_extension_result.csv", ACTIVATION_CSV = "extension-activation.csv";
    static final String DEPRECATION_TOOL = "extension-deprecation-by-sap", EXTENSION_TOOL = "extension-analyzer";
    static final String TARGET = "Investigation target extension", IN_ROUTE = "in_route", STATUS = "extension_status",
            REASON = "Reason for deprecation";
    private static final String CUSTOM_DIR = "bin/custom/";

    private CustomExtensionList() {
    }

    /**
     * @param deprecationReport agg_extension_result.csv, a result folder, or the reports folder (latest result)
     * @param extensionReport   extension-activation.csv, a result folder, or the reports folder (latest result)
     * @param reason            the "Reason for deprecation" to extract (whole text; case and white space ignored)
     * @param outRoot           parent of the result folder
     */
    public record Options(Path deprecationReport, Path extensionReport, String reason, Path outRoot) {
    }

    /** One row of custom-extensions.csv. investigated: it is a target in agg_extension_result.csv (any row). */
    public record Extension(String name, String selectionStatus, boolean active, boolean effected, boolean investigated) {
        /** is-investigation-needed: active and affected by a deprecated extension. */
        public boolean investigationNeeded() {
            return active && effected;
        }
    }

    /** otherReasons: reasons of the rows that met the other two conditions but not the reason, with their row count. */
    public record Result(Path reportDir, Path aggCsv, Path activationCsv, List<Extension> extensions, int aggRows,
                         int filteredRows, Map<String, Integer> otherReasons, List<String> warnings) {
        /** False when an active extension was not investigated: its is-deprecated-effected = FALSE is not reliable. */
        public boolean complete() {
            return extensions.stream().noneMatch(e -> e.active() && !e.investigated());
        }
    }

    public static Result run(Options o) throws IOException {
        List<String> warnings = new ArrayList<>();
        Path aggCsv = ReportLocator.locate(o.deprecationReport(), AGG_CSV, DEPRECATION_TOOL);
        Path activationCsv = ReportLocator.locate(o.extensionReport(), ACTIVATION_CSV, EXTENSION_TOOL);
        checkSummaries(aggCsv, activationCsv, warnings);

        // 1) Rows of agg_extension_result.csv that meet the three conditions
        List<String> aggHeader;
        List<List<String>> filtered = new ArrayList<>();
        Set<String> investigated = new LinkedHashSet<>(), effected = new LinkedHashSet<>();
        Map<String, Integer> otherReasons = new LinkedHashMap<>();
        int aggRows = 0;
        String wantedReason = text(o.reason());
        try (Csv.Reader reader = Csv.openDetected(aggCsv)) {
            aggHeader = header(reader, aggCsv);
            int target = column(aggHeader, TARGET, aggCsv), inRoute = column(aggHeader, IN_ROUTE, aggCsv),
                    status = column(aggHeader, STATUS, aggCsv), reason = column(aggHeader, REASON, aggCsv);
            List<String> r;
            while ((r = reader.next()) != null) {
                if (Csv.blank(r)) continue;
                aggRows++;
                String name = key(get(r, target));
                investigated.add(name);
                if (!get(r, inRoute).trim().equalsIgnoreCase("TRUE")
                        || !get(r, status).trim().toUpperCase(Locale.ROOT).startsWith("ACTIVE")) continue;
                if (!text(get(r, reason)).equals(wantedReason)) {
                    otherReasons.merge(get(r, reason).trim(), 1, Integer::sum);
                    continue;
                }
                filtered.add(r);
                effected.add(name);
            }
        }
        if (filtered.isEmpty())
            warnings.add("no row of " + AGG_CSV + " meets the conditions: every is-deprecated-effected is FALSE"
                    + (otherReasons.isEmpty() ? "" : " (compare the reason with other_reason in summary.csv)"));

        // 2) Every extension under bin/custom
        List<Extension> extensions = new ArrayList<>();
        try (Csv.Reader reader = Csv.openDetected(activationCsv)) {
            List<String> h = header(reader, activationCsv);
            int extension = column(h, "extension", activationCsv), selection = column(h, "selection_status", activationCsv),
                    dir = column(h, "relative_dir", activationCsv);
            List<String> r;
            while ((r = reader.next()) != null) {
                if (Csv.blank(r) || !underCustom(get(r, dir))) continue;
                String name = get(r, extension).trim(), s = get(r, selection).trim();
                extensions.add(new Extension(name, s, !s.equalsIgnoreCase("NOT_SELECTED"),
                        effected.contains(key(name)), investigated.contains(key(name))));
            }
        }
        if (extensions.isEmpty()) warnings.add("no extension under bin/custom in " + activationCsv);
        warnNames(warnings, extensions.stream().filter(e -> e.selectionStatus().equalsIgnoreCase("UNKNOWN")),
                "extension(s) with selection_status=UNKNOWN: is-active is TRUE because only NOT_SELECTED is FALSE");
        warnNames(warnings, extensions.stream().filter(e -> e.active() && !e.investigated()),
                "active extension(s) are not in " + AGG_CSV + ": is-deprecated-effected=FALSE only means not investigated");
        warnNames(warnings, extensions.stream().filter(e -> !e.active() && !e.investigated()),
                "inactive extension(s) are not in " + AGG_CSV + ": is-deprecated-effected=FALSE only means not investigated");

        // 3) CSV
        Files.createDirectories(o.outRoot());
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Path reportDir = Files.createTempDirectory(o.outRoot(), timestamp + "_").toAbsolutePath().normalize();
        Result result = new Result(reportDir, aggCsv, activationCsv, extensions, aggRows, filtered.size(), otherReasons, warnings);
        try (BufferedWriter out = Csv.writer(reportDir.resolve(LIST_CSV))) {
            Csv.row(out, "extension", "is-active", "is-deprecated-effected", "is-investigation-needed");
            for (Extension e : extensions) Csv.row(out, e.name(), bool(e.active()), bool(e.effected()), bool(e.investigationNeeded()));
        }
        try (BufferedWriter out = Csv.writer(reportDir.resolve(FILTERED_CSV))) {
            Csv.row(out, aggHeader.toArray());
            for (List<String> r : filtered) Csv.row(out, r.toArray());
        }
        writeSummary(result, o);
        return result;
    }

    private static void checkSummaries(Path aggCsv, Path activationCsv, List<String> warnings) throws IOException {
        Map<String, String> deprecation = ReportLocator.summary(aggCsv.getParent());
        String used = deprecation.get("extension_activation_csv");
        if (used != null && !samePath(used, activationCsv))
            warnings.add(DEPRECATION_TOOL + " used another " + EXTENSION_TOOL + " result (" + used
                    + "): is-active and is-deprecated-effected may not match");
        if ("false".equalsIgnoreCase(deprecation.get("complete")))
            warnings.add(DEPRECATION_TOOL + " summary.csv: complete=false (some targets have no route, see its targets.csv)");
        Map<String, String> extension = ReportLocator.summary(activationCsv.getParent());
        for (String metric : List.of("scan_complete", "selection_complete"))
            if ("false".equalsIgnoreCase(extension.get(metric)))
                warnings.add(EXTENSION_TOOL + " summary.csv: " + metric + "=false (extensions may be missing or is-active may be wrong)");
    }

    private static void warnNames(List<String> warnings, java.util.stream.Stream<Extension> found, String message) {
        List<String> names = found.map(Extension::name).toList();
        if (!names.isEmpty()) warnings.add(names.size() + " " + message + " [" + String.join(";", names) + "]");
    }

    private static void writeSummary(Result r, Options o) throws IOException {
        List<Extension> all = r.extensions();
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("summary.csv"))) {
            Csv.row(out, "metric", "value");
            Csv.row(out, "agg_extension_result_csv", r.aggCsv());
            Csv.row(out, "extension_activation_csv", r.activationCsv());
            Csv.row(out, "condition_reason", o.reason());
            Csv.row(out, "agg_rows", r.aggRows());
            Csv.row(out, "filtered_rows", r.filteredRows());
            Csv.row(out, "custom_extensions", all.size());
            Csv.row(out, "active", all.stream().filter(Extension::active).count());
            Csv.row(out, "deprecated_effected", all.stream().filter(Extension::effected).count());
            Csv.row(out, "investigation_needed", all.stream().filter(Extension::investigationNeeded).count());
            Csv.row(out, "complete", r.complete());
            for (Map.Entry<String, Integer> e : r.otherReasons().entrySet())
                Csv.row(out, "other_reason", e.getValue() + " rows: " + e.getKey());
            for (String w : r.warnings()) Csv.row(out, "warning", w);
        }
    }

    private static List<String> header(Csv.Reader reader, Path csv) throws IOException {
        List<String> header = reader.next();
        if (header == null) throw new IOException("Empty CSV: " + csv);
        return header;
    }

    private static int column(List<String> header, String name, Path csv) throws IOException {
        for (int i = 0; i < header.size(); i++) if (header.get(i).trim().equalsIgnoreCase(name)) return i;
        throw new IOException("Column '" + name + "' missing in " + csv + " (header: " + header + ")");
    }

    private static String get(List<String> row, int column) {
        return column < row.size() ? row.get(column) : "";
    }

    static boolean underCustom(String relativeDir) {
        return relativeDir.trim().replace('\\', '/').toLowerCase(Locale.ROOT).startsWith(CUSTOM_DIR);
    }

    /** Text without white space (also no-break spaces and line breaks) and in lower case, to compare reasons. */
    private static String text(String s) {
        return s.replaceAll("[\\s\\u00A0]+", "").toLowerCase(Locale.ROOT);
    }

    private static String key(String name) {
        return name.trim().toLowerCase(Locale.ROOT);
    }

    private static String bool(boolean b) {
        return b ? "TRUE" : "FALSE";
    }

    private static boolean samePath(String a, Path b) {
        try {
            return Path.of(a).toAbsolutePath().normalize().equals(b);
        } catch (RuntimeException e) {
            return false;
        }
    }
}
