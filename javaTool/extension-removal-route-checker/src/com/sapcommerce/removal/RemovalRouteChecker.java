package com.sapcommerce.removal;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Marks the dependency routes (dependency-routes.csv of extension-dependency-tree-analyzer) that contain an extension
 * of a removal list (extensions announced for removal) with {@value #REMOVAL_WARNING}.
 */
public final class RemovalRouteChecker {
    public static final String REMOVAL_WARNING = "Removal Warning";
    public static final List<String> FILES = List.of("route-removal-check.csv", "extension-removal-summary.csv",
            "removal-extensions.csv", "summary.csv");
    private static final Pattern LEVEL = Pattern.compile("^level(\\d+)$");
    private static final String ROUTES = "dependency-routes.csv";

    /**
     * @param removalList   CSV of the extensions announced for removal (UTF-8 or MS932)
     * @param removalColumn column of the extension names when the list has a header
     * @param hasHeader     false: no header row, the first column is the extension name
     * @param routeReport   extension-dependency-tree-analyzer dependency-routes.csv, a result folder, or its reports folder
     */
    public record Options(Path removalList, String removalColumn, boolean hasHeader, Path routeReport, Path outRoot) {
    }

    /** One extension of the removal list. {@code info}: the other columns of its row ({@code column=value; ...}). */
    public record Removal(String name, String info) {
    }

    /** Per start extension. */
    static final class Start {
        final String name, relativePath, absolutePath;
        /** extension_no of dependency-routes.csv (empty for an older result without that column). */
        String number = "";
        long routes, warningRoutes, depthLimitWithoutWarning;
        boolean startIsRemoval;
        final Set<String> removals = new LinkedHashSet<>();

        Start(String name, String relativePath, String absolutePath) {
            this.name = name;
            this.relativePath = relativePath;
            this.absolutePath = absolutePath;
        }
    }

    /** Per removal list extension. */
    static final class Hit {
        long routes;
        int minLevel = Integer.MAX_VALUE;
        boolean isStart;
        /** extension_no when this removal extension is itself a start extension. */
        String number = "";
        final Set<String> starts = new LinkedHashSet<>();
    }

    public record Result(Path reportDir, Path removalList, String removalEncoding, Path routesCsv, Options options,
            Map<String, Removal> removals, Map<String, Start> starts, Map<String, Hit> hits, long routes,
            long warningRoutes, List<String> warnings, boolean inputsComplete) {
        public long warningStarts() {
            return starts.values().stream().filter(s -> s.warningRoutes > 0).count();
        }

        public boolean complete() {
            return inputsComplete;
        }
    }

    private RemovalRouteChecker() {
    }

    public static Result run(Options options) throws IOException {
        if (options.removalList() == null) throw new IllegalArgumentException("--removal-list is required");
        List<String> warnings = new ArrayList<>();
        boolean inputsComplete = true;

        // 1) Removal list.
        Path list = options.removalList().toAbsolutePath().normalize();
        if (!Files.isRegularFile(list)) throw new IOException("removal list not found: " + list);
        byte[] bytes = Files.readAllBytes(list);
        String encoding = "UTF-8";
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            encoding = "MS932";
            text = new String(bytes, Charset.forName("MS932"));
        }
        Map<String, Removal> removals = readRemovals(list, text, options, warnings);
        if (removals.isEmpty()) throw new IOException("no extension name in the removal list " + list);

        // 2) Routes.
        Path routesCsv = ReportLocator.locate(options.routeReport(), ROUTES, "extension-dependency-tree-analyzer");
        Map<String, String> summary = ReportLocator.summary(routesCsv.getParent());
        if ("false".equalsIgnoreCase(summary.get("complete"))) {
            warnings.add("extension-dependency-tree-analyzer summary.csv: complete=false (its extension-analyzer result"
                    + " was incomplete or some names were not found); some routes may be missing");
            inputsComplete = false;
        }

        Files.createDirectories(options.outRoot());
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Path dir = Files.createTempDirectory(options.outRoot(), timestamp + "_").toAbsolutePath().normalize();
        Map<String, Start> starts = new LinkedHashMap<>();
        Map<String, Hit> hits = new LinkedHashMap<>();
        for (String key : removals.keySet()) hits.put(key, new Hit());
        long routes = 0, warningRoutes = 0;
        try (Csv.Reader reader = new Csv.Reader(routesCsv, "extension", "relative_path", "absolute_path", "end_reason");
             BufferedWriter out = Csv.writer(dir.resolve(FILES.get(0)))) {
            List<String> header = reader.header();
            List<String> levelColumns = new ArrayList<>();
            for (String h : header) {
                Matcher m = LEVEL.matcher(h);
                if (m.matches()) levelColumns.add(h);
            }
            if (levelColumns.isEmpty()) throw new IOException("no level1, level2, ... column in " + routesCsv);
            List<Object> outHeader = new ArrayList<>(header);
            outHeader.addAll(List.of("removal_warning", "removal_extensions", "removal_positions", "first_removal_level"));
            Csv.row(out, outHeader.toArray());
            Map<String, String> row;
            while ((row = reader.next()) != null) {
                routes++;
                String startName = row.get("extension");
                Start start = starts.get(startName);
                if (start == null) {
                    start = new Start(startName, row.get("relative_path"), row.get("absolute_path"));
                    start.number = row.getOrDefault("extension_no", "");
                    starts.put(startName, start);
                }
                start.routes++;
                Set<String> names = new LinkedHashSet<>();
                List<String> positions = new ArrayList<>();
                String first = "";
                List<String> route = new ArrayList<>();
                route.add(startName);
                for (String c : levelColumns) route.add(row.getOrDefault(c, ""));
                Set<String> counted = new LinkedHashSet<>();
                for (int level = 0; level < route.size(); level++) {
                    String name = route.get(level);
                    if (name.isEmpty()) continue;
                    String key = key(name);
                    if (!removals.containsKey(key)) continue;
                    names.add(name);
                    positions.add((level == 0 ? "extension" : levelColumns.get(level - 1)) + ":" + name);
                    if (first.isEmpty()) first = String.valueOf(level);
                    Hit hit = hits.get(key);
                    if (counted.add(key)) hit.routes++;
                    hit.minLevel = Math.min(hit.minLevel, level);
                    if (level == 0) {
                        hit.isStart = true;
                        hit.number = start.number;
                        start.startIsRemoval = true;
                    } else {
                        hit.starts.add(startName);
                    }
                }
                boolean warn = !names.isEmpty();
                if (warn) {
                    warningRoutes++;
                    start.warningRoutes++;
                    start.removals.addAll(names);
                } else if ("DEPTH_LIMIT".equals(row.get("end_reason"))) {
                    start.depthLimitWithoutWarning++;
                }
                List<Object> values = new ArrayList<>();
                for (String h : header) values.add(row.get(h));
                values.add(warn ? REMOVAL_WARNING : "");
                values.add(String.join(";", names));
                values.add(String.join(";", positions));
                values.add(first);
                Csv.row(out, values.toArray());
                if (routes % 500_000 == 0) System.err.println("[info] " + routes + " routes checked");
            }
        }
        long unchecked = starts.values().stream().mapToLong(s -> s.depthLimitWithoutWarning).sum();
        if (unchecked > 0)
            warnings.add(unchecked + " route(s) end at the level limit (DEPTH_LIMIT) without a removal extension;"
                    + " extensions below the limit were not checked");
        Result result = new Result(dir, list, encoding, routesCsv, options, removals, starts, hits, routes, warningRoutes,
                List.copyOf(warnings), inputsComplete);
        write(result);
        return result;
    }

    /**
     * Name for comparison: trimmed, lower case, without the label that extension-dependency-tree-analyzer appends
     * ({@code mmmcore (custom)}, {@code oldext (standard, deprecated)}).
     */
    static String key(String name) {
        String n = name.trim();
        int open = n.indexOf(" (");
        if (open > 0 && n.endsWith(")")) n = n.substring(0, open).trim();
        return n.toLowerCase(Locale.ROOT);
    }

    static Map<String, Removal> readRemovals(Path list, String text, Options options, List<String> warnings)
            throws IOException {
        Map<String, Removal> out = new LinkedHashMap<>();
        String body = options.hasHeader() ? text : "\"__extension__\"\r\n" + text;
        try (Csv.Reader reader = new Csv.Reader(list, new BufferedReader(new StringReader(body)))) {
            List<String> header = reader.header();
            String column;
            if (!options.hasHeader()) {
                column = "__extension__";
            } else {
                column = null;
                for (String h : header) if (h.trim().equalsIgnoreCase(options.removalColumn().trim())) column = h;
                if (column == null)
                    throw new IOException("column '" + options.removalColumn() + "' not found in " + list + " (header: "
                            + header + "); set the column name, or say the list has no header");
            }
            Map<String, String> row;
            while ((row = reader.next()) != null) {
                String name = options.hasHeader() ? row.getOrDefault(column, "") : firstValue(row);
                name = name.trim();
                if (name.isEmpty()) continue;
                List<String> info = new ArrayList<>();
                if (options.hasHeader())
                    for (Map.Entry<String, String> e : row.entrySet())
                        if (!e.getKey().equals(column) && !e.getValue().isBlank())
                            info.add(e.getKey().trim() + "=" + e.getValue().trim());
                Removal previous = out.putIfAbsent(key(name), new Removal(name, String.join("; ", info)));
                if (previous != null) warnings.add("removal list: '" + name + "' is listed more than once; the first row is used");
            }
        }
        return out;
    }

    /** Without a header the row is keyed by the synthetic column for the first field only. */
    private static String firstValue(Map<String, String> row) {
        return row.values().stream().findFirst().orElse("");
    }

    private static void write(Result r) throws IOException {
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve(FILES.get(1)))) {
            Csv.row(out, "extension_no", "extension", "relative_path", "absolute_path", "removal_warning",
                    "start_is_removal_extension",
                    "route_count", "warning_route_count", "removal_extensions", "depth_limit_routes_without_warning");
            for (Start s : r.starts().values())
                Csv.row(out, s.number, s.name, s.relativePath, s.absolutePath, s.warningRoutes > 0 ? REMOVAL_WARNING : "",
                        s.startIsRemoval, s.routes, s.warningRoutes, String.join(";", s.removals), s.depthLimitWithoutWarning);
        }
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve(FILES.get(2)))) {
            Csv.row(out, "extension_no", "removal_extension", "removal_info", "in_routes", "route_count",
                    "is_start_extension", "min_level", "dependent_start_count", "dependent_start_extensions",
                    "dependent_start_extension_nos");
            for (Map.Entry<String, Removal> e : r.removals().entrySet()) {
                Hit h = r.hits().get(e.getKey());
                boolean in = h.routes > 0;
                List<String> numbers = new ArrayList<>();
                for (String s : h.starts) numbers.add(r.starts().get(s).number);
                Csv.row(out, h.number, e.getValue().name(), e.getValue().info(), in, h.routes, h.isStart,
                        in ? h.minLevel : "", h.starts.size(), String.join(";", h.starts), String.join(";", numbers));
            }
        }
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve(FILES.get(3)))) {
            Csv.row(out, "metric", "value");
            Csv.row(out, "removal_list", r.removalList());
            Csv.row(out, "removal_list_encoding", r.removalEncoding());
            Csv.row(out, "removal_list_extensions", r.removals().size());
            Csv.row(out, "dependency_routes_csv", r.routesCsv());
            Csv.row(out, "routes", r.routes());
            Csv.row(out, "warning_routes", r.warningRoutes());
            Csv.row(out, "start_extensions", r.starts().size());
            Csv.row(out, "warning_start_extensions", r.warningStarts());
            Csv.row(out, "removal_extensions_in_routes", r.hits().values().stream().filter(h -> h.routes > 0).count());
            Csv.row(out, "removal_extensions_not_in_routes", r.hits().values().stream().filter(h -> h.routes == 0).count());
            Csv.row(out, "depth_limit_routes_without_warning",
                    r.starts().values().stream().mapToLong(s -> s.depthLimitWithoutWarning).sum());
            Csv.row(out, "inputs_complete", r.inputsComplete());
            Csv.row(out, "complete", r.complete());
            for (String w : r.warnings()) Csv.row(out, "warning", w);
        }
    }
}
