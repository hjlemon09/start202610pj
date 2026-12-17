package com.sapcommerce.javafile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Plain-Java test (no JUnit): writes fake sources and a fake extension-resource-analyzer report, then checks the CSVs. */
public final class JavaFileDetailAnalyzerTest {
    private JavaFileDetailAnalyzerTest() {
    }

    private static final String CONTROLLER = """
            package com.shop.controllers;

            import org.springframework.stereotype.Controller;
            import org.springframework.web.bind.annotation.*;
            import javax.annotation.Resource;
            import com.shop.annotations.Audited;

            /**
             * Javadoc mentions @Deprecated and {@link Foo}; not annotations.
             * @author someone
             */
            @Controller
            @RequestMapping(value = "/{baseSiteId}/carts",
                    produces = { "application/json" })
            public class CartController extends BaseController implements Api<@NonNullType String> {
                @Resource(name = "cartFacade")
                private CartFacade cartFacade;

                private static final String AT = "@NotAnAnnotation";

                @Audited
                public CartController() {
                }

                @Override
                @RequestMapping(method = RequestMethod.GET)
                @ResponseBody
                public <T> CartWsDTO getCart(@PathVariable final String cartId, @RequestParam(defaultValue = "DEFAULT") String fields,
                        final List<@Valid Entry> entries) {
                    @SuppressWarnings("unchecked") final List<String> local = (List<String>) cartFacade.get();
                    Runnable r = new Runnable() {
                        @Override
                        public void run() {
                        }
                    };
                    return null;
                }

                @Deprecated(since = "2211")
                public @interface Inner {
                    String value() default "@x";
                }

                @Inner
                enum Mode {
                    @Deprecated FULL, BASIC;

                    @Audited
                    int weight;
                }
            }
            """;

    private static final String PING = """
            package com.shop.controllers;

            import org.springframework.web.bind.annotation.RequestMapping;

            public class PingController {
                @RequestMapping("/ping")
                public void ping() {
                }
            }
            """;

    private static final String AUDITED = """
            package com.shop.annotations;

            import java.lang.annotation.*;

            @Retention(RetentionPolicy.RUNTIME)
            @Target({ElementType.TYPE, ElementType.METHOD})
            public @interface Audited {
                @Deprecated String value() default "";
            }
            """;

    private static final String FACADE = """
            package com.shop.facades;

            import com.shop.annotations.*;
            import some.other.*;

            @Audited
            @Mystery
            public interface CartFacade {
                CartData get();
            }
            """;

    private static final String SAME_PACKAGE = """
            package com.shop.facades;

            @LocalMarker
            public abstract class AbstractThing {
            }
            """;

    private static final String RECORD = """
            package com.shop.data;

            import jakarta.validation.constraints.NotNull;

            public record Price(@NotNull String currency, @com.shop.Qualified long value) {
                @Override
                public String toString() { return currency; }
            }
            """;

    private static final String PACKAGE_INFO = """
            @Generated("tool")
            package com.shop.data;

            import javax.annotation.processing.Generated;
            """;

    public static void main(String[] args) throws Exception {
        tokenizerAndScanner();

        Path root = Files.createTempDirectory("java-annotation-test-");
        Path src = root.resolve("src");
        Map<String, String> sources = Map.of(
                "web/src/com/shop/controllers/CartController.java", CONTROLLER,
                "web/src/com/shop/controllers/PingController.java", PING,
                "src/com/shop/annotations/Audited.java", AUDITED,
                "src/com/shop/facades/CartFacade.java", FACADE,
                "src/com/shop/facades/AbstractThing.java", SAME_PACKAGE,
                "src/com/shop/data/Price.java", RECORD,
                "src/com/shop/data/package-info.java", PACKAGE_INFO,
                "gensrc/com/shop/Generated1.java", "package com.shop; @Gen public class Generated1 {}");
        List<List<String>> rows = new ArrayList<>();
        for (Map.Entry<String, String> e : sources.entrySet()) {
            String ext = e.getKey().startsWith("web/") ? "shopocc" : "shopcore";
            Path file = src.resolve(ext).resolve(e.getKey());
            Files.createDirectories(file.getParent());
            Files.writeString(file, e.getValue(), StandardCharsets.UTF_8);
            rows.add(List.of(ext, e.getKey(), file.toString()));
        }
        Path sjis = src.resolve("shopcore/src/com/shop/Sjis.java");
        Files.write(sjis, ("package com.shop;\n// \u65e5\u672c\u8a9e\n@Sjis public class Sjis {}\n").getBytes("MS932"));
        rows.add(List.of("shopcore", "src/com/shop/Sjis.java", sjis.toString()));
        rows.add(List.of("shopcore", "src/com/shop/Missing.java", src.resolve("shopcore/src/com/shop/Missing.java").toString()));
        rows.add(List.of("shopcore", "resources/x.xml", src.resolve("shopcore/resources/x.xml").toString()));

        Path reports = root.resolve("resource-reports");
        Path older = reports.resolve("20261201_090000_1");
        report(older, "true", List.of(List.of("old", "src/Old.java", "C:/nowhere/Old.java")));
        Path latest = reports.resolve("20261202_090000_2");
        report(latest, "true", rows);
        Path out = root.resolve("out");

        JavaFileDetailAnalyzer.Result r = JavaFileDetailAnalyzer.run(new JavaFileDetailAnalyzer.Options(reports,
                List.of("shopcore", "shopocc", "nothere"), Set.of("GENSRC"), out));
        check(r.resourceFilesCsv().equals(latest.resolve("resource-files.csv").toAbsolutePath().normalize()), "latest report used");
        Map<String, String> status = r.targets().stream()
                .collect(Collectors.toMap(JavaFileDetailAnalyzer.Target::name, JavaFileDetailAnalyzer.Target::status));
        check(status.equals(Map.of("shopcore", "FOUND", "shopocc", "FOUND", "nothere", "NOT_IN_REPORT")), "targets: " + status);
        check(r.files().size() == 9, "java files without gensrc: " + r.files().size());
        check(!r.complete(), "missing file and missing target make the run incomplete");

        Map<String, Map<String, String>> files = byKey(Csv.read(r.reportDir().resolve("java-files.csv"), "relative_path",
                "type_kind"), "relative_path");
        check(files.get("web/src/com/shop/controllers/CartController.java").get("type_kind").equals("class"), "class");
        check(files.get("web/src/com/shop/controllers/CartController.java").get("nested_type_count").equals("2"),
                "nested types: Inner and Mode (anonymous classes are not types): "
                        + files.get("web/src/com/shop/controllers/CartController.java").get("nested_type_count"));
        check(files.get("web/src/com/shop/controllers/CartController.java").get("type_annotations")
                .equals("org.springframework.stereotype.Controller;org.springframework.web.bind.annotation.RequestMapping"),
                "type annotations: " + files.get("web/src/com/shop/controllers/CartController.java").get("type_annotations"));
        check(files.get("src/com/shop/annotations/Audited.java").get("type_kind").equals("annotation"), "annotation type");
        check(files.get("src/com/shop/facades/CartFacade.java").get("type_kind").equals("interface"), "interface");
        check(files.get("src/com/shop/facades/AbstractThing.java").get("type_modifiers").equals("public abstract"), "modifiers");
        check(files.get("src/com/shop/data/Price.java").get("type_kind").equals("record"), "record");
        check(files.get("src/com/shop/data/package-info.java").get("type_kind").equals("package-info"), "package-info");
        check(files.get("src/com/shop/Sjis.java").get("read_status").equals("NON_UTF8")
                && files.get("src/com/shop/Sjis.java").get("type_kind").equals("class"), "MS932 file still read");
        check(files.get("src/com/shop/Missing.java").get("read_status").equals("NOT_FOUND")
                && files.get("src/com/shop/Missing.java").get("type_kind").isEmpty(), "missing file");

        List<Map<String, String>> usages = Csv.read(r.reportDir().resolve("annotation-usages.csv"), "annotation", "target",
                "member", "resolution", "line", "arguments");
        List<String> controller = usages.stream().filter(u -> u.get("relative_path").endsWith("CartController.java"))
                .map(u -> u.get("simple_name") + "@" + u.get("line") + ":" + u.get("target") + ":" + u.get("member")).toList();
        List<String> expected = List.of("Controller@12:TYPE:CartController", "RequestMapping@13:TYPE:CartController",
                "NonNullType@15:TYPE_USE:", "Resource@16:FIELD:cartFacade", "Audited@21:CONSTRUCTOR:CartController",
                "Override@25:METHOD:getCart", "RequestMapping@26:METHOD:getCart", "ResponseBody@27:METHOD:getCart",
                "PathVariable@28:PARAMETER:cartId", "RequestParam@28:PARAMETER:fields", "Valid@29:TYPE_USE:",
                "SuppressWarnings@30:LOCAL:", "Override@32:LOCAL:", "Deprecated@39:TYPE:Inner", "Inner@44:TYPE:Mode",
                "Deprecated@46:ENUM_CONSTANT:FULL", "Audited@48:FIELD:weight");
        check(controller.equals(expected), "controller usages:\n  " + controller + "\n  expected " + expected);

        Map<String, String> resolved = usages.stream().collect(Collectors.toMap(
                u -> u.get("relative_path").replaceAll(".*/", "") + "#" + u.get("written") + "@" + u.get("line"),
                u -> u.get("annotation") + "|" + u.get("resolution"), (a, b) -> a));
        check(resolved.get("CartController.java#Controller@12").equals("org.springframework.stereotype.Controller|IMPORT"), "import");
        check(resolved.get("CartController.java#Override@25").equals("java.lang.Override|JAVA_LANG"), "java.lang: "
                + resolved.get("CartController.java#Override@25"));
        check(resolved.get("CartController.java#Audited@21").equals("com.shop.annotations.Audited|IMPORT"), "import of own");
        check(resolved.get("CartController.java#Inner@44").equals("com.shop.controllers.CartController.Inner|SAME_FILE"),
                "same file: " + resolved.get("CartController.java#Inner@44"));
        check(resolved.get("CartFacade.java#Audited@6").equals("com.shop.annotations.Audited|WILDCARD_IMPORT"),
                "wildcard import resolved through a scanned declaration");
        check(resolved.get("CartFacade.java#Mystery@7").equals("Mystery|UNRESOLVED"), "unresolved with wildcards");
        check(resolved.get("AbstractThing.java#LocalMarker@3").equals("com.shop.facades.LocalMarker|SAME_PACKAGE"),
                "same package when nothing else can supply it");
        check(resolved.get("Price.java#NotNull@5").equals("jakarta.validation.constraints.NotNull|IMPORT"), "record import");
        check(resolved.get("Price.java#com.shop.Qualified@5").equals("com.shop.Qualified|QUALIFIED"), "qualified name");
        check(resolved.get("package-info.java#Generated@1").equals("javax.annotation.processing.Generated|IMPORT"),
                "package annotation resolved by an import written after it");

        // RequestMapping comes from a wildcard import; PingController imports it by name, so it is known.
        Map<String, String> rm = usages.stream().filter(u -> u.get("written").equals("RequestMapping")).findFirst().orElseThrow();
        check(rm.get("resolution").equals("WILDCARD_IMPORT")
                && rm.get("annotation").equals("org.springframework.web.bind.annotation.RequestMapping"), "wildcard known: " + rm);
        Map<String, String> mystery = usages.stream().filter(u -> u.get("written").equals("Mystery")).findFirst().orElseThrow();
        check(mystery.get("candidates").equals("com.shop.facades.Mystery;com.shop.annotations.Mystery;some.other.Mystery"),
                "unresolved candidates: " + mystery);
        check(rm.get("arguments").equals("value = \"/{baseSiteId}/carts\", produces = { \"application/json\" }"),
                "arguments collapsed: " + rm.get("arguments"));
        Map<String, String> price = usages.stream().filter(u -> u.get("written").equals("NotNull")).findFirst().orElseThrow();
        check(price.get("target").equals("RECORD_COMPONENT") && price.get("member").equals("currency"), "record component");
        check(usages.stream().anyMatch(u -> u.get("written").equals("Generated") && u.get("target").equals("PACKAGE")
                && u.get("member").equals("com.shop.data")), "package annotation");
        check(usages.stream().anyMatch(u -> u.get("written").equals("Deprecated") && u.get("target").equals("METHOD")
                && u.get("member").equals("value") && u.get("relative_path").endsWith("Audited.java")), "annotation element");
        check(usages.stream().anyMatch(u -> u.get("written").equals("Target") && u.get("arguments")
                .equals("{ElementType.TYPE, ElementType.METHOD}")), "array argument");
        check(usages.stream().noneMatch(u -> u.get("written").equals("NotAnAnnotation") || u.get("written").equals("author")
                || u.get("written").equals("x") || u.get("written").equals("interface")), "no annotations from comments or strings");

        List<Map<String, String>> list = Csv.read(r.reportDir().resolve("annotations.csv"), "annotation", "usage_count",
                "target_counts", "declared_in");
        Map<String, Map<String, String>> byName = byKey(list, "annotation");
        check(list.get(0).get("annotation").equals("com.shop.annotations.Audited") && list.get(0).get("usage_count").equals("3")
                && list.get(1).get("annotation").equals("java.lang.Deprecated") && list.get(1).get("usage_count").equals("3"),
                "most used first, then by name: " + list.subList(0, 3));
        check(byName.get("org.springframework.web.bind.annotation.RequestMapping").get("target_counts").equals("METHOD:2;TYPE:1"),
                "target counts: " + byName.get("org.springframework.web.bind.annotation.RequestMapping"));
        check(byName.get("com.shop.annotations.Audited").get("usage_count").equals("3")
                && byName.get("com.shop.annotations.Audited").get("extensions").equals("shopcore;shopocc")
                && byName.get("com.shop.annotations.Audited").get("declared_in").equals("shopcore:src/com/shop/annotations/Audited.java")
                && byName.get("com.shop.annotations.Audited").get("target_counts").equals("CONSTRUCTOR:1;FIELD:1;TYPE:1"),
                "Audited: " + byName.get("com.shop.annotations.Audited"));
        check(byName.get("java.lang.Override").get("target_counts").equals("METHOD:2;LOCAL:1"), "Override targets: " + byName.get("java.lang.Override"));

        List<Map<String, String>> perExt = Csv.read(r.reportDir().resolve("extension-annotations.csv"), "extension",
                "annotation", "usage_count");
        check(perExt.get(0).get("extension").equals("shopcore"), "extensions in target order");
        check(perExt.stream().anyMatch(m -> m.get("extension").equals("shopocc")
                && m.get("annotation").equals("com.shop.annotations.Audited") && m.get("usage_count").equals("2")), "per extension count");

        // Imports: every declaration with its kind; types declared in the scanned files point to their file.
        check(files.get("web/src/com/shop/controllers/CartController.java").get("import_count").equals("4"), "import count");
        List<Map<String, String>> imports = Csv.read(r.reportDir().resolve("imports.csv"), "relative_path", "line", "import",
                "kind", "imported_type", "simple_name", "on_demand_of", "declared_in");
        List<String> cartImports = imports.stream().filter(m -> m.get("relative_path").endsWith("CartController.java"))
                .map(m -> m.get("line") + ":" + m.get("kind") + ":" + m.get("imported_type") + ":" + m.get("simple_name")
                        + ":" + m.get("on_demand_of")).toList();
        check(cartImports.equals(List.of("3:SINGLE_TYPE:org.springframework.stereotype.Controller:Controller:",
                "4:TYPE_ON_DEMAND:::org.springframework.web.bind.annotation",
                "5:SINGLE_TYPE:javax.annotation.Resource:Resource:",
                "6:SINGLE_TYPE:com.shop.annotations.Audited:Audited:")), "controller imports: " + cartImports);
        Map<String, String> auditedImport = imports.stream().filter(m -> m.get("relative_path").endsWith("CartController.java")
                && m.get("simple_name").equals("Audited")).findFirst().orElseThrow();
        check(auditedImport.get("declared_in").endsWith(":src/com/shop/annotations/Audited.java"), "declared in: " + auditedImport);
        check(imports.stream().filter(m -> m.get("simple_name").equals("Controller")).allMatch(m -> m.get("declared_in").isEmpty()),
                "library type is not declared in the sources");
        Map<String, Map<String, String>> importedTypes = byKey(Csv.read(r.reportDir().resolve("imported-types.csv"),
                "imported_type", "kinds", "declared_in", "file_count", "extensions"), "imported_type");
        check(importedTypes.get("com.shop.annotations.Audited").get("file_count").equals("1")
                && importedTypes.get("com.shop.annotations.Audited").get("kinds").equals("SINGLE_TYPE")
                && importedTypes.get("com.shop.annotations.Audited").get("declared_in").endsWith("Audited.java"),
                "imported type: " + importedTypes.get("com.shop.annotations.Audited"));
        check(importedTypes.get("com.shop.annotations.*").get("kinds").equals("TYPE_ON_DEMAND")
                && importedTypes.get("com.shop.annotations.*").get("declared_in").isEmpty(), "on-demand import of a package");
        check(importedTypes.get("org.springframework.web.bind.annotation.RequestMapping").get("file_count").equals("1"),
                "single-type import of PingController");

        Map<String, Map<String, String>> targets = byKey(Csv.read(r.reportDir().resolve("targets.csv"), "extension", "class"), "extension");
        check(targets.get("shopcore").get("class").equals("2") && targets.get("shopcore").get("interface").equals("1")
                && targets.get("shopcore").get("annotation").equals("1") && targets.get("shopcore").get("record").equals("1")
                && targets.get("shopcore").get("package-info").equals("1") && targets.get("shopcore").get("unread_files").equals("1")
                && targets.get("shopcore").get("excluded_java_files").equals("1")
                && !targets.get("shopcore").get("import_declarations").equals("0"), "kind counts: " + targets.get("shopcore"));

        Map<String, String> summary = Csv.read(r.reportDir().resolve("summary.csv"), "metric", "value").stream()
                .filter(m -> !m.get("metric").equals("warning"))
                .collect(Collectors.toMap(m -> m.get("metric"), m -> m.get("value")));
        check(summary.get("complete").equals("false") && summary.get("unread_files").equals("1")
                && summary.get("non_utf8_files").equals("1") && summary.get("declared_annotation_types").equals("2")
                && summary.get("import_declarations").equals(String.valueOf(imports.size())),
                "summary: " + summary);
        String raw = Files.readString(r.reportDir().resolve("annotations.csv"), StandardCharsets.UTF_8);
        check(raw.startsWith("\uFEFF\"annotation\",\"simple_name\"") && raw.contains("\r\n"), "CSV format");

        // Source report incomplete.
        Path partial = root.resolve("partial");
        report(partial, "false", List.of(rows.get(0)));
        check(!JavaFileDetailAnalyzer.run(new JavaFileDetailAnalyzer.Options(partial, List.of(), Set.of(), out)).complete(),
                "scan_complete=false makes the run incomplete");
        try {
            JavaFileDetailAnalyzer.run(new JavaFileDetailAnalyzer.Options(root.resolve("none"), List.of(), Set.of(), out));
            check(false, "missing report must fail");
        } catch (java.io.IOException expectedFailure) {
            // expected
        }
        System.out.println("PASS");
    }

    private static void tokenizerAndScanner() {
        JavaSourceScanner.Parsed p = JavaSourceScanner.parse("""
                package a.b;
                import static a.b.C.D;
                import a.b.c.*;
                import x.Y;
                public non-sealed class Z<T extends @Ann Object> {
                    Map<String, List<String>> m = foo(@X 1);
                    int[] arr[] = {1};
                    @F int a, b;
                    void m(@P String... values) { }
                    static { }
                    @G String s = \"\"\"
                        @NotAnnotation
                        \"\"\";
                }
                """);
        check(p.packageName().equals("a.b") && p.imports().equals(Map.of("Y", "x.Y")) && p.wildcardImports().equals(List.of("a.b.c")),
                "imports: " + p);
        List<String> decls = p.importDeclarations().stream().map(d -> d.name() + ":" + d.isStatic() + ":" + d.line()).toList();
        check(decls.equals(List.of("a.b.C.D:true:2", "a.b.c.*:false:3", "x.Y:false:4")), "import declarations: " + decls);
        var single = JavaFileDetailAnalyzer.importUse(null, new JavaSourceScanner.ImportDecl("a.b.C.D", true, 2), Map.of());
        var onDemand = JavaFileDetailAnalyzer.importUse(null, new JavaSourceScanner.ImportDecl("a.b.C.*", true, 3),
                Map.of("a.b.C", Set.of("ext:src/a/b/C.java")));
        check(single.kind().equals("SINGLE_STATIC") && single.importedType().equals("a.b.C")
                && onDemand.kind().equals("STATIC_ON_DEMAND") && onDemand.importedType().equals("a.b.C")
                && onDemand.declaredIn().equals("ext:src/a/b/C.java"), "static imports: " + single + " " + onDemand);
        check(p.types().get(0).modifiers().equals("public non-sealed"), "non-sealed: " + p.types().get(0).modifiers());
        List<String> found = p.annotations().stream().map(a -> a.written() + ":" + a.target() + ":" + a.member() + ":" + a.line()).toList();
        check(found.equals(List.of("Ann:TYPE_USE::5", "X:OTHER::6", "F:FIELD:a:8", "P:PARAMETER:values:9", "G:FIELD:s:11")),
                "scanner targets: " + found);
    }

    private static Map<String, Map<String, String>> byKey(List<Map<String, String>> rows, String key) {
        return rows.stream().collect(Collectors.toMap(m -> m.get(key), m -> m, (a, b) -> a));
    }

    private static void report(Path dir, String scanComplete, List<List<String>> rows) throws Exception {
        Files.createDirectories(dir);
        StringBuilder csv = new StringBuilder("\uFEFF\"extension\",\"extension_relative_dir\",\"file_path\",\"relative_path\","
                + "\"file_name\",\"file_extension\",\"generated_source\"\r\n");
        for (List<String> r : rows) {
            String rel = r.get(1);
            String name = rel.substring(rel.lastIndexOf('/') + 1);
            String ext = name.substring(name.lastIndexOf('.') + 1);
            csv.append(String.join(",", q(r.get(0)), q("bin/custom/" + r.get(0)), q(r.get(2)), q(rel), q(name), q(ext),
                    q("FALSE"))).append("\r\n");
        }
        Files.writeString(dir.resolve("resource-files.csv"), csv, StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("summary.csv"), "\uFEFF\"metric\",\"value\"\r\n\"scan_complete\",\"" + scanComplete + "\"\r\n",
                StandardCharsets.UTF_8);
    }

    private static String q(String s) {
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            System.out.println("FAIL: " + what);
            System.exit(1);
        }
    }
}
