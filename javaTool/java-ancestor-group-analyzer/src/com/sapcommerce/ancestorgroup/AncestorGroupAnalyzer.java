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
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Groups the rows of one extension in java-ancestor-analyzer's {@code java-ancestors.csv} in three levels:
 * <ol>
 * <li>name: the last camel-case word of the file name ({@code AaaBbbController.java -> Controller})</li>
 * <li>root ancestor (ra): {@code root_ancestor_file_path}, or {@code root_ancestor} when it has no file</li>
 * <li>route (rt): the {@code chain} without the file's own type
 * ({@code a.MyController > b.AbstractPageController > c.AbstractController -> b.AbstractPageController > c.AbstractController});
 * the chain itself when the type has no parent</li>
 * </ol>
 */
public final class AncestorGroupAnalyzer {
    public static final String INPUT_FILE = "java-ancestors.csv";
    public static final String CHAIN_SEPARATOR = " > ";
    /** Separator of a route, written from the root ancestor down. */
    public static final String ROUTE_SEPARATOR = " < ";

    private AncestorGroupAnalyzer() {
    }

    public record Options(Path ancestorReport, String extension, List<String> compoundWords, Path outRoot) {
    }

    /**
     * One java-ancestors.csv row of the target extension. {@code generatedSource}, {@code originalExtension}: the
     * generated_source and original_extension of the file (see {@link #generatedColumns}).
     */
    public record Row(String filePath, String fileName, String name, String rootAncestor, String route,
                      String generatedSource, String originalExtension) {
        public Row(String filePath, String fileName, String name, String rootAncestor, String route) {
            this(filePath, fileName, name, rootAncestor, route, "", "");
        }
    }

    /** One group: its key, its rows (sorted by file path) and its sub-groups (empty at the last level). */
    public record Group(String key, List<Row> rows, List<Group> children) {
        public int count() {
            return rows.size();
        }
    }

    /** {@code nameGroups}: name groups, each with root-ancestor groups, each with route groups. */
    public record Result(Path inputCsv, String extension, int inputRows, List<Row> rows, List<Group> nameGroups,
                         Path reportDir) {
        public long rootAncestorGroupCount() {
            return nameGroups.stream().mapToLong(g -> g.children().size()).sum();
        }

        public long routeGroupCount() {
            return nameGroups.stream().flatMap(g -> g.children().stream()).mapToLong(g -> g.children().size()).sum();
        }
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
            String className = className(filePath);
            String status = v.get("status");
            String[] generated = generatedColumns(v);
            rows.add(new Row(filePath, fileName(filePath), CamelCase.lastWord(className, o.compoundWords()),
                    rootAncestor(v.getOrDefault("root_ancestor_file_path", ""), v.get("root_ancestor"), status),
                    route(v.get("chain"), status), generated[0], generated[1]));
        }, "extension", "file_path", "chain", "root_ancestor");
        if (rows.isEmpty())
            throw new IllegalStateException("Extension '" + extension + "' has no rows in " + csv);
        rows.sort(Comparator.comparing(Row::filePath));

        List<Group> nameGroups = group(rows, List.of(Row::name, Row::rootAncestor, Row::route),
                List.of(AncestorGroupAnalyzer::byCount, AncestorGroupAnalyzer::byCount, AncestorGroupAnalyzer::routeTree));

        Path dir = o.outRoot().resolve(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + "_"
                + UUID.randomUUID().toString().substring(0, 8));
        Files.createDirectories(dir);
        Result r = new Result(csv, extension, inputRows[0], rows, nameGroups, dir);
        write(r);
        return r;
    }

    /**
     * {generated_source, original_extension} of a java-ancestors.csv row: its own columns when it has them (newer
     * java-ancestor-analyzer), else computed from {@code relative_path} by the same rule (under
     * "web/addonsrc/&lt;ext&gt;/" or "web/commonwebsrc/&lt;ext&gt;/" -&gt; {"TRUE", "&lt;ext&gt;"}, else {"FALSE", ""}),
     * else both empty.
     */
    static String[] generatedColumns(Map<String, String> v) {
        String generated = v.get("generated_source");
        if (generated != null) return new String[] {generated, v.getOrDefault("original_extension", "")};
        String rel = v.get("relative_path");
        if (rel == null) return new String[] {"", ""};
        rel = rel.replace('\\', '/');
        for (String prefix : new String[] {"web/addonsrc/", "web/commonwebsrc/"}) {
            if (!rel.startsWith(prefix)) continue;
            String rest = rel.substring(prefix.length());
            int slash = rest.indexOf('/');
            return new String[] {"TRUE", slash < 0 ? "" : rest.substring(0, slash)};
        }
        return new String[] {"FALSE", ""};
    }

    /** {@code C:\...\AaaBbbController.java -> AaaBbbController.java}. */
    public static String fileName(String filePath) {
        String name = filePath == null ? "" : filePath;
        return name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
    }

    /** {@code C:\...\AaaBbbController.java -> AaaBbbController}. */
    public static String className(String filePath) {
        String name = fileName(filePath);
        if (name.toLowerCase().endsWith(".java")) name = name.substring(0, name.length() - 5);
        return name;
    }

    /** The root ancestor's file path; its name when it has none (JDK, EXTERNAL ...); {@code (status)} without a type. */
    public static String rootAncestor(String rootFilePath, String rootAncestor, String status) {
        if (rootFilePath != null && !rootFilePath.isBlank()) return rootFilePath;
        if (rootAncestor != null && !rootAncestor.isBlank()) return rootAncestor;
        return noType(status);
    }

    /**
     * The chain without its first element (the file's own type), written from the root ancestor down with
     * {@link #ROUTE_SEPARATOR}: {@code a.My > b.Page > c.Root -> c.Root < b.Page}. The chain itself when it has one
     * element.
     */
    public static String route(String chain, String status) {
        if (chain == null || chain.isBlank()) return noType(status);
        List<String> types = new ArrayList<>();
        for (String t : chain.split(java.util.regex.Pattern.quote(CHAIN_SEPARATOR), -1)) types.add(t.trim());
        if (types.size() > 1) types.remove(0);
        java.util.Collections.reverse(types);
        return String.join(ROUTE_SEPARATOR, types);
    }

    private static String noType(String status) {
        return "(" + (status == null || status.isBlank() ? "no chain" : status) + ")";
    }

    /** Larger groups first, then key order (name and root-ancestor levels). */
    static final Comparator<Group> BY_COUNT = Comparator.comparingInt(Group::count).reversed().thenComparing(Group::key);

    /** Sorts groups by {@link #BY_COUNT}. */
    static List<Group> byCount(List<Group> groups) {
        List<Group> out = new ArrayList<>(groups);
        out.sort(BY_COUNT);
        return out;
    }

    /** Types of a route from the root ancestor down: {@code c.Root < b.Page -> [c.Root, b.Page]}. */
    public static List<String> pathFromRoot(String route) {
        return List.of(route.split(java.util.regex.Pattern.quote(ROUTE_SEPARATOR), -1));
    }

    /**
     * Orders route groups as an inheritance tree, depth first from the root ancestor: the root's direct descendants,
     * then root &lt; next parent's direct descendants, then root &lt; next parent &lt; next parent's ... before the
     * root's next child. Siblings: more files in the subtree first, then type name.
     * <pre>
     * c.Root                     (direct descendants of c.Root)
     * c.Root &lt; b.Page            (direct descendants of b.Page)
     * c.Root &lt; b.Page &lt; x.List
     * c.Root &lt; d.Other
     * </pre>
     */
    static List<Group> routeTree(List<Group> routes) {
        final class Node {
            final String type;
            final Map<String, Node> children = new LinkedHashMap<>();
            Group group;
            int total;

            Node(String type) {
                this.type = type;
            }

            void emit(List<Group> out) {
                if (group != null) out.add(group);
                List<Node> sorted = new ArrayList<>(children.values());
                sorted.sort(Comparator.comparingInt((Node n) -> n.total).reversed().thenComparing(n -> n.type));
                for (Node n : sorted) n.emit(out);
            }
        }
        Node top = new Node("");
        for (Group g : routes) {
            Node n = top;
            for (String type : pathFromRoot(g.key())) {
                n = n.children.computeIfAbsent(type, Node::new);
                n.total += g.count();
            }
            n.group = g;
        }
        List<Group> out = new ArrayList<>();
        top.emit(out);
        return out;
    }

    /** Nested groups by the given keys, each level ordered by its function. */
    static List<Group> group(List<Row> rows, List<Function<Row, String>> keys,
                             List<Function<List<Group>, List<Group>>> orders) {
        if (keys.isEmpty()) return List.of();
        Map<String, List<Row>> map = new LinkedHashMap<>();
        for (Row r : rows) map.computeIfAbsent(keys.get(0).apply(r), k -> new ArrayList<>()).add(r);
        List<Group> out = new ArrayList<>();
        map.forEach((k, v) -> out.add(new Group(k, v,
                group(v, keys.subList(1, keys.size()), orders.subList(1, orders.size())))));
        return orders.get(0).apply(out);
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
        // 3. name groups
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("name-groups.csv"))) {
            Csv.row(out, "group", "count");
            for (Group n : r.nameGroups()) Csv.row(out, n.key(), n.count());
        }
        // 4-1. name > root ancestor
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("name-ra-groups.csv"))) {
            Csv.row(out, "group_name", "group_ra", "count_name", "count_ra", "agg_flg_name", "agg_flg_ra");
            for (Group n : r.nameGroups()) {
                for (Group ra : n.children()) Csv.row(out, n.key(), ra.key(), "", ra.count(), 0, 1);
                Csv.row(out, n.key(), "", n.count(), "", 1, 0);
            }
        }
        // 4-2. name > root ancestor > route
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("name-ra-route-groups.csv"))) {
            Csv.row(out, "group_name", "group_ra", "group_rt", "count_name", "count_ra", "count_rt",
                    "agg_flg_name", "agg_flg_ra", "agg_flg_rt");
            tree(out, r, false);
        }
        // 5. 4-2 with every file
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("name-ra-route-files.csv"))) {
            Csv.row(out, "file_name", "group_name", "group_ra", "group_rt", "count_name", "count_ra", "count_rt",
                    "agg_flg_name", "agg_flg_ra", "agg_flg_rt", "file_path", "generated_source", "original_extension");
            tree(out, r, true);
        }
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("summary.csv"))) {
            Csv.row(out, "key", "value");
            Csv.row(out, "input_csv", r.inputCsv().toAbsolutePath().normalize());
            Csv.row(out, "extension", r.extension());
            Csv.row(out, "input_rows", r.inputRows());
            Csv.row(out, "extension_rows", r.rows().size());
            Csv.row(out, "name_groups", r.nameGroups().size());
            Csv.row(out, "name_ra_groups", r.rootAncestorGroupCount());
            Csv.row(out, "name_ra_route_groups", r.routeGroupCount());
        }
    }

    /** Route rows, then the root-ancestor aggregate, then the name aggregate; with files, file rows before each route row. */
    private static void tree(BufferedWriter out, Result r, boolean files) throws IOException {
        for (Group n : r.nameGroups()) {
            for (Group ra : n.children()) {
                for (Group rt : ra.children()) {
                    if (files)
                        for (Row row : rt.rows())
                            line(out, files, row.fileName(), n.key(), ra.key(), rt.key(), "", "", "", 0, 0, 0, row.filePath(),
                                    row.generatedSource(), row.originalExtension());
                    line(out, files, "", n.key(), ra.key(), rt.key(), "", "", rt.count(), 0, 0, 1, "", "", "");
                }
                line(out, files, "", n.key(), ra.key(), "", "", ra.count(), "", 0, 1, 0, "", "", "");
            }
            line(out, files, "", n.key(), "", "", n.count(), "", "", 1, 0, 0, "", "", "");
        }
    }

    private static void line(BufferedWriter out, boolean files, String fileName, String name, String ra, String rt,
                             Object countName, Object countRa, Object countRt, int flgName, int flgRa, int flgRt,
                             String filePath, String generatedSource, String originalExtension) throws IOException {
        if (files) Csv.row(out, fileName, name, ra, rt, countName, countRa, countRt, flgName, flgRa, flgRt, filePath,
                generatedSource, originalExtension);
        else Csv.row(out, name, ra, rt, countName, countRa, countRt, flgName, flgRa, flgRt);
    }
}
