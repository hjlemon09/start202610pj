package com.sapcommerce.occ;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Classifies every extension as OCC or not, only from reports of other tools (no SAP folder is read):
 * <ul>
 * <li>extension-analyzer: extension-activation.csv (extensions, selection), dependencies.csv (requires-extension)</li>
 * <li>extension-resource-analyzer: resource-files.csv (file paths), target-extensions.csv (which were scanned)</li>
 * <li>java-ancestor-analyzer: java-ancestors.csv (classes extending AbstractCustomMapper)</li>
 * <li>spring-bean-analyzer-from-xml: spring-beans.csv and spring-bean-final-references.csv (beans whose parent chain
 * reaches fieldMapper, per context)</li>
 * <li>java-file-detail-analyzer: annotation-usages.csv (uses of @WsDTOMapping), imports.csv (imports of *WsDTO types)</li>
 * <li>data-bean-xml-analyzer: data-beans.csv (*WsDTO beans defined in *-beans.xml)</li>
 * </ul>
 * Rules: migration/occ_api/occ-resource-identification.md.
 */
public final class OccClassifier {

    /** Labels, strongest first. */
    public static final String OCC_OFFICIAL = "OCC_OFFICIAL";
    public static final String OCC_STRUCTURE = "OCC_STRUCTURE";
    public static final String OCC_RELATED = "OCC_RELATED";
    public static final String NOT_OCC = "NOT_OCC";
    public static final String UNDETERMINED = "UNDETERMINED";

    /** OCC modules whose dependency is a clue (3.3 of the rule document). */
    public static final Set<String> OCC_MODULES = Set.of("commercewebservices", "commercewebservicescommons");
    /** OCC web service extensions that OCC AddOns are installed into, always used. */
    public static final Set<String> DEFAULT_OCC_WEB_EXTENSIONS = Set.of("commercewebservices", "ycommercewebservices");
    /** Fully qualified name of the web services custom mapper base class. */
    static final String ABSTRACT_CUSTOM_MAPPER = "de.hybris.platform.webservicescommons.mapping.mappers.AbstractCustomMapper";
    /** Spring parent bean names of field mappings (fieldMapper is the alias of defaultFieldMapper). */
    static final Set<String> FIELD_MAPPER_PARENTS = Set.of("fieldMapper", "defaultFieldMapper");
    /** Simple name of the web services mapping annotation (its package is not checked). */
    static final String WSDTO_MAPPING = "WsDTOMapping";
    /** Name suffix of OCC response DTO classes (naming clue). */
    static final String WSDTO_SUFFIX = "WsDTO";
    private static final Set<String> SELECTED = Set.of("EXPLICIT", "AUTOLOAD", "PLATFORM", "DEPENDENCY");
    private static final Pattern OCC_SPRING = Pattern.compile("^resources/occ/v2/([^/]+)/web/spring/([^/]+-web-spring\\.xml)$");
    private static final Pattern ADDON_COPY = Pattern.compile("^web/addonsrc/([^/]+)/.+");
    private static final int EXAMPLES = 5;

    /**
     * @param extensionReport  extension-analyzer extension-activation.csv, a result folder, or its reports folder
     * @param resourceReport   extension-resource-analyzer resource-files.csv, a result folder, or its reports folder
     * @param ancestorReport   java-ancestor-analyzer java-ancestors.csv, a result folder, or its reports folder
     * @param springBeanReport spring-bean-analyzer-from-xml spring-beans.csv, a result folder, or its reports folder
     * @param annotationReport java-file-detail-analyzer annotation-usages.csv, a result folder, or its reports folder
     * @param dataBeanReport   data-bean-xml-analyzer data-beans.csv, a result folder, or its reports folder
     * @param occWebExtensions extra OCC web service extensions (copies of ycommercewebservices) besides the defaults
     * @param activeOnly       true: only activated extensions (selection_status EXPLICIT/AUTOLOAD/PLATFORM/DEPENDENCY)
     * @param outRoot          parent folder of the per-run result folder
     */
    public record Options(Path extensionReport, Path resourceReport, Path ancestorReport, Path springBeanReport,
            Path annotationReport, Path dataBeanReport, Set<String> occWebExtensions, boolean activeOnly, Path outRoot) {
    }

    /** One piece of evidence. */
    public record Evidence(String extension, String reasonCode, String detail, String path) {
    }

    /** One classified extension. */
    public record Classified(String name, String label, List<String> reasonCodes, OfficialOccExtensions.Entry official,
            Map<String, String> activation, List<String> dependencies, List<String> dependents, List<String> occDependents,
            String resourceStatus, List<Evidence> evidence) {
    }

    public record Result(Path reportDir, Path extensionCsv, Path dependenciesCsv, Path resourceCsv, Path ancestorCsv,
            Path springBeanCsv, Path annotationCsv, Path importsCsv, Path dataBeanCsv, Options options, Set<String> occWebExtensions, List<Classified> extensions,
            List<String> warnings, boolean inputsComplete) {
        public long count(String label) {
            return extensions.stream().filter(e -> e.label().equals(label)).count();
        }

        /** Inputs complete and nothing UNDETERMINED. */
        public boolean complete() {
            return inputsComplete && count(UNDETERMINED) == 0;
        }
    }

    /** What the resource report says about one extension. */
    static final class Resources {
        final List<String[]> ownOccSpring = new ArrayList<>();   // {dir, path} with dir == extension name
        final List<String[]> otherOccSpring = new ArrayList<>(); // {dir, path} with another dir
        final Set<String> addonCopies = new TreeSet<>();
        final List<String> acceleratorAddonExamples = new ArrayList<>();
        long acceleratorAddonFiles;
        final List<String> wsdtoExamples = new ArrayList<>();
        long wsdtoFiles;
    }

    private OccClassifier() {
    }

    public static Result run(Options options) throws IOException {
        List<String> warnings = new ArrayList<>();
        boolean inputsComplete = true;

        // 1) extension-analyzer
        Path activationCsv = ReportLocator.locate(options.extensionReport(), "extension-activation.csv", "extension-analyzer");
        Path extensionDir = activationCsv.getParent();
        Map<String, String> extensionSummary = ReportLocator.summary(extensionDir);
        if ("false".equalsIgnoreCase(extensionSummary.get("scan_complete"))) {
            warnings.add("extension-analyzer summary.csv: scan_complete=false (some extensioninfo.xml could not be read)");
            inputsComplete = false;
        }
        Map<String, Map<String, String>> activation = new LinkedHashMap<>();
        for (Map<String, String> row : Csv.read(activationCsv, "extension", "selection_status"))
            activation.putIfAbsent(row.get("extension"), row);
        Path dependenciesCsv = extensionDir.resolve("dependencies.csv");
        Map<String, List<String>> dependencies = new TreeMap<>(), dependents = new TreeMap<>();
        for (Map<String, String> row : Csv.read(dependenciesCsv, "source_extension", "dependency_extension")) {
            String source = row.get("source_extension"), target = row.get("dependency_extension");
            dependencies.computeIfAbsent(source, k -> new ArrayList<>()).add(target);
            dependents.computeIfAbsent(target, k -> new ArrayList<>()).add(source);
        }

        // 2) extension-resource-analyzer
        Path resourceCsv = ReportLocator.locate(options.resourceReport(), "resource-files.csv", "extension-resource-analyzer");
        Path resourceDir = resourceCsv.getParent();
        Map<String, String> resourceSummary = ReportLocator.summary(resourceDir);
        if ("false".equalsIgnoreCase(resourceSummary.get("scan_complete"))) {
            warnings.add("extension-resource-analyzer summary.csv: scan_complete=false (some paths could not be read)");
            inputsComplete = false;
        }
        if ("true".equalsIgnoreCase(resourceSummary.get("accelerator_resource_only")))
            warnings.add("extension-resource-analyzer was run with the accelerator-only option: extensions without"
                    + " Accelerator resources have no files in resource-files.csv and become UNDETERMINED."
                    + " Run it without that option.");
        String usedExtensionsCsv = resourceSummary.getOrDefault("extensions_csv", "");
        if (!usedExtensionsCsv.isEmpty() && !Path.of(usedExtensionsCsv).toAbsolutePath().normalize().getParent()
                .equals(extensionDir))
            warnings.add("extension-resource-analyzer used another extension-analyzer result (" + usedExtensionsCsv
                    + ") than this run (" + extensionDir + ")");
        Map<String, String> resourceStatus = new LinkedHashMap<>();
        Path targetsCsv = resourceDir.resolve("target-extensions.csv");
        if (java.nio.file.Files.isRegularFile(targetsCsv)) {
            for (Map<String, String> row : Csv.read(targetsCsv, "extension", "status"))
                resourceStatus.put(row.get("extension"), row.get("status"));
        } else {
            warnings.add("target-extensions.csv not found next to resource-files.csv: extensions with rows count as"
                    + " SCANNED, the others as NOT_IN_RESOURCE_REPORT");
        }
        Map<String, Resources> resources = readResources(resourceCsv, resourceStatus);

        // 3) reports of the OCC-only elements (3-4 of the rule document)
        Path ancestorCsv = ReportLocator.locate(required(options.ancestorReport(), "ancestor"), "java-ancestors.csv",
                "java-ancestor-analyzer");
        Map<String, List<Evidence>> mapperEvidence = new TreeMap<>();
        readAncestors(ancestorCsv, mapperEvidence);
        Path springBeanCsv = ReportLocator.locate(required(options.springBeanReport(), "spring-bean"), "spring-beans.csv",
                "spring-bean-analyzer-from-xml");
        Path finalReferencesCsv = springBeanCsv.resolveSibling("spring-bean-final-references.csv");
        if (!java.nio.file.Files.isRegularFile(finalReferencesCsv))
            throw new IOException("spring-bean-final-references.csv not found next to " + springBeanCsv
                    + ": run spring-bean-analyzer-from-xml again (a version that writes it)");
        Map<String, List<Evidence>> fieldMapperEvidence = new TreeMap<>();
        readSpringBeans(springBeanCsv, finalReferencesCsv, fieldMapperEvidence);
        Path annotationCsv = ReportLocator.locate(required(options.annotationReport(), "annotation"),
                "annotation-usages.csv", "java-file-detail-analyzer");
        if ("false".equalsIgnoreCase(ReportLocator.summary(annotationCsv.getParent()).get("complete")))
            warnings.add("java-file-detail-analyzer summary.csv: complete=false (some .java files could not be read"
                    + " or some extensions were not in its input)");
        Map<String, List<Evidence>> mappingEvidence = new TreeMap<>();
        readAnnotations(annotationCsv, mappingEvidence);
        Path importsCsv = annotationCsv.resolveSibling("imports.csv");
        if (!java.nio.file.Files.isRegularFile(importsCsv))
            throw new IOException("imports.csv not found next to " + annotationCsv
                    + ": run java-file-detail-analyzer again (a version that writes it)");
        Map<String, List<Evidence>> wsdtoImportEvidence = new TreeMap<>();
        readImports(importsCsv, wsdtoImportEvidence);
        Path dataBeanCsv = ReportLocator.locate(required(options.dataBeanReport(), "data-bean"), "data-beans.csv",
                "data-bean-xml-analyzer");
        if ("false".equalsIgnoreCase(ReportLocator.summary(dataBeanCsv.getParent()).get("complete")))
            warnings.add("data-bean-xml-analyzer summary.csv: complete=false (some *-beans.xml could not be read"
                    + " or some extensions were not in its input)");
        Map<String, List<Evidence>> wsdtoBeanEvidence = new TreeMap<>();
        readDataBeans(dataBeanCsv, wsdtoBeanEvidence);

        Set<String> occWeb = new TreeSet<>(DEFAULT_OCC_WEB_EXTENSIONS);
        for (String name : options.occWebExtensions()) if (name != null && !name.isBlank()) occWeb.add(name.trim());

        // 4) First pass: OCC_OFFICIAL and OCC_STRUCTURE (these do not depend on other labels).
        Map<String, List<Evidence>> evidence = new LinkedHashMap<>();
        Map<String, String> strongLabel = new TreeMap<>();
        for (String name : activation.keySet()) {
            List<Evidence> ev = new ArrayList<>();
            evidence.put(name, ev);
            OfficialOccExtensions.Entry official = OfficialOccExtensions.find(name);
            if (official != null)
                ev.add(new Evidence(name, "OFFICIAL_DOCUMENT", official.role(), official.source()));
            Resources r = resources.get(name);
            if (r != null && name.endsWith("occ") && !r.ownOccSpring.isEmpty())
                for (String[] s : r.ownOccSpring)
                    ev.add(new Evidence(name, "OCC_EXTENSION_STRUCTURE",
                            "name ends with 'occ' and has resources/occ/v2/" + name + "/web/spring/*-web-spring.xml", s[1]));
            List<String> installedInto = new ArrayList<>();
            for (String d : dependents.getOrDefault(name, List.of())) if (occWeb.contains(d)) installedInto.add(d);
            if (r != null && !installedInto.isEmpty() && r.acceleratorAddonFiles > 0)
                ev.add(new Evidence(name, "OCC_ADDON_INSTALLED", "AddOn (has acceleratoraddon/) required by OCC web"
                        + " service extension " + String.join(";", installedInto), r.acceleratorAddonExamples.get(0)));
            if (official != null) strongLabel.put(name, OCC_OFFICIAL);
            else if (!ev.isEmpty()) strongLabel.put(name, OCC_STRUCTURE);
        }

        // 5) Second pass: OCC_RELATED clues, then the label.
        List<Classified> out = new ArrayList<>();
        for (Map.Entry<String, Map<String, String>> e : activation.entrySet()) {
            String name = e.getKey();
            Map<String, String> row = e.getValue();
            if (options.activeOnly() && !SELECTED.contains(row.get("selection_status"))) continue;
            List<Evidence> ev = evidence.get(name);
            Resources r = resources.get(name);
            String status = r != null ? "SCANNED" : resourceStatus.getOrDefault(name, "NOT_IN_RESOURCE_REPORT");
            if (r == null && "SCANNED".equals(status)) {
                r = new Resources(); // scanned with no file rows (empty folder)
            }
            boolean hasResources = r != null;
            if (hasResources) {
                if (name.endsWith("occ") && r.ownOccSpring.isEmpty())
                    ev.add(new Evidence(name, "NAME_ENDS_WITH_OCC",
                            "name ends with 'occ' but has no resources/occ/v2/" + name + "/web/spring/*-web-spring.xml", ""));
                if (!name.endsWith("occ"))
                    for (String[] s : r.ownOccSpring)
                        ev.add(new Evidence(name, "OCC_SPRING_FILE",
                                "has resources/occ/v2/" + name + "/web/spring/*-web-spring.xml but the name does not end with 'occ'", s[1]));
                for (String[] s : r.otherOccSpring)
                    ev.add(new Evidence(name, "OCC_SPRING_FILE", "resources/occ/v2/" + s[0] + "/web/spring/*-web-spring.xml"
                            + (s[0].endsWith("occ") ? " (folder ends with 'occ': matches the commercewebservices import pattern)"
                                    : " (folder does not end with 'occ')"), s[1]));
            }
            List<String> deps = dependencies.getOrDefault(name, List.of());
            for (String d : deps)
                if (OCC_MODULES.contains(d))
                    ev.add(new Evidence(name, "REQUIRES_OCC_MODULE", "requires-extension " + d, ""));
            List<String> dependentList = dependents.getOrDefault(name, List.of());
            List<String> occDependents = new ArrayList<>();
            for (String d : dependentList) if (strongLabel.containsKey(d)) occDependents.add(d);
            if (!dependentList.isEmpty() && occDependents.size() == dependentList.size())
                ev.add(new Evidence(name, "REQUIRED_ONLY_BY_OCC", "required only by OCC extensions "
                        + String.join(";", occDependents), ""));
            if (hasResources)
                for (String copy : r.addonCopies)
                    if (strongLabel.containsKey(copy))
                        ev.add(new Evidence(name, "CONTAINS_OCC_ADDON_COPY", "web/addonsrc/" + copy
                                + "/ (build copy of an OCC AddOn: this may be an OCC web service extension)", ""));
            ev.addAll(mappingEvidence.getOrDefault(name, List.of()));
            ev.addAll(mapperEvidence.getOrDefault(name, List.of()));
            ev.addAll(fieldMapperEvidence.getOrDefault(name, List.of()));
            if (hasResources && r.wsdtoFiles > 0)
                ev.add(new Evidence(name, "WSDTO_CLASS_NAME", r.wsdtoFiles + " file(s) named *WsDTO.java (naming clue only),"
                        + " e.g. " + String.join(";", r.wsdtoExamples), ""));
            ev.addAll(wsdtoImportEvidence.getOrDefault(name, List.of()));
            ev.addAll(wsdtoBeanEvidence.getOrDefault(name, List.of()));

            String label = strongLabel.getOrDefault(name, ev.isEmpty() ? (hasResources ? NOT_OCC : UNDETERMINED) : OCC_RELATED);
            List<String> codes = new ArrayList<>(new LinkedHashSet<>(ev.stream().map(Evidence::reasonCode).toList()));
            out.add(new Classified(name, label, codes, OfficialOccExtensions.find(name), row, deps, dependentList,
                    occDependents, status, ev));
        }
        Result result = new Result(ReportWriter.createDirectory(options.outRoot()), activationCsv, dependenciesCsv,
                resourceCsv, ancestorCsv, springBeanCsv, annotationCsv, importsCsv, dataBeanCsv, options, Collections.unmodifiableSet(occWeb), out, warnings,
                inputsComplete);
        ReportWriter.write(result);
        return result;
    }

    private static Path required(Path report, String name) {
        if (report == null) throw new IllegalArgumentException("--" + name + "-report is required");
        return report;
    }

    /** Streams resource-files.csv. Rows of files copied in from another extension are kept as addon copies only. */
    static Map<String, Resources> readResources(Path csv, Map<String, String> status) throws IOException {
        Map<String, Resources> map = new TreeMap<>();
        try (Csv.Reader reader = new Csv.Reader(csv, "extension", "relative_path", "file_name")) {
            Map<String, String> row;
            while ((row = reader.next()) != null) {
                String ext = row.get("extension");
                String st = status.get(ext);
                if (st != null && !"SCANNED".equals(st)) continue;
                Resources r = map.computeIfAbsent(ext, k -> new Resources());
                String rel = row.get("relative_path").replace('\\', '/');
                Matcher copy = ADDON_COPY.matcher(rel);
                if (copy.matches()) {
                    r.addonCopies.add(copy.group(1));
                    continue;
                }
                Matcher m = OCC_SPRING.matcher(rel);
                if (m.matches()) (m.group(1).equals(ext) ? r.ownOccSpring : r.otherOccSpring).add(new String[] {m.group(1), rel});
                if (rel.startsWith("acceleratoraddon/")) {
                    r.acceleratorAddonFiles++;
                    if (r.acceleratorAddonExamples.isEmpty()) r.acceleratorAddonExamples.add(rel);
                }
                String fileName = row.get("file_name");
                if (fileName.endsWith("WsDTO.java")) {
                    r.wsdtoFiles++;
                    if (r.wsdtoExamples.size() < EXAMPLES) r.wsdtoExamples.add(fileName);
                }
            }
        }
        // Scanned extensions without any row still count as scanned.
        for (Map.Entry<String, String> e : status.entrySet())
            if ("SCANNED".equals(e.getValue())) map.computeIfAbsent(e.getKey(), k -> new Resources());
        return map;
    }

    /** Uses of @WsDTOMapping (matched by simple name; copies from another extension are skipped). */
    static void readAnnotations(Path csv, Map<String, List<Evidence>> out) throws IOException {
        try (Csv.Reader reader = new Csv.Reader(csv, "extension", "relative_path", "simple_name", "annotation", "line")) {
            Map<String, String> row;
            while ((row = reader.next()) != null) {
                if ("TRUE".equalsIgnoreCase(row.getOrDefault("generated_source", ""))) continue;
                if (!WSDTO_MAPPING.equals(row.get("simple_name").trim())) continue;
                String ext = row.get("extension");
                if (ext.isEmpty()) continue;
                String type = row.getOrDefault("enclosing_type", "");
                out.computeIfAbsent(ext, k -> new ArrayList<>()).add(new Evidence(ext, "WSDTO_MAPPING_ANNOTATION",
                        "@" + row.get("annotation") + (type.isEmpty() ? "" : " on " + type)
                                + " (web services mapping bean), resolution " + row.getOrDefault("resolution", ""),
                        row.get("relative_path") + ":" + row.get("line")));
            }
        }
    }

    /**
     * Imports of types whose simple name ends with WsDTO (naming clue only, like WSDTO_CLASS_NAME), one evidence per
     * extension. Copies from another extension (generated_source TRUE) are skipped.
     */
    static void readImports(Path csv, Map<String, List<Evidence>> out) throws IOException {
        Map<String, long[]> counts = new TreeMap<>();
        Map<String, Set<String>> types = new TreeMap<>();
        Map<String, String> firstPath = new TreeMap<>();
        try (Csv.Reader reader = new Csv.Reader(csv, "extension", "relative_path", "line", "imported_type", "simple_name")) {
            Map<String, String> row;
            while ((row = reader.next()) != null) {
                if ("TRUE".equalsIgnoreCase(row.getOrDefault("generated_source", ""))) continue;
                String simple = row.get("simple_name").trim();
                String ext = row.get("extension");
                if (ext.isEmpty() || !simple.endsWith(WSDTO_SUFFIX) || simple.length() == WSDTO_SUFFIX.length()) continue;
                counts.computeIfAbsent(ext, k -> new long[1])[0]++;
                Set<String> t = types.computeIfAbsent(ext, k -> new LinkedHashSet<>());
                if (t.size() < EXAMPLES) t.add(row.get("imported_type"));
                firstPath.putIfAbsent(ext, row.get("relative_path") + ":" + row.get("line"));
            }
        }
        for (Map.Entry<String, long[]> e : counts.entrySet()) {
            String ext = e.getKey();
            out.computeIfAbsent(ext, k -> new ArrayList<>()).add(new Evidence(ext, "WSDTO_IMPORT", e.getValue()[0]
                    + " import(s) of *WsDTO types (naming clue only), e.g. " + String.join(";", types.get(ext)),
                    firstPath.get(ext)));
        }
    }

    /**
     * Data beans (bean kind) in *-beans.xml whose simple name ends with WsDTO (naming clue only), one evidence per
     * extension. A class also defined by other extensions is a definition merged into theirs (e.g. properties added
     * to an SAP WsDTO). Copies from another extension (generated_source TRUE) are skipped.
     */
    static void readDataBeans(Path csv, Map<String, List<Evidence>> out) throws IOException {
        Map<String, List<String>> examples = new TreeMap<>();
        Map<String, long[]> counts = new TreeMap<>();
        Map<String, String> firstPath = new TreeMap<>();
        try (Csv.Reader reader = new Csv.Reader(csv, "extension", "relative_path", "line", "kind", "raw_class",
                "simple_name", "other_extensions")) {
            Map<String, String> row;
            while ((row = reader.next()) != null) {
                if ("TRUE".equalsIgnoreCase(row.getOrDefault("generated_source", ""))) continue;
                String simple = row.get("simple_name").trim();
                String ext = row.get("extension");
                if (ext.isEmpty() || !"bean".equals(row.get("kind")) || !simple.endsWith(WSDTO_SUFFIX)
                        || simple.length() == WSDTO_SUFFIX.length()) continue;
                counts.computeIfAbsent(ext, k -> new long[1])[0]++;
                List<String> ex = examples.computeIfAbsent(ext, k -> new ArrayList<>());
                String others = row.get("other_extensions");
                if (ex.size() < EXAMPLES)
                    ex.add(row.get("raw_class") + (others.isEmpty() ? " (only here)" : " (also defined in " + others + ")"));
                firstPath.putIfAbsent(ext, row.get("relative_path") + ":" + row.get("line"));
            }
        }
        for (Map.Entry<String, long[]> e : counts.entrySet()) {
            String ext = e.getKey();
            out.computeIfAbsent(ext, k -> new ArrayList<>()).add(new Evidence(ext, "WSDTO_BEAN_DEFINITION", e.getValue()[0]
                    + " *WsDTO bean definition(s) in *-beans.xml (naming clue only), e.g. " + String.join("; ", examples.get(ext)),
                    firstPath.get(ext)));
        }
    }

    /** Classes whose extends chain reaches AbstractCustomMapper (copies from another extension are skipped). */
    static void readAncestors(Path csv, Map<String, List<Evidence>> out) throws IOException {
        try (Csv.Reader reader = new Csv.Reader(csv, "extension", "relative_path", "fqn", "chain")) {
            Map<String, String> row;
            while ((row = reader.next()) != null) {
                if ("TRUE".equalsIgnoreCase(row.getOrDefault("generated_source", ""))) continue;
                String[] chain = row.get("chain").split(" > ");
                for (int i = 1; i < chain.length; i++) {
                    String t = chain[i].trim();
                    if (t.equals(ABSTRACT_CUSTOM_MAPPER) || t.equals("AbstractCustomMapper")) {
                        String ext = row.get("extension");
                        out.computeIfAbsent(ext, k -> new ArrayList<>()).add(new Evidence(ext, "ABSTRACT_CUSTOM_MAPPER",
                                row.get("fqn") + " extends AbstractCustomMapper (web services mapper)", row.get("relative_path")));
                        break;
                    }
                }
            }
        }
    }

    /** One parent reference of spring-bean-final-references.csv. */
    private record ParentRef(String context, String ownerKey, String ownerStatus, String target, String status,
            String resolvedName, String resolvedContext, String resolvedKey) {
    }

    /**
     * Beans whose parent chain reaches fieldMapper (web services field mapping). The chain is followed per context
     * the way Spring looks it up (aliases, parent context), from spring-bean-final-references.csv. Beans not loaded in
     * any modeled context (e.g. of extensions that are not active) only count when their own parent is fieldMapper.
     */
    static void readSpringBeans(Path beansCsv, Path finalReferencesCsv, Map<String, List<Evidence>> out)
            throws IOException {
        Map<String, String[]> beans = new LinkedHashMap<>(); // declaration_key -> {extension, xml, declared parent}
        try (Csv.Reader reader = new Csv.Reader(beansCsv, "declaration_key", "owner_extension", "declared_parent",
                "source_xml")) {
            Map<String, String> row;
            while ((row = reader.next()) != null)
                beans.put(row.get("declaration_key"), new String[] {row.get("owner_extension"), row.get("source_xml"),
                        row.get("declared_parent").trim()});
        }
        Map<String, ParentRef> parents = new LinkedHashMap<>(); // context + key -> parent reference
        Set<String> loaded = new java.util.HashSet<>();
        try (Csv.Reader reader = new Csv.Reader(finalReferencesCsv, "context", "owner_declaration_key", "owner_status",
                "relation_kind", "target_name", "status", "resolved_name", "resolved_context",
                "resolved_declaration_key")) {
            Map<String, String> row;
            while ((row = reader.next()) != null) {
                loaded.add(row.get("owner_declaration_key"));
                if (!"PARENT_DEFINITION".equals(row.get("relation_kind"))) continue;
                ParentRef ref = new ParentRef(row.get("context"), row.get("owner_declaration_key"), row.get("owner_status"),
                        row.get("target_name").trim(), row.get("status"), row.get("resolved_name"),
                        row.get("resolved_context"), row.get("resolved_declaration_key"));
                parents.putIfAbsent(ref.context() + "\n" + ref.ownerKey(), ref);
            }
        }
        for (ParentRef ref : parents.values()) {
            List<String> chain = fieldMapperChain(ref, parents);
            if (chain == null) continue;
            add(out, beans.get(ref.ownerKey()), "context " + ref.context() + " (" + ref.ownerStatus() + "): parent chain "
                    + String.join(" > ", chain) + " (web services field mapping)");
        }
        for (Map.Entry<String, String[]> e : beans.entrySet()) {
            if (loaded.contains(e.getKey()) || !FIELD_MAPPER_PARENTS.contains(e.getValue()[2])) continue;
            add(out, e.getValue(), "not loaded in any modeled context: parent=\"" + e.getValue()[2]
                    + "\" (web services field mapping)");
        }
    }

    /** Names from the bean's parent up to fieldMapper, or null when the chain does not reach it. */
    private static List<String> fieldMapperChain(ParentRef start, Map<String, ParentRef> parents) {
        List<String> chain = new ArrayList<>();
        Set<String> visited = new java.util.HashSet<>();
        for (ParentRef ref = start; ref != null && visited.add(ref.context() + "\n" + ref.ownerKey()); ) {
            chain.add(ref.target());
            if (FIELD_MAPPER_PARENTS.contains(ref.target()) || FIELD_MAPPER_PARENTS.contains(ref.resolvedName()))
                return chain;
            if (ref.resolvedKey().isEmpty()) return null; // not found, undetermined or dynamic
            ref = parents.get(ref.resolvedContext() + "\n" + ref.resolvedKey());
        }
        return null;
    }

    private static void add(Map<String, List<Evidence>> out, String[] bean, String detail) {
        if (bean == null || bean[0].isEmpty()) return;
        out.computeIfAbsent(bean[0], k -> new ArrayList<>()).add(new Evidence(bean[0], "FIELD_MAPPER_BEAN", detail,
                bean[1]));
    }
}
