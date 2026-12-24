package com.sapcommerce.storefront;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Lists the extensions related to a storefront, from every route of all-routes.csv (extension-dependency-tree-analyzer)
 * and the folder and state of each extension in extension-activation.csv (extension-analyzer):
 * <ul>
 * <li>{@link #DEPENDENT_CSV}: active route starts that are not a storefront and have a storefront on a route</li>
 * <li>{@link #DEPENDENCIES_CSV}: every extension under bin/custom on a route that starts at a storefront (the
 * storefront itself is on its routes too)</li>
 * <li>{@link #LIST_CSV}: every extension under bin/custom with is-storefront-related: {@link #NOT_ACTIVE} when its
 * selection_status is NOT_SELECTED (also when it is in a list above), else TRUE when it is in one of the lists above,
 * else FALSE</li>
 * </ul>
 * A storefront is an extension whose name ends with {@link #STOREFRONT_SUFFIX}. Names are compared without case.
 */
public final class StorefrontRelatedExtensions {
    public static final String DEPENDENT_CSV = "dependent_on_storefront.csv", DEPENDENCIES_CSV = "storefront dependencies.csv",
            LIST_CSV = "storefront_related_extensions.csv";
    /** is-storefront-related of an extension whose selection_status is NOT_SELECTED. */
    public static final String NOT_ACTIVE = "(Not Active)";
    public static final String STOREFRONT_SUFFIX = "storefront";
    static final String ROUTES_CSV = "all-routes.csv", ACTIVATION_CSV = "extension-activation.csv";
    static final String TREE_TOOL = "extension-dependency-tree-analyzer", EXTENSION_TOOL = "extension-analyzer";
    private static final Set<String> ACTIVE = Set.of("EXPLICIT", "AUTOLOAD", "PLATFORM", "DEPENDENCY");
    private static final String CUSTOM_DIR = "bin/custom/", ROUTE_SEPARATOR = " > ";
    /** The label that extension-dependency-tree-analyzer adds to a name, e.g. " (custom, deprecated)". */
    private static final Pattern LABEL = Pattern.compile(" \\((custom|standard|deprecated)(, deprecated)?\\)$");

    private StorefrontRelatedExtensions() {
    }

    /**
     * @param treeReport      all-routes.csv, a result folder, or the reports folder (latest result)
     * @param extensionReport extension-activation.csv, a result folder, or the reports folder (latest result)
     * @param outRoot         parent of the result folder
     */
    public record Options(Path treeReport, Path extensionReport, Path outRoot) {
    }

    /** One extension of extension-activation.csv. */
    public record Extension(String name, String relativePath, String selectionStatus) {
        public boolean active() {
            return ACTIVE.contains(selectionStatus.toUpperCase(Locale.ROOT));
        }

        public boolean storefront() {
            return isStorefront(name);
        }

        public boolean custom() {
            return relativePath.replace('\\', '/').toLowerCase(Locale.ROOT).startsWith(CUSTOM_DIR);
        }
    }

    /** One output row. storefronts: the related storefronts; shortestRoute: the shortest route between them and the extension. */
    public record Related(Extension extension, List<String> storefronts, String shortestRoute) {
    }

    /** One row of storefront_related_extensions.csv. value: TRUE, FALSE or {@link #NOT_ACTIVE}. */
    public record Judged(Extension extension, String value) {
    }

    /**
     * storefronts: every storefront of extension-activation.csv.
     * missingStarts: active extensions and storefronts without any route in all-routes.csv (not investigated).
     */
    public record Result(Path reportDir, Path routesCsv, Path activationCsv, long routes, List<Extension> storefronts,
                         List<Related> dependents, List<Related> dependencies, List<Judged> judged,
                         List<String> missingStarts,
                         long depthLimitRoutes, List<String> warnings) {
        /** False when extensions may be missing in the lists because not every route was available. */
        public boolean complete() {
            return missingStarts.isEmpty() && depthLimitRoutes == 0;
        }
    }

    /** Collects the storefronts and the shortest route of one extension while the routes are read. */
    private static final class Hit {
        final Map<String, String> storefronts = new LinkedHashMap<>();
        List<String> shortest;

        void add(String storefront, List<String> route) {
            storefronts.putIfAbsent(key(storefront), storefront);
            if (shortest == null || route.size() < shortest.size()) shortest = List.copyOf(route);
        }
    }

    public static Result run(Options o) throws IOException {
        List<String> warnings = new ArrayList<>();
        Path routesCsv = ReportLocator.locate(o.treeReport(), ROUTES_CSV, TREE_TOOL);
        Path activationCsv = ReportLocator.locate(o.extensionReport(), ACTIVATION_CSV, EXTENSION_TOOL);
        checkSummaries(routesCsv, activationCsv, warnings);
        Map<String, Extension> extensions = readExtensions(activationCsv);

        Map<String, Hit> dependents = new LinkedHashMap<>(), dependencies = new LinkedHashMap<>();
        Set<String> starts = new LinkedHashSet<>();
        Map<String, String> unknown = new LinkedHashMap<>();    // on a storefront route, not in extension-activation.csv
        long routes = 0, depthLimit = 0;
        try (Csv.Reader reader = Csv.open(routesCsv)) {
            List<String> h = header(reader, routesCsv);
            int start = column(h, "route_start", routesCsv), route = column(h, "route", routesCsv),
                    end = column(h, "end_reason", routesCsv);
            List<String> r;
            while ((r = reader.next()) != null) {
                if (Csv.blank(r)) continue;
                routes++;
                String startName = name(get(r, start));
                starts.add(key(startName));
                boolean fromStorefront = isStorefront(startName);
                Extension startExtension = extensions.get(key(startName));
                boolean activeStart = startExtension != null && startExtension.active();
                if ((fromStorefront || activeStart) && get(r, end).trim().equals("DEPTH_LIMIT")) depthLimit++;
                if (!fromStorefront && !activeStart) continue;
                List<String> names = new ArrayList<>();
                for (String n : get(r, route).split(ROUTE_SEPARATOR)) names.add(name(n));
                for (int i = 0; i < names.size(); i++) {
                    String n = names.get(i);
                    List<String> part = names.subList(0, i + 1);
                    if (fromStorefront) {
                        Extension e = extensions.get(key(n));
                        if (e == null) unknown.putIfAbsent(key(n), n);
                        else if (e.custom()) dependencies.computeIfAbsent(key(n), k -> new Hit()).add(startName, part);
                    } else if (isStorefront(n)) {
                        dependents.computeIfAbsent(key(startName), k -> new Hit()).add(n, part);
                    }
                }
            }
        }

        List<Extension> storefronts = extensions.values().stream().filter(Extension::storefront).toList();
        if (storefronts.isEmpty())
            warnings.add("no extension whose name ends with '" + STOREFRONT_SUFFIX + "' in " + activationCsv);
        List<String> missingStarts = extensions.entrySet().stream()
                .filter(e -> (e.getValue().active() || e.getValue().storefront()) && !starts.contains(e.getKey()))
                .map(e -> e.getValue().name()).toList();
        warnNames(warnings, missingStarts, "active extension(s) or storefront(s) have no route in " + ROUTES_CSV
                + ": not investigated (run " + TREE_TOOL + " without any condition)");
        warnNames(warnings, starts.stream().filter(s -> !extensions.containsKey(s)).toList(),
                "route_start extension(s) are not in " + ACTIVATION_CSV + " (results of different runs)");
        warnNames(warnings, unknown.values(), "extension(s) on the routes of a storefront are not in " + ACTIVATION_CSV
                + ": their folder is not known, so they are not in " + DEPENDENCIES_CSV);
        warnNames(warnings, extensions.values().stream().filter(e -> e.selectionStatus().equalsIgnoreCase("UNKNOWN"))
                .map(Extension::name).toList(), "extension(s) with selection_status=UNKNOWN: not treated as active");
        List<Judged> judged = new ArrayList<>();
        extensions.forEach((key, e) -> {
            if (!e.custom()) return;
            boolean related = dependents.containsKey(key) || dependencies.containsKey(key);
            judged.add(new Judged(e, e.selectionStatus().equalsIgnoreCase("NOT_SELECTED") ? NOT_ACTIVE
                    : related ? "TRUE" : "FALSE"));
        });
        if (judged.isEmpty()) warnings.add("no extension under bin/custom in " + activationCsv);
        if (depthLimit > 0)
            warnings.add(depthLimit + " route(s) end with DEPTH_LIMIT: extensions beyond that level are not seen");

        Files.createDirectories(o.outRoot());
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Path reportDir = Files.createTempDirectory(o.outRoot(), timestamp + "_").toAbsolutePath().normalize();
        Result result = new Result(reportDir, routesCsv, activationCsv, routes, storefronts, related(extensions, dependents),
                related(extensions, dependencies), List.copyOf(judged), missingStarts, depthLimit, List.copyOf(warnings));
        write(result);
        return result;
    }

    private static Map<String, Extension> readExtensions(Path csv) throws IOException {
        Map<String, Extension> extensions = new LinkedHashMap<>();
        try (Csv.Reader reader = Csv.open(csv)) {
            List<String> h = header(reader, csv);
            int name = column(h, "extension", csv), dir = column(h, "relative_dir", csv),
                    status = column(h, "selection_status", csv);
            List<String> r;
            while ((r = reader.next()) != null) {
                if (Csv.blank(r)) continue;
                String n = get(r, name).trim();
                extensions.putIfAbsent(key(n), new Extension(n, get(r, dir).trim(), get(r, status).trim()));
            }
        }
        return extensions;
    }

    /** The found extensions in the order of extension-activation.csv. */
    private static List<Related> related(Map<String, Extension> extensions, Map<String, Hit> hits) {
        List<Related> rows = new ArrayList<>();
        extensions.forEach((key, e) -> {
            Hit hit = hits.get(key);
            if (hit != null) rows.add(new Related(e, List.copyOf(hit.storefronts.values()),
                    String.join(ROUTE_SEPARATOR, hit.shortest)));
        });
        return rows;
    }

    private static void write(Result r) throws IOException {
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve(DEPENDENT_CSV))) {
            Csv.row(out, "extension", "relative_path", "selection_status", "storefronts", "shortest_route");
            for (Related x : r.dependents())
                Csv.row(out, x.extension().name(), x.extension().relativePath(), x.extension().selectionStatus(),
                        String.join(";", x.storefronts()), x.shortestRoute());
        }
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve(DEPENDENCIES_CSV))) {
            Csv.row(out, "extension", "relative_path", "selection_status", "is_storefront", "storefronts", "shortest_route");
            for (Related x : r.dependencies())
                Csv.row(out, x.extension().name(), x.extension().relativePath(), x.extension().selectionStatus(),
                        x.extension().storefront() ? "TRUE" : "FALSE", String.join(";", x.storefronts()), x.shortestRoute());
        }
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve(LIST_CSV))) {
            Csv.row(out, "extension", "is-storefront-related");
            for (Judged j : r.judged()) Csv.row(out, j.extension().name(), j.value());
        }
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("summary.csv"))) {
            Csv.row(out, "metric", "value");
            Csv.row(out, "all_routes_csv", r.routesCsv());
            Csv.row(out, "extension_activation_csv", r.activationCsv());
            Csv.row(out, "routes", r.routes());
            Csv.row(out, "storefronts", r.storefronts().size());
            Csv.row(out, "dependent_on_storefront", r.dependents().size());
            Csv.row(out, "storefront_dependencies", r.dependencies().size());
            Csv.row(out, "custom_extensions", r.judged().size());
            for (String value : List.of("TRUE", "FALSE", NOT_ACTIVE))
                Csv.row(out, "is-storefront-related " + value, r.judged().stream().filter(j -> j.value().equals(value)).count());
            Csv.row(out, "complete", r.complete());
            for (Extension e : r.storefronts())
                Csv.row(out, "storefront", e.name() + " [" + e.selectionStatus() + "] " + e.relativePath());
            for (String w : r.warnings()) Csv.row(out, "warning", w);
        }
    }

    private static void checkSummaries(Path routesCsv, Path activationCsv, List<String> warnings) throws IOException {
        String used = ReportLocator.summary(routesCsv.getParent()).get("extension_activation_csv");
        if (used != null && !samePath(used, activationCsv))
            warnings.add(TREE_TOOL + " used another " + EXTENSION_TOOL + " result (" + used
                    + "): routes, folders and active states may not match");
        Map<String, String> extension = ReportLocator.summary(activationCsv.getParent());
        for (String metric : List.of("scan_complete", "selection_complete"))
            if ("false".equalsIgnoreCase(extension.get(metric)))
                warnings.add(EXTENSION_TOOL + " summary.csv: " + metric
                        + "=false (extensions or dependencies may be missing, or the active state may be wrong)");
    }

    private static void warnNames(List<String> warnings, Collection<String> names, String message) {
        if (!names.isEmpty()) warnings.add(names.size() + " " + message + " [" + String.join(";", names) + "]");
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

    /** The extension name without the label, e.g. "shop (custom)" gives "shop". */
    private static String name(String display) {
        return LABEL.matcher(display.trim()).replaceFirst("");
    }

    private static boolean isStorefront(String name) {
        return key(name).endsWith(STOREFRONT_SUFFIX);
    }

    private static String key(String name) {
        return name.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean samePath(String a, Path b) {
        try {
            return Path.of(a).toAbsolutePath().normalize().equals(b);
        } catch (RuntimeException e) {
            return false;
        }
    }
}
