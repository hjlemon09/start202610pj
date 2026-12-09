package com.sapcommerce.ancestorgroup;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Groups the rows of one extension in java-ancestor-analyzer's {@code java-ancestors.csv}
 * <ol>
 * <li>by the last camel-case word of the file name ({@code AaaBbbController.java -> Controller}) and</li>
 * <li>by the route to the root ancestor: the {@code chain} without the file's own type
 * ({@code a.MyListController > b.AbstractPageController > c.AbstractController -> b.AbstractPageController > c.AbstractController}).</li>
 * </ol>
 */
public final class AncestorGroupAnalyzer {
    public static final String INPUT_FILE = "java-ancestors.csv";
    public static final String CHAIN_SEPARATOR = " > ";
    /** Route label of a file whose type has no {@code extends}. */
    public static final String NO_PARENT = "(no parent)";

    private AncestorGroupAnalyzer() {
    }

    public record Options(Path ancestorReport, String extension, List<String> compoundWords, Path outRoot) {
    }

    /** One java-ancestors.csv row of the target extension. */
    public record Row(String filePath, String nameGroup, String route) {
    }

    /** One group: its key and its rows (sorted by file path). */
    public record Group(String key, List<Row> rows) {
        public int count() {
            return rows.size();
        }
    }

    /** Groups of one name group, by route. */
    public record NameRouteGroup(Group nameGroup, List<Group> routeGroups) {
    }

    public record Result(Path inputCsv, String extension, int inputRows, List<Row> rows, List<Group> nameGroups,
                         List<Group> routeGroups, List<NameRouteGroup> nameRouteGroups, Path reportDir) {
    }

    public static Result run(Options o) throws IOException {
        if (o.extension() == null || o.extension().isBlank())
            throw new IllegalArgumentException("Target extension is not set (TARGET_EXTENSION / --extension)."
                    + " Statistics are computed within one extension.");
        String extension = o.extension().trim();
        Path csv = findInput(o.ancestorReport());

        List<Row> rows = new ArrayList<>();
        int[] inputRows = {0};
        Csv.stream(csv, v -> {
            inputRows[0]++;
            if (!extension.equals(v.get("extension"))) return;
            String filePath = v.get("file_path");
            rows.add(new Row(filePath, CamelCase.lastWord(className(filePath), o.compoundWords()),
                    route(v.get("chain"), v.get("status"))));
        }, "extension", "file_path", "chain");
        if (rows.isEmpty())
            throw new IllegalStateException("Extension '" + extension + "' has no rows in " + csv);
        rows.sort(Comparator.comparing(Row::filePath));

        List<Group> nameGroups = group(rows, Row::nameGroup);
        List<Group> routeGroups = group(rows, Row::route);
        List<NameRouteGroup> nameRoute = new ArrayList<>();
        for (Group g : nameGroups) nameRoute.add(new NameRouteGroup(g, group(g.rows(), Row::route)));

        Path dir = o.outRoot().resolve(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + "_"
                + UUID.randomUUID().toString().substring(0, 8));
        Files.createDirectories(dir);
        Result r = new Result(csv, extension, inputRows[0], rows, nameGroups, routeGroups, nameRoute, dir);
        write(r);
        return r;
    }

    /** {@code C:\...\AaaBbbController.java -> AaaBbbController}. */
    public static String className(String filePath) {
        String name = filePath == null ? "" : filePath;
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        name = name.substring(slash + 1);
        if (name.toLowerCase().endsWith(".java")) name = name.substring(0, name.length() - 5);
        return name;
    }

    /** The chain without its first element (the file's own type). */
    public static String route(String chain, String status) {
        if (chain == null || chain.isBlank())
            return "(" + (status == null || status.isBlank() ? "no chain" : status) + ")";
        int i = chain.indexOf(CHAIN_SEPARATOR);
        return i < 0 ? NO_PARENT : chain.substring(i + CHAIN_SEPARATOR.length()).trim();
    }

    /** Groups by key; larger groups first, then key order. */
    static List<Group> group(List<Row> rows, java.util.function.Function<Row, String> key) {
        Map<String, List<Row>> map = new LinkedHashMap<>();
        for (Row r : rows) map.computeIfAbsent(key.apply(r), k -> new ArrayList<>()).add(r);
        List<Group> out = new ArrayList<>();
        map.forEach((k, v) -> out.add(new Group(k, v)));
        out.sort(Comparator.comparingInt(Group::count).reversed().thenComparing(Group::key));
        return out;
    }

    /** A java-ancestors.csv, a result folder that has one, or a reports folder (latest result folder). */
    static Path findInput(Path p) throws IOException {
        if (Files.isRegularFile(p)) return p;
        if (!Files.isDirectory(p)) throw new IllegalStateException("Not found: " + p.toAbsolutePath().normalize());
        Path direct = p.resolve(INPUT_FILE);
        if (Files.isRegularFile(direct)) return direct;
        try (Stream<Path> s = Files.list(p)) {
            return s.filter(d -> Files.isRegularFile(d.resolve(INPUT_FILE)))
                    .max(Comparator.comparing(d -> d.getFileName().toString()))
                    .map(d -> d.resolve(INPUT_FILE))
                    .orElseThrow(() -> new IllegalStateException("No " + INPUT_FILE + " in " + p.toAbsolutePath().normalize()));
        }
    }

    private static void write(Result r) throws IOException {
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("name-groups.csv"))) {
            Csv.row(out, "file_path", "group", "count", "agg_flag");
            for (Group g : r.nameGroups()) groupRows(out, g);
        }
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("route-groups.csv"))) {
            Csv.row(out, "file_path", "group", "count", "agg_flag");
            for (Group g : r.routeGroups()) groupRows(out, g);
        }
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("name-route-groups.csv"))) {
            Csv.row(out, "file_path", "name_group", "route_group", "name_count", "route_count", "name_agg_flag",
                    "route_agg_flag");
            for (NameRouteGroup n : r.nameRouteGroups()) {
                String name = n.nameGroup().key();
                for (Group g : n.routeGroups()) {
                    for (Row row : g.rows()) Csv.row(out, row.filePath(), name, g.key(), "", "", 0, 0);
                    Csv.row(out, "", name, g.key(), "", g.count(), 0, 1);
                }
                Csv.row(out, "", name, "", n.nameGroup().count(), "", 1, 0);
            }
        }
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("summary.csv"))) {
            Csv.row(out, "key", "value");
            Csv.row(out, "input_csv", r.inputCsv().toAbsolutePath().normalize());
            Csv.row(out, "extension", r.extension());
            Csv.row(out, "input_rows", r.inputRows());
            Csv.row(out, "extension_rows", r.rows().size());
            Csv.row(out, "name_groups", r.nameGroups().size());
            Csv.row(out, "route_groups", r.routeGroups().size());
            Csv.row(out, "name_route_groups", r.nameRouteGroups().stream().mapToInt(n -> n.routeGroups().size()).sum());
        }
    }

    /** One row per file (count empty, agg_flag 0), then the group's aggregate row (file_path empty, agg_flag 1). */
    private static void groupRows(BufferedWriter out, Group g) throws IOException {
        for (Row row : g.rows()) Csv.row(out, row.filePath(), g.key(), "", 0);
        Csv.row(out, "", g.key(), g.count(), 1);
    }
}
