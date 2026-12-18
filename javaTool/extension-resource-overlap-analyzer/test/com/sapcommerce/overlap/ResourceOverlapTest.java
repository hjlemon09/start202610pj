package com.sapcommerce.overlap;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Plain-Java test (no JUnit): fake extension-dependency-tree-analyzer and extension-resource-analyzer results. */
public final class ResourceOverlapTest {
    private ResourceOverlapTest() {
    }

    private static final List<List<String>> files = new ArrayList<>();
    private static final Set<String> NAMES = Set.of("extensioninfo.xml");
    private static final Set<String> DIRS = Set.of("classes");
    private static final java.util.Map<String, String> SELECTION = java.util.Map.of("shop", "EXPLICIT", "shopfacades", "DEPENDENCY",
            "commerceservices", "AUTOLOAD", "lonely", "NOT_SELECTED");

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("extension-resource-overlap-test-");
        Path tree = root.resolve("extension-dependency-tree-analyzer/reports/20261218_100000_1");
        Files.createDirectories(tree);
        // dependency-routes.csv with the absolute folder of every level (read first).
        write(tree.resolve("dependency-routes.csv"), List.of(
                List.of("extension_no", "extension", "relative_path", "absolute_path", "level1", "level1_relative_path",
                        "level1_absolute_path", "level2", "level2_relative_path", "level2_absolute_path", "depth", "end_reason"),
                List.of("1", "shop (custom)", "bin/custom/shop", "C:/h/bin/custom/shop", "shopfacades (custom)", "bin/custom/shopfacades",
                        "C:\\h\\bin\\custom\\shopfacades", "commerceservices (standard)", "bin/modules/commerce/commerceservices",
                        "C:/h/bin/modules/commerce/commerceservices", "2", "LEAF"),
                List.of("1", "shop (custom)", "bin/custom/shop", "C:/h/bin/custom/shop", "ghost", "", "", "", "", "", "1", "NOT_FOUND"),
                List.of("2", "lonely (custom)", "bin/custom/lonely", "C:/h/bin/custom/lonely", "", "", "", "", "", "", "0", "LEAF"),
                List.of("3", "commerceservices (standard)", "bin/modules/commerce/commerceservices",
                        "C:/h/bin/modules/commerce/commerceservices", "", "", "", "", "", "", "0", "LEAF")));
        // route-ends.csv (no absolute folder of the middle of a route): dependency-routes.csv next to it is used instead.
        write(tree.resolve("route-ends.csv"), List.of(
                List.of("extension_no", "extension", "route", "route_end", "end_reason"),
                List.of("1", "shop (custom)", "shop (custom) > shopfacades (custom) > commerceservices (standard)", "commerceservices (standard)", "LEAF"),
                List.of("1", "shop (custom)", "shop (custom) > ghost", "ghost", "NOT_FOUND"),
                List.of("2", "lonely (custom)", "lonely (custom)", "lonely (custom)", "LEAF"),
                List.of("3", "commerceservices (standard)", "commerceservices (standard)", "commerceservices (standard)", "LEAF")));
        write(tree.resolve("targets.csv"), List.of(List.of("extension_no", "extension", "status", "relative_path"),
                List.of("1", "shop", "FOUND", "bin/custom/shop"), List.of("2", "lonely", "FOUND", "bin/custom/lonely"),
                List.of("3", "commerceservices", "FOUND", "bin/modules/commerce/commerceservices")));
        write(tree.resolve("summary.csv"), List.of(List.of("metric", "value"), List.of("inputs_complete", "true")));

        file("shop", "bin/custom/shop", "web/webroot/WEB-INF/views/home.jsp", "FALSE");
        file("shop", "bin/custom/shop", "resources/shop-spring.xml", "FALSE");
        file("shop", "bin/custom/shop", "resources/localization/base_en.properties", "FALSE");
        file("shop", "bin/custom/shop", "extensioninfo.xml", "FALSE");
        file("shop", "bin/custom/shop", "classes/Foo.class", "FALSE");
        file("shop", "bin/custom/shop", "web/addonsrc/x/Home.jsp", "TRUE");
        file("shopfacades", "bin/custom/shopfacades", "resources/localization/BASE_EN.PROPERTIES", "FALSE");
        file("shopfacades", "bin/custom/shopfacades", "extensioninfo.xml", "FALSE");
        file("shopfacades", "bin/custom/shopfacades", "resources/home.jspx", "FALSE");
        file("shopfacades", "bin/custom/shopfacades", "src/home.jsp", "FALSE");
        file("shopfacades", "bin/custom/shopfacades", "classes/Foo.class", "FALSE");
        file("commerceservices", "bin/modules/commerce/commerceservices", "resources/home.jsp", "FALSE");
        file("lonely", "bin/custom/lonely", "resources/home.jsp", "FALSE");
        // Another folder with an extension of the same name: not shopfacades of the tree, never compared.
        file("shopfacades", "bin/custom/old/shopfacades", "resources/shop-spring.xml", "FALSE");
        file("SHOPFACADES", "bin/custom/old/shopfacades", "resources/localization/base_en.properties", "FALSE");
        Path res = root.resolve("extension-resource-analyzer/reports/20261218_110000_1");
        Files.createDirectories(res);
        List<List<String>> rows = new ArrayList<>(List.of(List.of("extension", "extension_relative_dir", "file_path",
                "relative_path", "file_name", "file_extension", "generated_source")));
        rows.addAll(files);
        write(res.resolve("resource-files.csv"), rows);
        write(res.resolve("summary.csv"), List.of(List.of("metric", "value"), List.of("scan_complete", "true")));
        // extension-analyzer: shopfacades twice (old folder first); the one in the folder of the tree is used.
        Path act = root.resolve("extension-analyzer/reports/20261218_090000_1");
        Files.createDirectories(act);
        write(act.resolve("extension-activation.csv"), List.of(List.of("extension", "selection_status", "relative_dir", "xml_path"),
                List.of("shop", "EXPLICIT", "bin/custom/shop", "C:/h/bin/custom/shop/extensioninfo.xml"),
                List.of("shopfacades", "NOT_SELECTED", "bin/custom/old/shopfacades", "C:/h/bin/custom/old/shopfacades/extensioninfo.xml"),
                List.of("shopfacades", "DEPENDENCY", "bin/custom/shopfacades", "C:\\h\\bin\\custom\\shopfacades\\extensioninfo.xml"),
                List.of("commerceservices", "AUTOLOAD", "bin/modules/commerce/commerceservices",
                        "C:/h/bin/modules/commerce/commerceservices/extensioninfo.xml"),
                List.of("lonely", "NOT_SELECTED", "bin/custom/lonely", "C:/h/bin/custom/lonely/extensioninfo.xml")));
        Path activation = root.resolve("extension-analyzer/reports");
        Path trees = root.resolve("extension-dependency-tree-analyzer/reports");
        Path resources = root.resolve("extension-resource-analyzer/reports");
        Path out = root.resolve("out");
        String head = "\uFEFF\"overlap_file_name\",\"file_extension\",\"match\",\"compare_status\",\"target_extension\",\"target_extension_relative_dir\","
                + "\"target_extension_absolute_path\",\"target_selection_status\",\"target_relative_path\",\"target_file_path\","
                + "\"dependency_extension\",\"dependency_extension_relative_dir\",\"dependency_extension_absolute_path\","
                + "\"dependency_selection_status\",\"dependency_relative_path\","
                + "\"dependency_file_path\",\"dependency_type\",\"depth\",\"route\"\r\n";

        // 1. Scope bin/custom: shop (direct shopfacades and ghost, indirect commerceservices) and lonely.
        ResourceOverlap.Result r = ResourceOverlap.run(new ResourceOverlap.Options(trees, resources, activation, List.of(), Set.of("custom"),
                NAMES, DIRS, false, out));
        check(r.targets().stream().map(ResourceOverlap.Target::name).toList().equals(List.of("shop", "lonely")), "targets " + r.targets());
        String overlaps = Files.readString(r.reportDir().resolve("overlaps.csv"), StandardCharsets.UTF_8);
        // Every file of the targets, in their order: one row per match (match TRUE), or one row without a dependency.
        check(overlaps.equals(head
                + row("home.jsp", "jsp", "shop", "bin/custom/shop", "web/webroot/WEB-INF/views/home.jsp", "shopfacades",
                "bin/custom/shopfacades", "src/home.jsp", "DIRECT", "1", "shop > shopfacades")
                + row("home.jsp", "jsp", "shop", "bin/custom/shop", "web/webroot/WEB-INF/views/home.jsp",
                "commerceservices", "bin/modules/commerce/commerceservices", "resources/home.jsp", "INDIRECT", "2",
                "shop > shopfacades > commerceservices")
                + noMatch("shop-spring.xml", "xml", "COMPARED", "shop", "bin/custom/shop", "resources/shop-spring.xml")
                + row("base_en.properties", "properties", "shop", "bin/custom/shop", "resources/localization/base_en.properties",
                "shopfacades", "bin/custom/shopfacades", "resources/localization/BASE_EN.PROPERTIES", "DIRECT", "1", "shop > shopfacades")
                + noMatch("extensioninfo.xml", "xml", "EXCLUDED_NAME", "shop", "bin/custom/shop", "extensioninfo.xml")
                + noMatch("Foo.class", "class", "EXCLUDED_DIR", "shop", "bin/custom/shop", "classes/Foo.class")
                + noMatch("Home.jsp", "jsp", "GENERATED_SOURCE", "shop", "bin/custom/shop", "web/addonsrc/x/Home.jsp")
                + noMatch("home.jsp", "jsp", "COMPARED", "lonely", "bin/custom/lonely", "resources/home.jsp")),
                "overlaps:\n" + overlaps);
        check(r.matched() == 3, "matched " + r.matched());
        String targets = Files.readString(r.reportDir().resolve("targets.csv"), StandardCharsets.UTF_8);
        check(targets.contains("\"shop\",\"bin/custom/shop\",\"C:/h/bin/custom/shop\",\"EXPLICIT\",\"FOUND\",\"3\",\"2\",\"2\",\"3\",\"ghost\"")
                && targets.contains("\"lonely\",\"bin/custom/lonely\",\"C:/h/bin/custom/lonely\",\"NOT_SELECTED\",\"FOUND\",\"0\",\"0\",\"0\",\"0\",\"\""), "targets.csv:\n" + targets);
        check(!r.complete() && r.warnings().stream().anyMatch(w -> w.contains("ghost")), "ghost has no files");
        check(r.routesCsv().getFileName().toString().equals("dependency-routes.csv") && r.otherFolderFiles() == 2
                && r.warnings().stream().anyMatch(w -> w.contains("another folder (bin/custom/old/shopfacades)")),
                "other folder " + r.warnings());
        check(Files.readString(r.reportDir().resolve("targets.csv"), StandardCharsets.UTF_8)
                .contains("\"shop\",\"bin/custom/shop\",\"C:/h/bin/custom/shop\",\"EXPLICIT\",\"FOUND\""), "targets absolute path");

        // 2. Name in another case.
        r = ResourceOverlap.run(new ResourceOverlap.Options(trees, resources, activation, List.of("SHOP"), Set.of(), NAMES, DIRS, false, out));
        check(r.targets().size() == 1 && r.matched() == 3 && r.overlaps().size() == 7, "name " + r.overlaps());

        // 3. Build copies included: shop's web/addonsrc/x/Home.jsp matches too. No excludes: extensioninfo.xml, Foo.class.
        r = ResourceOverlap.run(new ResourceOverlap.Options(trees, resources, activation, List.of("shop"), Set.of(), Set.of(), Set.of(),
                true, out));
        check(r.matched() == 7 && r.overlaps().size() == 8
                && r.overlaps().stream().anyMatch(v -> v.dependency() != null && v.targetFile().relativePath().equals("web/addonsrc/x/Home.jsp"))
                && r.overlaps().stream().anyMatch(v -> v.dependency() != null && v.targetFile().name().equals("extensioninfo.xml"))
                && r.overlaps().stream().anyMatch(v -> v.dependency() != null && v.targetFile().name().equals("Foo.class")), "generated and no excludes " + r.overlaps());

        // 4. A name not in the tree; names and scope together.
        r = ResourceOverlap.run(new ResourceOverlap.Options(trees, resources, activation, List.of("nothere", "commerceservices", "shop"),
                Set.of("bin/modules"), NAMES, DIRS, false, out));
        check(r.targets().size() == 2 && r.targets().get(0).name().equals("commerceservices")
                && r.targets().get(1).status().equals("NOT_IN_TREE"), "names and scope " + r.targets());

        // 5. route-ends.csv alone: the middle of a route has no absolute folder, so shopfacades is compared by name only
        //    (its files in the other folder are mixed in) with a warning.
        Path endsOnly = root.resolve("ends-only/20261218_100000_1");
        Files.createDirectories(endsOnly);
        Files.copy(tree.resolve("route-ends.csv"), endsOnly.resolve("route-ends.csv"));
        r = ResourceOverlap.run(new ResourceOverlap.Options(endsOnly, resources, activation, List.of("shop"), Set.of(), NAMES, DIRS, false, out));
        check(r.routesCsv().getFileName().toString().equals("route-ends.csv")
                && r.warnings().stream().anyMatch(w -> w.contains("compared by name only: shopfacades"))
                && r.overlaps().stream().anyMatch(v -> v.dependencyFile() != null && v.dependencyFile().relativePath().equals("resources/shop-spring.xml")),
                "route-ends only " + r.warnings());

        // 6. extension-analyzer result not found: warned, selection_status from resource-files.csv (none in this fixture).
        r = ResourceOverlap.run(new ResourceOverlap.Options(trees, resources, root.resolve("none"), List.of("shop"), Set.of(), NAMES,
                DIRS, false, out));
        check(r.activationCsv() == null && r.selection("shop").isEmpty()
                && r.warnings().stream().anyMatch(w -> w.contains("selection_status is taken from")), "no activation " + r.warnings());

        try {
            new ResourceOverlap.Options(trees, resources, activation, List.of(), Set.of("bin/ext"), NAMES, DIRS, false, out);
            check(false, "unknown scope must fail");
        } catch (IllegalArgumentException e) {
            check(e.getMessage().contains("bin/ext"), "scope message");
        }
        check(ResourceOverlap.inExcludedDir("a/Classes/b.txt", Set.of("classes")) && !ResourceOverlap.inExcludedDir("classes", Set.of("classes")),
                "excluded dir is a folder, not the file");
        System.out.println("OK");
    }

    private static String row(String name, String ext, String target, String targetDir, String targetRel, String dep,
                              String depDir, String depRel, String type, String depth, String route) {
        String depAbs = dep.equals("shopfacades") ? "C:\\h\\bin\\custom\\shopfacades" : "C:/h/" + depDir;
        return line(List.of(name, ext, "TRUE", "COMPARED", target, targetDir, "C:/h/" + targetDir, SELECTION.get(target), targetRel,
                "C:/h/" + targetDir + "/" + targetRel, dep, depDir, depAbs, SELECTION.get(dep), depRel, "C:/h/" + depDir + "/" + depRel, type, depth, route));
    }

    private static String noMatch(String name, String ext, String status, String target, String targetDir, String targetRel) {
        return line(List.of(name, ext, "FALSE", status, target, targetDir, "C:/h/" + targetDir, SELECTION.get(target), targetRel,
                "C:/h/" + targetDir + "/" + targetRel, "", "", "", "", "", "", "", "", ""));
    }

    private static void file(String ext, String dir, String rel, String generated) {
        String name = rel.substring(rel.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        files.add(List.of(ext, dir, "C:/h/" + dir + "/" + rel, rel, name, dot > 0 ? name.substring(dot + 1).toLowerCase() : "", generated));
    }

    private static String line(List<String> row) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < row.size(); i++) {
            if (i != 0) b.append(',');
            b.append('"').append(row.get(i).replace("\"", "\"\"")).append('"');
        }
        return b.append("\r\n").toString();
    }

    private static void write(Path file, List<List<String>> rows) throws Exception {
        StringBuilder b = new StringBuilder("\uFEFF");
        for (List<String> row : rows) b.append(line(row));
        Files.writeString(file, b.toString(), StandardCharsets.UTF_8);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
