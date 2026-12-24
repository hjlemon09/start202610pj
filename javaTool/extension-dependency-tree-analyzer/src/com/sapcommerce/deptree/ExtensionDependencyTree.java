package com.sapcommerce.deptree;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Follows the requires-extension dependencies of extensions to the end (at most {@link #MAX_LEVELS} levels) and
 * writes every route as a tree (TXT) and as one CSV row per route. Only the reports of extension-analyzer are read
 * (extension-activation.csv, dependencies.csv); no SAP folder is read.
 */
public final class ExtensionDependencyTree {
    /** Deepest level followed: level1 = direct dependency of the start extension. */
    public static final int MAX_LEVELS = 30;
    /** Folders that a target scope may name (relative_dir prefixes). */
    public static final List<String> SCOPES = List.of("bin/custom", "bin/modules", "bin/platform");
    private static final Set<String> SELECTED = Set.of("EXPLICIT", "AUTOLOAD", "PLATFORM", "DEPENDENCY");

    /** Why a route ends. */
    public static final String LEAF = "LEAF", NOT_FOUND = "NOT_FOUND", CYCLE = "CYCLE", DEPTH_LIMIT = "DEPTH_LIMIT";

    public static final List<String> FILES = List.of("dependency-tree.txt", "dependency-routes.csv", "route-ends.csv",
            "route-related-custom.csv", "tree-extensions.csv", "all-routes.csv", "targets.csv", "summary.csv");
    /** Column of route-related-custom.csv: one value per start ("original") extension. */
    public static final String IS_RELATED_COLUMN = "is-related-to-custom(per original extension)";
    /** Joins the extensions of a route in route-ends.csv. */
    public static final String ROUTE_SEPARATOR = " > ";

    /**
     * @param extensionReport extension-analyzer extension-activation.csv, a result folder, or its reports folder
     * @param names           start extensions by name; empty = no name condition
     * @param scopes          start extensions whose relative_dir is under one of these folders ({@link #SCOPES});
     *                        empty = no folder condition
     * @param activeOnly      true: only activated start extensions (selection_status EXPLICIT/AUTOLOAD/PLATFORM/DEPENDENCY)
     */
    public record Options(Path extensionReport, List<String> names, Set<String> scopes, boolean activeOnly, Path outRoot) {
        public Options {
            names = List.copyOf(new LinkedHashSet<>(names.stream().map(String::trim).filter(s -> !s.isEmpty()).toList()));
            Set<String> normalized = new LinkedHashSet<>();
            for (String s : scopes) {
                if (s == null || s.isBlank()) continue;
                String n = s.trim().replace('\\', '/').toLowerCase(Locale.ROOT);
                while (n.endsWith("/")) n = n.substring(0, n.length() - 1);
                if (!n.startsWith("bin/")) n = "bin/" + n;
                if (!SCOPES.contains(n))
                    throw new IllegalArgumentException("Unknown scope '" + s + "': use one of " + SCOPES);
                normalized.add(n);
            }
            scopes = Collections.unmodifiableSet(normalized);
        }
    }

    /** One extension of extension-activation.csv. {@code absolutePath}: the folder of its extensioninfo.xml. */
    public record Extension(String name, String selectionStatus, String relativeDir, String absolutePath) {
        /**
         * {@code custom} (absolute path contains bin/custom) or {@code standard} (bin/modules, bin/platform), then
         * {@code deprecated} when the absolute path contains "deprecated" (case-insensitive). Empty when none applies.
         */
        public String label() {
            String p = normalizedPath();
            List<String> parts = new ArrayList<>();
            if (isCustom()) parts.add("custom");
            else if (p.contains("bin/modules/") || p.contains("bin/platform/")) parts.add("standard");
            if (p.contains("deprecated")) parts.add("deprecated");
            return String.join(", ", parts);
        }

        /** True when the absolute path contains bin/custom. */
        public boolean isCustom() {
            String p = normalizedPath();
            return p.contains("bin/custom/") || p.endsWith("bin/custom");
        }

        private String normalizedPath() {
            return absolutePath.replace('\\', '/').toLowerCase(Locale.ROOT);
        }

        /** The name with the label in parentheses, e.g. {@code mmmcore (custom)}. */
        public String display() {
            String l = label();
            return l.isEmpty() ? name : name + " (" + l + ")";
        }
    }

    /** One requires-extension edge target. */
    record Dependency(String name, boolean found) {
    }

    /**
     * One start extension. {@code status}: FOUND, or NOT_IN_REPORT for a name that is not in extension-activation.csv.
     * Counts are filled while the routes are written.
     */
    public static final class Target {
        final String name;
        final String status;
        final Extension extension;
        long routes, leaf, notFound, cycle, depthLimit;
        /** 1-based number in the tree and in the CSVs; 0 for a name that is not in the report. */
        int number;
        int maxDepth;
        final Set<String> reachable = new HashSet<>();

        Target(String name, String status, Extension extension) {
            this.name = name;
            this.status = status;
            this.extension = extension;
        }

        public String name() { return name; }
        public String status() { return status; }
        public int number() { return number; }
        public long routes() { return routes; }
        public int maxDepth() { return maxDepth; }
        public long cycleRoutes() { return cycle; }
        public long depthLimitRoutes() { return depthLimit; }
        public long notFoundRoutes() { return notFound; }
        public int reachableCount() { return reachable.size(); }
    }

    public record Result(Path reportDir, Path activationCsv, Path dependenciesCsv, Options options, List<Target> targets,
            List<String> warnings, boolean inputsComplete) {
        public long routes() {
            return targets.stream().mapToLong(Target::routes).sum();
        }

        public boolean complete() {
            return inputsComplete && targets.stream().noneMatch(t -> t.status().equals("NOT_IN_REPORT"));
        }
    }

    /** Indent of the tree under the numbered start extension line. */
    static final String TREE_INDENT = "    ";

    private final Map<String, List<Dependency>> graph;
    private final Map<String, Extension> extensions;
    private final BufferedWriter tree;
    private final BufferedWriter routes;
    private final BufferedWriter ends;
    private final BufferedWriter related;
    private final BufferedWriter members;
    private final BufferedWriter all;
    private final String[] levels = new String[MAX_LEVELS];
    /** The extension of each level; null for a dependency that extension-analyzer did not find. */
    private final Extension[] levelExtensions = new Extension[MAX_LEVELS];
    private final Set<String> onPath = new HashSet<>();
    private Target current;
    /** {@link #IS_RELATED_COLUMN} of the current start extension: the same value on all of its rows. */
    private String currentIsRelated;

    private ExtensionDependencyTree(Map<String, List<Dependency>> graph, Map<String, Extension> extensions,
            BufferedWriter tree, BufferedWriter routes, BufferedWriter ends, BufferedWriter related,
            BufferedWriter members, BufferedWriter all) {
        this.graph = graph;
        this.extensions = extensions;
        this.tree = tree;
        this.routes = routes;
        this.ends = ends;
        this.related = related;
        this.members = members;
        this.all = all;
    }

    public static Result run(Options options) throws IOException {
        List<String> warnings = new ArrayList<>();
        boolean inputsComplete = true;
        Path activationCsv = ReportLocator.locate(options.extensionReport(), "extension-activation.csv", "extension-analyzer");
        Path dir = activationCsv.getParent();
        Map<String, String> summary = ReportLocator.summary(dir);
        if ("false".equalsIgnoreCase(summary.get("scan_complete"))) {
            warnings.add("extension-analyzer summary.csv: scan_complete=false (some extensioninfo.xml could not be read;"
                    + " their dependencies are missing)");
            inputsComplete = false;
        }
        Map<String, Extension> extensions = new LinkedHashMap<>();
        for (Map<String, String> row : Csv.read(activationCsv, "extension", "selection_status", "relative_dir", "xml_path")) {
            String xml = row.get("xml_path");
            Path parent = xml.isEmpty() ? null : Path.of(xml).getParent();
            extensions.putIfAbsent(row.get("extension"), new Extension(row.get("extension"), row.get("selection_status"),
                    row.get("relative_dir").replace('\\', '/'), parent == null ? "" : parent.toString()));
        }
        Path dependenciesCsv = dir.resolve("dependencies.csv");
        Map<String, List<Dependency>> graph = new LinkedHashMap<>();
        Map<String, Set<String>> seen = new LinkedHashMap<>();
        for (Map<String, String> row : Csv.read(dependenciesCsv, "source_extension", "dependency_extension", "status")) {
            String source = row.get("source_extension"), target = row.get("dependency_extension");
            if (seen.computeIfAbsent(source, k -> new HashSet<>()).add(target))
                graph.computeIfAbsent(source, k -> new ArrayList<>())
                        .add(new Dependency(target, !"NOT_FOUND".equals(row.get("status")) && extensions.containsKey(target)));
        }

        List<Target> targets = new ArrayList<>();
        Set<String> wanted = new LinkedHashSet<>(options.names());
        for (Extension e : extensions.values()) {
            if (!wanted.isEmpty() && !wanted.contains(e.name())) continue;
            if (!options.scopes().isEmpty() && options.scopes().stream().noneMatch(s -> under(e.relativeDir(), s))) continue;
            if (options.activeOnly() && !SELECTED.contains(e.selectionStatus())) continue;
            targets.add(new Target(e.name(), "FOUND", e));
        }
        for (String name : wanted)
            if (!extensions.containsKey(name)) {
                targets.add(new Target(name, "NOT_IN_REPORT", null));
                warnings.add("extension '" + name + "' is not in " + activationCsv + " (misspelled, or not found by"
                        + " extension-analyzer)");
            }
        if (targets.stream().noneMatch(t -> t.status().equals("FOUND")))
            warnings.add("no start extension matches the conditions (names, scopes, active only)");

        Files.createDirectories(options.outRoot());
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Path reportDir = Files.createTempDirectory(options.outRoot(), timestamp + "_").toAbsolutePath().normalize();
        try (BufferedWriter tree = Files.newBufferedWriter(reportDir.resolve(FILES.get(0)), StandardCharsets.UTF_8);
             BufferedWriter routes = Csv.writer(reportDir.resolve(FILES.get(1)));
             BufferedWriter ends = Csv.writer(reportDir.resolve(FILES.get(2)));
             BufferedWriter related = Csv.writer(reportDir.resolve(FILES.get(3)));
             BufferedWriter members = Csv.writer(reportDir.resolve(FILES.get(4)));
             BufferedWriter all = Csv.writer(reportDir.resolve(FILES.get(5)))) {
            List<Object> header = new ArrayList<>(List.of("extension_no", "extension", "relative_path", "absolute_path"));
            for (int i = 1; i <= MAX_LEVELS; i++) {
                header.add("level" + i);
                header.add("level" + i + "_relative_path");
                header.add("level" + i + "_absolute_path");
            }
            header.add("depth");
            header.add("end_reason");
            Csv.row(routes, header.toArray());
            Csv.row(ends, "extension_no", "extension", "relative_path", "absolute_path", "route", "route_end",
                    "route_end_relative_path", "route_end_absolute_path", "end_reason");
            Csv.row(related, "extension_no", "extension", "relative_path", "absolute_path", "selection_status",
                    IS_RELATED_COLUMN, "route", "route_end", "route_end_relative_path", "route_end_absolute_path",
                    "end_reason", "related_extension", "related_route", "related_extension_relative_path", "related_extension_absolute_path");
            Csv.row(members, "extension_no", "extension", "relative_path", "absolute_path", "tree_extension",
                    "selection_status", "tree_extension_relative_path", "tree_extension_absolute_path", "min_depth",
                    "shortest_route");
            Csv.row(all, "extension_no", "route_start", "route_start_relative_path", "route_start_absolute_path",
                    "route_start_selection_status", "route", "route_end", "route_end_relative_path",
                    "route_end_absolute_path", "route_end_selection_status", "depth", "end_reason");
            ExtensionDependencyTree walker = new ExtensionDependencyTree(graph, extensions, tree, routes, ends, related,
                    members, all);
            int done = 0;
            for (Target t : targets) {
                if (!t.status().equals("FOUND")) continue;
                walker.start(t, ++done);
                if (done % 100 == 0) System.err.println("[info] " + done + " / " + targets.size() + " extensions");
            }
        }
        Result result = new Result(reportDir, activationCsv, dependenciesCsv, options, List.copyOf(targets),
                List.copyOf(warnings), inputsComplete);
        ReportWriter.write(result);
        return result;
    }

    static boolean under(String relativeDir, String scope) {
        String r = relativeDir.toLowerCase(Locale.ROOT);
        return r.equals(scope) || r.startsWith(scope + "/");
    }

    /** {@code number}: 1-based number of the start extension, written before its name in the tree. */
    private void start(Target t, int number) throws IOException {
        current = t;
        t.number = number;
        Extension e = t.extension;
        currentIsRelated = reachesOtherCustom(e) ? "TRUE" : "FALSE";
        tree.write(number + ". " + e.display() + "  " + e.relativeDir() + "  [" + e.selectionStatus() + "]\r\n");
        onPath.clear();
        onPath.add(e.name());
        walk(e.name(), 0, TREE_INDENT);
        tree.write("\r\n");
        treeExtensions(e);
    }

    /**
     * tree-extensions.csv: every extension in the tree of the start extension once, nearest first, without the start
     * itself. Breadth first up to MAX_LEVELS, so the first route found to an extension is a shortest one (the first in
     * declaration order among those of that length).
     */
    private void treeExtensions(Extension start) throws IOException {
        Map<String, String> routeTo = new LinkedHashMap<>(Map.of(start.name(), start.name()));
        List<String> level = List.of(start.name());
        for (int depth = 1; depth <= MAX_LEVELS && !level.isEmpty(); depth++) {
            List<String> next = new ArrayList<>();
            for (String node : level)
                for (Dependency d : graph.getOrDefault(node, List.of())) {
                    if (routeTo.containsKey(d.name())) continue;
                    String route = routeTo.get(node) + ROUTE_SEPARATOR + d.name();
                    routeTo.put(d.name(), route);
                    Extension e = d.found() ? extensions.get(d.name()) : null;
                    if (e != null) next.add(d.name());
                    Csv.row(members, current.number, start.display(), start.relativeDir(), start.absolutePath(),
                            e == null ? d.name() : e.display(),
                            e == null ? NOT_FOUND : e.selectionStatus(), e == null ? "" : e.relativeDir(),
                            e == null ? "" : e.absolutePath(), depth, route);
                }
            level = next;
        }
    }

    /**
     * True when a bin/custom extension other than the start is on any of its routes. Breadth first up to MAX_LEVELS:
     * an extension is on a route exactly when its shortest distance from the start is within that limit.
     */
    private boolean reachesOtherCustom(Extension start) {
        Set<String> seen = new HashSet<>(Set.of(start.name()));
        List<String> level = List.of(start.name());
        for (int depth = 0; depth < MAX_LEVELS && !level.isEmpty(); depth++) {
            List<String> next = new ArrayList<>();
            for (String node : level)
                for (Dependency d : graph.getOrDefault(node, List.of())) {
                    if (!d.found() || !seen.add(d.name())) continue;
                    if (extensions.get(d.name()).isCustom()) return true;
                    next.add(d.name());
                }
            level = next;
        }
        return false;
    }

    /** {@code depth}: levels filled so far (the node is levels[depth-1], or the start extension at 0). */
    private void walk(String node, int depth, String indent) throws IOException {
        List<Dependency> deps = graph.getOrDefault(node, List.of());
        if (deps.isEmpty()) {
            route(depth, LEAF);
            return;
        }
        if (depth == MAX_LEVELS) {
            route(depth, DEPTH_LIMIT);
            return;
        }
        for (int i = 0; i < deps.size(); i++) {
            Dependency d = deps.get(i);
            boolean last = i == deps.size() - 1;
            String branch = indent + (last ? "└── " : "├── ");
            String childIndent = indent + (last ? "    " : "│   ");
            Extension de = extensions.get(d.name());
            String shown = de == null ? d.name() : de.display();
            levels[depth] = shown;
            levelExtensions[depth] = d.found() ? de : null;
            current.reachable.add(d.name());
            if (!d.found()) {
                tree.write(branch + d.name() + "  [NOT_FOUND]\r\n");
                route(depth + 1, NOT_FOUND);
            } else if (onPath.contains(d.name())) {
                tree.write(branch + shown + "  [CYCLE]\r\n");
                route(depth + 1, CYCLE);
            } else {
                boolean more = !graph.getOrDefault(d.name(), List.of()).isEmpty();
                tree.write(branch + shown + (more && depth + 1 == MAX_LEVELS ? "  [DEPTH_LIMIT]" : "") + "\r\n");
                onPath.add(d.name());
                walk(d.name(), depth + 1, childIndent);
                onPath.remove(d.name());
            }
            levels[depth] = null;
            levelExtensions[depth] = null;
        }
    }

    /** {@code route}: the row of route-ends.csv; the two columns of the start extension go after its absolute_path. */
    private void relatedRow(List<Object> route, String name, String relatedRoute, String relativePath, String absolutePath)
            throws IOException {
        List<Object> row = new ArrayList<>(route);
        row.addAll(4, List.of(current.extension.selectionStatus(), currentIsRelated));
        row.addAll(List.of(name, relatedRoute, relativePath, absolutePath));
        Csv.row(related, row.toArray());
    }

    private void route(int depth, String reason) throws IOException {
        Extension e = current.extension;
        Object[] row = new Object[4 + 3 * MAX_LEVELS + 2];
        row[0] = current.number;
        row[1] = e.display();
        row[2] = e.relativeDir();
        row[3] = e.absolutePath();
        for (int i = 0; i < MAX_LEVELS; i++) {
            Extension le = i < depth ? levelExtensions[i] : null;
            row[4 + 3 * i] = i < depth ? levels[i] : "";
            row[5 + 3 * i] = le == null ? "" : le.relativeDir();
            row[6 + 3 * i] = le == null ? "" : le.absolutePath();
        }
        row[4 + 3 * MAX_LEVELS] = depth;
        row[5 + 3 * MAX_LEVELS] = reason;
        Csv.row(routes, row);
        StringBuilder path = new StringBuilder(e.display());
        for (int i = 0; i < depth; i++) path.append(ROUTE_SEPARATOR).append(levels[i]);
        Extension end = depth == 0 ? e : levelExtensions[depth - 1];
        List<Object> endRow = List.of(current.number, e.display(), e.relativeDir(), e.absolutePath(), path,
                depth == 0 ? e.display() : levels[depth - 1], end == null ? "" : end.relativeDir(),
                end == null ? "" : end.absolutePath(), reason);
        Csv.row(ends, endRow.toArray());
        Csv.row(all, current.number, e.display(), e.relativeDir(), e.absolutePath(), e.selectionStatus(), path,
                depth == 0 ? e.display() : levels[depth - 1], end == null ? "" : end.relativeDir(),
                end == null ? "" : end.absolutePath(), end == null ? NOT_FOUND : end.selectionStatus(), depth, reason);
        // One row per bin/custom extension on the route other than the start (each once); one row with empty
        // related_extension columns without any.
        Set<String> customs = new HashSet<>();
        StringBuilder relatedRoute = new StringBuilder(e.display()); // the route up to level i
        for (int i = 0; i < depth; i++) {
            relatedRoute.append(ROUTE_SEPARATOR).append(levels[i]);
            Extension c = levelExtensions[i];
            if (c != null && c.isCustom() && !c.name().equals(e.name()) && customs.add(c.name()))
                relatedRow(endRow, c.name(), relatedRoute.toString(), c.relativeDir(), c.absolutePath());
        }
        if (customs.isEmpty()) relatedRow(endRow, "", "", "", "");
        current.routes++;
        current.maxDepth = Math.max(current.maxDepth, depth);
        switch (reason) {
            case LEAF -> current.leaf++;
            case NOT_FOUND -> current.notFound++;
            case CYCLE -> current.cycle++;
            default -> current.depthLimit++;
        }
    }
}
