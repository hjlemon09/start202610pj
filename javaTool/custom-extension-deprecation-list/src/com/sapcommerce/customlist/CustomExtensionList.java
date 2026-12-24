package com.sapcommerce.customlist;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Lists every "Investigation target extension" of agg_extension_result.csv (extension-deprecation-by-sap) that is under
 * bin/custom (investigation_target_relative_path), once, with
 * <ul>
 * <li>is-deprecated-effected: TRUE when one of its rows has in_route = TRUE, an extension_status that starts with
 * ACTIVE, and the given "Reason for deprecation"</li>
 * </ul>
 * An extension is active unless its investigation_target_extension_status is INACTIVE (used for the counts and warnings
 * only).
 */
public final class CustomExtensionList {
    public static final String LIST_CSV = "custom-extensions.csv", FILTERED_CSV = "filtered-deprecations.csv";
    static final String AGG_CSV = "agg_extension_result.csv";
    static final String DEPRECATION_TOOL = "extension-deprecation-by-sap";
    static final String TARGET = "Investigation target extension", TARGET_DIR = "investigation_target_relative_path",
            TARGET_STATUS = "investigation_target_extension_status", IN_ROUTE = "in_route", STATUS = "extension_status",
            REASON = "Reason for deprecation";
    private static final String CUSTOM_DIR = "bin/custom/";

    private CustomExtensionList() {
    }

    /**
     * @param deprecationReport agg_extension_result.csv, a result folder, or the reports folder (latest result)
     * @param reason            the "Reason for deprecation" to extract (whole text; case and white space ignored)
     * @param outRoot           parent of the result folder
     */
    public record Options(Path deprecationReport, String reason, Path outRoot) {
    }

    /** One row of custom-extensions.csv. status: investigation_target_extension_status. */
    public record Extension(String name, String status, boolean active, boolean effected) {
        /** Active and affected by a deprecated extension (count in summary.csv). */
        public boolean investigationNeeded() {
            return active && effected;
        }
    }

    /** otherReasons: reasons of the rows that met the other conditions but not the reason, with their row count. */
    public record Result(Path reportDir, Path aggCsv, List<Extension> extensions, int aggRows, int filteredRows,
                         Map<String, Integer> otherReasons, boolean allTargets, List<String> warnings) {
        /**
         * False when extensions of bin/custom may be missing: extension-deprecation-by-sap was run for named targets
         * only (allTargets = false), or there is none.
         */
        public boolean complete() {
            return allTargets && !extensions.isEmpty();
        }
    }

    public static Result run(Options o) throws IOException {
        List<String> warnings = new ArrayList<>();
        Path aggCsv = ReportLocator.locate(o.deprecationReport(), AGG_CSV, DEPRECATION_TOOL);
        boolean allTargets = checkSummary(aggCsv, warnings);

        // 1) Rows of agg_extension_result.csv that meet the four conditions, and every target under bin/custom
        List<String> aggHeader;
        List<List<String>> filtered = new ArrayList<>();
        Map<String, String[]> targets = new LinkedHashMap<>(); // key -> name, status
        Set<String> effected = new HashSet<>();
        Map<String, Integer> otherReasons = new LinkedHashMap<>();
        int aggRows = 0;
        String wantedReason = text(o.reason());
        try (Csv.Reader reader = Csv.openDetected(aggCsv)) {
            aggHeader = header(reader, aggCsv);
            int target = column(aggHeader, TARGET, aggCsv), inRoute = column(aggHeader, IN_ROUTE, aggCsv),
                    status = column(aggHeader, STATUS, aggCsv), reason = column(aggHeader, REASON, aggCsv);
            for (String added : List.of(TARGET_DIR, TARGET_STATUS))
                if (aggHeader.stream().noneMatch(h -> h.trim().equalsIgnoreCase(added)))
                    throw new IOException("Column '" + added + "' missing in " + aggCsv + ": result of an older "
                            + DEPRECATION_TOOL + ", run it again");
            int targetDir = column(aggHeader, TARGET_DIR, aggCsv), targetStatus = column(aggHeader, TARGET_STATUS, aggCsv);
            List<String> r;
            while ((r = reader.next()) != null) {
                if (Csv.blank(r)) continue;
                aggRows++;
                if (!underCustom(get(r, targetDir))) continue;
                String name = key(get(r, target));
                targets.putIfAbsent(name, new String[] {get(r, target).trim(), get(r, targetStatus).trim()});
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

        // 2) The extensions of bin/custom, in the order of the file
        List<Extension> extensions = new ArrayList<>();
        for (Map.Entry<String, String[]> t : targets.entrySet()) {
            String status = t.getValue()[1];
            extensions.add(new Extension(t.getValue()[0], status, !status.equalsIgnoreCase("INACTIVE"),
                    effected.contains(t.getKey())));
        }
        if (extensions.isEmpty()) warnings.add("no investigation target under bin/custom in " + aggCsv);
        List<String> unknown = extensions.stream().filter(e -> e.active() && !e.status().toUpperCase(Locale.ROOT).startsWith("ACTIVE"))
                .map(Extension::name).toList();
        if (!unknown.isEmpty())
            warnings.add(unknown.size() + " extension(s) with " + TARGET_STATUS + "=UNKNOWN: counted as active because only"
                    + " INACTIVE is inactive [" + String.join(";", unknown) + "]");

        // 3) CSV
        Files.createDirectories(o.outRoot());
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Path reportDir = Files.createTempDirectory(o.outRoot(), timestamp + "_").toAbsolutePath().normalize();
        Result result = new Result(reportDir, aggCsv, extensions, aggRows, filtered.size(), otherReasons, allTargets, warnings);
        try (BufferedWriter out = Csv.writer(reportDir.resolve(LIST_CSV))) {
            Csv.row(out, "extension", "is-deprecated-effected");
            for (Extension e : extensions) Csv.row(out, e.name(), bool(e.effected()));
        }
        try (BufferedWriter out = Csv.writer(reportDir.resolve(FILTERED_CSV))) {
            Csv.row(out, aggHeader.toArray());
            for (List<String> r : filtered) Csv.row(out, r.toArray());
        }
        writeSummary(result, o);
        return result;
    }

    /** Adds the warnings about the result of extension-deprecation-by-sap; false when it was run for named targets only. */
    private static boolean checkSummary(Path aggCsv, List<String> warnings) throws IOException {
        Map<String, String> summary = ReportLocator.summary(aggCsv.getParent());
        if ("false".equalsIgnoreCase(summary.get("complete")))
            warnings.add(DEPRECATION_TOOL + " summary.csv: complete=false (some targets have no route, see its targets.csv)");
        String names = summary.getOrDefault("condition_names", "").trim();
        if (names.isEmpty()) return true;
        warnings.add(DEPRECATION_TOOL + " was run for named targets only (" + names + "): the other extensions of"
                + " bin/custom are not in " + LIST_CSV);
        return false;
    }

    private static void writeSummary(Result r, Options o) throws IOException {
        List<Extension> all = r.extensions();
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("summary.csv"))) {
            Csv.row(out, "metric", "value");
            Csv.row(out, "agg_extension_result_csv", r.aggCsv());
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
}
