package com.sapcommerce.ancestor;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Plain-Java test (no JUnit): writes Java sources and a fake extension-resource-analyzer report, then checks the CSVs. */
public final class AncestorAnalyzerTest {
    private AncestorAnalyzerTest() {
    }

    public static void main(String[] args) throws Exception {
        parser();

        Path root = Files.createTempDirectory("java-ancestor-test-");
        Path hybris = root.resolve("hybris");
        List<String[]> rows = new ArrayList<>(); // extension, relative path
        String core = "package com.acme.core;\n";
        src(hybris, rows, "core", "src/com/acme/core/BaseService.java", core
                + "/* public class Fake extends Wrong {} */\n"
                + "import java.io.Serializable;\n"
                + "public abstract class BaseService<T extends Comparable<T>> implements Service, Serializable {\n"
                + "  String s = \"class X extends Y {\"; // class Z extends W\n"
                + "  String block = \"\"\"\n    class TB extends Q { \"\"\";\n"
                + "  char c = '{';\n"
                + "  Runnable r = new Runnable() { public void run() { } };\n"
                + "  void m() { class Local extends Thread { } }\n"
                + "}\n");
        src(hybris, rows, "core", "src/com/acme/core/ProductService.java", core
                + "public class ProductService extends @Deprecated BaseService<java.util.Map<String, java.util.List<String>>> {}\n");
        src(hybris, rows, "core", "src/com/acme/core/Service.java", core
                + "public interface Service extends java.util.function.Supplier<String>, Marker {}\n");
        src(hybris, rows, "core", "src/com/acme/core/Marker.java", core + "public interface Marker {}\n");
        src(hybris, rows, "core", "src/com/acme/core/Color.java", core + "public enum Color implements Marker { RED { }, GREEN; }\n");
        src(hybris, rows, "core", "src/com/acme/core/Point.java", core + "public record Point(int x, int y) implements Marker {}\n");
        src(hybris, rows, "core", "src/com/acme/core/Ann.java", core + "public @interface Ann { String value() default \"x\"; }\n");
        src(hybris, rows, "core", "src/com/acme/core/package-info.java", "@Deprecated\npackage com.acme.core;\n");
        src(hybris, rows, "core", "src/com/acme/core/CycA.java", core + "class CycA extends CycB {}\n");
        src(hybris, rows, "core", "src/com/acme/core/CycB.java", core + "class CycB extends CycA {}\n");
        src(hybris, rows, "core", "gensrc/com/acme/core/GenModel.java", core + "public class GenModel extends ProductService {}\n");
        String fac = "package com.acme.facades;\n";
        src(hybris, rows, "facades", "src/com/acme/facades/DefaultProductService.java", fac
                + "import com.acme.core.ProductService;\n"
                + "public class DefaultProductService extends ProductService {\n"
                + "  @SuppressWarnings({\"a\", \"b\"}) static class Helper extends Thread { }\n}\n");
        src(hybris, rows, "facades", "src/com/acme/facades/MyController.java", fac
                + "import de.hybris.platform.addonsupport.controllers.AbstractAddOnPageController;\n"
                + "public class MyController extends AbstractAddOnPageController {}\n");
        src(hybris, rows, "facades", "src/com/acme/facades/MyException.java", fac + "public class MyException extends RuntimeException {}\n");
        src(hybris, rows, "facades", "src/com/acme/facades/Wild.java", fac + "import de.hybris.foo.*;\npublic class Wild extends Unknown {}\n");
        src(hybris, rows, "facades", "src/com/acme/facades/SamePkgExternal.java", fac
                + "public class SamePkgExternal extends MissingInSources {}\n");
        src(hybris, rows, "facades", "src/com/acme/facades/UsesNested.java", fac
                + "public class UsesNested extends DefaultProductService.Helper {}\n");
        src(hybris, rows, "facades", "src/com/acme/facades/ListImpl.java", fac
                + "import java.util.*;\npublic class ListImpl extends AbstractList<String> {\n"
                + "  public String get(int i) { return null; }\n  public int size() { return 0; }\n}\n");
        rows.add(new String[] {"facades", "src/com/acme/facades/Broken.java"}); // listed but missing on disk
        src(hybris, rows, "copy", "src/com/acme/core/BaseService.java", core + "public class BaseService extends Object {}\n");
        Path report = root.resolve("reports/20261204_120000_1");
        report(report, hybris, rows);

        AncestorAnalyzer.Result r = AncestorAnalyzer.run(new AncestorAnalyzer.Options(root.resolve("reports"),
                List.of("core", "facades", "nothere"), Set.of("GENSRC"), root.resolve("out")), s -> { });
        check(r.resourceFilesCsv().equals(report.resolve("resource-files.csv").toAbsolutePath().normalize()), "latest report");
        check(r.indexedFiles() == 20 && r.readErrors() == 1, "every .java indexed (incl. other extensions): " + r.indexedFiles());
        check(r.duplicates().containsKey("com.acme.core.BaseService"), "duplicate type");
        check(r.indexedTypes() == 18, "member types indexed, local and anonymous classes not: " + r.indexedTypes());
        check(r.files().size() == 18, "reported files (gensrc excluded): " + r.files().size());
        check(!r.complete(), "read error and missing target make the run incomplete");

        Map<String, Map<String, String>> rowsOut = Csv.read(r.reportDir().resolve("java-ancestors.csv"), "fqn", "root_ancestor")
                .stream().collect(Collectors.toMap(m -> m.get("relative_path"), m -> m));
        expect(rowsOut, "src/com/acme/core/BaseService.java", "class", "", "com.acme.core.BaseService", "SELF", 0);
        check(rowsOut.get("src/com/acme/core/BaseService.java").get("direct_interfaces")
                .equals("com.acme.core.Service;java.io.Serializable"), "interfaces resolved");
        expect(rowsOut, "src/com/acme/core/ProductService.java", "class", "com.acme.core.BaseService", "com.acme.core.BaseService",
                "SOURCE", 1);
        Map<String, String> dps = expect(rowsOut, "src/com/acme/facades/DefaultProductService.java", "class",
                "com.acme.core.ProductService", "com.acme.core.BaseService", "SOURCE", 2);
        check(dps.get("chain").equals("com.acme.facades.DefaultProductService > com.acme.core.ProductService > com.acme.core.BaseService")
                && dps.get("root_ancestor_extension").equals("core") && dps.get("root_ancestor_kind").equals("class")
                && dps.get("root_ancestor_relative_path").equals("src/com/acme/core/BaseService.java")
                && !dps.get("root_ancestor_file_path").isEmpty() && dps.get("root_ancestor_file_path")
                        .equals(rowsOut.get("src/com/acme/core/BaseService.java").get("file_path")), "cross-extension chain: " + dps);
        expect(rowsOut, "src/com/acme/facades/MyController.java", "class",
                "de.hybris.platform.addonsupport.controllers.AbstractAddOnPageController",
                "de.hybris.platform.addonsupport.controllers.AbstractAddOnPageController", "EXTERNAL", 1);
        Map<String, String> ex = expect(rowsOut, "src/com/acme/facades/MyException.java", "class", "java.lang.RuntimeException",
                "java.lang.Throwable", "JDK", 3);
        check(ex.get("direct_parent_status").equals("JDK") && ex.get("chain").equals(
                "com.acme.facades.MyException > java.lang.RuntimeException > java.lang.Exception > java.lang.Throwable"),
                "JDK parents followed to the top: " + ex);
        check(ex.get("root_ancestor_file_path").isEmpty(), "no file path for a JDK root");
        Map<String, String> wild = expect(rowsOut, "src/com/acme/facades/Wild.java", "class", "Unknown", "Unknown", "UNRESOLVED", 1);
        check(wild.get("unresolved_candidates").equals("com.acme.facades.Unknown;de.hybris.foo.Unknown"), "candidates: " + wild);
        expect(rowsOut, "src/com/acme/facades/SamePkgExternal.java", "class", "com.acme.facades.MissingInSources",
                "com.acme.facades.MissingInSources", "EXTERNAL", 1);
        Map<String, String> nested = expect(rowsOut, "src/com/acme/facades/UsesNested.java", "class",
                "com.acme.facades.DefaultProductService.Helper", "java.lang.Thread", "JDK", 2);
        check(nested.get("direct_parent_status").equals("SOURCE"), "member type of another file is a source parent");
        expect(rowsOut, "src/com/acme/facades/ListImpl.java", "class", "java.util.AbstractList", "java.util.AbstractCollection",
                "JDK", 2);
        Map<String, String> service = expect(rowsOut, "src/com/acme/core/Service.java", "interface",
                "java.util.function.Supplier;com.acme.core.Marker", "java.util.function.Supplier;com.acme.core.Marker",
                "JDK;SOURCE", 1);
        check(service.get("direct_parent_status").equals("JDK;SOURCE"), "interface parents");
        expect(rowsOut, "src/com/acme/core/Color.java", "enum", "", "com.acme.core.Color", "SELF", 0);
        expect(rowsOut, "src/com/acme/core/Point.java", "record", "", "com.acme.core.Point", "SELF", 0);
        expect(rowsOut, "src/com/acme/core/Ann.java", "annotation", "", "com.acme.core.Ann", "SELF", 0);
        expect(rowsOut, "src/com/acme/core/CycA.java", "class", "com.acme.core.CycB", "com.acme.core.CycA", "CYCLE", 2);
        check(rowsOut.get("src/com/acme/core/package-info.java").get("status").equals("NO_TYPE"), "package-info");
        check(rowsOut.get("src/com/acme/facades/Broken.java").get("status").equals("READ_ERROR"), "missing file");
        check(!rowsOut.containsKey("gensrc/com/acme/core/GenModel.java"), "excluded dir not reported");

        List<Map<String, String>> roots = Csv.read(r.reportDir().resolve("root-ancestors.csv"), "root_ancestor", "descendant_files");
        check(roots.get(0).get("root_ancestor").equals("com.acme.core.BaseService") && roots.get(0).get("descendant_files").equals("2")
                && roots.get(0).get("descendant_extensions").equals("core;facades") && roots.get(0).get("max_depth").equals("2")
                && roots.get(0).get("examples").equals("DefaultProductService;ProductService")
                && roots.get(0).get("root_ancestor_file_path").equals(dps.get("root_ancestor_file_path")), "root aggregate: " + roots.get(0));
        check(roots.stream().noneMatch(m -> m.get("root_ancestor").equals("com.acme.core.Color")), "SELF-only roots not listed");
        Map<String, Map<String, String>> extRoots = Csv.read(r.reportDir().resolve("extension-root-ancestors.csv"), "extension",
                "root_ancestor").stream().collect(Collectors.toMap(m -> m.get("extension") + "|" + m.get("root_ancestor"), m -> m));
        Map<String, String> coreBase = extRoots.get("core|com.acme.core.BaseService");
        check(coreBase != null && coreBase.get("extension_type_files").equals("9") && coreBase.get("extension_files_with_parent").equals("4")
                && coreBase.get("extension_self_files").equals("5") && coreBase.get("descendant_files").equals("1")
                && coreBase.get("share_percent").equals("25.0") && coreBase.get("root_in_same_extension").equals("true")
                && coreBase.get("examples").equals("ProductService") && coreBase.get("extension_relative_dir").equals("bin/custom/core"),
                "per-extension root (core): " + coreBase);
        Map<String, String> facBase = extRoots.get("facades|com.acme.core.BaseService");
        check(facBase != null && facBase.get("extension_files_with_parent").equals("7") && facBase.get("descendant_files").equals("1")
                && facBase.get("share_percent").equals("14.3") && facBase.get("root_in_same_extension").equals("false")
                && facBase.get("max_depth").equals("2") && facBase.get("examples").equals("DefaultProductService"),
                "per-extension root (facades): " + facBase);
        check(extRoots.containsKey("core|java.util.function.Supplier") && extRoots.containsKey("core|com.acme.core.Marker")
                && extRoots.containsKey("facades|java.lang.Throwable") && !extRoots.containsKey("core|com.acme.core.Color")
                && extRoots.size() == 5 + 7,"per-extension rows: " + extRoots.keySet());
        String dup = Files.readString(r.reportDir().resolve("duplicate-types.csv"), StandardCharsets.UTF_8);
        check(dup.contains("\"com.acme.core.BaseService\",\"1\",\"core\"") && dup.contains("\"com.acme.core.BaseService\",\"2\",\"copy\""),
                "duplicates: " + dup);
        String targets = Files.readString(r.reportDir().resolve("targets.csv"), StandardCharsets.UTF_8);
        check(targets.contains("\"core\",\"FOUND\",\"12\",\"10\",\"1\"") && targets.contains("\"nothere\",\"NOT_IN_REPORT\""),
                "targets: " + targets);
        for (String f : ReportWriter.FILES) check(Files.isRegularFile(r.reportDir().resolve(f)), f + " written");
        String summary = Files.readString(r.reportDir().resolve("summary.csv"), StandardCharsets.UTF_8);
        check(summary.contains("\"root_ancestor_status.SELF\",\"5\"") && summary.contains("\"status.READ_ERROR\",\"1\""),
                "summary: " + summary);
        String tree = Files.readString(r.reportDir().resolve("ancestor_tree.txt"), StandardCharsets.UTF_8);
        String coreDir = root.resolve("hybris/bin/custom/core/src/com/acme/core/").toString() + java.io.File.separator;
        check(tree.startsWith("﻿java-ancestor-analyzer ancestor tree\r\n") && tree.contains("root_ancestors: 11\r\n")
                && tree.contains("[1/11] com.acme.core.BaseService  descendant_files=2  max_depth=2\r\n")
                && tree.contains("\r\n* com.acme.core.BaseService  [SOURCE | class | core]  " + coreDir + "BaseService.java\r\n"
                        + "└── * com.acme.core.ProductService  [SOURCE | class | core]  " + coreDir + "ProductService.java\r\n"
                        + "    └── * com.acme.facades.DefaultProductService  [SOURCE | class | facades]  ")
                && tree.contains("\r\njava.util.function.Supplier  [JDK]\r\n└── * com.acme.core.Service  [SOURCE | interface | core]")
                && tree.contains("\r\n* com.acme.core.Marker  [SOURCE | interface | core]  " + coreDir + "Marker.java\r\n"
                        + "└── * com.acme.core.Service  [SOURCE | interface | core]")
                && tree.contains("\r\njava.lang.Throwable  [JDK]\r\n└── java.lang.Exception  [JDK]\r\n"
                        + "    └── java.lang.RuntimeException  [JDK]\r\n        └── * com.acme.facades.MyException  ")
                && tree.contains("\r\n* com.acme.core.CycA  [CYCLE | class | core]  " + coreDir + "CycA.java\r\n"
                        + "└── com.acme.core.CycB  [SOURCE | class | core]  " + coreDir + "CycB.java\r\n    └── * com.acme.core.CycA  ")
                && !tree.contains("Color"), "ancestor tree:\n" + tree);

        // All extensions in the report: the second BaseService (copy) is reported, its own parent is resolved anyway.
        r = AncestorAnalyzer.run(new AncestorAnalyzer.Options(report, List.of(), Set.of(), root.resolve("out")), s -> { });
        check(r.targets().size() == 3 && r.files().size() == 20, "all extensions");

        jars(root, report);
        addonCopies(root);
        System.out.println("PASS: declaration parser (comments, strings, text blocks, generics, annotations, nested/local/"
                + "anonymous classes), name resolution (imports, same package, wildcards, JDK, java.lang, member types),"
                + " chains across extensions, interfaces, cycles, duplicates (chosen by extension and requires-extension"
                + " from dependencies.csv or extensioninfo.xml), statuses, jar-decompiler output (class file"
                + " headers, chains through jars back to sources and the JDK, duplicates), CSVs. Fixtures: " + root);
    }

    private static final String CTRL = "de.hybris.platform.acceleratorstorefrontcommons.controllers.";

    /** Compiles classes, lays them out like jar-decompiler output (jars.csv + one folder per jar) and follows parents. */
    private static void jars(Path root, Path resourceReport) throws Exception {
        Path srcDir = root.resolve("jarsrc"), classes = root.resolve("jarclasses");
        Map<String, String> sources = Map.of(
                "de/hybris/platform/addonsupport/controllers/AbstractAddOnPageController.java",
                "package de.hybris.platform.addonsupport.controllers;\n"
                        + "public abstract class AbstractAddOnPageController extends " + CTRL + "AbstractPageController {}\n",
                "de/hybris/platform/acceleratorstorefrontcommons/controllers/AbstractPageController.java",
                "package de.hybris.platform.acceleratorstorefrontcommons.controllers;\n"
                        + "public abstract class AbstractPageController extends AbstractController implements java.io.Serializable {}\n",
                "de/hybris/platform/acceleratorstorefrontcommons/controllers/AbstractController.java",
                "package de.hybris.platform.acceleratorstorefrontcommons.controllers;\n"
                        + "public abstract class AbstractController { public static class Inner extends Thread { } }\n",
                "de/hybris/foo/Unknown.java", "package de.hybris.foo;\npublic class Unknown extends java.util.AbstractList<String> {\n"
                        + "  public String get(int i) { return null; }\n  public int size() { return 0; }\n}\n",
                "de/hybris/foo/Api.java", "package de.hybris.foo;\npublic interface Api extends java.io.Serializable, Runnable {}\n",
                "com/acme/facades/MissingInSources.java",
                "package com.acme.facades;\npublic class MissingInSources extends com.acme.core.BaseService {}\n",
                "com/acme/core/BaseService.java", "package com.acme.core;\npublic class BaseService {}\n"); // stub, not copied
        List<String> args = new ArrayList<>(List.of("-d", classes.toString()));
        for (Map.Entry<String, String> e : sources.entrySet()) {
            Path f = srcDir.resolve(e.getKey());
            Files.createDirectories(f.getParent());
            Files.writeString(f, e.getValue(), StandardCharsets.UTF_8);
            args.add(f.toString());
        }
        check(javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null, args.toArray(String[]::new)) == 0,
                "fixture classes compiled");

        Path outRoot = root.resolve("hybris_jar");
        Path addon = outRoot.resolve("bin/ext/addonsupport/lib/addonsupport"), commons = outRoot.resolve("bin/platform/commons");
        Path old = outRoot.resolve("bin/platform/old/commons-old");
        String ctrlDir = CTRL.replace('.', '/');
        copy(classes, addon, "de/hybris/platform/addonsupport/controllers/AbstractAddOnPageController.class");
        Files.writeString(addon.resolve("de/hybris/platform/addonsupport/controllers/AbstractAddOnPageController.java"), "// decompiled");
        copy(classes, addon, "de/hybris/foo/Unknown.class");
        copy(classes, addon, "de/hybris/foo/Api.class");
        copy(classes, addon, "com/acme/facades/MissingInSources.class");
        Files.createDirectories(addon.resolve("META-INF/versions/9/x"));
        Files.copy(classes.resolve("de/hybris/foo/Api.class"), addon.resolve("META-INF/versions/9/x/Api.class"));
        copy(classes, commons, ctrlDir + "AbstractPageController.class");
        Files.writeString(commons.resolve(ctrlDir + "AbstractPageController.java"), "// decompiled");
        copy(classes, commons, ctrlDir + "AbstractController.class"); // no .java: the .class is reported
        copy(classes, commons, ctrlDir + "AbstractController$Inner.class");
        copy(classes, old, ctrlDir + "AbstractController.class");
        Path jarReport = root.resolve("jarreports/20261204_130000_1");
        Files.createDirectories(jarReport);
        StringBuilder csv = new StringBuilder("\uFEFF\"jar_relative_path\",\"jar_path\",\"output_dir\",\"status\"\r\n");
        csv.append(jarRow("bin/ext/addonsupport/lib/addonsupport.jar", addon, "DONE"))
                .append(jarRow("bin/platform/commons.jar", commons, "DONE"))
                .append(jarRow("bin/platform/old/commons-old.jar", old, "DONE"))
                .append(jarRow("bin/platform/broken.jar", outRoot.resolve("bin/platform/broken"), "BROKEN_JAR"));
        Files.writeString(jarReport.resolve("jars.csv"), csv, StandardCharsets.UTF_8);
        Files.writeString(jarReport.resolve("summary.csv"), "\uFEFF\"metric\",\"value\"\r\n\"complete\",\"true\"\r\n",
                StandardCharsets.UTF_8);

        AncestorAnalyzer.Result r = AncestorAnalyzer.run(new AncestorAnalyzer.Options(resourceReport,
                List.of("core", "facades"), Set.of("GENSRC"), root.resolve("out"), root.resolve("jarreports")), s -> { });
        JarClassIndex jars = r.jars();
        check(jars.jars().size() == 3 && jars.skippedJars() == 1, "DONE jars indexed, others skipped");
        JarClassIndex.Entry inner = jars.find(CTRL + "AbstractController.Inner");
        check(inner != null && inner.classFile().getFileName().toString().equals("AbstractController$Inner.class")
                && inner.relativePath().equals(ctrlDir + "AbstractController$Inner.class"), "nested class: " + inner);
        check(jars.header(CTRL + "AbstractController.Inner").parents().equals(List.of("java.lang.Thread")), "class header");
        JarClassIndex.Header api = jars.header("de.hybris.foo.Api");
        check(api.kind().equals("interface") && api.parents().equals(List.of("java.io.Serializable", "java.lang.Runnable")),
                "interface header: " + api);
        check(jars.find("x.Api") == null, "META-INF/versions not indexed");

        Map<String, Map<String, String>> rows = Csv.read(r.reportDir().resolve("java-ancestors.csv"), "fqn", "root_ancestor")
                .stream().collect(Collectors.toMap(m -> m.get("relative_path"), m -> m));
        Map<String, String> ctrl = expect(rows, "src/com/acme/facades/MyController.java", "class",
                "de.hybris.platform.addonsupport.controllers.AbstractAddOnPageController", CTRL + "AbstractController", "JAR", 3);
        check(ctrl.get("direct_parent_status").equals("JAR") && ctrl.get("direct_parent_file_path").equals(
                addon.resolve("de/hybris/platform/addonsupport/controllers/AbstractAddOnPageController.java").toString())
                && ctrl.get("chain").equals("com.acme.facades.MyController > de.hybris.platform.addonsupport.controllers."
                        + "AbstractAddOnPageController > " + CTRL + "AbstractPageController > " + CTRL + "AbstractController")
                && ctrl.get("root_ancestor_kind").equals("class") && ctrl.get("root_ancestor_extension").isEmpty()
                && ctrl.get("root_ancestor_jar").equals("bin/platform/commons.jar")
                && ctrl.get("root_ancestor_relative_path").equals(ctrlDir + "AbstractController.class")
                && ctrl.get("root_ancestor_file_path").equals(commons.resolve(ctrlDir + "AbstractController.class").toString()),
                "chain through two jars: " + ctrl);
        Map<String, String> wild = expect(rows, "src/com/acme/facades/Wild.java", "class", "de.hybris.foo.Unknown",
                "java.util.AbstractCollection", "JDK", 3);
        check(wild.get("direct_parent_status").equals("JAR") && wild.get("unresolved_candidates").isEmpty(),
                "on-demand import found in a jar, then the JDK: " + wild);
        Map<String, String> same = expect(rows, "src/com/acme/facades/SamePkgExternal.java", "class",
                "com.acme.facades.MissingInSources", "com.acme.core.BaseService", "SOURCE", 2);
        check(same.get("direct_parent_status").equals("JAR") && same.get("root_ancestor_extension").equals("core"),
                "same package class in a jar, back to the sources: " + same);
        Map<String, String> dps = rows.get("src/com/acme/facades/DefaultProductService.java");
        check(dps.get("direct_parent_file_path").equals(rows.get("src/com/acme/core/ProductService.java").get("file_path")),
                "source parent file path");

        List<Map<String, String>> roots = Csv.read(r.reportDir().resolve("root-ancestors.csv"), "root_ancestor");
        check(roots.stream().anyMatch(m -> m.get("root_ancestor").equals(CTRL + "AbstractController")
                && m.get("root_ancestor_status").equals("JAR") && m.get("root_ancestor_jar").equals("bin/platform/commons.jar")),
                "JAR root aggregated");
        String dup = Files.readString(r.reportDir().resolve("jar-duplicate-classes.csv"), StandardCharsets.UTF_8);
        check(dup.contains("\"" + CTRL + "AbstractController\",\"true\",\"bin/platform/commons.jar\"")
                && dup.contains("\"" + CTRL + "AbstractController\",\"false\",\"bin/platform/old/commons-old.jar\""),
                "jar duplicates: " + dup);
        String summary = Files.readString(r.reportDir().resolve("summary.csv"), StandardCharsets.UTF_8);
        check(summary.contains("\"jars_indexed\",\"3\"") && summary.contains("\"jars_skipped\",\"1\"")
                && summary.contains("\"jar_duplicate_classes\",\"1\"") && summary.contains("\"root_ancestor_status.JAR\",\"1\""),
                "summary: " + summary);
        String tree = Files.readString(r.reportDir().resolve("ancestor_tree.txt"), StandardCharsets.UTF_8);
        String addonJar = "bin/ext/addonsupport/lib/addonsupport.jar";
        check(tree.contains("\r\n" + CTRL + "AbstractController  [JAR | class | bin/platform/commons.jar]  "
                        + commons.resolve(ctrlDir + "AbstractController.class") + "\r\n"
                        + "└── " + CTRL + "AbstractPageController  [JAR | class | bin/platform/commons.jar]  "
                        + commons.resolve(ctrlDir + "AbstractPageController.java") + "\r\n"
                        + "    └── de.hybris.platform.addonsupport.controllers.AbstractAddOnPageController  [JAR | class | "
                        + addonJar + "]  ")
                && tree.contains("        └── * com.acme.facades.MyController  [SOURCE | class | facades]  ")
                && tree.contains("├── * com.acme.core.ProductService  [SOURCE | class | core]  ")
                && tree.contains("└── com.acme.facades.MissingInSources  [JAR | class | " + addonJar + "]  "
                        + addon.resolve("com/acme/facades/MissingInSources.class") + "\r\n"
                        + "    └── * com.acme.facades.SamePkgExternal  [SOURCE | class | facades]  "),
                "ancestor tree through jars:\n" + tree);
    }

    private static void copy(Path from, Path toDir, String rel) throws Exception {
        Path to = toDir.resolve(rel);
        Files.createDirectories(to.getParent());
        Files.copy(from.resolve(rel), to);
    }

    private static String jarRow(String rel, Path out, String status) {
        return q(rel) + "," + q("C:/hybris/" + rel) + "," + q(out.toAbsolutePath().normalize().toString()) + "," + q(status) + "\r\n";
    }

    private static void parser() {
        JavaSourceParser.SourceFile f = JavaSourceParser.parse("package a.b;\nimport x.Y;\nimport static x.Z.q;\nimport c.d.*;\n"
                + "@Ann(k = Foo.class) public final class Outer<T extends java.util.List<T>> extends Base<T> implements I, J<T> {\n"
                + "  interface Inner extends K, L {}\n  private record R(int a) {}\n  enum E { A }\n"
                + "  Object o = Foo.class;\n  void record(int x) { record(1); }\n}\nclass Second {}\n");
        check(f.packageName().equals("a.b") && f.imports().equals(List.of("x.Y")) && f.wildcardImports().equals(List.of("c.d")),
                "package and imports");
        check(f.types().size() == 2 && f.types().get(1).fqn().equals("a.b.Second"), "two top-level types");
        JavaSourceParser.TypeDecl outer = f.types().get(0);
        check(outer.fqn().equals("a.b.Outer") && outer.extendsNames().equals(List.of("Base"))
                && outer.implementsNames().equals(List.of("I", "J")), "extends/implements without generics");
        check(outer.members().stream().map(m -> m.kind() + ":" + m.fqn()).toList()
                .equals(List.of("interface:a.b.Outer.Inner", "record:a.b.Outer.R", "enum:a.b.Outer.E")), "member types");
        check(outer.members().get(0).extendsNames().equals(List.of("K", "L")), "interface extends list");
    }

    private static final String PAID = "com.sap.cx.booster.paidaddon.controllers.validator.PaidMembershipAccountValidator";
    private static final String PAID_REL = "com/sap/cx/booster/paidaddon/controllers/validator/PaidMembershipAccountValidator.java";
    private static final String MPAID_REL = "com/melectric/mb2baddon/paidMember/validation/MPaidMembershipAccountValidator.java";

    /**
     * An addon class and its copy in a storefront's web/addonsrc: each child takes the parent of its own extension, else
     * of the nearest required extension; with no dependency path the first one in resource-files.csv order is used.
     * requires-extension comes from extension-analyzer's dependencies.csv, then (second run) from extensioninfo.xml.
     */
    private static void addonCopies(Path root) throws Exception {
        Path hybris = root.resolve("addon-hybris");
        List<String[]> rows = new ArrayList<>();
        String paid = "package com.sap.cx.booster.paidaddon.controllers.validator;\n"
                + "public class PaidMembershipAccountValidator extends BaseValidator {}\n";
        String base = "package com.sap.cx.booster.paidaddon.controllers.validator;\npublic class BaseValidator {}\n";
        String mpaid = "package com.melectric.mb2baddon.paidMember.validation;\n"
                + "import " + PAID + ";\npublic class MPaidMembershipAccountValidator extends PaidMembershipAccountValidator {}\n";
        // The storefront copies come first, so resource-files.csv order alone would pick them for the addon too.
        src(hybris, rows, "mstorefront", "web/addonsrc/paidaddon/" + PAID_REL, paid);
        src(hybris, rows, "mstorefront", "web/addonsrc/paidaddon/com/sap/cx/booster/paidaddon/controllers/validator/BaseValidator.java", base);
        src(hybris, rows, "mstorefront", "web/addonsrc/mb2baddon/" + MPAID_REL, mpaid);
        src(hybris, rows, "mb2baddon", "acceleratoraddon/web/src/" + MPAID_REL, mpaid);
        src(hybris, rows, "paidaddon", "acceleratoraddon/web/src/" + PAID_REL, paid);
        src(hybris, rows, "paidaddon", "acceleratoraddon/web/src/com/sap/cx/booster/paidaddon/controllers/validator/BaseValidator.java", base);
        src(hybris, rows, "mfacades", "src/com/melectric/facades/Indirect.java", "package com.melectric.facades;\n"
                + "public class Indirect extends " + PAID + " {}\n");
        src(hybris, rows, "lonely", "src/com/melectric/lonely/Lonely.java", "package com.melectric.lonely;\n"
                + "public class Lonely extends " + PAID + " {}\n");
        String[][] requires = {{"mstorefront", "mb2baddon"}, {"mb2baddon", "paidaddon"}, {"mfacades", "mb2baddon"}};

        // 1) dependencies.csv of extension-analyzer, found through extensions_csv of the resource report's summary.csv.
        Path extReport = root.resolve("ext-reports/20261208_100000_1");
        Files.createDirectories(extReport);
        Files.writeString(extReport.resolve("extensions.csv"), "﻿\"extension\"\r\n", StandardCharsets.UTF_8);
        StringBuilder deps = new StringBuilder("﻿\"source_extension\",\"source_relative_dir\",\"source_selection_status\","
                + "\"dependency_extension\",\"dependency_relative_dir\",\"status\",\"cycle_group\"\r\n");
        for (String[] d : requires)
            deps.append(q(d[0])).append(",\"\",\"EXPLICIT\",").append(q(d[1])).append(",\"\",\"FOUND\",\"0\"\r\n");
        Files.writeString(extReport.resolve("dependencies.csv"), deps, StandardCharsets.UTF_8);
        Path report = root.resolve("addon-reports/20261208_110000_1");
        report(report, hybris, rows);
        Files.writeString(report.resolve("summary.csv"), "﻿\"metric\",\"value\"\r\n\"scan_complete\",\"true\"\r\n"
                + "\"extensions_csv\"," + q(extReport.resolve("extensions.csv").toString()) + "\r\n", StandardCharsets.UTF_8);
        AncestorAnalyzer.Result r = AncestorAnalyzer.run(new AncestorAnalyzer.Options(report, List.of(), Set.of(),
                root.resolve("addon-out")), s -> { });
        check(r.dependencies().source().endsWith("dependencies.csv") && r.dependencies().edgeCount() == 3,
                "dependencies.csv used: " + r.dependencies());
        checkAddonCopies(r, hybris);

        // 2) No extensions_csv: requires-extension from extensioninfo.xml of each extension folder.
        for (String[] d : requires)
            Files.writeString(hybris.resolve("bin/custom/" + d[0] + "/extensioninfo.xml"), "<extensioninfo><extension name=\""
                    + d[0] + "\">\n<!-- <requires-extension name=\"lonely\"/> -->\n<requires-extension name=\"" + d[1]
                    + "\" />\n</extension></extensioninfo>\n", StandardCharsets.UTF_8);
        report = root.resolve("addon-reports/20261208_120000_1");
        report(report, hybris, rows);
        r = AncestorAnalyzer.run(new AncestorAnalyzer.Options(report, List.of(), Set.of(), root.resolve("addon-out")), s -> { });
        check(r.dependencies().source().equals("extensioninfo.xml") && r.dependencies().edgeCount() == 3,
                "extensioninfo.xml used (commented-out requires ignored): " + r.dependencies());
        checkAddonCopies(r, hybris);
    }

    private static void checkAddonCopies(AncestorAnalyzer.Result r, Path hybris) throws Exception {
        java.util.function.Function<String, String> file = p -> hybris.resolve("bin/custom/" + p).toAbsolutePath().normalize().toString();
        String storefrontPaid = file.apply("mstorefront/web/addonsrc/paidaddon/" + PAID_REL);
        String addonPaid = file.apply("paidaddon/acceleratoraddon/web/src/" + PAID_REL);
        Map<String, Map<String, String>> rows = Csv.read(r.reportDir().resolve("java-ancestors.csv"), "fqn")
                .stream().collect(Collectors.toMap(m -> m.get("extension") + "|" + m.get("relative_path"), m -> m));
        String[][] expected = {
                {"mstorefront|web/addonsrc/mb2baddon/" + MPAID_REL, storefrontPaid, "SAME_EXTENSION", "mstorefront"},
                {"mb2baddon|acceleratoraddon/web/src/" + MPAID_REL, addonPaid, "REQUIRED_EXTENSION", "paidaddon"},
                {"mfacades|src/com/melectric/facades/Indirect.java", addonPaid, "REQUIRED_EXTENSION", "paidaddon"},
                {"lonely|src/com/melectric/lonely/Lonely.java", storefrontPaid, "REPORT_ORDER", "mstorefront"}};
        for (String[] e : expected) {
            Map<String, String> m = rows.get(e[0]);
            check(m != null && m.get("direct_parent").equals(PAID) && m.get("direct_parent_file_path").equals(e[1])
                    && m.get("direct_parent_selected_by").equals(e[2]) && m.get("root_ancestor_extension").equals(e[3])
                    && m.get("chain").endsWith("PaidMembershipAccountValidator > com.sap.cx.booster.paidaddon.controllers.validator.BaseValidator")
                    && m.get("depth").equals("2"), e[0] + ": " + m);
        }
        // The copied PaidMembershipAccountValidator extends the copied BaseValidator; the original the original.
        check(rows.get("paidaddon|acceleratoraddon/web/src/" + PAID_REL).get("direct_parent_selected_by").equals("SAME_EXTENSION")
                && rows.get("paidaddon|acceleratoraddon/web/src/" + PAID_REL).get("root_ancestor_extension").equals("paidaddon")
                && rows.get("mstorefront|web/addonsrc/paidaddon/" + PAID_REL).get("root_ancestor_extension").equals("mstorefront"),
                "copies extend copies");
        // Same name, different files: two rows in root-ancestors.csv.
        List<Map<String, String>> roots = Csv.read(r.reportDir().resolve("root-ancestors.csv"), "root_ancestor");
        check(roots.size() == 2 && roots.stream().allMatch(m -> m.get("descendant_files").equals("3"))
                && roots.stream().map(m -> m.get("root_ancestor_extension")).sorted().toList().equals(List.of("mstorefront", "paidaddon")),
                "BaseValidator roots per file: " + roots);
        // generated_source / original_extension: copies under web/addonsrc/<addon>/ are TRUE with the addon's name.
        check(rows.get("mstorefront|web/addonsrc/mb2baddon/" + MPAID_REL).get("generated_source").equals("TRUE")
                && rows.get("mstorefront|web/addonsrc/mb2baddon/" + MPAID_REL).get("original_extension").equals("mb2baddon")
                && rows.get("paidaddon|acceleratoraddon/web/src/" + PAID_REL).get("generated_source").equals("FALSE")
                && rows.get("paidaddon|acceleratoraddon/web/src/" + PAID_REL).get("original_extension").isEmpty(),
                "java-ancestors.csv generated columns");
        Map<String, String> rootGen = roots.stream().collect(Collectors.toMap(m -> m.get("root_ancestor_extension"),
                m -> m.get("root_ancestor_generated_source") + "|" + m.get("root_ancestor_original_extension")));
        check(rootGen.equals(Map.of("mstorefront", "TRUE|paidaddon", "paidaddon", "FALSE|")), "root-ancestors.csv generated: " + rootGen);
        check(Csv.read(r.reportDir().resolve("extension-root-ancestors.csv"), "root_ancestor_generated_source").stream()
                .allMatch(m -> (m.get("root_ancestor_extension").equals("mstorefront") ? "TRUE|paidaddon" : "FALSE|")
                        .equals(m.get("root_ancestor_generated_source") + "|" + m.get("root_ancestor_original_extension"))),
                "extension-root-ancestors.csv generated columns");
        List<Map<String, String>> dups = Csv.read(r.reportDir().resolve("duplicate-types.csv"), "generated_source", "original_extension");
        check(!dups.isEmpty() && dups.stream().allMatch(m -> m.get("relative_path").startsWith("web/addonsrc/")
                ? m.get("generated_source").equals("TRUE") && !m.get("original_extension").isEmpty()
                : m.get("generated_source").equals("FALSE") && m.get("original_extension").isEmpty()),
                "duplicate-types.csv generated columns: " + dups);
        check(String.join("|", AncestorAnalyzer.generatedColumns("web/commonwebsrc/acceleratorstorefrontcommons/a/B.java"))
                .equals("TRUE|acceleratorstorefrontcommons") && String.join("|", AncestorAnalyzer.generatedColumns("web/addonsrc/x.txt"))
                .equals("TRUE|") && String.join("|", AncestorAnalyzer.generatedColumns("web/addonsrcx/a/B.java")).equals("FALSE|"),
                "generatedColumns rule");
        String tree =Files.readString(r.reportDir().resolve("ancestor_tree.txt"), StandardCharsets.UTF_8);
        check(tree.contains("* " + PAID + "  [SOURCE | class | mstorefront]  " + storefrontPaid + "\r\n")
                && tree.contains("* " + PAID + "  [SOURCE | class | paidaddon]  " + addonPaid + "\r\n"),
                "both PaidMembershipAccountValidator files in the tree:\n" + tree);
        String summary = Files.readString(r.reportDir().resolve("summary.csv"), StandardCharsets.UTF_8);
        check(summary.contains("\"direct_parent_selected_by.SAME_EXTENSION\",\"3\"")
                && summary.contains("\"direct_parent_selected_by.REQUIRED_EXTENSION\",\"2\"")
                && summary.contains("\"direct_parent_selected_by.REPORT_ORDER\",\"1\""), "summary: " + summary);
    }

    private static Map<String, String> expect(Map<String, Map<String, String>> rows, String path, String kind, String parent,
            String root, String rootStatus, int depth) {
        Map<String, String> m = rows.get(path);
        check(m != null && m.get("status").equals("OK"), path + " row: " + m);
        check(m.get("kind").equals(kind) && m.get("direct_parent").equals(parent) && m.get("root_ancestor").equals(root)
                && m.get("root_ancestor_status").equals(rootStatus) && m.get("depth").equals(String.valueOf(depth)),
                path + ": " + m);
        return m;
    }

    private static void src(Path hybris, List<String[]> rows, String ext, String rel, String text) throws Exception {
        Path f = hybris.resolve("bin/custom/" + ext).resolve(rel);
        Files.createDirectories(f.getParent());
        Files.writeString(f, text, StandardCharsets.UTF_8);
        rows.add(new String[] {ext, rel});
    }

    /** resource-files.csv in the column layout of extension-resource-analyzer, plus summary.csv. */
    private static void report(Path dir, Path hybris, List<String[]> rows) throws Exception {
        Files.createDirectories(dir);
        StringBuilder s = new StringBuilder("﻿\"extension\",\"extension_relative_dir\",\"selection_status\",\"file_path\","
                + "\"relative_path\",\"file_name\",\"file_extension\",\"top_dir\",\"size_bytes\"\r\n");
        for (String[] r : rows) {
            Path file = hybris.resolve("bin/custom/" + r[0]).resolve(r[1]).toAbsolutePath().normalize();
            s.append(q(r[0])).append(',').append(q("bin/custom/" + r[0])).append(",\"EXPLICIT\",").append(q(file.toString()))
                    .append(',').append(q(r[1])).append(',').append(q(r[1].substring(r[1].lastIndexOf('/') + 1)))
                    .append(",\"java\",\"src\",\"1\"\r\n");
        }
        s.append("\"core\",\"bin/custom/core\",\"EXPLICIT\",\"x\",\"resources/a.xml\",\"a.xml\",\"xml\",\"resources\",\"1\"\r\n");
        Files.writeString(dir.resolve("resource-files.csv"), s, StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("summary.csv"), "﻿\"metric\",\"value\"\r\n\"scan_complete\",\"true\"\r\n",
                StandardCharsets.UTF_8);
    }

    private static String q(String v) {
        return "\"" + v.replace("\"", "\"\"") + "\"";
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
