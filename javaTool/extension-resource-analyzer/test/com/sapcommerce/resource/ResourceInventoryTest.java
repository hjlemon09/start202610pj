package com.sapcommerce.resource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Plain-Java test (no JUnit): builds a fake HYBRIS_HOME and extension-analyzer reports, then checks the CSVs. */
public final class ResourceInventoryTest {
    private ResourceInventoryTest() {
    }

    public static void main(String[] args) throws Exception {
        fileExtensionRule();
        Path root = Files.createTempDirectory("resource-inventory-test-");
        Path hybris = root.resolve("hybris");
        Path platform = hybris.resolve("bin/platform");
        Path core = platform.resolve("ext/core");
        Path shop = hybris.resolve("bin/custom/shop");
        Path old = hybris.resolve("bin/custom/old");
        put(platform.resolve("extensioninfo.xml"), "<extensioninfo/>");
        put(platform.resolve("build.xml"), "<project/>");
        put(core.resolve("extensioninfo.xml"), "<extensioninfo/>");
        put(core.resolve("resources/core-items.xml"), "<items/>");
        put(shop.resolve("extensioninfo.xml"), "<extensioninfo/>");
        put(shop.resolve("resources/shop-items.xml"), "<items/>");
        put(shop.resolve("resources/localization/shop-locales_en.properties"), "a=b");
        put(shop.resolve("web/webroot/WEB-INF/views/page.jsp"), "<html/>");
        put(shop.resolve("web/webroot/static/app.tar.gz"), "x");
        put(shop.resolve("web/addonsrc/myaddon/com/x/A.java"), "class A {}");
        put(shop.resolve("web/commonwebsrc/acceleratorstorefrontcommons/com/x/B.java"), "class B {}");
        put(shop.resolve(".gitignore"), "/classes");
        put(shop.resolve("README"), "readme");
        put(shop.resolve("Upper.PNG"), "png");
        put(shop.resolve("node_modules/lib/index.js"), "js");
        put(shop.resolve("web/addonsrc/myaddon/node_modules/lib/index.js"), "js");
        put(shop.resolve("subext/extensioninfo.xml"), "<extensioninfo/>");
        put(shop.resolve("subext/src/Sub.java"), "class Sub {}");
        put(old.resolve("extensioninfo.xml"), "<extensioninfo/>");
        put(old.resolve("src/Old.java"), "class Old {}");

        Path reports = root.resolve("extension-analyzer/reports");
        // Older result: only "old" active. Must not be chosen.
        report(reports.resolve("20250101_000000_1"), hybris, "true",
                List.of(List.of("old", "EXPLICIT", "bin/custom/old")), List.of("old"));
        report(reports.resolve("20261201_120000_2"), hybris, "true",
                List.of(List.of("platform", "PLATFORM", "bin/platform"), List.of("core", "PLATFORM", "bin/platform/ext/core"),
                        List.of("shop", "EXPLICIT", "bin/custom/shop"), List.of("ghost", "EXPLICIT", "bin/custom/ghost")),
                List.of("platform", "core", "shop", "ghost", "old", "subext"));
        Path out = root.resolve("out");

        // 1) Specified targets: active, inactive, unknown, missing folder, duplicate.
        ResourceInventory.Result r = ResourceInventory.run(new ResourceInventory.Options(reports, null,
                List.of("shop", "old", "nothere", "ghost", "shop", " "), false, Set.of("node_modules"), out));
        check(r.extensionsCsv().getParent().getFileName().toString().equals("20261201_120000_2"), "latest report chosen");
        check(r.hybrisHome().equals(hybris.toAbsolutePath().normalize()), "hybris_home from summary.csv");
        Map<String, String> status = r.targets().stream()
                .collect(Collectors.toMap(ResourceInventory.Target::name, ResourceInventory.Target::status));
        check(r.targets().size() == 4, "duplicates and blanks removed: " + status);
        check("SCANNED".equals(status.get("shop")), "shop scanned");
        check("NOT_ACTIVE".equals(status.get("old")), "old not active");
        check("UNKNOWN_EXTENSION".equals(status.get("nothere")), "unknown name");
        check("FOLDER_NOT_FOUND".equals(status.get("ghost")), "missing folder");
        check(!r.complete(), "not complete when a target is not scanned");

        List<Map<String, String>> rows = Csv.read(r.reportDir().resolve("resource-files.csv"), "extension", "extension_relative_dir", "file_path",
                "relative_path", "file_name", "file_extension", "top_dir", "size_bytes", "generated_source", "original_extension");
        List<String> rels = rows.stream().map(m -> m.get("relative_path")).toList();
        check(rels.equals(List.of(".gitignore", "README", "Upper.PNG", "extensioninfo.xml",
                "resources/shop-items.xml", "resources/localization/shop-locales_en.properties",
                "web/addonsrc/myaddon/com/x/A.java", "web/commonwebsrc/acceleratorstorefrontcommons/com/x/B.java",
                "web/webroot/WEB-INF/views/page.jsp", "web/webroot/static/app.tar.gz")),
                "per folder: files then subfolders, each in name order: " + rels);
        Map<String, String> gen = rows.stream().collect(Collectors.toMap(m -> m.get("relative_path"),
                m -> m.get("generated_source") + "|" + m.get("original_extension")));
        check(gen.get("web/addonsrc/myaddon/com/x/A.java").equals("TRUE|myaddon")
                && gen.get("web/commonwebsrc/acceleratorstorefrontcommons/com/x/B.java").equals("TRUE|acceleratorstorefrontcommons")
                && gen.get("web/webroot/WEB-INF/views/page.jsp").equals("FALSE|") && gen.get("README").equals("FALSE|"),
                "generated_source/original_extension: " + gen);
        check("".equals(ResourceInventory.originalExtension("web/addonsrc/readme.txt"))
                && ResourceInventory.originalExtension("web/addonsrcx/a/b") == null
                && ResourceInventory.originalExtension("src/web/addonsrc/a/b") == null, "originalExtension edge cases");
        Map<String, String> ext = rows.stream().collect(Collectors.toMap(m -> m.get("relative_path"), m -> m.get("file_extension")));
        check(ext.get(".gitignore").isEmpty() && ext.get("README").isEmpty(), "no extension");
        check(ext.get("Upper.PNG").equals("png") && ext.get("web/webroot/static/app.tar.gz").equals("gz"), "extension rule");
        Map<String, String> first = rows.get(5);
        check(first.get("top_dir").equals("resources") && first.get("extension").equals("shop"), "top_dir/extension");
        check(rows.stream().allMatch(m -> "bin/custom/shop".equals(m.get("extension_relative_dir"))),
                "extension_relative_dir on every row");
        check(rows.stream().allMatch(m -> "EXPLICIT".equals(m.get("selection_status"))
                && "Declared in localextensions.xml".equals(m.get("reason")) && "shop".equals(m.get("selected_by"))
                && "true".equals(m.get("core_module")) && "false".equals(m.get("web_module"))
                && "false".equals(m.get("platform_extension"))), "extension attributes on every row: " + rows.get(0));
        check(Files.readString(r.reportDir().resolve("resource-files.csv"), StandardCharsets.UTF_8)
                .startsWith("﻿\"extension\",\"extension_relative_dir\",\"selection_status\",\"reason\",\"selected_by\","
                        + "\"core_module\",\"web_module\",\"platform_extension\",\"file_path\""), "resource-files.csv header");
        check(ResourceInventory.extensionRelativeDir(new ActiveExtensions.Active("x",
                hybris.resolve("bin/custom/x").toAbsolutePath().normalize(), "", ""), hybris).equals("bin/custom/x"),
                "extension_relative_dir from the xml_path folder");
        check(ResourceInventory.extensionRelativeDir(new ActiveExtensions.Active("y",
                root.resolve("elsewhere/y").toAbsolutePath().normalize(), "", ""), hybris).isEmpty(),
                "extension outside HYBRIS_HOME: empty");
        check(Path.of(first.get("file_path")).equals(shop.resolve("resources/localization/shop-locales_en.properties")
                .toAbsolutePath().normalize()), "absolute file_path");
        String skipped = Files.readString(r.reportDir().resolve("skipped-paths.csv"), StandardCharsets.UTF_8);
        check(skipped.contains("\"EXCLUDED_DIR\"") && skipped.contains("node_modules"), "excluded dir recorded");
        check(skipped.contains("\"NESTED_EXTENSION\"") && skipped.contains("subext"), "nested extension recorded");
        Map<String, String> skippedGen = Csv.read(r.reportDir().resolve("skipped-paths.csv"), "path", "generated_source",
                "original_extension").stream().collect(Collectors.toMap(
                        m -> shop.toAbsolutePath().normalize().relativize(Path.of(m.get("path"))).toString().replace('\\', '/'),
                        m -> m.get("generated_source") + "|" + m.get("original_extension")));
        check("TRUE|myaddon".equals(skippedGen.get("web/addonsrc/myaddon/node_modules"))
                && "FALSE|".equals(skippedGen.get("node_modules")) && "FALSE|".equals(skippedGen.get("subext")),
                "skipped-paths generated_source/original_extension: " + skippedGen);
        check(Csv.read(r.reportDir().resolve("scan-failures.csv"), "generated_source", "original_extension").isEmpty(),
                "scan-failures.csv has the generated columns");
        check(Arrays.equals(ResourceInventory.generatedColumns(shop, shop.resolve("web/commonwebsrc/c/x")),
                new String[] {"TRUE", "c"}) && Arrays.equals(ResourceInventory.generatedColumns(null, shop),
                new String[] {"", ""}) && Arrays.equals(ResourceInventory.generatedColumns(core, shop.resolve("a")),
                new String[] {"", ""}), "generatedColumns by folder");
        String counts = Files.readString(r.reportDir().resolve("file-extension-counts.csv"), StandardCharsets.UTF_8);
        check(counts.contains("\"shop\",\"xml\",\"2\""), "xml count: " + counts);
        check(counts.contains("\"shop\",\"\",\"2\""), "no-extension count");
        for (String f : ReportWriter.FILES) check(Files.isRegularFile(r.reportDir().resolve(f)), f + " written");
        String summary = Files.readString(r.reportDir().resolve("summary.csv"), StandardCharsets.UTF_8);
        check(summary.contains("\"files\",\"10\"") && summary.contains("\"target_mode\",\"SPECIFIED\""), "summary: " + summary);

        // 2) No targets: every activated extension; platform skips nested bin/platform/ext/core, core is scanned itself.
        r = ResourceInventory.run(new ResourceInventory.Options(reports.resolve("20261201_120000_2/extensions.csv"), null,
                List.of(), false, Set.of(), out));
        check(r.targets().stream().map(ResourceInventory.Target::name).toList().equals(List.of("platform", "core", "shop", "ghost")),
                "all activated in csv order");
        rows = Csv.read(r.reportDir().resolve("resource-files.csv"), "extension");
        Map<String, Long> perExt = rows.stream().collect(Collectors.groupingBy(m -> m.get("extension"), Collectors.counting()));
        check(perExt.get("platform") == 2 && perExt.get("core") == 2, "platform without nested core: " + perExt);
        check(perExt.get("shop") == 12, "node_modules listed when not excluded: " + perExt);

        // 3) include nested: platform also lists ext/core files.
        r = ResourceInventory.run(new ResourceInventory.Options(reports, null, List.of("platform"), true, Set.of(), out));
        check(r.targets().get(0).files() == 4 && r.complete(), "nested included");

        // 4) scan_complete=false of extension-analyzer stops the run.
        Path broken = root.resolve("broken");
        report(broken, hybris, "false", List.of(List.of("shop", "EXPLICIT", "bin/custom/shop")), List.of("shop"));
        try {
            ResourceInventory.run(new ResourceInventory.Options(broken, null, List.of(), false, Set.of(), out));
            check(false, "scan_complete=false must fail");
        } catch (IOException expected) {
            check(expected.getMessage().contains("scan_complete=false"), "scan_complete message");
        }

        // 5) No report at all.
        try {
            ResourceInventory.run(new ResourceInventory.Options(root.resolve("none"), null, List.of(), false, Set.of(), out));
            check(false, "missing report must fail");
        } catch (IOException expected) {
            check(expected.getMessage().contains("extensions.csv not found"), "missing report message");
        }
        // 6) All extensions (ONLY_ACTIVE_EXTENSIONS=false): inactive ones are scanned too, in extension-activation.csv order.
        r = ResourceInventory.run(new ResourceInventory.Options(reports, null, List.of(), false, Set.of(), out, false));
        status = r.targets().stream().collect(Collectors.toMap(ResourceInventory.Target::name, ResourceInventory.Target::status));
        check(r.targets().stream().map(ResourceInventory.Target::name).toList()
                .equals(List.of("platform", "core", "shop", "ghost", "old", "subext")), "all extensions in activation order");
        check("SCANNED".equals(status.get("old")) && "SCANNED".equals(status.get("subext")), "inactive scanned: " + status);
        check("FOLDER_NOT_FOUND".equals(status.get("ghost")), "missing folder in all mode");
        ResourceInventory.Target oldTarget = r.targets().stream().filter(t -> t.name().equals("old")).findFirst().orElseThrow();
        check(oldTarget.files() == 2 && "NOT_SELECTED".equals(oldTarget.selectionStatus()), "old files and selection status");
        rows = Csv.read(r.reportDir().resolve("resource-files.csv"), "extension", "selection_status", "reason");
        check(rows.stream().filter(m -> "old".equals(m.get("extension")))
                .allMatch(m -> "NOT_SELECTED".equals(m.get("selection_status")) && m.get("reason").isEmpty()),
                "inactive rows: selection_status from extension-activation.csv, missing columns empty");
        summary = Files.readString(r.reportDir().resolve("summary.csv"), StandardCharsets.UTF_8);
        check(summary.contains("\"target_mode\",\"ALL_EXTENSIONS\"") && summary.contains("\"only_active_extensions\",\"false\""),
                "all mode summary: " + summary);

        // 7) All extensions with names: an inactive name is scanned, an undefined one is UNKNOWN_EXTENSION.
        r = ResourceInventory.run(new ResourceInventory.Options(reports, null, List.of("old", "nothere"), false, Set.of(), out,
                false));
        check("SCANNED".equals(r.targets().get(0).status()) && "UNKNOWN_EXTENSION".equals(r.targets().get(1).status()),
                "named targets in all mode");

        // 8) No activated extension: an error when active only, scanned when all extensions.
        Path none = root.resolve("noactive");
        report(none, hybris, "true", List.of(), List.of("old"));
        try {
            ResourceInventory.run(new ResourceInventory.Options(none, null, List.of(), false, Set.of(), out));
            check(false, "zero activated must fail when active only");
        } catch (IOException expected) {
            check(expected.getMessage().contains("No activated extension"), "zero activated message");
        }
        r = ResourceInventory.run(new ResourceInventory.Options(none, null, List.of(), false, Set.of(), out, false));
        check(r.complete() && r.files() == 2, "zero activated but all mode scans old");

        // 9) All extensions without extension-activation.csv is an error.
        Files.delete(none.resolve("extension-activation.csv"));
        try {
            ResourceInventory.run(new ResourceInventory.Options(none, null, List.of(), false, Set.of(), out, false));
            check(false, "all mode needs extension-activation.csv");
        } catch (IOException expected) {
            check(expected.getMessage().contains("extension-activation.csv not found"), "missing activation message");
        }

        // 10) Accelerator resource only: extensions without jsp/less/css/js... are left out of the report.
        check(AcceleratorFileExtensions.contains("JSP") && AcceleratorFileExtensions.contains("less")
                && !AcceleratorFileExtensions.contains("xml") && !AcceleratorFileExtensions.contains("")
                && !AcceleratorFileExtensions.contains(null)
                && AcceleratorFileExtensions.EXTENSIONS.containsAll(List.of("jsp", "less", "css", "js")),
                "AcceleratorFileExtensions");
        check(!AcceleratorFileExtensions.description("tag").isEmpty() && AcceleratorFileExtensions.description("xml").isEmpty(),
                "AcceleratorFileExtensions description");
        r = ResourceInventory.run(new ResourceInventory.Options(reports, null, List.of(), false, Set.of("node_modules"), out,
                true, true));
        status = r.targets().stream().collect(Collectors.toMap(ResourceInventory.Target::name, ResourceInventory.Target::status));
        check("NO_ACCELERATOR_RESOURCE".equals(status.get("platform")) && "NO_ACCELERATOR_RESOURCE".equals(status.get("core"))
                && "SCANNED".equals(status.get("shop")) && "FOLDER_NOT_FOUND".equals(status.get("ghost")),
                "accelerator only status: " + status);
        check(r.noAcceleratorResource() == 2 && r.scanned() == 3 && r.notScanned() == 1, "accelerator only counts");
        rows = Csv.read(r.reportDir().resolve("resource-files.csv"), "extension");
        check(!rows.isEmpty() && rows.stream().allMatch(m -> "shop".equals(m.get("extension"))),
                "only shop rows in resource-files.csv");
        check(rows.size() == 10 && r.files() == 10, "all files of shop are listed, not only accelerator files: " + rows.size());
        check(Csv.read(r.reportDir().resolve("file-extension-counts.csv"), "extension").stream()
                .allMatch(m -> "shop".equals(m.get("extension"))), "counts only for shop");
        check(Csv.read(r.reportDir().resolve("skipped-paths.csv"), "extension").stream()
                .allMatch(m -> "shop".equals(m.get("extension"))), "skipped paths of left-out extensions removed");
        Map<String, Map<String, String>> targetRows = Csv.read(r.reportDir().resolve("target-extensions.csv"), "extension",
                "accelerator_file_count", "accelerator_file_extensions").stream()
                .collect(Collectors.toMap(m -> m.get("extension"), m -> m));
        check("1".equals(targetRows.get("shop").get("accelerator_file_count"))
                && "jsp".equals(targetRows.get("shop").get("accelerator_file_extensions"))
                && "0".equals(targetRows.get("core").get("accelerator_file_count")), "target-extensions accelerator columns");
        check(!Files.exists(r.reportDir().resolve(".part-resource-files.csv")), "part file removed");
        summary = Files.readString(r.reportDir().resolve("summary.csv"), StandardCharsets.UTF_8);
        check(summary.contains("\"accelerator_resource_only\",\"true\"")
                && summary.contains("\"no_accelerator_resource_extensions\",\"2\"")
                && summary.contains("\"accelerator_file_extensions\",\"jsp;"), "accelerator summary: " + summary);
        // Without the option the accelerator columns are still filled, and every extension is reported.
        r = ResourceInventory.run(new ResourceInventory.Options(reports, null, List.of("shop", "core"), false, Set.of(), out));
        check(r.targets().get(0).acceleratorFiles() == 3 && "jsp;js".equals(r.targets().get(0).acceleratorExtensions())
                && "SCANNED".equals(r.targets().get(1).status()), "accelerator columns without the option");

        System.out.println("PASS: latest report selection, active filter (NOT_ACTIVE/UNKNOWN_EXTENSION/FOLDER_NOT_FOUND),"
                + " all-extensions mode,"
                + " name-ordered full listing, file extension rule, excluded dirs, nested extensions, counts, summary,"
                + " scan_complete=false stop, accelerator resource only. Fixtures: " + root);
    }

    private static void fileExtensionRule() {
        check(ResourceInventory.fileExtension("items.xml").equals("xml"), "xml");
        check(ResourceInventory.fileExtension(".gitignore").isEmpty(), "dotfile");
        check(ResourceInventory.fileExtension("a.tar.gz").equals("gz"), "last dot");
        check(ResourceInventory.fileExtension("README").isEmpty(), "none");
        check(ResourceInventory.fileExtension("trailing.").isEmpty(), "trailing dot");
        check(ResourceInventory.fileExtension("Logo.SVG").equals("svg"), "lower case");
    }

    /** Writes extensions.csv (selected), extension-activation.csv (all) and summary.csv like extension-analyzer. */
    private static void report(Path dir, Path home, String scanComplete, List<List<String>> selected, List<String> all)
            throws IOException {
        Files.createDirectories(dir);
        StringBuilder ext = new StringBuilder("\"extension\",\"selection_status\",\"reason\",\"selected_by\",\"relative_dir\","
                + "\"xml_path\",\"core_module\",\"web_module\",\"platform_extension\"\r\n");
        for (List<String> s : selected)
            ext.append(q(s.get(0))).append(',').append(q(s.get(1))).append(",\"Declared in localextensions.xml\",")
                    .append(q(s.get(0))).append(',').append(q(s.get(2))).append(',')
                    .append(q(home.resolve(s.get(2)).resolve("extensioninfo.xml").toString()))
                    .append(",\"true\",\"false\",\"false\"\r\n");
        Files.writeString(dir.resolve("extensions.csv"), "﻿" + ext, StandardCharsets.UTF_8);
        StringBuilder act = new StringBuilder("\"extension\",\"selection_status\",\"relative_dir\",\"xml_path\",\"basis\"\r\n");
        Set<String> selectedNames = selected.stream().map(s -> s.get(0)).collect(Collectors.toSet());
        for (String a : all) {
            String rel = selected.stream().filter(s -> s.get(0).equals(a)).map(s -> s.get(2)).findFirst()
                    .orElse("subext".equals(a) ? "bin/custom/shop/subext" : "bin/custom/" + a);
            act.append(q(a)).append(',').append(q(selectedNames.contains(a) ? "EXPLICIT" : "NOT_SELECTED")).append(',')
                    .append(q(rel)).append(',').append(q(home.resolve(rel).resolve("extensioninfo.xml").toString()))
                    .append(",\"STATIC_CONFIG_INFERENCE\"\r\n");
        }
        Files.writeString(dir.resolve("extension-activation.csv"), "﻿" + act, StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("summary.csv"), "﻿\"metric\",\"value\"\r\n\"hybris_home\"," + q(home.toString())
                + "\r\n\"scan_complete\"," + q(scanComplete) + "\r\n\"selection_complete\",\"true\"\r\n", StandardCharsets.UTF_8);
    }

    private static String q(String s) {
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    private static void put(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, StandardCharsets.UTF_8);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
