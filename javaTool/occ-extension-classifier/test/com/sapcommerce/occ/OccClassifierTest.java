package com.sapcommerce.occ;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Plain-Java test (no JUnit): writes fake reports of the other tools, then checks the classification. */
public final class OccClassifierTest {
    private OccClassifierTest() {
    }

    public static void main(String[] args) throws Exception {
        csvReader();
        Path root = Files.createTempDirectory("occ-classifier-test-");

        // extension-analyzer: an older result folder (must not be chosen) and the latest one.
        Path extensionReports = root.resolve("extension-analyzer/reports");
        Path oldExt = extensionReports.resolve("20250101_000000_1");
        write(oldExt.resolve("extension-activation.csv"), List.of(
                List.of("extension", "selection_status", "reason", "selected_by", "relative_dir", "platform_extension"),
                List.of("old", "EXPLICIT", "", "", "bin/custom/old", "false")));
        write(oldExt.resolve("dependencies.csv"), List.of(List.of("source_extension", "dependency_extension")));
        Path ext = extensionReports.resolve("20261216_100000_2");
        String[][] extensions = {
                {"commercewebservices", "EXPLICIT"}, {"commercewebservicescommons", "DEPENDENCY"}, {"mocc", "EXPLICIT"},
                {"brokenocc", "EXPLICIT"}, {"myoccaddon", "EXPLICIT"}, {"storeaddon", "EXPLICIT"},
                {"mstorefront", "EXPLICIT"}, {"mhelper", "DEPENDENCY"}, {"mfacade", "EXPLICIT"}, {"mws", "EXPLICIT"},
                {"wsaddon", "EXPLICIT"}, {"springonly", "EXPLICIT"}, {"mapperext", "EXPLICIT"}, {"beanext", "EXPLICIT"},
                {"dtoext", "EXPLICIT"}, {"annotext", "EXPLICIT"}, {"chainext", "EXPLICIT"}, {"importext", "EXPLICIT"}, {"beanxmlext", "EXPLICIT"}, {"notscanned", "NOT_SELECTED"}, {"emptyext", "EXPLICIT"},
        };
        List<List<String>> act = new ArrayList<>();
        act.add(List.of("extension", "selection_status", "reason", "selected_by", "relative_dir", "platform_extension"));
        for (String[] e : extensions) act.add(List.of(e[0], e[1], "r", "s", "bin/custom/" + e[0], "false"));
        write(ext.resolve("extension-activation.csv"), act);
        write(ext.resolve("dependencies.csv"), List.of(List.of("source_extension", "dependency_extension"),
                List.of("commercewebservices", "commercewebservicescommons"),
                List.of("commercewebservices", "myoccaddon"),
                List.of("mocc", "commercewebservices"), List.of("mocc", "mhelper"), List.of("mocc", "mfacade"),
                List.of("mstorefront", "storeaddon"), List.of("mstorefront", "mfacade"),
                List.of("mws", "wsaddon")));
        write(ext.resolve("summary.csv"), List.of(List.of("metric", "value"), List.of("scan_complete", "true")));

        // extension-resource-analyzer
        Path res = root.resolve("extension-resource-analyzer/reports/20261216_110000_3");
        List<List<String>> files = new ArrayList<>();
        files.add(List.of("extension", "relative_path", "file_name", "generated_source"));
        file(files, "commercewebservices", "web/addonsrc/myoccaddon/com/x/AddonController.java", "TRUE");
        file(files, "mocc", "resources/occ/v2/mocc/web/spring/mocc-web-spring.xml", "FALSE");
        file(files, "mocc", "src/com/m/mocc/controllers/MController.java", "FALSE");
        file(files, "brokenocc", "src/X.java", "FALSE");
        file(files, "myoccaddon", "acceleratoraddon/web/src/com/x/AddonController.java", "FALSE");
        file(files, "storeaddon", "acceleratoraddon/web/webroot/WEB-INF/views/a.jsp", "FALSE");
        file(files, "mstorefront", "web/addonsrc/storeaddon/a.jsp", "TRUE");
        file(files, "mhelper", "src/H.java", "FALSE");
        file(files, "mfacade", "src/F.java", "FALSE");
        file(files, "mws", "web/addonsrc/myoccaddon/com/x/AddonController.java", "TRUE");
        file(files, "wsaddon", "acceleratoraddon/web/src/W.java", "FALSE");
        file(files, "springonly", "resources/occ/v2/springonly/web/spring/springonly-web-spring.xml", "FALSE");
        file(files, "mapperext", "src/M.java", "FALSE");
        file(files, "beanext", "resources/beanext-spring.xml", "FALSE");
        file(files, "dtoext", "src/com/d/FooWsDTO.java", "FALSE");
        file(files, "annotext", "src/com/a/AConverter.java", "FALSE");
        file(files, "chainext", "resources/chainext-spring.xml", "FALSE");
        file(files, "importext", "src/com/i/IController.java", "FALSE");
        file(files, "beanxmlext", "resources/beanxmlext-beans.xml", "FALSE");
        write(res.resolve("resource-files.csv"), files);
        List<List<String>> targets = new ArrayList<>();
        targets.add(List.of("extension", "status"));
        for (String[] e : extensions) targets.add(List.of(e[0], "notscanned".equals(e[0]) ? "NOT_ACTIVE" : "SCANNED"));
        write(res.resolve("target-extensions.csv"), targets);
        write(res.resolve("summary.csv"), List.of(List.of("metric", "value"), List.of("scan_complete", "true"),
                List.of("extensions_csv", ext.resolve("extensions.csv").toString()),
                List.of("accelerator_resource_only", "false")));

        Path anc = root.resolve("ancestors/java-ancestors.csv");
        write(anc, List.of(List.of("extension", "relative_path", "fqn", "chain", "generated_source"),
                List.of("mapperext", "src/M.java", "com.m.MMapper",
                        "com.m.MMapper > " + OccClassifier.ABSTRACT_CUSTOM_MAPPER + " > ma.glasnost.orika.CustomMapper", "FALSE"),
                List.of("mws", "web/addonsrc/x/C.java", "com.x.C", "com.x.C > AbstractCustomMapper", "TRUE")));
        Path beans = root.resolve("beans/spring-beans.csv");
        write(beans, List.of(List.of("declaration_key", "owner_extension", "declared_parent", "source_xml"),
                List.of("B0", "beanext", "fieldMapper", "/x/beanext-unloaded.xml"),   // not loaded: direct parent only
                List.of("B1", "beanext", "fieldMapper", "/x/beanext-spring.xml"),     // id baseMapping
                List.of("C1", "chainext", "baseMapping", "/x/chainext-spring.xml"),   // anonymous, indirect
                List.of("C2", "chainext", "baseMapping", "/x/chainext-web.xml"),      // WEB: baseMapping is another bean
                List.of("W1", "chainext", "otherParent", "/x/chainext-web.xml"),      // id baseMapping in WEB:chainext
                List.of("M1", "mfacade", "someParent", "/x/mfacade-spring.xml"),
                List.of("M2", "mfacade", "loopB", "/x/mfacade-spring.xml"),
                List.of("M3", "mfacade", "loopA", "/x/mfacade-spring.xml")));
        List<String> refHeader = List.of("context", "owner_declaration_key", "owner_status", "relation_kind", "target_name",
                "status", "resolved_name", "resolved_context", "resolved_declaration_key");
        write(beans.resolveSibling("spring-bean-final-references.csv"), List.of(refHeader,
                List.of("CORE", "B1", "WINNER", "PARENT_DEFINITION", "fieldMapper", "RESOLVED", "defaultFieldMapper",
                        "CORE", "DFM"),
                List.of("CORE", "B1", "WINNER", "PROPERTY_REF", "x", "RESOLVED", "x", "CORE", "X"),
                List.of("CORE", "C1", "ANONYMOUS", "PARENT_DEFINITION", "baseMapping", "RESOLVED", "baseMapping", "CORE",
                        "B1"),
                List.of("WEB:chainext", "C2", "ANONYMOUS", "PARENT_DEFINITION", "baseMapping", "RESOLVED", "baseMapping",
                        "WEB:chainext", "W1"),
                List.of("WEB:chainext", "W1", "WINNER", "PARENT_DEFINITION", "otherParent", "NOT_FOUND", "otherParent", "",
                        ""),
                List.of("CORE", "M1", "WINNER", "PARENT_DEFINITION", "someParent", "NOT_FOUND", "someParent", "", ""),
                List.of("CORE", "M2", "WINNER", "PARENT_DEFINITION", "loopB", "RESOLVED", "loopB", "CORE", "M3"),
                List.of("CORE", "M3", "WINNER", "PARENT_DEFINITION", "loopA", "RESOLVED", "loopA", "CORE", "M2")));
        // java-file-detail-analyzer: an older result folder (must not be chosen) and the latest one.
        Path annReports = root.resolve("java-file-detail-analyzer/reports");
        List<String> annHeader = List.of("extension", "relative_path", "generated_source", "line", "annotation",
                "simple_name", "resolution", "target", "enclosing_type");
        write(annReports.resolve("20250101_000000_1/annotation-usages.csv"), List.of(annHeader,
                List.of("dtoext", "src/com/d/FooWsDTO.java", "FALSE", "3", "WsDTOMapping", "WsDTOMapping", "UNRESOLVED",
                        "TYPE", "com.d.FooWsDTO")));
        Path ann = annReports.resolve("20261216_120000_4");
        write(ann.resolve("annotation-usages.csv"), List.of(annHeader,
                List.of("annotext", "src/com/a/AConverter.java", "FALSE", "12",
                        "de.hybris.platform.webservicescommons.mapping.WsDTOMapping", "WsDTOMapping", "IMPORT", "TYPE",
                        "com.a.AConverter"),
                List.of("annotext", "src/com/a/AConverter.java", "FALSE", "20", "java.lang.Override", "Override",
                        "JAVA_LANG", "METHOD", "com.a.AConverter"),
                List.of("mws", "web/addonsrc/x/C.java", "TRUE", "5", "WsDTOMapping", "WsDTOMapping", "UNRESOLVED", "TYPE",
                        "com.x.C")));
        write(ann.resolve("summary.csv"), List.of(List.of("metric", "value"), List.of("complete", "true")));
        List<String> importHeader = List.of("extension", "relative_path", "generated_source", "line", "import", "kind",
                "imported_type", "simple_name");
        write(ann.resolve("imports.csv"), List.of(importHeader,
                List.of("importext", "src/com/i/IController.java", "FALSE", "3",
                        "de.hybris.platform.commercewebservicescommons.dto.product.ProductWsDTO", "SINGLE_TYPE",
                        "de.hybris.platform.commercewebservicescommons.dto.product.ProductWsDTO", "ProductWsDTO"),
                List.of("importext", "src/com/i/IHelper.java", "FALSE", "4", "com.i.dto.CartWsDTO", "SINGLE_TYPE",
                        "com.i.dto.CartWsDTO", "CartWsDTO"),
                List.of("importext", "src/com/i/IHelper.java", "FALSE", "5", "java.util.List", "SINGLE_TYPE",
                        "java.util.List", "List"),
                List.of("importext", "src/com/i/IHelper.java", "FALSE", "6", "com.i.dto.*", "TYPE_ON_DEMAND", "", ""),
                List.of("mfacade", "src/F.java", "FALSE", "3", "com.x.WsDTO", "SINGLE_TYPE", "com.x.WsDTO", "WsDTO"),
                List.of("mws", "web/addonsrc/x/C.java", "TRUE", "3", "com.x.OrderWsDTO", "SINGLE_TYPE", "com.x.OrderWsDTO",
                        "OrderWsDTO")));
        // data-bean-xml-analyzer
        Path dbReports = root.resolve("data-bean-xml-analyzer/reports");
        Path db = dbReports.resolve("20261216_130000_5");
        String product = "de.hybris.platform.commercewebservicescommons.dto.product.ProductWsDTO";
        write(db.resolve("data-beans.csv"), List.of(
                List.of("extension", "relative_path", "generated_source", "line", "kind", "raw_class", "simple_name",
                        "other_extensions"),
                List.of("commercewebservicescommons", "resources/commercewebservicescommons-beans.xml", "FALSE", "10",
                        "bean", product, "ProductWsDTO", "beanxmlext"),
                List.of("beanxmlext", "resources/beanxmlext-beans.xml", "FALSE", "5", "bean", "com.b.dto.MyWsDTO",
                        "MyWsDTO", ""),
                List.of("beanxmlext", "resources/beanxmlext-beans.xml", "FALSE", "9", "bean", product, "ProductWsDTO",
                        "commercewebservicescommons"),
                List.of("beanxmlext", "resources/beanxmlext-beans.xml", "FALSE", "12", "enum", "com.b.StatusWsDTO",
                        "StatusWsDTO", ""),
                List.of("mfacade", "resources/mfacade-beans.xml", "FALSE", "3", "bean", "com.m.WsDTO", "WsDTO", ""),
                List.of("mfacade", "resources/mfacade-beans.xml", "FALSE", "4", "bean", "com.m.FacadeData", "FacadeData", ""),
                List.of("mws", "web/addonsrc/x/x-beans.xml", "TRUE", "3", "bean", "com.x.CopyWsDTO", "CopyWsDTO", "")));
        write(db.resolve("summary.csv"), List.of(List.of("metric", "value"), List.of("complete", "true")));

        Path out = root.resolve("out");
        OccClassifier.Result r = OccClassifier.run(new OccClassifier.Options(extensionReports,
                root.resolve("extension-resource-analyzer/reports"), anc.getParent(), beans, annReports, dbReports, Set.of(),
                false, out));
        check(r.extensionCsv().getParent().getFileName().toString().equals("20261216_100000_2"), "latest extension report");
        check(r.warnings().isEmpty(), "no warnings: " + r.warnings());
        Map<String, OccClassifier.Classified> by = r.extensions().stream()
                .collect(Collectors.toMap(OccClassifier.Classified::name, c -> c));
        label(by, "commercewebservices", "OCC_OFFICIAL");
        label(by, "commercewebservicescommons", "OCC_OFFICIAL");
        label(by, "mocc", "OCC_STRUCTURE");
        check(by.get("mocc").reasonCodes().containsAll(List.of("OCC_EXTENSION_STRUCTURE", "REQUIRES_OCC_MODULE")),
                "mocc reasons: " + by.get("mocc").reasonCodes());
        label(by, "brokenocc", "OCC_RELATED");
        check(by.get("brokenocc").reasonCodes().equals(List.of("NAME_ENDS_WITH_OCC")), "brokenocc reason");
        label(by, "myoccaddon", "OCC_STRUCTURE");
        check(by.get("myoccaddon").reasonCodes().contains("OCC_ADDON_INSTALLED"), "addon installed in commercewebservices");
        label(by, "storeaddon", "NOT_OCC");
        label(by, "mstorefront", "NOT_OCC");
        label(by, "mhelper", "OCC_RELATED");
        check(by.get("mhelper").reasonCodes().equals(List.of("REQUIRED_ONLY_BY_OCC")), "mhelper only by OCC");
        label(by, "mfacade", "NOT_OCC");
        check(by.get("mfacade").occDependents().equals(List.of("mocc")) && by.get("mfacade").dependents().size() == 2,
                "mfacade dependents");
        label(by, "mws", "OCC_RELATED");
        check(by.get("mws").reasonCodes().equals(List.of("CONTAINS_OCC_ADDON_COPY")), "mws copy (generated mapper skipped): "
                + by.get("mws").reasonCodes());
        label(by, "wsaddon", "NOT_OCC");
        label(by, "springonly", "OCC_RELATED");
        check(by.get("springonly").reasonCodes().equals(List.of("OCC_SPRING_FILE")), "springonly");
        label(by, "mapperext", "OCC_RELATED");
        check(by.get("mapperext").reasonCodes().equals(List.of("ABSTRACT_CUSTOM_MAPPER")), "mapper");
        label(by, "beanext", "OCC_RELATED");
        check(by.get("beanext").reasonCodes().equals(List.of("FIELD_MAPPER_BEAN")), "field mapper bean");
        List<OccClassifier.Evidence> beanEv = by.get("beanext").evidence();
        check(beanEv.size() == 2 && beanEv.get(0).detail().contains("context CORE (WINNER): parent chain fieldMapper")
                && beanEv.get(1).detail().startsWith("not loaded") && beanEv.get(1).path().equals("/x/beanext-unloaded.xml"),
                "direct parent, loaded and not loaded: " + beanEv);
        label(by, "chainext", "OCC_RELATED");
        List<OccClassifier.Evidence> chainEv = by.get("chainext").evidence();
        check(chainEv.size() == 1 && chainEv.get(0).detail().contains("context CORE (ANONYMOUS): parent chain baseMapping > fieldMapper")
                && chainEv.get(0).path().equals("/x/chainext-spring.xml"),
                "indirect parent only in the context where baseMapping reaches fieldMapper: " + chainEv);
        label(by, "dtoext", "OCC_RELATED");
        check(by.get("dtoext").reasonCodes().equals(List.of("WSDTO_CLASS_NAME")), "wsdto");
        label(by, "annotext", "OCC_RELATED");
        check(by.get("annotext").reasonCodes().equals(List.of("WSDTO_MAPPING_ANNOTATION")), "WsDTOMapping: "
                + by.get("annotext").reasonCodes());
        check(by.get("annotext").evidence().get(0).path().equals("src/com/a/AConverter.java:12"), "annotation path");
        label(by, "importext", "OCC_RELATED");
        List<OccClassifier.Evidence> importEv = by.get("importext").evidence();
        check(importEv.size() == 1 && importEv.get(0).reasonCode().equals("WSDTO_IMPORT")
                && importEv.get(0).detail().startsWith("2 import(s)") && importEv.get(0).detail().contains("CartWsDTO")
                && importEv.get(0).path().equals("src/com/i/IController.java:3"), "WsDTO import: " + importEv);
        label(by, "beanxmlext", "OCC_RELATED");
        List<OccClassifier.Evidence> beanXmlEv = by.get("beanxmlext").evidence();
        check(beanXmlEv.size() == 1 && beanXmlEv.get(0).reasonCode().equals("WSDTO_BEAN_DEFINITION")
                && beanXmlEv.get(0).detail().startsWith("2 *WsDTO bean definition(s)")
                && beanXmlEv.get(0).detail().contains("com.b.dto.MyWsDTO (only here)")
                && beanXmlEv.get(0).detail().contains(product + " (also defined in commercewebservicescommons)")
                && beanXmlEv.get(0).path().equals("resources/beanxmlext-beans.xml:5"), "WsDTO bean: " + beanXmlEv);
        label(by, "notscanned", "UNDETERMINED");
        check(by.get("notscanned").resourceStatus().equals("NOT_ACTIVE"), "resource status");
        label(by, "emptyext", "NOT_OCC");
        check(!r.complete() && r.inputsComplete(), "UNDETERMINED makes the run incomplete");
        check(r.extensions().get(0).name().equals("commercewebservices"), "activation order");

        for (String f : ReportWriter.FILES) check(Files.isRegularFile(r.reportDir().resolve(f)), f + " written");
        List<Map<String, String>> rows = Csv.read(r.reportDir().resolve("occ-extensions.csv"), "extension", "occ_label",
                "official_source", "dependents", "occ_dependents", "resource_report_status");
        check(rows.size() == extensions.length, "one row per extension");
        Map<String, String> cws = rows.get(0);
        check(cws.get("official_source").startsWith("https://help.sap.com/") && cws.get("occ_label").equals("OCC_OFFICIAL"),
                "official source column");
        List<Map<String, String>> ev = Csv.read(r.reportDir().resolve("occ-evidence.csv"), "extension", "reason_code",
                "path_or_source");
        check(ev.stream().anyMatch(m -> m.get("extension").equals("mocc")
                && m.get("path_or_source").equals("resources/occ/v2/mocc/web/spring/mocc-web-spring.xml")), "evidence path");
        String summary = Files.readString(r.reportDir().resolve("summary.csv"), StandardCharsets.UTF_8);
        check(summary.contains("\"label_OCC_RELATED\",\"11\"") && summary.contains("\"label_UNDETERMINED\",\"1\""),
                "summary counts: " + summary);

        // --occ-web-extension: an AddOn required by the project's web service extension becomes OCC_STRUCTURE.
        r = OccClassifier.run(new OccClassifier.Options(extensionReports, res, anc, beans, ann, db, Set.of("mws"), true, out));
        by = r.extensions().stream().collect(Collectors.toMap(OccClassifier.Classified::name, c -> c));
        label(by, "wsaddon", "OCC_STRUCTURE");
        check(!by.containsKey("notscanned") && r.complete(), "only active: notscanned left out, complete");
        label(by, "mapperext", "OCC_RELATED");

        // Warnings: accelerator-only resource report and another extension-analyzer result.
        write(res.resolve("summary.csv"), List.of(List.of("metric", "value"), List.of("scan_complete", "false"),
                List.of("extensions_csv", oldExt.resolve("extensions.csv").toString()),
                List.of("accelerator_resource_only", "true")));
        r = OccClassifier.run(new OccClassifier.Options(ext, res.resolve("resource-files.csv"), anc, beans, ann, db, Set.of(), true,
                out));
        check(r.warnings().size() == 3 && !r.inputsComplete(), "warnings: " + r.warnings());

        // Incomplete annotation report.
        write(ann.resolve("summary.csv"), List.of(List.of("metric", "value"), List.of("complete", "false")));
        r = OccClassifier.run(new OccClassifier.Options(ext, res.resolve("resource-files.csv"), anc, beans,
                ann.resolve("annotation-usages.csv"), db, Set.of(), true, out));
        check(r.warnings().stream().anyMatch(w -> w.contains("java-file-detail-analyzer")), "annotation warning: "
                + r.warnings());

        // spring-bean-final-references.csv is required next to spring-beans.csv.
        Path lonely = root.resolve("lonely/spring-beans.csv");
        write(lonely, List.of(List.of("declaration_key", "owner_extension", "declared_parent", "source_xml")));
        try {
            OccClassifier.run(new OccClassifier.Options(ext, res, anc, lonely, ann, db, Set.of(), false, out));
            check(false, "missing final references must fail");
        } catch (IOException expected) {
            check(expected.getMessage().contains("spring-bean-final-references.csv not found"), "final references message");
        }

        // imports.csv is required next to annotation-usages.csv.
        Path noImports = root.resolve("noimports/annotation-usages.csv");
        write(noImports, List.of(annHeader));
        try {
            OccClassifier.run(new OccClassifier.Options(ext, res, anc, beans, noImports, db, Set.of(), false, out));
            check(false, "missing imports.csv must fail");
        } catch (IOException expected) {
            check(expected.getMessage().contains("imports.csv not found"), "imports message");
        }

        // data-bean-xml-analyzer: required, and complete=false is warned.
        try {
            OccClassifier.run(new OccClassifier.Options(ext, res, anc, beans, ann, null, Set.of(), false, out));
            check(false, "data bean report must be required");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains("--data-bean-report"), "data bean required message");
        }
        write(db.resolve("summary.csv"), List.of(List.of("metric", "value"), List.of("complete", "false")));
        r = OccClassifier.run(new OccClassifier.Options(ext, res, anc, beans, ann, db, Set.of(), true, out));
        check(r.warnings().stream().anyMatch(w -> w.contains("data-bean-xml-analyzer")), "data bean warning: " + r.warnings());

        // Missing report.
        try {
            OccClassifier.run(new OccClassifier.Options(root.resolve("none"), res, anc, beans, ann, db, Set.of(), false, out));
            check(false, "missing report must fail");
        } catch (IOException expected) {
            check(expected.getMessage().contains("extension-activation.csv not found"), "missing message");
        }
        try {
            OccClassifier.run(new OccClassifier.Options(ext, res, root.resolve("none"), beans, ann, db, Set.of(), false, out));
            check(false, "missing ancestor report must fail");
        } catch (IOException expected) {
            check(expected.getMessage().contains("java-ancestors.csv not found"), "missing ancestor message");
        }
        try {
            OccClassifier.run(new OccClassifier.Options(ext, res, anc, beans, null, db, Set.of(), false, out));
            check(false, "annotation report must be required");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains("--annotation-report"), "required message");
        }
        System.out.println("PASS: latest report, OCC_OFFICIAL/OCC_STRUCTURE (extension, AddOn)/OCC_RELATED (name, spring"
                + " file, dependency, addon copy, mapper, field mapper (direct, indirect per context, not loaded), WsDTOMapping, WsDTO name, import and beans.xml)/NOT_OCC/UNDETERMINED, only-active,"
                + " extra OCC web extension, warnings, CSV output. Fixtures: " + root);
    }

    private static void csvReader() throws IOException {
        Path f = Files.createTempFile("csv-", ".csv");
        Files.writeString(f, "﻿\"a\",\"b\"\r\n\"x,1\",\"he said \"\"hi\"\"\"\r\n\r\n\"multi\nline\",\"\"\r\n",
                StandardCharsets.UTF_8);
        List<Map<String, String>> rows = Csv.read(f, "a", "b");
        check(rows.size() == 2 && rows.get(0).get("a").equals("x,1") && rows.get(0).get("b").equals("he said \"hi\"")
                && rows.get(1).get("a").equals("multi\nline") && rows.get(1).get("b").isEmpty(), "csv reader: " + rows);
        Files.delete(f);
    }

    private static void file(List<List<String>> rows, String ext, String rel, String generated) {
        rows.add(List.of(ext, rel, rel.substring(rel.lastIndexOf('/') + 1), generated));
    }

    private static void label(Map<String, OccClassifier.Classified> by, String name, String label) {
        check(by.containsKey(name) && by.get(name).label().equals(label),
                name + " expected " + label + " but " + (by.containsKey(name) ? by.get(name).label() + " "
                        + by.get(name).reasonCodes() : "missing"));
    }

    private static void write(Path file, List<List<String>> rows) throws IOException {
        Files.createDirectories(file.getParent());
        StringBuilder sb = new StringBuilder("﻿");
        for (List<String> row : rows) {
            for (int i = 0; i < row.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append('"').append(row.get(i).replace("\"", "\"\"")).append('"');
            }
            sb.append("\r\n");
        }
        Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
