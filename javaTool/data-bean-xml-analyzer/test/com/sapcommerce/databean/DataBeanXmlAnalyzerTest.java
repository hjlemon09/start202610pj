package com.sapcommerce.databean;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Plain-Java test (no JUnit): writes fake *-beans.xml files and a fake extension-resource-analyzer result. */
public final class DataBeanXmlAnalyzerTest {
    private DataBeanXmlAnalyzerTest() {
    }

    private static final String SHOP_OCC = """
            <?xml version="1.0" encoding="ISO-8859-1"?>
            <!-- \u00e9 comment: <bean class="com.shop.NotABean"/> -->
            <beans xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                   xsi:noNamespaceSchemaLocation="beans.xsd">
                <bean class="com.shop.dto.MyWsDTO">
                    <description>Response   of
                        my endpoint</description>
                    <hints><hint name="wsRelated"/></hints>
                    <property name="code" type="String">
                        <description>not the bean description</description>
                    </property>
                    <property name="price" type="java.math.BigDecimal"/>
                </bean>
                <bean class="de.hybris.platform.commercewebservicescommons.dto.product.ProductWsDTO">
                    <property name="shopFlag" type="Boolean"/>
                </bean>
                <bean class="com.shop.events.OrderEvent" type="event" extends="de.hybris.platform.servicelayer.event.events.AbstractEvent"/>
                <enum class="com.shop.enums.Color">
                    <value>RED</value>
                    <value> GREEN </value>
                </enum>
                <bean class="com.shop.data.Page&lt;T&gt;" template="resources/page.vm" abstract="true" deprecated="since 2211"/>
            </beans>
            """;

    private static final String COMMONS = """
            <beans xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xsi:noNamespaceSchemaLocation="beans.xsd">
              <bean class="de.hybris.platform.commercewebservicescommons.dto.product.ProductWsDTO">
                <property name="code" type="String"/>
                <property name="name" type="String"/>
              </bean>
            </beans>
            """;

    private static final String SPRING_NAMESPACE = """
            <beans xmlns="http://www.springframework.org/schema/beans">
              <bean id="x" class="com.shop.X"/>
            </beans>
            """;

    /** Old style Spring file: its DTD must not be fetched. */
    private static final String SPRING_DTD = """
            <?xml version="1.0"?>
            <!DOCTYPE beans PUBLIC "-//SPRING//DTD BEAN//EN" "http://www.springframework.org/dtd/spring-beans.dtd">
            <beans><bean id="y" class="com.shop.Y"/></beans>
            """;

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("data-bean-xml-test-");
        Path src = root.resolve("src");
        Map<String, String> files = new LinkedHashMap<>();
        files.put("shopocc|resources/shopocc-beans.xml", SHOP_OCC);
        files.put("commons|resources/commons-beans.xml", COMMONS);
        files.put("shopcore|resources/shopcore-spring-beans.xml", SPRING_NAMESPACE);
        files.put("shopcore|resources/legacy-beans.xml", SPRING_DTD);
        files.put("shopcore|resources/broken-beans.xml", "<beans><bean class=\"a.B\"></beans>");
        files.put("shopcore|testsrc/test-beans.xml", COMMONS);
        files.put("shopcore|resources/shopcore-items.xml", "<items/>");
        List<List<String>> rows = new ArrayList<>();
        for (Map.Entry<String, String> e : files.entrySet()) {
            String[] k = e.getKey().split("\\|");
            Path file = src.resolve(k[0]).resolve(k[1]);
            Files.createDirectories(file.getParent());
            Files.write(file, e.getValue().getBytes(e.getValue().contains("ISO-8859-1") ? StandardCharsets.ISO_8859_1
                    : StandardCharsets.UTF_8));
            rows.add(List.of(k[0], k[1], file.toString()));
        }
        rows.add(List.of("shopcore", "resources/missing-beans.xml", src.resolve("shopcore/resources/missing-beans.xml").toString()));

        Path reports = root.resolve("resource-reports");
        report(reports.resolve("20261201_090000_1"), "true", List.of(List.of("old", "resources/old-beans.xml", "C:/nowhere")));
        Path latest = reports.resolve("20261202_090000_2");
        report(latest, "true", rows);
        Path out = root.resolve("out");

        DataBeanXmlAnalyzer.Result r = DataBeanXmlAnalyzer.run(new DataBeanXmlAnalyzer.Options(reports,
                List.of("shopocc", "commons", "shopcore", "nothere"), Set.of("TESTSRC"), out));
        check(r.resourceFilesCsv().equals(latest.resolve("resource-files.csv").toAbsolutePath().normalize()), "latest report");
        Map<String, String> status = r.targets().stream().collect(Collectors.toMap(DataBeanXmlAnalyzer.Target::name,
                DataBeanXmlAnalyzer.Target::status));
        check(status.equals(Map.of("shopocc", "FOUND", "commons", "FOUND", "shopcore", "FOUND", "nothere", "NOT_IN_REPORT")),
                "targets: " + status);
        check(!r.complete(), "missing target, missing and broken files make the run incomplete");

        Map<String, Map<String, String>> xml = byKey(Csv.read(r.reportDir().resolve("bean-xml-files.csv"), "relative_path",
                "status", "bean_count", "event_count", "enum_count", "message"), "relative_path");
        check(xml.size() == 6, "*beans.xml files without testsrc and items.xml: " + xml.keySet());
        check(xml.get("resources/shopocc-beans.xml").get("status").equals("DATA_BEAN_XML")
                && xml.get("resources/shopocc-beans.xml").get("bean_count").equals("3")
                && xml.get("resources/shopocc-beans.xml").get("event_count").equals("1")
                && xml.get("resources/shopocc-beans.xml").get("enum_count").equals("1"), "counts: " + xml.get("resources/shopocc-beans.xml"));
        check(xml.get("resources/shopcore-spring-beans.xml").get("status").equals("NOT_DATA_BEAN_XML")
                && xml.get("resources/shopcore-spring-beans.xml").get("message").contains("namespace"), "Spring namespace file");
        check(xml.get("resources/legacy-beans.xml").get("status").equals("NOT_DATA_BEAN_XML")
                && xml.get("resources/legacy-beans.xml").get("message").contains("DOCTYPE"), "Spring DTD file");
        check(xml.get("resources/broken-beans.xml").get("status").equals("PARSE_ERROR"), "malformed");
        check(xml.get("resources/missing-beans.xml").get("status").equals("NOT_FOUND"), "missing");

        List<Map<String, String>> beans = Csv.read(r.reportDir().resolve("data-beans.csv"), "extension", "line", "kind",
                "class", "raw_class", "simple_name", "extends", "template", "abstract", "deprecated", "member_count",
                "members", "other_extensions", "description");
        List<String> shop = beans.stream().filter(m -> m.get("extension").equals("shopocc"))
                .map(m -> m.get("line") + ":" + m.get("kind") + ":" + m.get("simple_name") + ":" + m.get("members")).toList();
        check(shop.equals(List.of("5:bean:MyWsDTO:code;price", "14:bean:ProductWsDTO:shopFlag", "17:event:OrderEvent:",
                "18:enum:Color:RED;GREEN", "22:bean:Page:")), "definitions: " + shop);
        Map<String, Map<String, String>> byClass = byKey(beans.stream().filter(m -> m.get("extension").equals("shopocc")).toList(),
                "simple_name");
        check(byClass.get("MyWsDTO").get("description").equals("Response of my endpoint"), "description: "
                + byClass.get("MyWsDTO").get("description"));
        check(byClass.get("ProductWsDTO").get("other_extensions").equals("commons")
                && byClass.get("MyWsDTO").get("other_extensions").isEmpty(), "merged definitions");
        check(byClass.get("OrderEvent").get("extends").equals("de.hybris.platform.servicelayer.event.events.AbstractEvent"),
                "extends");
        Map<String, String> page = byClass.get("Page");
        check(page.get("class").equals("com.shop.data.Page<T>") && page.get("raw_class").equals("com.shop.data.Page")
                && page.get("template").equals("resources/page.vm") && page.get("abstract").equals("true")
                && page.get("deprecated").equals("since 2211"), "generic class and attributes: " + page);
        check(beans.stream().noneMatch(m -> m.get("simple_name").equals("NotABean") || m.get("simple_name").equals("X")
                || m.get("simple_name").equals("Y")), "comments and Spring beans are not data beans");

        Map<String, Map<String, String>> classes = byKey(Csv.read(r.reportDir().resolve("data-bean-classes.csv"), "raw_class",
                "extension_count", "extensions", "member_count"), "raw_class");
        Map<String, String> product = classes.get("de.hybris.platform.commercewebservicescommons.dto.product.ProductWsDTO");
        check(product.get("extension_count").equals("2") && product.get("extensions").equals("commons;shopocc")
                && product.get("member_count").equals("3"), "merged class: " + product);

        Map<String, Map<String, String>> targets = byKey(Csv.read(r.reportDir().resolve("targets.csv"), "extension",
                "beans_xml_files", "excluded_beans_xml_files", "data_bean_xml_files", "failed_files", "bean"), "extension");
        Map<String, String> core = targets.get("shopcore");
        check(core.get("beans_xml_files").equals("4") && core.get("excluded_beans_xml_files").equals("1")
                && core.get("data_bean_xml_files").equals("0") && core.get("failed_files").equals("2"), "shopcore: " + core);
        Map<String, String> summary = Csv.read(r.reportDir().resolve("summary.csv"), "metric", "value").stream()
                .filter(m -> !m.get("metric").equals("warning"))
                .collect(Collectors.toMap(m -> m.get("metric"), m -> m.get("value")));
        check(summary.get("complete").equals("false") && summary.get("definitions_bean").equals("4")
                && summary.get("classes_defined_in_several_extensions").equals("1"), "summary: " + summary);
        String raw = Files.readString(r.reportDir().resolve("data-beans.csv"), StandardCharsets.UTF_8);
        check(raw.startsWith("\uFEFF\"extension\"") && raw.contains("\r\n"), "CSV format");

        // All extensions, nothing missing: complete.
        Path clean = root.resolve("clean");
        report(clean, "true", List.of(rows.get(0), rows.get(1)));
        check(DataBeanXmlAnalyzer.run(new DataBeanXmlAnalyzer.Options(clean, List.of(), Set.of(), out)).complete(), "complete run");
        report(clean, "false", List.of(rows.get(0)));
        check(!DataBeanXmlAnalyzer.run(new DataBeanXmlAnalyzer.Options(clean, List.of(), Set.of(), out)).complete(),
                "scan_complete=false makes the run incomplete");
        try {
            DataBeanXmlAnalyzer.run(new DataBeanXmlAnalyzer.Options(root.resolve("none"), List.of(), Set.of(), out));
            check(false, "missing report must fail");
        } catch (java.io.IOException expected) {
            // expected
        }
        System.out.println("PASS: data bean files (bean, event, enum, generic class, attributes, description, ISO-8859-1),"
                + " Spring namespace/DTD files told apart without fetching the DTD, malformed and missing files, excluded"
                + " folder, merged definitions across extensions, targets, latest report, summary, CSV format. Fixtures: " + root);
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

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
