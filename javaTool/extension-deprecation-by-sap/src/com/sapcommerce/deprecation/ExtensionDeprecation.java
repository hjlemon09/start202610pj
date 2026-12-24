package com.sapcommerce.deprecation;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * For each investigation target extension, writes one CSV with every EXTENSION row of the deprecation list (see
 * {@link #componentType}; the other rows are written once to {@link #AGG_OTHER}, without a target) and whether its
 * "Deprecated Component" is the target itself or an extension on one of its requires-extension routes
 * (route-ends.csv of extension-dependency-tree-analyzer; dependency-routes.csv for a result without it), and whether
 * that extension is active in the installation (extension-activation.csv of extension-analyzer).
 */
public final class ExtensionDeprecation {
    /** Columns of the deprecation list, in the order they are written. */
    public static final List<String> INPUT_COLUMNS = List.of("Deprecated Component", "Module",
            "Announced deprecation with", "Planned deletion", "Reason for deprecation", "Mitigation plan");
    private static final int REASON = INPUT_COLUMNS.indexOf("Reason for deprecation"),
            PLAN = INPUT_COLUMNS.indexOf("Mitigation plan");
    /** Columns after "Reason for deprecation" and "Mitigation plan": their Japanese translation. */
    public static final String REASON_JA_COLUMN = "Reason for deprecation (ja)", PLAN_JA_COLUMN = "Mitigation plan (ja)";
    public static final String TARGET_COLUMN = "Investigation target extension";
    /**
     * Columns after TARGET_COLUMN, only in {@link #AGG_EXTENSION}: folder (relative to HYBRIS_HOME, and absolute) and
     * state of the target itself. {@link #STATUS_COLUMN} is the state of the Deprecated Component.
     */
    public static final List<String> TARGET_INFO_COLUMNS = List.of("investigation_target_relative_path",
            "investigation_target_absolute_path", "investigation_target_extension_status");
    /** Column after TARGET_COLUMN (and TARGET_INFO_COLUMNS): TRUE when the Deprecated Component is on a route of the target (or is the target). */
    public static final String IN_ROUTE_COLUMN = "in_route";
    /** Column after IN_ROUTE_COLUMN (empty when it is FALSE): the route from the target to the Deprecated Component. */
    public static final String ROUTE_COLUMN = "route";
    /** Column after ROUTE_COLUMN: number of levels from the target to the Deprecated Component (the target itself = 0; empty when not on a route). */
    public static final String DEPTH_COLUMN = "depth";
    /** Column before "Deprecated Component": what kind of component it is, see {@link #componentType}. */
    public static final String TYPE_COLUMN = "Deprecated Component Type";
    public static final String TYPE_EXTENSION = "EXTENSION", TYPE_API_ENDPOINT = "API_ENDPOINT";
    /** Column after TYPE_COLUMN: state of the extension in the installation, see {@link #extensionStatus}. */
    public static final String STATUS_COLUMN = "extension_status";
    public static final String ACTIVE = "ACTIVE", INACTIVE = "INACTIVE", NOT_FOUND = "NOT_FOUND", UNKNOWN = "UNKNOWN";
    /** selection_status of extension-analyzer that means active. */
    private static final Set<String> SELECTED = Set.of("EXPLICIT", "AUTOLOAD", "PLATFORM", "DEPENDENCY");
    /** selection_status of extension-analyzer that means not active. */
    private static final String NOT_SELECTED = "NOT_SELECTED";
    static final String ACTIVATION_CSV = "extension-activation.csv", EXTENSION_TOOL = "extension-analyzer";
    /** "GET /{baseSiteId}/vouchers/{code}": an HTTP method and a path. */
    private static final Pattern ENDPOINT = Pattern.compile("(?i)(GET|POST|PUT|PATCH|DELETE|HEAD|OPTIONS)\\s+/.*");
    /** " (legacy)" that SAP's Deprecation Status page puts after some extension names: "promotions (legacy)". */
    private static final Pattern LEGACY = Pattern.compile("(?i)\\s*\\(legacy\\)\\s*$");
    /** Rows of every target's report in one file (with {@link #TARGET_INFO_COLUMNS} added), in the order of the targets. */
    public static final String AGG_EXTENSION = "agg_extension_result.csv";
    /** Rows of the deprecation list that are not an EXTENSION, once each: they do not depend on a target. */
    public static final String AGG_OTHER = "agg_other_reason.csv";
    /**
     * Every route of the routes CSV, whatever the investigation targets are, with the extensions of the deprecation
     * list on it.
     */
    public static final String ALL_ROUTES = "all_routes.csv";
    /** Rows that an Excel sheet can show, with the header. */
    private static final int EXCEL_ROWS = 1_048_576;
    /** Separator of the extensions in the route column. */
    public static final String ROUTE_SEPARATOR = " > ";
    /** Read first: one row per route, the whole route in the route column. */
    static final String ROUTE_ENDS_CSV = "route-ends.csv";
    /** Read when a result folder has no route-ends.csv (older versions): the route in level1..level30. */
    static final String ROUTES_CSV = "dependency-routes.csv";
    static final String ROUTES_TOOL = "extension-dependency-tree-analyzer";
    /** " (custom)", " (standard, deprecated)" ... that extension-dependency-tree-analyzer puts after a name. */
    private static final Pattern LABEL = Pattern.compile("\\s*\\([^()]*\\)\\s*$");

    private ExtensionDeprecation() {
    }

    /**
     * @param input           the deprecation list CSV, or a folder that holds exactly one CSV
     * @param dependencyTree  route-ends.csv (or dependency-routes.csv), a result folder, or the reports folder (latest
     *                        result)
     * @param extensionReport extension-activation.csv, a result folder, or the reports folder (latest result)
     * @param names           investigation target extensions; empty: every start extension of the routes CSV
     * @param outRoot         parent of the result folder
     */
    public record Options(Path input, Path dependencyTree, Path extensionReport, List<String> names, Path outRoot) {
    }

    /**
     * One investigation target. status: FOUND, or NOT_IN_REPORT (only the name itself was compared). matchedRows and
     * matchedComponents: only the rows with in_route = TRUE.
     */
    public record Target(String name, String status, int routeExtensions, int matchedRows, String reportFile,
                         List<String> matchedComponents) {
    }

    /** otherRows: rows of the input that are not an EXTENSION (written to {@link #AGG_OTHER}). */
    public record Result(Path inputCsv, Charset inputCharset, int inputRows, int otherRows, Path routesCsv, Path activationCsv,
                         List<Target> targets, RouteCounts routeCounts,
                         Path reportDir, List<String> warnings) {
        /** False when a named target is not in the routes CSV. */
        public boolean complete() {
            return targets.stream().allMatch(t -> t.status().equals("FOUND"));
        }
    }

    /**
     * Rows of {@link #ALL_ROUTES}; the active ones; those with is_deprecated_in_route = TRUE, and the active ones of
     * these; and how many different start extensions and deprecated extensions the rows with TRUE have.
     */
    public record RouteCounts(long routes, long activeRoutes, long deprecatedRoutes, long activeDeprecatedRoutes,
                              int affectedStarts, int deprecatedExtensions) {
    }

    public static Result run(Options options) throws IOException {
        List<String> warnings = new ArrayList<>();
        Path inputCsv = inputFile(options.input());
        Charset[] charset = new Charset[1];
        List<List<String>> deprecations = readDeprecations(inputCsv, charset, warnings);
        Path routesCsv = ReportLocator.locate(options.dependencyTree(), List.of(ROUTE_ENDS_CSV, ROUTES_CSV), ROUTES_TOOL);
        if (routesCsv.getFileName().toString().equalsIgnoreCase(ROUTES_CSV))
            warnings.add(routesCsv.getParent() + " has no " + ROUTE_ENDS_CSV + " (result of an older "
                    + ROUTES_TOOL + "): read " + ROUTES_CSV);
        Map<String, String> treeSummary = ReportLocator.summary(routesCsv.getParent());
        if ("false".equalsIgnoreCase(treeSummary.get("inputs_complete")))
            warnings.add(ROUTES_TOOL + " summary.csv: inputs_complete=false (its extension-analyzer result is"
                    + " incomplete, some dependencies may be missing)");
        String depthLimit = treeSummary.get("routes_DEPTH_LIMIT");
        if (depthLimit != null && !depthLimit.equals("0"))
            warnings.add(ROUTES_TOOL + " summary.csv: routes_DEPTH_LIMIT=" + depthLimit
                    + " (extensions below level30 were not followed)");

        Path activationCsv = ReportLocator.locate(options.extensionReport(), ACTIVATION_CSV, EXTENSION_TOOL);
        String treeActivation = treeSummary.get("extension_activation_csv");
        if (treeActivation != null && !samePath(treeActivation, activationCsv))
            warnings.add(ROUTES_TOOL + " used another " + EXTENSION_TOOL + " result (" + treeActivation
                    + "): routes and " + STATUS_COLUMN + " may differ");
        if ("false".equalsIgnoreCase(ReportLocator.summary(activationCsv.getParent()).get("scan_complete")))
            warnings.add(EXTENSION_TOOL + " summary.csv: scan_complete=false (an extension with " + STATUS_COLUMN + "="
                    + NOT_FOUND + " may exist)");
        Map<String, String> statuses = readStatuses(activationCsv);

        warnUntranslated(deprecations, warnings);
        List<List<String>> extensionRows = new ArrayList<>(), otherRows = new ArrayList<>();
        for (List<String> d : deprecations)
            (componentType(d.get(0)).equals(TYPE_EXTENSION) ? extensionRows : otherRows).add(d);

        // start extension (key: lower case) -> every extension on its routes (itself first) with the shortest route
        Map<String, Map<String, Reach>> routes = readRoutes(routesCsv);
        Map<String, String> displayNames = new LinkedHashMap<>();
        for (Map<String, Reach> reaches : routes.values()) {
            String first = reaches.values().iterator().next().route();
            displayNames.put(key(first), first);
        }

        List<String> targetNames = new ArrayList<>();
        if (options.names().isEmpty()) {
            targetNames.addAll(displayNames.values());
        } else {
            Set<String> seen = new LinkedHashSet<>();
            for (String n : options.names()) {
                String name = n.trim();
                if (!name.isEmpty() && seen.add(key(name))) targetNames.add(name);
            }
        }
        if (targetNames.isEmpty()) warnings.add("no investigation target extension");

        Files.createDirectories(options.outRoot());
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Path reportDir = Files.createTempDirectory(options.outRoot(), timestamp + "_").toAbsolutePath().normalize();
        List<Target> targets = new ArrayList<>();
        Set<String> usedFiles = new LinkedHashSet<>();
        List<Object> header = new ArrayList<>();
        header.add(TARGET_COLUMN);
        header.add(IN_ROUTE_COLUMN);
        header.add(ROUTE_COLUMN);
        header.add(DEPTH_COLUMN);
        header.add(TYPE_COLUMN);
        header.add(STATUS_COLUMN);
        header.addAll(withJapanese(INPUT_COLUMNS, REASON_JA_COLUMN, PLAN_JA_COLUMN));
        writeOthers(reportDir.resolve(AGG_OTHER), otherRows);
        Map<String, Installed> installed = readInstalled(activationCsv);
        RouteCounts routeCounts = writeAllRoutes(reportDir.resolve(ALL_ROUTES), routesCsv, extensionRows, installed, warnings);
        if (routeCounts.routes() >= EXCEL_ROWS)
            warnings.add(ALL_ROUTES + " has " + routeCounts.routes() + " rows: Excel shows only the first "
                    + (EXCEL_ROWS - 1));
        try (BufferedWriter agg = Csv.writer(reportDir.resolve(AGG_EXTENSION))) {
            List<Object> aggHeader = new ArrayList<>(header);
            aggHeader.addAll(1, TARGET_INFO_COLUMNS);
            Csv.row(agg, aggHeader.toArray());
            for (String name : targetNames) {
                Map<String, Reach> onRoutes = routes.get(key(name));
                String status = "FOUND";
                if (onRoutes == null) {
                    status = "NOT_IN_REPORT";
                    onRoutes = Map.of(key(name), new Reach(0, name));
                    warnings.add("'" + name + "' is not a start extension of " + routesCsv.getFileName()
                            + ": only the name itself was compared");
                } else {
                    name = displayNames.get(key(name));
                }
                Installed folder = installed.getOrDefault(key(name), Installed.NONE);
                List<String> targetInfo = List.of(folder.relativePath(), folder.absolutePath(),
                        statuses.getOrDefault(key(name), NOT_FOUND));
                String file = fileName(name, usedFiles);
                List<String> matched = new ArrayList<>();
                int rows = 0;
                try (BufferedWriter out = Csv.writer(reportDir.resolve(file))) {
                    Csv.row(out, header.toArray());
                    for (List<String> d : extensionRows) {
                        Reach reach = onRoutes.get(componentKey(d.get(0)));
                        List<Object> row = new ArrayList<>();
                        row.add(name);
                        row.add(reach == null ? "FALSE" : "TRUE");
                        row.add(reach == null ? "" : reach.route());
                        row.add(reach == null ? "" : reach.depth());
                        row.add(componentType(d.get(0)));
                        row.add(extensionStatus(d.get(0), statuses));
                        row.addAll(translated(d));
                        Csv.row(out, row.toArray());
                        row.addAll(1, targetInfo);
                        Csv.row(agg, row.toArray());
                        if (reach == null) continue;
                        rows++;
                        if (!matched.contains(d.get(0).trim())) matched.add(d.get(0).trim());
                    }
                }
                targets.add(new Target(name, status, onRoutes.size() - 1, rows, file, matched));
            }
        }

        Result result = new Result(inputCsv, charset[0], deprecations.size(), otherRows.size(), routesCsv, activationCsv, targets,
                routeCounts, reportDir, warnings);
        writeTargets(result);
        writeSummary(result, options);
        return result;
    }

    /**
     * {@link #ALL_ROUTES}: one row per row of the routes CSV, in the same order. The deprecated extensions of a route
     * and their depths (the start extension = 0) are joined by ";" in the order of the route; an extension that a CYCLE
     * route repeats at its end counts only where it occurs first. is_deprecated_in_route is
     * always FALSE when the start extension is deprecated itself (depth 0), also when it depends on other deprecated
     * extensions. A route is active unless the selection_status of its start extension is NOT_SELECTED.
     */
    private static RouteCounts writeAllRoutes(Path csv, Path routesCsv, List<List<String>> extensionRows,
                                              Map<String, Installed> installed, List<String> warnings) throws IOException {
        Set<String> deprecated = new HashSet<>();
        for (List<String> d : extensionRows) if (!d.get(0).isBlank()) deprecated.add(componentKey(d.get(0)));
        Set<String> affectedStarts = new HashSet<>(), foundDeprecated = new HashSet<>();
        Set<String> undecided = new LinkedHashSet<>();
        long[] count = new long[4];
        try (BufferedWriter out = Csv.writer(csv)) {
            Csv.row(out, "route_start", "route_start_relative_path", "route_start_absolute_path",
                    "route_start_selection_status", "route_end", "route_end_relative_path", "route_end_absolute_path", "route",
                    "is_active_route", "is_deprecated_in_route", "deprecated_extensions", "deprecated_depths",
                    "route_brokable_connections");
            forEachRoute(routesCsv, path -> {
                String start = path.get(0), end = path.get(path.size() - 1);
                Map<String, Integer> found = new LinkedHashMap<>();
                for (int depth = 0; depth < path.size(); depth++)
                    if (deprecated.contains(key(path.get(depth)))) found.putIfAbsent(path.get(depth), depth);
                boolean affected = !found.isEmpty() && !found.containsValue(0);
                Installed s = installed.getOrDefault(key(start), Installed.NONE);
                Installed e = installed.getOrDefault(key(end), Installed.NONE);
                boolean active = !s.selectionStatus().equals(NOT_SELECTED);
                if (active && !SELECTED.contains(s.selectionStatus())) undecided.add(start);
                Csv.row(out, start, s.relativePath(), s.absolutePath(), s.selectionStatus(),
                        end, e.relativePath(), e.absolutePath(), String.join(ROUTE_SEPARATOR, path),
                        active ? "TRUE" : "FALSE",
                        affected ? "TRUE" : "FALSE", String.join(";", found.keySet()),
                        String.join(";", found.values().stream().map(String::valueOf).toList()),
                        affected ? String.join(";", after(path, found.values().iterator().next(), deprecated)) : "");
                count[0]++;
                if (active) count[1]++;
                if (!affected) return;
                count[2]++;
                if (active) count[3]++;
                affectedStarts.add(key(start));
                for (String name : found.keySet()) foundDeprecated.add(key(name));
            });
        }
        if (!undecided.isEmpty())
            warnings.add(ALL_ROUTES + ": " + undecided.size() + " start extension(s) with selection_status UNKNOWN or"
                    + " NOT_FOUND: is_active_route=TRUE because only NOT_SELECTED is inactive " + undecided);
        return new RouteCounts(count[0], count[1], count[2], count[3], affectedStarts.size(), foundDeprecated.size());
    }

    /**
     * The extensions of the route after the given depth, without the deprecated ones (keys) and without one that already
     * occurred on the route (end of a CYCLE route). After the first deprecated extension: those that this route no longer connects to its start without it.
     */
    private static List<String> after(List<String> path, int depth, Set<String> deprecated) {
        Set<String> seen = new HashSet<>();
        List<String> result = new ArrayList<>();
        for (int i = 0; i < path.size(); i++)
            if (seen.add(key(path.get(i))) && i > depth && !deprecated.contains(key(path.get(i)))) result.add(path.get(i));
        return result;
    }

    /** {@link #AGG_OTHER}: the type and the input values, without the columns that depend on a target or an extension. */
    private static void writeOthers(Path csv, List<List<String>> rows) throws IOException {
        List<Object> header = new ArrayList<>(List.of(TYPE_COLUMN));
        header.addAll(withJapanese(INPUT_COLUMNS, REASON_JA_COLUMN, PLAN_JA_COLUMN));
        try (BufferedWriter out = Csv.writer(csv)) {
            Csv.row(out, header.toArray());
            for (List<String> d : rows) {
                List<Object> row = new ArrayList<>(List.of(componentType(d.get(0))));
                row.addAll(translated(d));
                Csv.row(out, row.toArray());
            }
        }
    }

    /** A row of the deprecation list with its Japanese translations. */
    private static List<String> translated(List<String> d) {
        return withJapanese(d, JapaneseTranslations.reason(d.get(REASON)), JapaneseTranslations.plan(d.get(PLAN)));
    }

    /** The values of {@link #INPUT_COLUMNS} with one more value after the reason and one after the mitigation plan. */
    private static List<String> withJapanese(List<String> values, String reasonJa, String planJa) {
        List<String> result = new ArrayList<>(values);
        // from the right, so that the first insertion does not move the second position
        result.add(PLAN + 1, planJa);
        result.add(REASON + 1, reasonJa);
        return result;
    }

    /** One warning per text of the deprecation list that has no Japanese translation block. */
    private static void warnUntranslated(List<List<String>> deprecations, List<String> warnings) {
        Set<String> seen = new LinkedHashSet<>();
        for (List<String> d : deprecations) {
            for (int i : new int[] {REASON, PLAN}) {
                String text = d.get(i);
                String ja = i == REASON ? JapaneseTranslations.reason(text) : JapaneseTranslations.plan(text);
                if (ja.equals(JapaneseTranslations.UNTRANSLATED) && seen.add(i + text))
                    warnings.add("no Japanese translation for '" + INPUT_COLUMNS.get(i) + "' of " + d.get(0).trim()
                            + " (length " + JapaneseTranslations.length(text) + "): add a block to JapaneseTranslations");
            }
        }
    }

    /** The CSV itself, or the only CSV of the folder. */
    static Path inputFile(Path input) throws IOException {
        if (Files.isRegularFile(input)) return input.toAbsolutePath().normalize();
        if (!Files.isDirectory(input))
            throw new IOException("input not found: " + input.toAbsolutePath().normalize());
        List<Path> csvs = new ArrayList<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(input, Files::isRegularFile)) {
            for (Path f : files)
                if (f.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".csv")) csvs.add(f);
        }
        if (csvs.size() != 1)
            throw new IOException((csvs.isEmpty() ? "no CSV file" : csvs.size() + " CSV files " + csvs) + " in "
                    + input.toAbsolutePath().normalize() + ": put exactly one, or give the file itself");
        return csvs.get(0).toAbsolutePath().normalize();
    }

    /**
     * Rows of the deprecation list, each with the values of {@link #INPUT_COLUMNS} in that order. Columns are found by
     * header name (spaces around it and case ignored), so their order and other columns in the file do not matter.
     */
    static List<List<String>> readDeprecations(Path csv, Charset[] charset, List<String> warnings) throws IOException {
        List<List<String>> rows = new ArrayList<>();
        try (Csv.Reader reader = Csv.openDetected(csv)) {
            charset[0] = reader.charset();
            List<String> header = reader.next();
            while (header != null && Csv.blank(header)) header = reader.next();
            if (header == null) throw new IOException("Empty CSV: " + csv);
            int[] index = new int[INPUT_COLUMNS.size()];
            List<String> missing = new ArrayList<>();
            for (int i = 0; i < index.length; i++) {
                index[i] = -1;
                for (int j = 0; j < header.size(); j++) {
                    if (header.get(j).trim().equalsIgnoreCase(INPUT_COLUMNS.get(i))) {
                        index[i] = j;
                        break;
                    }
                }
                if (index[i] < 0) missing.add(INPUT_COLUMNS.get(i));
            }
            if (!missing.isEmpty())
                throw new IOException("Column(s) " + missing + " missing in " + csv + " (header: " + header + ")");
            List<String> record;
            int line = 1;
            while ((record = reader.next()) != null) {
                line++;
                if (Csv.blank(record)) continue;
                List<String> values = new ArrayList<>();
                for (int i : index) values.add(i < record.size() ? record.get(i) : "");
                if (values.get(0).trim().isEmpty())
                    warnings.add(csv.getFileName() + " record " + line + ": empty Deprecated Component, never matches");
                rows.add(values);
            }
        }
        return rows;
    }

    /** extension-activation.csv: extension (key: lower case) -> "ACTIVE (selection_status)", INACTIVE or UNKNOWN. */
    static Map<String, String> readStatuses(Path csv) throws IOException {
        Map<String, String> statuses = new LinkedHashMap<>();
        try (Csv.Reader reader = Csv.open(csv)) {
            List<String> header = reader.next();
            if (header == null) throw new IOException("Empty CSV: " + csv);
            int extension = header.indexOf("extension"), selection = header.indexOf("selection_status");
            if (extension < 0 || selection < 0)
                throw new IOException("Column 'extension' or 'selection_status' missing in " + csv);
            List<String> record;
            while ((record = reader.next()) != null) {
                if (Csv.blank(record) || extension >= record.size()) continue;
                String s = selection < record.size() ? record.get(selection).trim() : "";
                String status = SELECTED.contains(s) ? ACTIVE + " (" + s + ")" : s.equals(NOT_SELECTED) ? INACTIVE : UNKNOWN;
                statuses.putIfAbsent(key(record.get(extension)), status);
            }
        }
        return statuses;
    }

    /** An extension of extension-activation.csv: its folder relative to HYBRIS_HOME, and absolute; selection_status. */
    record Installed(String relativePath, String absolutePath, String selectionStatus) {
        /** Of an extension that extension-analyzer did not find. */
        static final Installed NONE = new Installed("", "", NOT_FOUND);
    }

    /** extension-activation.csv: extension (key: lower case) -> relative_dir, the parent folder of xml_path, and selection_status. */
    static Map<String, Installed> readInstalled(Path csv) throws IOException {
        Map<String, Installed> installed = new HashMap<>();
        try (Csv.Reader reader = Csv.open(csv)) {
            List<String> header = reader.next();
            if (header == null) throw new IOException("Empty CSV: " + csv);
            int extension = header.indexOf("extension"), dir = header.indexOf("relative_dir"), xml = header.indexOf("xml_path"),
                    selection = header.indexOf("selection_status");
            if (extension < 0 || dir < 0 || xml < 0 || selection < 0)
                throw new IOException("Column 'extension', 'selection_status', 'relative_dir' or 'xml_path' missing in " + csv);
            List<String> record;
            while ((record = reader.next()) != null) {
                if (Csv.blank(record) || extension >= record.size()) continue;
                String xmlPath = xml < record.size() ? record.get(xml).trim() : "";
                Path parent = xmlPath.isEmpty() ? null : Path.of(xmlPath).getParent();
                String status = selection < record.size() ? record.get(selection).trim() : "";
                installed.putIfAbsent(key(record.get(extension)), new Installed(
                        dir < record.size() ? record.get(dir).trim().replace('\\', '/') : "",
                        parent == null ? "" : parent.toString(), status.isEmpty() ? UNKNOWN : status));
            }
        }
        return installed;
    }

    /**
     * State of the extension of a "Deprecated Component" in the installation: ACTIVE with its selection_status, such as
     * "ACTIVE (EXPLICIT)", INACTIVE (its folder exists but it is not selected), NOT_FOUND (no such extension), or UNKNOWN (extension-analyzer could not decide). Empty for an
     * empty component. Only for EXTENSION rows.
     */
    static String extensionStatus(String component, Map<String, String> statuses) {
        if (component.isBlank()) return "";
        return statuses.getOrDefault(componentKey(component), NOT_FOUND);
    }

    private static boolean samePath(String a, Path b) {
        try {
            return Path.of(a).toAbsolutePath().normalize().equals(b);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Shortest route found to an extension: number of levels, and the names from the start extension joined. */
    record Reach(int depth, String route) {
    }

    /**
     * Start extension -> every extension on its routes (key: lower case name; the start extension first, depth 0)
     * with the shortest route to it (the first one in the file among those of that length).
     */
    static Map<String, Map<String, Reach>> readRoutes(Path csv) throws IOException {
        Map<String, Map<String, Reach>> routes = new LinkedHashMap<>();
        forEachRoute(csv, path -> {
            String start = path.get(0);
            Map<String, Reach> reaches = routes.computeIfAbsent(key(start),
                    k -> new LinkedHashMap<>(Map.of(k, new Reach(0, start))));
            StringBuilder joined = new StringBuilder(start);
            for (int depth = 1; depth < path.size(); depth++) {
                String n = path.get(depth);
                joined.append(ROUTE_SEPARATOR).append(n);
                Reach old = reaches.get(key(n));
                if (old == null || depth < old.depth()) reaches.put(key(n), new Reach(depth, joined.toString()));
            }
        });
        return routes;
    }

    private interface RouteAction {
        /** The names of one route, the start extension first. */
        void accept(List<String> path) throws IOException;
    }

    /**
     * Every row of the routes CSV in the order of the file. Labels such as " (custom)" are removed. Reads
     * route-ends.csv (a {@code route} column: the start extension and the route joined by " > ") or
     * dependency-routes.csv (columns {@code level1}, {@code level2}, ...), told apart by the header.
     */
    private static void forEachRoute(Path csv, RouteAction action) throws IOException {
        try (Csv.Reader reader = Csv.open(csv)) {
            List<String> header = reader.next();
            if (header == null) throw new IOException("Empty CSV: " + csv);
            int extension = header.indexOf("extension");
            if (extension < 0) throw new IOException("Column 'extension' missing in " + csv);
            int route = header.indexOf("route");
            List<Integer> levels = new ArrayList<>();
            for (int i = 1; header.contains("level" + i); i++) levels.add(header.indexOf("level" + i));
            if (route < 0 && levels.isEmpty())
                throw new IOException("Column 'route' (" + ROUTE_ENDS_CSV + ") or 'level1' (" + ROUTES_CSV
                        + ") missing in " + csv);
            List<String> record;
            while ((record = reader.next()) != null) {
                if (Csv.blank(record) || extension >= record.size()) continue;
                String start = name(record.get(extension));
                if (start.isEmpty()) continue;
                List<String> path = new ArrayList<>(List.of(start));
                if (route >= 0) {
                    String[] parts = route < record.size() ? record.get(route).split(Pattern.quote(ROUTE_SEPARATOR.trim())) : new String[0];
                    // parts[0] is the start extension itself
                    for (int i = 1; i < parts.length; i++) path.add(name(parts[i]));
                } else {
                    for (int i : levels) path.add(i < record.size() ? name(record.get(i)) : "");
                }
                int end = path.indexOf("");
                action.accept(end < 0 ? path : path.subList(0, end));
            }
        }
    }

    /**
     * Kind of a "Deprecated Component" of SAP's Deprecation Status page: API_ENDPOINT for an HTTP method followed by a
     * path, EXTENSION for everything else (the page lists only extensions and AddOns besides the endpoints).
     */
    static String componentType(String component) {
        return ENDPOINT.matcher(component.trim()).matches() ? TYPE_API_ENDPOINT : TYPE_EXTENSION;
    }

    /** Extension name without the label of extension-dependency-tree-analyzer. */
    static String name(String labelled) {
        return LABEL.matcher(labelled.trim()).replaceFirst("").trim();
    }

    /** Key that a "Deprecated Component" is compared by: without " (legacy)". */
    private static String componentKey(String component) {
        return key(LEGACY.matcher(component).replaceFirst(""));
    }

    private static String key(String name) {
        return name.trim().toLowerCase(Locale.ROOT);
    }

    /** extension name + ".csv"; characters not allowed in Windows file names become '_'. */
    private static String fileName(String name, Set<String> used) {
        String base = name.replaceAll("[\\\\/:*?\"<>|\\s]", "_");
        if (base.isEmpty() || base.equalsIgnoreCase("targets") || base.equalsIgnoreCase("summary")
                || (base + ".csv").equalsIgnoreCase(AGG_EXTENSION) || (base + ".csv").equalsIgnoreCase(AGG_OTHER)
                || (base + ".csv").equalsIgnoreCase(ALL_ROUTES)) base = "_" + base;
        String file = base + ".csv";
        for (int i = 2; !used.add(file.toLowerCase(Locale.ROOT)); i++) file = base + "_" + i + ".csv";
        return file;
    }

    private static void writeTargets(Result r) throws IOException {
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("targets.csv"))) {
            Csv.row(out, "investigation_target_extension", "status", "route_extensions", "matched_rows",
                    "matched_components", "report_file");
            for (Target t : r.targets())
                Csv.row(out, t.name(), t.status(), t.routeExtensions(), t.matchedRows(),
                        String.join(";", t.matchedComponents()), t.reportFile());
        }
    }

    private static void writeSummary(Result r, Options o) throws IOException {
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("summary.csv"))) {
            Csv.row(out, "metric", "value");
            Csv.row(out, "input_csv", r.inputCsv());
            Csv.row(out, "input_charset", r.inputCharset().name());
            Csv.row(out, "input_rows", r.inputRows());
            Csv.row(out, "input_extension_rows", r.inputRows() - r.otherRows());
            Csv.row(out, "input_other_rows", r.otherRows());
            Csv.row(out, "routes_csv", r.routesCsv());
            Csv.row(out, "extension_activation_csv", r.activationCsv());
            Csv.row(out, "condition_names", String.join(";", o.names()));
            Csv.row(out, "target_extensions", r.targets().size());
            Csv.row(out, "targets_not_in_report", r.targets().stream().filter(t -> !t.status().equals("FOUND")).count());
            Csv.row(out, "targets_with_matches", r.targets().stream().filter(t -> t.matchedRows() > 0).count());
            Csv.row(out, "matched_rows", r.targets().stream().mapToInt(Target::matchedRows).sum());
            Csv.row(out, "all_routes", r.routeCounts().routes());
            Csv.row(out, "all_routes_active", r.routeCounts().activeRoutes());
            Csv.row(out, "all_routes_with_deprecated", r.routeCounts().deprecatedRoutes());
            Csv.row(out, "all_routes_with_deprecated_active", r.routeCounts().activeDeprecatedRoutes());
            Csv.row(out, "all_routes_affected_start_extensions", r.routeCounts().affectedStarts());
            Csv.row(out, "all_routes_deprecated_extensions", r.routeCounts().deprecatedExtensions());
            Csv.row(out, "complete", r.complete());
            for (String w : r.warnings()) Csv.row(out, "warning", w);
        }
    }
}
