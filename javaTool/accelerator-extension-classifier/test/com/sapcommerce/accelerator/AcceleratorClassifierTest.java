package com.sapcommerce.accelerator;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Plain-Java test (no JUnit): a fake HYBRIS_HOME and extension-resource-analyzer result, then the reports. */
public final class AcceleratorClassifierTest {
    private AcceleratorClassifierTest() {
    }

    private static Path home;
    private static final List<List<String>> files = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("accelerator-extension-classifier-test-");
        home = root.resolve("hybris");

        // JSP storefront with installed AddOn copies and an Accelerator page controller.
        file("shopstorefront", "extensioninfo.xml", "<extensioninfo><extension name=\"shopstorefront\">"
                + "<requires-extension name=\"acceleratorstorefrontcommons\"/><!-- <requires-extension name=\"ghost\"/> -->"
                + "<requires-extension name=\"shopfacades\"/></extension></extensioninfo>");
        file("shopstorefront", "web/webroot/WEB-INF/views/responsive/pages/home.jsp", "<%@ page %>");
        file("shopstorefront", "web/webroot/_ui/responsive/common/less/style.less", "a{}");
        file("shopstorefront", "web/addonsrc/shopaddon/web/webroot/x.jsp", "copy");
        file("shopstorefront", "web/commonwebsrc/acceleratorstorefrontcommons/de/A.java", "copy");
        file("shopstorefront", "web/src/de/shop/controllers/pages/HomePageController.java", String.join("\n",
                "package de.shop.controllers.pages;",
                "import de.hybris.platform.acceleratorstorefrontcommons.controllers.pages.AbstractPageController;",
                "/* @RestController in a comment */",
                "@Controller",
                "@RequestMapping(\"/\")",
                "public class HomePageController extends AbstractPageController {",
                "  public String home(Model model) { return getViewForPage(model); }",
                "}"));
        // AddOn: acceleratoraddon/web, requires addonsupport, copied into the storefront.
        file("shopaddon", "extensioninfo.xml", "<extensioninfo><extension name='shopaddon'><requires-extension name='addonsupport'/>"
                + "</extension></extensioninfo>");
        file("shopaddon", "acceleratoraddon/web/webroot/WEB-INF/views/responsive/cms/x.jsp", "<%@ page %>");
        // OCC extension: its controllers are not evidence.
        file("shopocc", "extensioninfo.xml", "<extensioninfo><extension name='shopocc'/></extensioninfo>");
        file("shopocc", "resources/occ/v2/shopocc/web/spring/shopocc-web-spring.xml", "<beans/>");
        file("shopocc", "src/de/shop/occ/v2/controllers/ProductsController.java",
                "package de.shop.occ.v2.controllers;\n@RestController\npublic class ProductsController {}\n");
        file("shopocc", "src/de/shop/occ/UtilController.java", "package de.shop.occ;\n@Controller\npublic class UtilController {}\n");
        // Other web UI (like hac): JSP and a plain MVC controller, no Accelerator ties.
        file("adminweb", "extensioninfo.xml", "<extensioninfo><extension name='adminweb'/></extensioninfo>");
        file("adminweb", "web/webroot/WEB-INF/views/index.jsp", "<%@ page %>");
        file("adminweb", "web/src/de/admin/AdminController.java", "package de.admin;\n@Controller\npublic class AdminController {\n"
                + "  @ResponseBody public String ping() { return \"ok\"; }\n}\n");
        file("adminweb", "web/src/de/admin/ApiController.java", "package de.admin;\n@ResponseBody\n@Controller\npublic class ApiController {}\n");
        // Backoffice css only: not counted.
        file("shopbackoffice", "backoffice/resources/widgets/w/w.css", "a{}");
        // CMS data for JSP templates.
        file("shopinitialdata", "resources/shopinitialdata/import/cms.impex",
                "INSERT_UPDATE PageTemplate;uid[unique=true];frontendTemplateName\n;HomeTpl;layout/landingLayout2Page\n");
        // Facades required by the storefront, requiring the AddOn.
        file("shopfacades", "extensioninfo.xml", "<extensioninfo><extension name='shopfacades'><requires-extension name='shopaddon'/>"
                + "</extension></extensioninfo>");
        // Core: a test controller and a commented-out annotation only.
        file("shopcore", "extensioninfo.xml", "<extensioninfo><extension name='shopcore'/></extensioninfo>");
        file("shopcore", "testsrc/de/XController.java", "@Controller public class XController {}");
        file("shopcore", "src/de/CommentController.java", "// @Controller\npublic class CommentController {}");

        Path reports = root.resolve("extension-resource-analyzer/reports");
        Path old = reports.resolve("20250101_000000_1");
        Files.createDirectories(old);
        write(old.resolve("resource-files.csv"), List.of(resourceHeader()));
        Path latest = reports.resolve("20261218_100000_2");
        Files.createDirectories(latest);
        List<List<String>> rows = new ArrayList<>(List.of(resourceHeader()));
        rows.addAll(files);
        write(latest.resolve("resource-files.csv"), rows);
        List<List<String>> targets = new ArrayList<>(List.of(List.of("extension", "status")));
        for (String e : List.of("shopstorefront", "shopaddon", "shopocc", "adminweb", "shopbackoffice", "shopinitialdata",
                "shopfacades", "shopcore")) targets.add(List.of(e, "SCANNED"));
        targets.add(List.of("oldext", "NOT_ACTIVE"));
        write(latest.resolve("target-extensions.csv"), targets);
        write(latest.resolve("summary.csv"), List.of(List.of("metric", "value"), List.of("scan_complete", "true"),
                List.of("accelerator_resource_only", "false")));
        Path out = root.resolve("out");

        // 1. Built-in OCC rule (no occ-extensions.csv).
        AcceleratorClassifier.Result r = AcceleratorClassifier.run(new AcceleratorClassifier.Options(reports, null, List.of(), out));
        check(r.resourceCsv().getParent().getFileName().toString().equals("20261218_100000_2"), "latest report");
        Map<String, AcceleratorClassifier.Classified> by = new LinkedHashMap<>();
        for (AcceleratorClassifier.Classified c : r.extensions()) by.put(c.name(), c);
        check(List.copyOf(by.keySet()).equals(List.of("shopstorefront", "shopaddon", "shopocc", "adminweb", "shopbackoffice",
                "shopinitialdata", "shopfacades", "shopcore", "oldext")), "order " + by.keySet());
        expect(by, "shopstorefront", "ACCELERATOR_UI", "STOREFRONT_ADDON_TARGET;ACCELERATOR_UI_FOLDER;ACCELERATOR_MVC_CONTROLLER;"
                + "REQUIRES_ACCELERATOR_UI_BASE;JSP_VIEW_RESOURCE;LESS_RESOURCE");
        check(by.get("shopstorefront").jspFiles() == 1 && String.join(";", by.get("shopstorefront").addonCopies())
                .equals("acceleratorstorefrontcommons;shopaddon"), "build copies are not own files");
        check(by.get("shopstorefront").requires().equals(List.of("acceleratorstorefrontcommons", "shopfacades")),
                "requires (comment ignored) " + by.get("shopstorefront").requires());
        expect(by, "shopaddon", "ACCELERATOR_UI", "ACCELERATOR_ADDON_STRUCTURE;INSTALLED_AS_ADDON;REQUIRES_ACCELERATOR_UI_BASE;"
                + "JSP_VIEW_RESOURCE");
        check(by.get("shopaddon").dependents().equals(List.of("shopfacades")), "dependents");
        expect(by, "shopocc", "NOT_ACCELERATOR_UI", "");
        check(by.get("shopocc").occLabel().equals("BUILTIN_OCC") && by.get("shopocc").restControllers() == 1
                && by.get("shopocc").mvcControllers() == 1, "occ controllers " + by.get("shopocc"));
        expect(by, "adminweb", "FRONTEND_CANDIDATE", "JSP_VIEW_RESOURCE;MVC_CONTROLLER");
        check(by.get("adminweb").mvcControllers() == 1 && by.get("adminweb").restControllers() == 1, "class-level @ResponseBody is REST");
        expect(by, "shopbackoffice", "NOT_ACCELERATOR_UI", "");
        expect(by, "shopinitialdata", "ACCELERATOR_UI", "CMS_JSP_TEMPLATE_IMPEX");
        expect(by, "shopfacades", "ACCELERATOR_UI_DEPENDENT", "DEPENDS_ON_ACCELERATOR_UI");
        expect(by, "shopcore", "NOT_ACCELERATOR_UI", "");
        expect(by, "oldext", "UNDETERMINED", "");
        check(!r.complete() && r.readFailures().isEmpty(), "UNDETERMINED makes it incomplete");
        check(r.warnings().stream().anyMatch(w -> w.contains("built-in rule")), "built-in OCC warning");
        String controllers = Files.readString(r.reportDir().resolve("controllers.csv"), StandardCharsets.UTF_8);
        check(controllers.contains("\"shopstorefront\",\"web/src/de/shop/controllers/pages/HomePageController.java\",\"HomePageController\","
                + "\"ACCELERATOR_MVC\",\"AbstractPageController\",\"extends AbstractPageController;import "
                + "de.hybris.platform.acceleratorstorefrontcommons;getViewForPage(\",\"false\",\"true\"")
                && controllers.contains("\"shopocc\",\"src/de/shop/occ/UtilController.java\",\"UtilController\",\"MVC\",\"\",\"\",\"true\",\"false\"")
                && !controllers.contains("XController") && !controllers.contains("CommentController"), "controllers.csv:\n" + controllers);
        String evidence = Files.readString(r.reportDir().resolve("accelerator-evidence.csv"), StandardCharsets.UTF_8);
        check(evidence.contains("\"shopaddon\",\"ACCELERATOR_UI\",\"INSTALLED_AS_ADDON\",\"ACCELERATOR_SPECIFIC\",\"copied into"
                + " web/addonsrc or web/commonwebsrc of shopstorefront"), "evidence:\n" + evidence);
        String summary = Files.readString(r.reportDir().resolve("summary.csv"), StandardCharsets.UTF_8);
        check(summary.contains("\"label_ACCELERATOR_UI\",\"3\"") && summary.contains("\"occ_source\",\"BUILTIN\""), "summary:\n" + summary);

        // 2. occ-extensions.csv: adminweb is OCC (its controller is not counted), shopocc is not.
        Path occ = root.resolve("occ-extension-classifier/reports/20261218_110000_1");
        Files.createDirectories(occ);
        write(occ.resolve("occ-extensions.csv"), List.of(List.of("extension", "occ_label"), List.of("adminweb", "OCC_STRUCTURE"),
                List.of("shopocc", "OCC_RELATED")));
        r = AcceleratorClassifier.run(new AcceleratorClassifier.Options(latest, root.resolve("occ-extension-classifier/reports"),
                List.of("adminweb", "shopocc", "shopfacades", "nothere"), out));
        by.clear();
        for (AcceleratorClassifier.Classified c : r.extensions()) by.put(c.name(), c);
        check(r.occSource().equals("OCC_EXTENSION_CLASSIFIER"), "occ source");
        expect(by, "adminweb", "FRONTEND_CANDIDATE", "JSP_VIEW_RESOURCE");
        expect(by, "shopocc", "FRONTEND_CANDIDATE", "MVC_CONTROLLER");
        check(by.get("shopocc").occLabel().equals("OCC_RELATED"), "OCC_RELATED is not excluded");
        // shopaddon is outside the name filter: still found as ACCELERATOR_UI from its files.
        expect(by, "shopfacades", "ACCELERATOR_UI_DEPENDENT", "DEPENDS_ON_ACCELERATOR_UI");
        expect(by, "nothere", "UNDETERMINED", "");

        // 3. A missing occ report falls back to the built-in rule with a warning.
        r = AcceleratorClassifier.run(new AcceleratorClassifier.Options(latest, root.resolve("none"), List.of("shopocc"), out));
        check(r.occSource().equals("BUILTIN") && r.extensions().get(0).occLabel().equals("BUILTIN_OCC"), "fallback");

        check(AcceleratorClassifier.stripComments("a /* x\n y */ b // c\n\"//d\"").equals("a \n b \n\"//d\""), "comments");
        System.out.println("OK");
    }

    private static void expect(Map<String, AcceleratorClassifier.Classified> by, String ext, String label, String codes) {
        AcceleratorClassifier.Classified c = by.get(ext);
        check(c != null && c.label().equals(label) && String.join(";", c.reasonCodes()).equals(codes),
                ext + ": " + (c == null ? "missing" : c.label() + " " + c.reasonCodes()));
    }

    private static void file(String ext, String rel, String content) throws Exception {
        Path f = home.resolve("bin/custom").resolve(ext).resolve(rel);
        Files.createDirectories(f.getParent());
        Files.writeString(f, content, StandardCharsets.UTF_8);
        String name = f.getFileName().toString();
        int dot = name.lastIndexOf('.');
        boolean generated = rel.startsWith("web/addonsrc/") || rel.startsWith("web/commonwebsrc/");
        files.add(List.of(ext, "bin/custom/" + ext, "EXPLICIT", "false", "", f.toString(), rel, name,
                dot > 0 ? name.substring(dot + 1).toLowerCase() : "", generated ? "TRUE" : "FALSE",
                generated ? rel.split("/")[2] : ""));
    }

    private static List<String> resourceHeader() {
        return List.of("extension", "extension_relative_dir", "selection_status", "platform_extension", "web_module",
                "file_path", "relative_path", "file_name", "file_extension", "generated_source", "original_extension");
    }

    private static void write(Path file, List<List<String>> rows) throws Exception {
        StringBuilder b = new StringBuilder("\uFEFF");
        for (List<String> row : rows) {
            for (int i = 0; i < row.size(); i++) {
                if (i != 0) b.append(',');
                b.append('"').append(row.get(i).replace("\"", "\"\"")).append('"');
            }
            b.append("\r\n");
        }
        Files.writeString(file, b.toString(), StandardCharsets.UTF_8);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
