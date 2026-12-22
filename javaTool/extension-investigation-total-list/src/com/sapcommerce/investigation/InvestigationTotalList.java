package com.sapcommerce.investigation;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * For each investigation target extension, lists the extensions in its impact range: the target itself and every
 * extension on its requires-extension routes (extension-dependency-tree-analyzer) that is
 * <ul>
 * <li>in the official deprecation list (extension-deprecation-by-sap result), and/or</li>
 * <li>affected by the Accelerator UI deprecation by code analysis (accelerator-extension-classifier result, labels
 * {@link #CODE_LABELS}).</li>
 * </ul>
 */
public final class InvestigationTotalList {
    /** Columns of the deprecation list, as extension-deprecation-by-sap writes them. */
    public static final List<String> DEPRECATION_COLUMNS = List.of("Deprecated Component", "Module",
            "Announced deprecation with", "Planned deletion", "Reason for deprecation", "Mitigation plan");
    /** accelerator-extension-classifier labels that put an extension in the impact range. */
    public static final List<String> CODE_LABELS = List.of("ACCELERATOR_UI", "FRONTEND_CANDIDATE");
    /** Folders that a target scope may name. */
    public static final List<String> SCOPES = List.of("bin/custom", "bin/modules", "bin/platform");
    public static final String OFFICIAL = "OFFICIAL_DEPRECATION", CODE = "CODE_ANALYSIS", BOTH = "BOTH";
    public static final String ROUTE_SEPARATOR = " > ";
    static final String ROUTE_ENDS_CSV = "route-ends.csv", ROUTES_CSV = "dependency-routes.csv";
    static final String TREE_TOOL = "extension-dependency-tree-analyzer", DEPRECATION_TOOL = "extension-deprecation-by-sap",
            ACCELERATOR_TOOL = "accelerator-extension-classifier";
    private static final Pattern LABEL = Pattern.compile("\\s*\\([^()]*\\)\\s*$");

    /**
     * @param dependencyTree    route-ends.csv (or dependency-routes.csv), a result folder, or the reports folder
     * @param deprecationReport extension-deprecation-by-sap targets.csv, a result folder, or its reports folder
     * @param acceleratorReport accelerator-extension-classifier accelerator-extensions.csv, a result folder, or its
     *                          reports folder
     * @param names             target extensions by name; empty = no name condition
     * @param scopes            targets whose relative path is under one of {@link #SCOPES}; empty = no folder condition
     * @param outRoot           parent of the result folder
     */
    public record Options(Path dependencyTree, Path deprecationReport, Path acceleratorReport, List<String> names,
                          Set<String> scopes, Path outRoot) {
        public Options {
            names = List.copyOf(new LinkedHashSet<>(names.stream().map(String::trim).filter(s -> !s.isEmpty()).toList()));
            Set<String> normalized = new LinkedHashSet<>();
            for (String s : scopes) {
                if (s == null || s.isBlank()) continue;
                String n = s.trim().replace('\\', '/').toLowerCase(Locale.ROOT);
                while (n.endsWith("/")) n = n.substring(0, n.length() - 1);
                if (!n.startsWith("bin/")) n = "bin/" + n;
                if (!SCOPES.contains(n)) throw new IllegalArgumentException("Unknown scope '" + s + "': use one of " + SCOPES);
                normalized.add(n);
            }
            scopes = Collections.unmodifiableSet(normalized);
        }
    }

    /** One row of total-list.csv. deprecation: the 6 values, or empty strings when there is no official row. */
    public record Impact(String target, String targetPath, String extension, String route, int depth, String source,
                         String acceleratorLabel, String acceleratorReasons, List<String> deprecation) {
    }

    /** One target. status: FOUND or NOT_IN_TREE. deprecationStatus: the extension-deprecation-by-sap status or NOT_IN_REPORT. */
    public record Target(String name, String relativePath, String status, String deprecationStatus, int routeExtensions,
                         int impacted, int official, int code, int both, List<String> unclassified) {
    }

    public record Result(Path reportDir, Path routesCsv, Path deprecationCsv, Path acceleratorCsv, List<Target> targets,
                         List<Impact> impacts, List<String> warnings) {
        /** False when a named target is not in the dependency tree or a target is missing in extension-deprecation-by-sap. */
        public boolean complete() {
            return targets.stream().allMatch(t -> t.status().equals("FOUND") && t.deprecationStatus().equals("FOUND"));
        }
    }

    /** Shortest route to an extension (number of levels, names joined), and its order of appearance. */
    record Reach(int depth, String route, int order) {
        String name() {
            int i = route.lastIndexOf(ROUTE_SEPARATOR);
            return i < 0 ? route : route.substring(i + ROUTE_SEPARATOR.length());
        }
    }

    record Classification(String label, String reasons) {
    }

    private InvestigationTotalList() {
    }

    public static Result run(Options o) throws IOException {
        List<String> warnings = new ArrayList<>();

        // 1) extension-dependency-tree-analyzer
        Path routesCsv = ReportLocator.locate(o.dependencyTree(), List.of(ROUTE_ENDS_CSV, ROUTES_CSV), TREE_TOOL);
        Path treeDir = routesCsv.getParent();
        Map<String, String> treeSummary = ReportLocator.summary(treeDir);
        if ("false".equalsIgnoreCase(treeSummary.get("inputs_complete")))
            warnings.add(TREE_TOOL + " summary.csv: inputs_complete=false (some dependencies may be missing)");
        String depthLimit = treeSummary.get("routes_DEPTH_LIMIT");
        if (depthLimit != null && !depthLimit.equals("0"))
            warnings.add(TREE_TOOL + " summary.csv: routes_DEPTH_LIMIT=" + depthLimit + " (extensions below level30 were not followed)");
        Map<String, Map<String, Reach>> routes = readRoutes(routesCsv);
        Map<String, String> relativePaths = readTreeTargets(treeDir, routesCsv);
        if (!o.scopes().isEmpty() && relativePaths.isEmpty())
            throw new IOException("no relative path of the start extensions (targets.csv or dependency-routes.csv of "
                    + TREE_TOOL + ") in " + treeDir + ": the scope condition cannot be used");

        // 2) targets
        List<String[]> targets = new ArrayList<>(); // {name, status}
        Set<String> wanted = new LinkedHashSet<>();
        for (String n : o.names()) wanted.add(key(n));
        for (Map<String, Reach> reaches : routes.values()) {
            String name = reaches.values().iterator().next().route();
            if (!wanted.isEmpty() && !wanted.contains(key(name))) continue;
            if (!o.scopes().isEmpty() && o.scopes().stream().noneMatch(s -> under(relativePaths.getOrDefault(key(name), ""), s)))
                continue;
            targets.add(new String[]{name, "FOUND"});
        }
        for (String n : o.names())
            if (!routes.containsKey(key(n))) {
                targets.add(new String[]{n, "NOT_IN_TREE"});
                warnings.add("'" + n + "' is not a start extension of " + routesCsv + ": only the name itself is checked");
            }
        if (targets.isEmpty()) warnings.add("no investigation target extension matches the conditions (names, scopes)");

        // 3) extension-deprecation-by-sap
        Path deprecationCsv = ReportLocator.locate(o.deprecationReport(), "targets.csv", DEPRECATION_TOOL);
        Path deprecationDir = deprecationCsv.getParent();
        Map<String, String> deprecationSummary = ReportLocator.summary(deprecationDir);
        String usedRoutes = deprecationSummary.getOrDefault("routes_csv", deprecationSummary.get("dependency_routes_csv"));
        if (usedRoutes != null && !samePath(usedRoutes, routesCsv) && !samePath(usedRoutes, treeDir.resolve(ROUTES_CSV))
                && !samePath(usedRoutes, treeDir.resolve(ROUTE_ENDS_CSV)))
            warnings.add(DEPRECATION_TOOL + " used another " + TREE_TOOL + " result (" + usedRoutes + "): routes may differ");
        Map<String, String[]> deprecationTargets = new LinkedHashMap<>(); // key -> {status, report_file}
        try (Csv.Reader reader = Csv.open(deprecationCsv)) {
            Map<String, Integer> h = header(reader, deprecationCsv, "investigation_target_extension", "status", "report_file");
            List<String> r;
            while ((r = reader.next()) != null) {
                if (Csv.blank(r)) continue;
                deprecationTargets.putIfAbsent(key(get(r, h, "investigation_target_extension")),
                        new String[]{get(r, h, "status"), get(r, h, "report_file")});
            }
        }

        // 4) accelerator-extension-classifier
        Path acceleratorCsv = ReportLocator.locate(o.acceleratorReport(), "accelerator-extensions.csv", ACCELERATOR_TOOL);
        Map<String, String> acceleratorSummary = ReportLocator.summary(acceleratorCsv.getParent());
        if ("false".equalsIgnoreCase(acceleratorSummary.get("complete")))
            warnings.add(ACCELERATOR_TOOL + " summary.csv: complete=false (some extensions are UNDETERMINED or some inputs"
                    + " were incomplete)");
        Map<String, Classification> classes = new LinkedHashMap<>();
        try (Csv.Reader reader = Csv.open(acceleratorCsv)) {
            Map<String, Integer> h = header(reader, acceleratorCsv, "extension", "accelerator_label", "reason_codes");
            List<String> r;
            while ((r = reader.next()) != null) {
                if (Csv.blank(r)) continue;
                classes.putIfAbsent(key(get(r, h, "extension")),
                        new Classification(get(r, h, "accelerator_label"), get(r, h, "reason_codes")));
            }
        }

        // 5) impacts
        List<Target> result = new ArrayList<>();
        List<Impact> impacts = new ArrayList<>();
        for (String[] t : targets) {
            String name = t[0];
            Map<String, Reach> reaches = routes.getOrDefault(key(name), Map.of(key(name), new Reach(0, name, 0)));
            String path = relativePaths.getOrDefault(key(name), "");
            // Official rows of this target, by the extension at the end of their route.
            Map<String, List<List<String>>> official = new LinkedHashMap<>();
            Map<String, String> officialRoutes = new LinkedHashMap<>();
            String[] dep = deprecationTargets.get(key(name));
            String depStatus;
            if (dep == null) {
                depStatus = "NOT_IN_REPORT";
                warnings.add("'" + name + "' is not an investigation target of " + deprecationCsv
                        + ": run extension-deprecation-by-sap for it (official deprecations are missing)");
            } else {
                depStatus = dep[0].equals("NOT_IN_REPORT") && t[1].equals("NOT_IN_TREE") ? "FOUND" : dep[0];
                readDeprecationRows(deprecationDir.resolve(dep[1]), official, officialRoutes);
            }
            List<Map.Entry<String, Reach>> onRoutes = new ArrayList<>(reaches.entrySet());
            onRoutes.sort((a, b) -> a.getValue().depth() != b.getValue().depth()
                    ? Integer.compare(a.getValue().depth(), b.getValue().depth())
                    : Integer.compare(a.getValue().order(), b.getValue().order()));
            // Official rows whose extension is not on these routes (another tree result): keep them, with their route.
            for (String ext : official.keySet())
                if (!reaches.containsKey(ext)) {
                    String route = officialRoutes.get(ext);
                    onRoutes.add(Map.entry(ext, new Reach(route.split(Pattern.quote(ROUTE_SEPARATOR)).length - 1, route, -1)));
                    warnings.add("'" + name + "': " + ext + " of the extension-deprecation-by-sap report is not on its routes in "
                            + routesCsv.getFileName() + " (route of the report used)");
                }
            int nOfficial = 0, nCode = 0, nBoth = 0, nImpacted = 0;
            List<String> unclassified = new ArrayList<>();
            for (Map.Entry<String, Reach> e : onRoutes) {
                String ext = e.getKey();
                Reach reach = e.getValue();
                Classification c = classes.get(ext);
                if (c == null || c.label().equals("UNDETERMINED")) unclassified.add(reach.name());
                boolean code = c != null && CODE_LABELS.contains(c.label());
                List<List<String>> rows = official.getOrDefault(ext, List.of());
                if (!code && rows.isEmpty()) continue;
                String source = code && !rows.isEmpty() ? BOTH : code ? CODE : OFFICIAL;
                nImpacted++;
                switch (source) {
                    case BOTH -> nBoth++;
                    case CODE -> nCode++;
                    default -> nOfficial++;
                }
                String label = c == null ? "" : c.label(), reasons = c == null ? "" : c.reasons();
                if (rows.isEmpty())
                    impacts.add(new Impact(name, path, reach.name(), reach.route(), reach.depth(), source, label, reasons,
                            Collections.nCopies(DEPRECATION_COLUMNS.size(), "")));
                for (List<String> row : rows)
                    impacts.add(new Impact(name, path, reach.name(), reach.route(), reach.depth(), source, label, reasons, row));
            }
            result.add(new Target(name, path, t[1], depStatus, reaches.size() - 1, nImpacted, nOfficial, nCode, nBoth, unclassified));
        }
        long unclassifiedTotal = result.stream().mapToLong(t -> t.unclassified().size()).sum();
        if (unclassifiedTotal > 0)
            warnings.add(unclassifiedTotal + " extension(s) on the routes have no code analysis result (not in "
                    + acceleratorCsv.getFileName() + " or UNDETERMINED); see targets.csv");

        Result r = new Result(null, routesCsv, deprecationCsv, acceleratorCsv, result, impacts, warnings);
        Path dir = write(r, o);
        return new Result(dir, routesCsv, deprecationCsv, acceleratorCsv, result, impacts, warnings);
    }

    /**
     * Rows of one extension-deprecation-by-sap report file, grouped by the extension at the end of the route. Rows with
     * in_route = FALSE (not on a route of the target) are left out; older reports have no such column and no such rows.
     */
    static void readDeprecationRows(Path file, Map<String, List<List<String>>> rows, Map<String, String> routes)
            throws IOException {
        if (!Files.isRegularFile(file)) throw new IOException(DEPRECATION_TOOL + " report file not found: " + file);
        try (Csv.Reader reader = Csv.open(file)) {
            List<String> required = new ArrayList<>(List.of("route"));
            required.addAll(DEPRECATION_COLUMNS);
            Map<String, Integer> h = header(reader, file, required.toArray(String[]::new));
            List<String> r;
            while ((r = reader.next()) != null) {
                if (Csv.blank(r)) continue;
                if (get(r, h, "in_route").equalsIgnoreCase("FALSE")) continue;
                String route = get(r, h, "route");
                String[] parts = route.split(Pattern.quote(ROUTE_SEPARATOR.trim()));
                String ext = key(parts[parts.length - 1]);
                if (ext.isEmpty()) ext = key(get(r, h, "Deprecated Component"));
                List<String> values = new ArrayList<>();
                for (String c : DEPRECATION_COLUMNS) values.add(get(r, h, c));
                rows.computeIfAbsent(ext, k -> new ArrayList<>()).add(values);
                routes.putIfAbsent(ext, route.trim());
            }
        }
    }

    /**
     * Start extension -> every extension on its routes (key: lower case name; the start extension first, depth 0)
     * with the shortest route to it (the first one in the file among those of that length). Reads route-ends.csv
     * (column route) or dependency-routes.csv (level1, level2, ...). Labels such as " (custom)" are removed.
     */
    static Map<String, Map<String, Reach>> readRoutes(Path csv) throws IOException {
        Map<String, Map<String, Reach>> routes = new LinkedHashMap<>();
        try (Csv.Reader reader = Csv.open(csv)) {
            List<String> header = reader.next();
            if (header == null) throw new IOException("Empty CSV: " + csv);
            int extension = header.indexOf("extension");
            if (extension < 0) throw new IOException("Column 'extension' missing in " + csv);
            int route = header.indexOf("route");
            List<Integer> levels = new ArrayList<>();
            for (int i = 1; header.contains("level" + i); i++) levels.add(header.indexOf("level" + i));
            if (route < 0 && levels.isEmpty())
                throw new IOException("Column 'route' (" + ROUTE_ENDS_CSV + ") or 'level1' (" + ROUTES_CSV + ") missing in " + csv);
            List<String> record;
            while ((record = reader.next()) != null) {
                if (Csv.blank(record) || extension >= record.size()) continue;
                String start = name(record.get(extension));
                if (start.isEmpty()) continue;
                List<String> path = new ArrayList<>();
                if (route >= 0) {
                    String[] parts = route < record.size() ? record.get(route).split(Pattern.quote(ROUTE_SEPARATOR.trim())) : new String[0];
                    for (int i = 1; i < parts.length; i++) path.add(name(parts[i]));
                } else {
                    for (int i : levels) path.add(i < record.size() ? name(record.get(i)) : "");
                }
                Map<String, Reach> reaches = routes.computeIfAbsent(key(start),
                        k -> new LinkedHashMap<>(Map.of(k, new Reach(0, start, 0))));
                StringBuilder joined = new StringBuilder(start);
                int depth = 0;
                for (String n : path) {
                    if (n.isEmpty()) break;
                    depth++;
                    joined.append(ROUTE_SEPARATOR).append(n);
                    Reach old = reaches.get(key(n));
                    if (old == null) reaches.put(key(n), new Reach(depth, joined.toString(), reaches.size()));
                    else if (depth < old.depth()) reaches.put(key(n), new Reach(depth, joined.toString(), old.order()));
                }
            }
        }
        return routes;
    }

    /** Start extension (key) -> relative path, from targets.csv of the tree result, else dependency-routes.csv. */
    static Map<String, String> readTreeTargets(Path treeDir, Path routesCsv) throws IOException {
        Map<String, String> paths = new LinkedHashMap<>();
        Path targets = treeDir.resolve("targets.csv");
        Path source = Files.isRegularFile(targets) ? targets : treeDir.resolve(ROUTES_CSV);
        if (!Files.isRegularFile(source)) return paths;
        try (Csv.Reader reader = Csv.open(source)) {
            List<String> header = reader.next();
            if (header == null) return paths;
            int ext = header.indexOf("extension"), rel = header.indexOf("relative_path");
            if (ext < 0 || rel < 0) return paths;
            List<String> r;
            while ((r = reader.next()) != null)
                if (!Csv.blank(r) && r.size() > Math.max(ext, rel))
                    paths.putIfAbsent(key(name(r.get(ext))), r.get(rel).replace('\\', '/'));
        }
        return paths;
    }

    private static Path write(Result r, Options o) throws IOException {
        Files.createDirectories(o.outRoot());
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Path dir = Files.createTempDirectory(o.outRoot(), timestamp + "_").toAbsolutePath().normalize();
        try (BufferedWriter out = Csv.writer(dir.resolve("total-list.csv"))) {
            List<Object> header = new ArrayList<>(List.of("Investigation target extension", "target_relative_path",
                    "impacted_extension", "route", "depth", "impact_source", "accelerator_label", "accelerator_reason_codes"));
            header.addAll(DEPRECATION_COLUMNS);
            Csv.row(out, header.toArray());
            for (Impact i : r.impacts()) {
                List<Object> row = new ArrayList<>(List.of(i.target(), i.targetPath(), i.extension(), i.route(), i.depth(),
                        i.source(), i.acceleratorLabel(), i.acceleratorReasons()));
                row.addAll(i.deprecation());
                Csv.row(out, row.toArray());
            }
        }
        try (BufferedWriter out = Csv.writer(dir.resolve("targets.csv"))) {
            Csv.row(out, "investigation_target_extension", "relative_path", "status", "deprecation_report_status",
                    "route_extensions", "impacted_extensions", "official_only", "code_only", "both",
                    "unclassified_extension_count", "unclassified_extensions");
            for (Target t : r.targets())
                Csv.row(out, t.name(), t.relativePath(), t.status(), t.deprecationStatus(), t.routeExtensions(), t.impacted(),
                        t.official(), t.code(), t.both(), t.unclassified().size(), String.join(";", t.unclassified()));
        }
        try (BufferedWriter out = Csv.writer(dir.resolve("summary.csv"))) {
            Csv.row(out, "metric", "value");
            Csv.row(out, "routes_csv", r.routesCsv());
            Csv.row(out, "deprecation_targets_csv", r.deprecationCsv());
            Csv.row(out, "accelerator_extensions_csv", r.acceleratorCsv());
            Csv.row(out, "condition_names", String.join(";", o.names()));
            Csv.row(out, "condition_scopes", String.join(";", o.scopes()));
            Csv.row(out, "code_labels", String.join(";", CODE_LABELS));
            Csv.row(out, "target_extensions", r.targets().size());
            Csv.row(out, "targets_with_impacts", r.targets().stream().filter(t -> t.impacted() > 0).count());
            Csv.row(out, "total_list_rows", r.impacts().size());
            Csv.row(out, "complete", r.complete());
            for (String w : r.warnings()) Csv.row(out, "warning", w);
        }
        return dir;
    }

    private static Map<String, Integer> header(Csv.Reader reader, Path file, String... required) throws IOException {
        List<String> h = reader.next();
        if (h == null) throw new IOException("Empty CSV: " + file);
        Map<String, Integer> index = new LinkedHashMap<>();
        for (int i = 0; i < h.size(); i++) index.putIfAbsent(h.get(i).trim(), i);
        for (String c : required) if (!index.containsKey(c)) throw new IOException("Column '" + c + "' missing in " + file);
        return index;
    }

    private static String get(List<String> r, Map<String, Integer> h, String column) {
        Integer i = h.get(column);
        return i == null || i >= r.size() ? "" : r.get(i);
    }

    static boolean under(String relativeDir, String scope) {
        String r = relativeDir.toLowerCase(Locale.ROOT);
        return r.equals(scope) || r.startsWith(scope + "/");
    }

    private static boolean samePath(String a, Path b) {
        try {
            return Path.of(a).toAbsolutePath().normalize().equals(b.toAbsolutePath().normalize());
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Extension name without the label of extension-dependency-tree-analyzer. */
    static String name(String labelled) {
        return LABEL.matcher(labelled.trim()).replaceFirst("").trim();
    }

    private static String key(String name) {
        return name(name).toLowerCase(Locale.ROOT);
    }
}
