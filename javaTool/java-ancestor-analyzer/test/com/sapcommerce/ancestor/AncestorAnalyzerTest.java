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
        String dup = Files.readString(r.reportDir().resolve("duplicate-types.csv"), StandardCharsets.UTF_8);
        check(dup.contains("\"com.acme.core.BaseService\",\"true\",\"core\"") && dup.contains("\"com.acme.core.BaseService\",\"false\",\"copy\""),
                "duplicates: " + dup);
        String targets = Files.readString(r.reportDir().resolve("targets.csv"), StandardCharsets.UTF_8);
        check(targets.contains("\"core\",\"FOUND\",\"12\",\"10\",\"1\"") && targets.contains("\"nothere\",\"NOT_IN_REPORT\""),
                "targets: " + targets);
        for (String f : ReportWriter.FILES) check(Files.isRegularFile(r.reportDir().resolve(f)), f + " written");
        String summary = Files.readString(r.reportDir().resolve("summary.csv"), StandardCharsets.UTF_8);
        check(summary.contains("\"root_ancestor_status.SELF\",\"5\"") && summary.contains("\"status.READ_ERROR\",\"1\""),
                "summary: " + summary);

        // All extensions in the report: the second BaseService (copy) is reported, its own parent is resolved anyway.
        r = AncestorAnalyzer.run(new AncestorAnalyzer.Options(report, List.of(), Set.of(), root.resolve("out")), s -> { });
        check(r.targets().size() == 3 && r.files().size() == 20, "all extensions");
        System.out.println("PASS: declaration parser (comments, strings, text blocks, generics, annotations, nested/local/"
                + "anonymous classes), name resolution (imports, same package, wildcards, JDK, java.lang, member types),"
                + " chains across extensions, interfaces, cycles, duplicates, statuses, CSVs. Fixtures: " + root);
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
