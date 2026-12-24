package com.sapcommerce.pickup;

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
 * Joins deprecated_related_extensions.csv and storefront_related_extensions.csv by extension name (without case) and
 * decides from is-deprecated-effected and is-storefront-related whether the extension needs a migration investigation
 * (TRUE when one of them is TRUE) and how to migrate it.
 * <p>
 * An extension that is not active in one of the files gets {@link #NOT_ACTIVE} and {@link Methods#notActive()}. When it is
 * missing in one of the files, or a value is not known, both result columns stay empty and the result is not complete.
 */
public final class InvestigationTargetPickup {
    public static final String RESULT_CSV = "investigation_target_extensions.csv";
    public static final String NOT_ACTIVE = "(Not Active)";
    static final String DEPRECATED_CSV = "deprecated_related_extensions.csv", STOREFRONT_CSV = "storefront_related_extensions.csv";
    static final String DEPRECATED_TOOL = "deprecated_related_extensions", STOREFRONT_TOOL = "storefront-related-extensions";
    static final String DEPRECATED = "is-deprecated-effected", STOREFRONT = "is-storefront-related";
    /** What the two tools write for an extension that is not active, in lower case. */
    private static final Set<String> INACTIVE_VALUES = Set.of("(not activated)", "(not active)");

    private InvestigationTargetPickup() {
    }

    /**
     * The migration-method of each combination, named by is-deprecated-effected and is-storefront-related, and of an
     * extension that is not active.
     */
    public record Methods(String trueTrue, String trueFalse, String falseTrue, String falseFalse, String notActive) {
    }

    /**
     * @param deprecatedReport deprecated_related_extensions.csv, a result folder, or the reports folder (latest result)
     * @param storefrontReport storefront_related_extensions.csv, a result folder, or the reports folder (latest result)
     * @param outRoot          parent of the result folder
     */
    public record Options(Path deprecatedReport, Path storefrontReport, Methods methods, Path outRoot) {
    }

    /** One output row. deprecated and storefront are the values of the input files, empty when missing there. */
    public record Row(String extension, String deprecated, String storefront, String needed, String method) {
    }

    /** complete: false when a row could not be judged, or an input is itself marked complete=false. */
    public record Result(Path reportDir, Path deprecatedCsv, Path storefrontCsv, List<Row> rows, boolean complete,
                         List<String> warnings) {
        public long count(String needed) {
            return rows.stream().filter(r -> r.needed().equals(needed)).count();
        }
    }

    private record Value(String extension, String value) {
    }

    public static Result run(Options o) throws IOException {
        List<String> warnings = new ArrayList<>();
        Path deprecatedCsv = ReportLocator.locate(o.deprecatedReport(), DEPRECATED_CSV, DEPRECATED_TOOL);
        Path storefrontCsv = ReportLocator.locate(o.storefrontReport(), STOREFRONT_CSV, STOREFRONT_TOOL);
        boolean complete = checkSummaries(deprecatedCsv, storefrontCsv, warnings);
        Map<String, Value> deprecated = read(deprecatedCsv, DEPRECATED, warnings);
        Map<String, Value> storefront = read(storefrontCsv, STOREFRONT, warnings);

        Set<String> keys = new LinkedHashSet<>(deprecated.keySet());
        keys.addAll(storefront.keySet());
        List<Row> rows = new ArrayList<>();
        List<String> notInDeprecated = new ArrayList<>(), notInStorefront = new ArrayList<>(),
                unknown = new ArrayList<>(), activeInOne = new ArrayList<>();
        for (String key : keys) {
            Value d = deprecated.get(key), s = storefront.get(key);
            String name = (d != null ? d : s).extension();
            if (d == null) notInDeprecated.add(name);
            if (s == null) notInStorefront.add(name);
            String dv = d == null ? "" : d.value(), sv = s == null ? "" : s.value();
            String needed = "", method = "";
            if (d != null && s != null) {
                if (!known(dv) || !known(sv)) {
                    unknown.add(name);
                } else if (inactive(dv) || inactive(sv)) {
                    needed = NOT_ACTIVE;
                    method = o.methods().notActive();
                    if (inactive(dv) != inactive(sv)) activeInOne.add(name);
                } else {
                    boolean de = isTrue(dv), st = isTrue(sv);
                    needed = de || st ? "TRUE" : "FALSE";
                    Methods m = o.methods();
                    method = de ? (st ? m.trueTrue() : m.trueFalse()) : (st ? m.falseTrue() : m.falseFalse());
                }
            }
            rows.add(new Row(name, dv, sv, needed, method));
        }
        if (rows.isEmpty()) warnings.add("no extension in the input files");
        warnNames(warnings, notInDeprecated, "extension(s) are not in " + DEPRECATED_CSV + ": not judged");
        warnNames(warnings, notInStorefront, "extension(s) are not in " + STOREFRONT_CSV + ": not judged");
        warnNames(warnings, unknown, "extension(s) have a value other than TRUE, FALSE or not active: not judged");
        warnNames(warnings, activeInOne, "extension(s) are not active in only one of the input files"
                + " (results of different runs): " + NOT_ACTIVE);
        complete &= notInDeprecated.isEmpty() && notInStorefront.isEmpty() && unknown.isEmpty() && activeInOne.isEmpty();

        Files.createDirectories(o.outRoot());
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Path reportDir = Files.createTempDirectory(o.outRoot(), timestamp + "_").toAbsolutePath().normalize();
        Result result = new Result(reportDir, deprecatedCsv, storefrontCsv, List.copyOf(rows), complete, List.copyOf(warnings));
        write(result);
        return result;
    }

    private static Map<String, Value> read(Path csv, String valueColumn, List<String> warnings) throws IOException {
        Map<String, Value> values = new LinkedHashMap<>();
        List<String> duplicates = new ArrayList<>();
        try (Csv.Reader reader = Csv.openDetected(csv)) {
            List<String> h = reader.next();
            if (h == null) throw new IOException("Empty CSV: " + csv);
            int extension = column(h, "extension", csv), value = column(h, valueColumn, csv);
            List<String> r;
            while ((r = reader.next()) != null) {
                if (Csv.blank(r)) continue;
                String name = get(r, extension);
                if (values.putIfAbsent(name.toLowerCase(Locale.ROOT), new Value(name, get(r, value))) != null)
                    duplicates.add(name);
            }
        }
        warnNames(warnings, duplicates, "duplicate row(s) in " + csv.getFileName() + ": only the first is used");
        return values;
    }

    /** False when an input is marked complete=false. Also warns when the inputs come from different extension-analyzer results. */
    private static boolean checkSummaries(Path deprecatedCsv, Path storefrontCsv, List<String> warnings) throws IOException {
        Map<String, String> d = ReportLocator.summary(deprecatedCsv.getParent()), s = ReportLocator.summary(storefrontCsv.getParent());
        String da = d.get("extension_activation_csv"), sa = s.get("extension_activation_csv");
        if (da != null && sa != null && !da.equalsIgnoreCase(sa))
            warnings.add("the two inputs used different extension-analyzer results (" + da + " / " + sa
                    + "): extensions and active states may not match");
        boolean complete = true;
        if ("false".equalsIgnoreCase(d.get("complete"))) {
            complete = false;
            warnings.add(DEPRECATED_TOOL + " summary.csv: complete=false (" + DEPRECATED + "=FALSE may only mean not investigated)");
        }
        if ("false".equalsIgnoreCase(s.get("complete"))) {
            complete = false;
            warnings.add(STOREFRONT_TOOL + " summary.csv: complete=false (" + STOREFRONT + "=FALSE may only mean not investigated)");
        }
        return complete;
    }

    private static void write(Result r) throws IOException {
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve(RESULT_CSV))) {
            Csv.row(out, "extension", DEPRECATED, STOREFRONT, "is-investigation-needed", "migration-method");
            for (Row x : r.rows()) Csv.row(out, x.extension(), x.deprecated(), x.storefront(), x.needed(), x.method());
        }
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("summary.csv"))) {
            Csv.row(out, "metric", "value");
            Csv.row(out, "deprecated_related_extensions_csv", r.deprecatedCsv());
            Csv.row(out, "storefront_related_extensions_csv", r.storefrontCsv());
            Csv.row(out, "extensions", r.rows().size());
            for (String value : List.of("TRUE", "FALSE", NOT_ACTIVE))
                Csv.row(out, "is-investigation-needed " + value, r.count(value));
            Csv.row(out, "not_judged", r.count(""));
            Csv.row(out, "complete", r.complete());
            for (String w : r.warnings()) Csv.row(out, "warning", w);
        }
    }

    private static boolean isTrue(String value) {
        return value.equalsIgnoreCase("TRUE");
    }

    private static boolean inactive(String value) {
        return INACTIVE_VALUES.contains(value.toLowerCase(Locale.ROOT));
    }

    private static boolean known(String value) {
        return isTrue(value) || value.equalsIgnoreCase("FALSE") || inactive(value);
    }

    private static void warnNames(List<String> warnings, List<String> names, String message) {
        if (!names.isEmpty()) warnings.add(names.size() + " " + message + " [" + String.join(";", names) + "]");
    }

    private static int column(List<String> header, String name, Path csv) throws IOException {
        for (int i = 0; i < header.size(); i++) if (header.get(i).trim().equalsIgnoreCase(name)) return i;
        throw new IOException("Column '" + name + "' missing in " + csv + " (header: " + header + ")");
    }

    private static String get(List<String> row, int column) {
        return column < row.size() ? row.get(column).trim() : "";
    }
}
