package com.sapcommerce.brokeconnections;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reads all_routes.csv of extension-deprecation-by-sap. For each route with is_deprecated_in_route = TRUE and each
 * extension that loses its connection to route_start on that route when the deprecated extensions are removed, writes
 * one row with the alternative routes: the routes with the same route_start that contain the extension before any
 * deprecated extension, so that it stays connected without the deprecated ones.
 */
public final class BrokeConnections {
    public static final String OUTPUT_CSV = "broke-connections.csv";
    static final String INPUT_CSV = "all_routes.csv", INPUT_TOOL = "extension-deprecation-by-sap";
    /** Characters that one Excel cell can hold. */
    public static final int EXCEL_CELL = 32_767;
    private static final int EXCEL_ROWS = 1_048_576;
    private static final String ROUTE_SEPARATOR = " > ";
    /** Written after the name of a deprecated extension in alternative-routes. */
    static final String DEPRECATED_LABEL = " (deprecated)";
    private static final List<String> INPUT_COLUMNS = List.of("route_start", "route_start_relative_path",
            "is_active_route", "route", "is_deprecated_in_route", "deprecated_extensions", "route_brokable_connections");

    private BrokeConnections() {
    }

    /**
     * @param allRoutes    all_routes.csv, a result folder, or the reports folder (latest result)
     * @param maxCellChars longest alternative-routes value; the routes that do not fit are left out. 0: no limit
     * @param outRoot      parent of the result folder
     */
    public record Options(Path allRoutes, int maxCellChars, Path outRoot) {
    }

    /**
     * deprecatedRoutes: rows with is_deprecated_in_route = TRUE; routesWithoutBreak: those of them with nothing after
     * the deprecated extension (no output row). rows, rowsWithAlternative: rows of {@link #OUTPUT_CSV}. pairs,
     * pairsWithAlternative: different (route_start, breakable-connections) of these rows.
     */
    public record Result(Path reportDir, Path inputCsv, long inputRows, long deprecatedRoutes, long routesWithoutBreak,
                         long rows, long rowsWithAlternative, int pairs, int pairsWithAlternative,
                         List<String> warnings) {
    }

    /** One row of all_routes.csv. */
    private record Row(String start, String startPath, String active, String route, boolean deprecated,
                       String deprecatedExtensions, List<String> breakable) {
        List<String> names() {
            return List.of(route.split(ROUTE_SEPARATOR));
        }
    }

    private interface RowAction {
        void accept(Row row) throws IOException;
    }

    /** The alternative routes of one (route_start, breakable extension). */
    private static final class Pair {
        /** Routes that reach the extension before any deprecated extension, with {@link #DEPRECATED_LABEL}. */
        final Set<String> alternatives = new LinkedHashSet<>();
        /** The alternative-routes value, made once. */
        String cell;
    }

    public static Result run(Options o) throws IOException {
        if (o.maxCellChars() < 0) throw new IllegalArgumentException("max cell characters must be 0 or more: " + o.maxCellChars());
        Path input = ReportLocator.locate(o.allRoutes(), INPUT_CSV, INPUT_TOOL);
        List<String> warnings = new ArrayList<>();

        // 1) route_start -> its breakable extensions
        Map<String, Map<String, Pair>> pairs = new LinkedHashMap<>();
        long[] in = new long[3];
        forEachRow(input, row -> {
            in[0]++;
            if (!row.deprecated()) return;
            in[1]++;
            if (row.breakable().isEmpty()) in[2]++;
            for (String b : row.breakable())
                pairs.computeIfAbsent(key(row.start()), k -> new LinkedHashMap<>())
                        .computeIfAbsent(key(b), k -> new Pair());
        });
        if (in[1] == 0) warnings.add("no row with is_deprecated_in_route=TRUE in " + input);

        // 2) the routes of the same route_start that contain them before any deprecated extension
        forEachRow(input, row -> {
            Map<String, Pair> wanted = pairs.get(key(row.start()));
            if (wanted == null) return;
            Set<String> deprecated = new HashSet<>();
            for (String d : split(row.deprecatedExtensions())) deprecated.add(key(d));
            List<String> names = row.names();
            String labelled = null;
            for (int i = 1; i < names.size(); i++) {
                String name = key(names.get(i));
                if (deprecated.contains(name)) break;
                Pair pair = wanted.get(name);
                if (pair == null) continue;
                if (labelled == null)
                    labelled = deprecated.isEmpty() ? row.route() : String.join(ROUTE_SEPARATOR, names.stream()
                            .map(n -> deprecated.contains(key(n)) ? n + DEPRECATED_LABEL : n).toList());
                pair.alternatives.add(labelled);
            }
        });

        // 3) output
        Files.createDirectories(o.outRoot());
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Path reportDir = Files.createTempDirectory(o.outRoot(), timestamp + "_").toAbsolutePath().normalize();
        long[] out = new long[2];
        try (BufferedWriter csv = Csv.writer(reportDir.resolve(OUTPUT_CSV))) {
            Csv.row(csv, "route_start", "route_start_relative_path", "is_active_route", "route", "deprecated_extensions",
                    "breakable-connections", "has-alternative-route", "alternative-route-count", "alternative-routes");
            forEachRow(input, row -> {
                if (!row.deprecated()) return;
                for (String b : row.breakable()) {
                    Pair pair = pairs.get(key(row.start())).get(key(b));
                    boolean found = !pair.alternatives.isEmpty();
                    if (pair.cell == null) pair.cell = cell(pair.alternatives, o.maxCellChars());
                    Csv.row(csv, row.start(), row.startPath(), row.active(), row.route(), row.deprecatedExtensions(), b,
                            found ? "TRUE" : "FALSE", pair.alternatives.size(), pair.cell);
                    out[0]++;
                    if (found) out[1]++;
                }
            });
        }

        List<Pair> all = pairs.values().stream().flatMap(m -> m.values().stream()).toList();
        long cut = all.stream().filter(p -> split(p.cell).size() < p.alternatives.size()).count();
        if (cut > 0)
            warnings.add(cut + " combination(s) of route_start and breakable-connections have more alternative routes than"
                    + " fit in " + o.maxCellChars() + " characters: only the shortest routes are written"
                    + " (alternative-route-count is the number of all)");
        if (out[0] >= EXCEL_ROWS)
            warnings.add(OUTPUT_CSV + " has " + out[0] + " rows: Excel shows only the first " + (EXCEL_ROWS - 1));
        Result result = new Result(reportDir, input, in[0], in[1], in[2], out[0], out[1], all.size(),
                (int) all.stream().filter(p -> !p.alternatives.isEmpty()).count(), warnings);
        writeSummary(result, o);
        return result;
    }

    /** The routes joined by ";", shortest first (then in the order of the file), as many as fit in max characters. */
    private static String cell(Set<String> routes, int max) {
        StringBuilder cell = new StringBuilder();
        for (String route : routes.stream().sorted(Comparator.comparingInt(BrokeConnections::depth)).toList()) {
            int length = cell.length() + route.length() + (cell.isEmpty() ? 0 : 1);
            if (max > 0 && length > max) break;
            if (!cell.isEmpty()) cell.append(';');
            cell.append(route);
        }
        return cell.toString();
    }

    private static void forEachRow(Path csv, RowAction action) throws IOException {
        try (Csv.Reader reader = Csv.open(csv)) {
            List<String> header = reader.next();
            if (header == null) throw new IOException("Empty CSV: " + csv);
            Map<String, Integer> index = new HashMap<>();
            for (int i = 0; i < header.size(); i++) index.putIfAbsent(header.get(i).trim(), i);
            List<String> missing = INPUT_COLUMNS.stream().filter(c -> !index.containsKey(c)).toList();
            if (!missing.isEmpty())
                throw new IOException("Column(s) " + missing + " missing in " + csv + ": run the current version of "
                        + INPUT_TOOL + " again");
            int[] at = INPUT_COLUMNS.stream().mapToInt(index::get).toArray();
            List<String> r;
            while ((r = reader.next()) != null) {
                if (Csv.blank(r)) continue;
                action.accept(new Row(get(r, at[0]), get(r, at[1]), get(r, at[2]), get(r, at[3]),
                        get(r, at[4]).equalsIgnoreCase("TRUE"), get(r, at[5]), split(get(r, at[6]))));
            }
        }
    }

    private static void writeSummary(Result r, Options o) throws IOException {
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("summary.csv"))) {
            Csv.row(out, "metric", "value");
            Csv.row(out, "all_routes_csv", r.inputCsv());
            Csv.row(out, "max_cell_chars", o.maxCellChars());
            Csv.row(out, "input_routes", r.inputRows());
            Csv.row(out, "deprecated_routes", r.deprecatedRoutes());
            Csv.row(out, "deprecated_routes_without_breakable", r.routesWithoutBreak());
            Csv.row(out, "rows", r.rows());
            Csv.row(out, "rows_with_alternative", r.rowsWithAlternative());
            Csv.row(out, "rows_without_alternative", r.rows() - r.rowsWithAlternative());
            Csv.row(out, "start_and_connection", r.pairs());
            Csv.row(out, "start_and_connection_with_alternative", r.pairsWithAlternative());
            Csv.row(out, "start_and_connection_without_alternative", r.pairs() - r.pairsWithAlternative());
            for (String w : r.warnings()) Csv.row(out, "warning", w);
        }
    }

    private static int depth(String route) {
        return route.split(ROUTE_SEPARATOR).length;
    }

    private static List<String> split(String joined) {
        List<String> values = new ArrayList<>();
        for (String s : joined.split(";")) if (!s.isBlank()) values.add(s.trim());
        return values;
    }

    private static String get(List<String> row, int column) {
        return column < row.size() ? row.get(column).trim() : "";
    }

    private static String key(String name) {
        return name.trim().toLowerCase(Locale.ROOT);
    }
}
