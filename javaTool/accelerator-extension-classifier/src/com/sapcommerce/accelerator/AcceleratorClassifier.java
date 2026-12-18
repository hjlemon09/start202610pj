package com.sapcommerce.accelerator;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the extensions that the deprecation of the Accelerator UI (JSP storefront and its AddOns) can affect, without
 * the SAP documents: from the file list of extension-resource-analyzer (resource-files.csv) and the contents of a few
 * of those files (*Controller.java, extensioninfo.xml, *.impex). The OCC classification of occ-extension-classifier
 * (occ-extensions.csv) is used, when given, to leave the controllers of OCC extensions out.
 */
public final class AcceleratorClassifier {

    /** Labels, strongest first. */
    public static final String ACCELERATOR_UI = "ACCELERATOR_UI";
    public static final String FRONTEND_CANDIDATE = "FRONTEND_CANDIDATE";
    public static final String ACCELERATOR_UI_DEPENDENT = "ACCELERATOR_UI_DEPENDENT";
    public static final String NOT_ACCELERATOR_UI = "NOT_ACCELERATOR_UI";
    public static final String UNDETERMINED = "UNDETERMINED";
    public static final List<String> LABELS = List.of(ACCELERATOR_UI, FRONTEND_CANDIDATE, ACCELERATOR_UI_DEPENDENT,
            NOT_ACCELERATOR_UI, UNDETERMINED);

    /** Evidence tiers. */
    public static final String TIER_ACCELERATOR = "ACCELERATOR_SPECIFIC";
    public static final String TIER_FRONTEND = "FRONTEND";
    public static final String TIER_INDIRECT = "INDIRECT";

    /** Reason codes, in the order they are written. */
    public static final String ACCELERATOR_ADDON_STRUCTURE = "ACCELERATOR_ADDON_STRUCTURE";
    public static final String STOREFRONT_ADDON_TARGET = "STOREFRONT_ADDON_TARGET";
    public static final String INSTALLED_AS_ADDON = "INSTALLED_AS_ADDON";
    public static final String ACCELERATOR_UI_FOLDER = "ACCELERATOR_UI_FOLDER";
    public static final String ACCELERATOR_MVC_CONTROLLER = "ACCELERATOR_MVC_CONTROLLER";
    public static final String REQUIRES_ACCELERATOR_UI_BASE = "REQUIRES_ACCELERATOR_UI_BASE";
    public static final String CMS_JSP_TEMPLATE_IMPEX = "CMS_JSP_TEMPLATE_IMPEX";
    public static final String JSP_VIEW_RESOURCE = "JSP_VIEW_RESOURCE";
    public static final String LESS_RESOURCE = "LESS_RESOURCE";
    public static final String STATIC_WEB_RESOURCE = "STATIC_WEB_RESOURCE";
    public static final String MVC_CONTROLLER = "MVC_CONTROLLER";
    public static final String DEPENDS_ON_ACCELERATOR_UI = "DEPENDS_ON_ACCELERATOR_UI";
    static final Map<String, String> TIERS = new LinkedHashMap<>();

    static {
        for (String c : List.of(ACCELERATOR_ADDON_STRUCTURE, STOREFRONT_ADDON_TARGET, INSTALLED_AS_ADDON, ACCELERATOR_UI_FOLDER,
                ACCELERATOR_MVC_CONTROLLER, REQUIRES_ACCELERATOR_UI_BASE, CMS_JSP_TEMPLATE_IMPEX))
            TIERS.put(c, TIER_ACCELERATOR);
        for (String c : List.of(JSP_VIEW_RESOURCE, LESS_RESOURCE, STATIC_WEB_RESOURCE, MVC_CONTROLLER))
            TIERS.put(c, TIER_FRONTEND);
        TIERS.put(DEPENDS_ON_ACCELERATOR_UI, TIER_INDIRECT);
    }

    /** Base extensions of the Accelerator UI: the JSP storefront commons and the AddOn mechanism. */
    public static final Set<String> ACCELERATOR_UI_BASES = Set.of("acceleratorstorefrontcommons", "addonsupport");
    /** occ-extension-classifier labels treated as OCC extensions (their controllers are not evidence). */
    public static final Set<String> OCC_LABELS = Set.of("OCC_OFFICIAL", "OCC_STRUCTURE");
    /** OCC web service extensions known without occ-extensions.csv. */
    static final Set<String> BUILTIN_OCC_NAMES = Set.of("commercewebservices", "commercewebservicescommons",
            "ycommercewebservices", "webservicescommons");
    static final Set<String> JSP_FAMILY = Set.of("jsp", "jspf", "tag", "tld");
    static final Set<String> STATIC_WEB = Set.of("css", "js");
    /** Controller base classes of acceleratorstorefrontcommons and addonsupport (simple names). */
    static final Set<String> ACCELERATOR_BASE_CONTROLLERS = Set.of("AbstractController", "AbstractPageController",
            "AbstractSearchPageController", "AbstractCheckoutController", "AbstractCheckoutStepController",
            "AbstractLoginPageController", "AbstractRegisterPageController", "AbstractCartPageController",
            "AbstractCmsComponentController", "AbstractAcceleratorCMSComponentController", "AbstractAddOnPageController",
            "AbstractAddOnCmsComponentController");
    static final List<String> ACCELERATOR_PACKAGES = List.of("de.hybris.platform.acceleratorstorefrontcommons.",
            "de.hybris.platform.addonsupport.");
    /** Code that only a JSP (view name) controller writes. */
    static final List<String> VIEW_TOKENS = List.of("getViewForPage(", "storeCmsPageInModel(", "ControllerConstants.Views",
            "REDIRECT_PREFIX", "FORWARD_PREFIX", "AddOnControllerConstants", "\"addon:/", "\"pages/", "\"fragments/");
    private static final Pattern CLASS_DECL = Pattern.compile(
            "\\b(class|interface|enum|record)\\s+(\\w+)(?:\\s*<[^{]*?>)?(?:\\s+extends\\s+([\\w.]+))?");
    private static final Pattern IMPORT = Pattern.compile("(?m)^\\s*import\\s+(?:static\\s+)?([\\w.]+(?:\\.\\*)?)\\s*;");
    private static final Pattern PACKAGE = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;");
    private static final Pattern REQUIRES = Pattern.compile("<requires-extension\\b[^>]*?\\bname\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final int EXAMPLES = 3;

    /**
     * @param resourceReport extension-resource-analyzer resource-files.csv, a result folder, or its reports folder
     * @param occReport      occ-extension-classifier occ-extensions.csv, a result folder, or its reports folder;
     *                       null: not used (built-in OCC rule)
     * @param names          extensions to classify; empty: every extension of the resource report
     * @param outRoot        parent folder of the per-run result folder
     */
    public record Options(Path resourceReport, Path occReport, List<String> names, Path outRoot) {
    }

    /** One piece of evidence (one row per extension and reason code). */
    public record Evidence(String extension, String reasonCode, String detail, String path) {
        public String tier() {
            return TIERS.get(reasonCode);
        }
    }

    /** One controller file. type: ACCELERATOR_MVC, MVC or REST. counted: whether it became evidence. */
    public record Controller(String extension, String path, String className, String type, String superClass,
            List<String> acceleratorTies, boolean occExtension, boolean counted) {
    }

    /** One classified extension. */
    public record Classified(String name, String label, List<String> reasonCodes, String occLabel, Map<String, String> info,
            String resourceStatus, long jspFiles, long lessFiles, long staticFiles, long acceleratorControllers,
            long mvcControllers, long restControllers, Set<String> addonCopies, Set<String> copiedInto,
            List<String> requires, List<String> dependents, List<Evidence> evidence) {
    }

    public record Result(Path reportDir, Path resourceCsv, Path occCsv, String occSource, Options options,
            List<Classified> extensions, List<Controller> controllers, List<String> readFailures, List<String> warnings,
            boolean inputsComplete) {
        public long count(String label) {
            return extensions.stream().filter(e -> e.label().equals(label)).count();
        }

        /** Inputs complete, every file read, nothing UNDETERMINED. */
        public boolean complete() {
            return inputsComplete && readFailures.isEmpty() && count(UNDETERMINED) == 0;
        }
    }

    /** What the files of one extension show. */
    static final class Scan {
        final Map<String, String> info = new LinkedHashMap<>();
        long jsp, less, staticWeb, staticExcluded, addonStructure, uiFolder;
        final List<String> jspEx = new ArrayList<>(), lessEx = new ArrayList<>(), staticEx = new ArrayList<>(),
                addonEx = new ArrayList<>(), uiEx = new ArrayList<>();
        final Set<String> jspTypes = new TreeSet<>();
        final Set<String> addonCopies = new TreeSet<>();
        final List<String> addonCopyEx = new ArrayList<>();
        final List<Path> controllers = new ArrayList<>();
        final List<String> controllerPaths = new ArrayList<>();
        final List<Path> impex = new ArrayList<>();
        final List<String> impexPaths = new ArrayList<>();
        Path extensionInfo;
        boolean occSpring;
    }

    private AcceleratorClassifier() {
    }

    public static Result run(Options options) throws IOException {
        List<String> warnings = new ArrayList<>();
        List<String> readFailures = new ArrayList<>();
        boolean inputsComplete = true;

        // 1) extension-resource-analyzer
        Path resourceCsv = ReportLocator.locate(options.resourceReport(), "resource-files.csv", "extension-resource-analyzer");
        Path resourceDir = resourceCsv.getParent();
        Map<String, String> resourceSummary = ReportLocator.summary(resourceDir);
        if ("false".equalsIgnoreCase(resourceSummary.get("scan_complete"))) {
            warnings.add("extension-resource-analyzer summary.csv: scan_complete=false (some folders could not be read)");
            inputsComplete = false;
        }
        boolean acceleratorOnly = "true".equalsIgnoreCase(resourceSummary.get("accelerator_resource_only"));
        if (acceleratorOnly)
            warnings.add("extension-resource-analyzer was run with --accelerator-only: extensions without jsp/css/js files"
                    + " have no file list (NO_ACCELERATOR_RESOURCE) and are UNDETERMINED; run it without that option");

        Set<String> wanted = new LinkedHashSet<>();
        for (String n : options.names()) if (!n.isBlank()) wanted.add(n.trim());

        // Extensions and their status (target-extensions.csv), in its order.
        Map<String, String> status = new LinkedHashMap<>();
        Path targetsCsv = resourceDir.resolve("target-extensions.csv");
        if (Files.isRegularFile(targetsCsv)) {
            for (Map<String, String> row : Csv.read(targetsCsv, "extension", "status"))
                status.putIfAbsent(row.get("extension"), row.get("status"));
        } else {
            warnings.add("target-extensions.csv not found next to " + resourceCsv
                    + ": only extensions with files in resource-files.csv are classified");
        }

        // 2) resource-files.csv (streamed)
        Map<String, Scan> scans = new LinkedHashMap<>();
        Map<String, Set<String>> copiedInto = new TreeMap<>(); // original extension -> extensions that hold its copy
        try (Csv.Reader reader = new Csv.Reader(resourceCsv, "extension", "file_path", "relative_path", "file_name",
                "file_extension")) {
            Map<String, String> row;
            while ((row = reader.next()) != null) {
                String ext = row.get("extension");
                if (ext.isEmpty()) continue;
                Scan s = scans.computeIfAbsent(ext, k -> new Scan());
                if (s.info.isEmpty())
                    for (String c : List.of("extension_relative_dir", "selection_status", "platform_extension", "web_module"))
                        s.info.put(c, row.getOrDefault(c, ""));
                String rel = row.get("relative_path").replace('\\', '/');
                String fileExt = row.get("file_extension").toLowerCase(Locale.ROOT);
                String file = row.get("file_path");
                String original = copyOrigin(rel, row.getOrDefault("generated_source", ""), row.getOrDefault("original_extension", ""));
                if (original != null) {
                    // A build copy of another extension: this extension is a storefront that AddOns were installed into.
                    if (!original.isEmpty()) {
                        s.addonCopies.add(original);
                        copiedInto.computeIfAbsent(original, k -> new TreeSet<>()).add(ext);
                    }
                    if (s.addonCopyEx.size() < EXAMPLES) s.addonCopyEx.add(rel);
                    continue;
                }
                String lower = rel.toLowerCase(Locale.ROOT);
                if (rel.equals("extensioninfo.xml")) s.extensionInfo = Path.of(file);
                if (lower.startsWith("resources/occ/v2/")) s.occSpring = true;
                if (lower.startsWith("acceleratoraddon/web/")) {
                    s.addonStructure++;
                    example(s.addonEx, rel);
                }
                if (lower.startsWith("web/webroot/_ui/") || lower.startsWith("acceleratoraddon/web/webroot/_ui/")) {
                    s.uiFolder++;
                    example(s.uiEx, rel);
                }
                if (JSP_FAMILY.contains(fileExt)) {
                    s.jsp++;
                    s.jspTypes.add(fileExt);
                    example(s.jspEx, rel);
                } else if (fileExt.equals("less")) {
                    s.less++;
                    example(s.lessEx, rel);
                } else if (STATIC_WEB.contains(fileExt)) {
                    if (notStorefrontStatic(lower)) {
                        s.staticExcluded++;
                    } else {
                        s.staticWeb++;
                        example(s.staticEx, rel);
                    }
                } else if (fileExt.equals("java") && row.get("file_name").endsWith("Controller.java") && !testSource(lower)) {
                    s.controllers.add(Path.of(file));
                    s.controllerPaths.add(rel);
                } else if (fileExt.equals("impex") && !testSource(lower)) {
                    s.impex.add(Path.of(file));
                    s.impexPaths.add(rel);
                }
            }
        }
        for (String ext : scans.keySet()) status.putIfAbsent(ext, "IN_RESOURCE_FILES");

        // 3) occ-extension-classifier (optional)
        Map<String, String> occLabels = new LinkedHashMap<>();
        Path occCsv = null;
        String occSource;
        if (options.occReport() == null) {
            occSource = "BUILTIN";
            warnings.add("occ-extensions.csv not used: OCC extensions are recognised by the built-in rule only");
        } else {
            try {
                occCsv = ReportLocator.locate(options.occReport(), "occ-extensions.csv", "occ-extension-classifier");
                for (Map<String, String> row : Csv.read(occCsv, "extension", "occ_label"))
                    occLabels.put(row.get("extension"), row.get("occ_label"));
                occSource = "OCC_EXTENSION_CLASSIFIER";
            } catch (IOException e) {
                occSource = "BUILTIN";
                warnings.add(e.getMessage() + ": OCC extensions are recognised by the built-in rule only");
            }
        }

        // 4) Classify each extension (first pass: everything but DEPENDS_ON_ACCELERATOR_UI)
        List<String> order = new ArrayList<>();
        for (String ext : status.keySet()) if (wanted.isEmpty() || wanted.contains(ext)) order.add(ext);
        for (String w : wanted)
            if (!status.containsKey(w)) {
                order.add(w);
                status.put(w, "NOT_IN_RESOURCE_REPORT");
                warnings.add("'" + w + "' is not in the extension-resource-analyzer result");
            }

        Map<String, List<Evidence>> evidence = new LinkedHashMap<>();
        Map<String, List<String>> requires = new LinkedHashMap<>();
        Map<String, String> occOf = new LinkedHashMap<>();
        Map<String, long[]> controllerCounts = new LinkedHashMap<>();
        List<Controller> controllers = new ArrayList<>();
        // Requirements of every scanned extension (also those not classified) to find dependents.
        Map<String, List<String>> allRequires = new LinkedHashMap<>();
        for (Map.Entry<String, Scan> e : scans.entrySet()) {
            Scan s = e.getValue();
            List<String> req = new ArrayList<>();
            if (s.extensionInfo != null) {
                try {
                    String xml = read(s.extensionInfo).replaceAll("(?s)<!--.*?-->", "");
                    Matcher m = REQUIRES.matcher(xml);
                    while (m.find()) if (!req.contains(m.group(1).trim())) req.add(m.group(1).trim());
                } catch (IOException ex) {
                    readFailures.add(e.getKey() + ": " + s.extensionInfo + ": " + ex.getMessage());
                }
            }
            allRequires.put(e.getKey(), req);
        }

        for (String ext : order) {
            Scan s = scans.get(ext);
            List<Evidence> ev = new ArrayList<>();
            evidence.put(ext, ev);
            requires.put(ext, allRequires.getOrDefault(ext, List.of()));
            String occ = occLabels.get(ext);
            boolean isOcc;
            if (occCsv != null) {
                isOcc = occ != null && OCC_LABELS.contains(occ);
                if (occ == null) occ = "";
            } else {
                isOcc = s != null && builtinOcc(ext, s);
                occ = isOcc ? "BUILTIN_OCC" : "";
            }
            occOf.put(ext, occ);
            long[] counts = new long[3]; // accelerator MVC, MVC, REST
            controllerCounts.put(ext, counts);
            if (s == null) continue;

            if (s.addonStructure > 0)
                ev.add(new Evidence(ext, ACCELERATOR_ADDON_STRUCTURE, s.addonStructure + " file(s) under acceleratoraddon/web/ (AddOn"
                        + " installed into a JSP storefront)" + examples(s.addonEx), s.addonEx.get(0)));
            if (!s.addonCopies.isEmpty())
                ev.add(new Evidence(ext, STOREFRONT_ADDON_TARGET, "holds build copies (web/addonsrc, web/commonwebsrc) of "
                        + String.join(";", s.addonCopies) + ": a JSP storefront that AddOns are installed into",
                        s.addonCopyEx.isEmpty() ? "" : s.addonCopyEx.get(0)));
            Set<String> into = copiedInto.getOrDefault(ext, Set.of());
            Set<String> intoOthers = new TreeSet<>(into);
            intoOthers.remove(ext);
            if (!intoOthers.isEmpty())
                ev.add(new Evidence(ext, INSTALLED_AS_ADDON, "copied into web/addonsrc or web/commonwebsrc of "
                        + String.join(";", intoOthers) + " (installed into a JSP storefront)", ""));
            if (s.uiFolder > 0)
                ev.add(new Evidence(ext, ACCELERATOR_UI_FOLDER, s.uiFolder + " file(s) under web/webroot/_ui/ (Accelerator UI"
                        + " assets)" + examples(s.uiEx), s.uiEx.get(0)));
            List<String> bases = new ArrayList<>();
            for (String r : requires.get(ext)) if (ACCELERATOR_UI_BASES.contains(r)) bases.add(r);
            if (!bases.isEmpty())
                ev.add(new Evidence(ext, REQUIRES_ACCELERATOR_UI_BASE, "requires-extension " + String.join(";", bases),
                        s.extensionInfo == null ? "" : s.extensionInfo.toString()));

            // Controllers
            List<String> accEx = new ArrayList<>(), mvcEx = new ArrayList<>();
            String accFirst = "", mvcFirst = "";
            for (int i = 0; i < s.controllers.size(); i++) {
                Path file = s.controllers.get(i);
                String rel = s.controllerPaths.get(i);
                Controller c;
                try {
                    c = controller(ext, rel, read(file), isOcc);
                } catch (IOException ex) {
                    readFailures.add(ext + ": " + file + ": " + ex.getMessage());
                    continue;
                }
                if (c == null) continue;
                controllers.add(c);
                switch (c.type()) {
                    case "ACCELERATOR_MVC" -> {
                        counts[0]++;
                        if (c.counted()) {
                            if (accFirst.isEmpty()) accFirst = rel;
                            example(accEx, c.className() + " (" + String.join(", ", c.acceleratorTies()) + ")");
                        }
                    }
                    case "MVC" -> {
                        counts[1]++;
                        if (c.counted()) {
                            if (mvcFirst.isEmpty()) mvcFirst = rel;
                            example(mvcEx, c.className());
                        }
                    }
                    default -> counts[2]++;
                }
            }
            if (!accFirst.isEmpty())
                ev.add(new Evidence(ext, ACCELERATOR_MVC_CONTROLLER, counted(controllers, ext, "ACCELERATOR_MVC")
                        + " controller(s) tied to the Accelerator UI (base class, package or JSP view name)" + examples(accEx), accFirst));

            // CMS page templates mapped to JSP files
            long impexHits = 0;
            String impexFirst = "";
            List<String> impexEx = new ArrayList<>();
            for (int i = 0; i < s.impex.size(); i++) {
                try {
                    String text = read(s.impex.get(i)).toLowerCase(Locale.ROOT);
                    if (text.contains("frontendtemplatename") || text.contains("jspincludecomponent")) {
                        impexHits++;
                        if (impexFirst.isEmpty()) impexFirst = s.impexPaths.get(i);
                        example(impexEx, s.impexPaths.get(i));
                    }
                } catch (IOException ex) {
                    readFailures.add(ext + ": " + s.impex.get(i) + ": " + ex.getMessage());
                }
            }
            if (impexHits > 0)
                ev.add(new Evidence(ext, CMS_JSP_TEMPLATE_IMPEX, impexHits + " impex file(s) with frontendTemplateName or"
                        + " JspIncludeComponent (CMS data for JSP templates)" + examples(impexEx), impexFirst));

            if (s.jsp > 0)
                ev.add(new Evidence(ext, JSP_VIEW_RESOURCE, s.jsp + " file(s) " + String.join("/", s.jspTypes) + examples(s.jspEx),
                        s.jspEx.get(0)));
            if (s.less > 0)
                ev.add(new Evidence(ext, LESS_RESOURCE, s.less + " less file(s)" + examples(s.lessEx), s.lessEx.get(0)));
            if (s.staticWeb > 0)
                ev.add(new Evidence(ext, STATIC_WEB_RESOURCE, s.staticWeb + " css/js file(s)"
                        + (s.staticExcluded > 0 ? " (" + s.staticExcluded + " more under backoffice/, smartedit or node_modules"
                        + " not counted)" : "") + examples(s.staticEx), s.staticEx.get(0)));
            if (!mvcFirst.isEmpty())
                ev.add(new Evidence(ext, MVC_CONTROLLER, counted(controllers, ext, "MVC") + " @Controller (not REST) without"
                        + " Accelerator ties" + examples(mvcEx), mvcFirst));
        }

        // 5) Second pass: requires an ACCELERATOR_UI extension. Labels of extensions not classified come from their
        //    own first-pass evidence when they were scanned (so a filter on names does not change the result).
        Map<String, Boolean> acceleratorUi = new LinkedHashMap<>();
        for (String ext : order) acceleratorUi.put(ext, hasTier(evidence.get(ext), TIER_ACCELERATOR));
        for (String ext : order) {
            List<String> hits = new ArrayList<>();
            for (String r : requires.get(ext))
                if (Boolean.TRUE.equals(acceleratorUi.get(r)) || (!acceleratorUi.containsKey(r) && scans.containsKey(r)
                        && strongWithoutClassifying(r, scans.get(r), allRequires.getOrDefault(r, List.of()), copiedInto)))
                    hits.add(r);
            if (!hits.isEmpty())
                evidence.get(ext).add(new Evidence(ext, DEPENDS_ON_ACCELERATOR_UI, "requires-extension " + String.join(";", hits)
                        + " (" + ACCELERATOR_UI + ")", ""));
        }

        // Dependents among the scanned extensions.
        Map<String, List<String>> dependents = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> e : allRequires.entrySet())
            for (String r : e.getValue()) dependents.computeIfAbsent(r, k -> new ArrayList<>()).add(e.getKey());

        List<String> codeOrder = new ArrayList<>(TIERS.keySet());
        List<Classified> result = new ArrayList<>();
        for (String ext : order) {
            List<Evidence> ev = evidence.get(ext);
            ev.sort(java.util.Comparator.comparingInt(e -> codeOrder.indexOf(e.reasonCode())));
            String st = status.get(ext);
            Scan s = scans.get(ext);
            String label;
            if (hasTier(ev, TIER_ACCELERATOR)) label = ACCELERATOR_UI;
            else if (hasTier(ev, TIER_FRONTEND)) label = FRONTEND_CANDIDATE;
            else if (hasTier(ev, TIER_INDIRECT)) label = ACCELERATOR_UI_DEPENDENT;
            else if (s == null && !"SCANNED".equals(st) || "NO_ACCELERATOR_RESOURCE".equals(st)) label = UNDETERMINED;
            else label = NOT_ACCELERATOR_UI;
            List<String> codes = new ArrayList<>();
            for (Evidence e : ev) if (!codes.contains(e.reasonCode())) codes.add(e.reasonCode());
            long[] cc = controllerCounts.get(ext);
            result.add(new Classified(ext, label, codes, occOf.get(ext), s == null ? Map.of() : s.info, st,
                    s == null ? 0 : s.jsp, s == null ? 0 : s.less, s == null ? 0 : s.staticWeb, cc[0], cc[1], cc[2],
                    s == null ? Set.of() : s.addonCopies, copiedInto.getOrDefault(ext, Set.of()), requires.get(ext),
                    dependents.getOrDefault(ext, List.of()), ev));
        }
        if (!readFailures.isEmpty())
            warnings.add(readFailures.size() + " file(s) could not be read (see read-failures.csv)");

        Result r = new Result(null, resourceCsv, occCsv, occSource, options, result, controllers, readFailures, warnings,
                inputsComplete);
        Path dir = ReportWriter.write(r);
        return new Result(dir, resourceCsv, occCsv, occSource, options, result, controllers, readFailures, warnings,
                inputsComplete);
    }

    /**
     * The extension a build copy came from, "" when unknown, or null when the file is not a build copy
     * (web/addonsrc/&lt;addon&gt;/..., web/commonwebsrc/&lt;extension&gt;/...).
     */
    static String copyOrigin(String rel, String generated, String original) {
        boolean copy = "TRUE".equalsIgnoreCase(generated) || rel.startsWith("web/addonsrc/") || rel.startsWith("web/commonwebsrc/");
        if (!copy) return null;
        if (!original.isEmpty()) return original;
        String[] parts = rel.split("/");
        return parts.length > 3 ? parts[2] : "";
    }

    /** css/js of Backoffice, SmartEdit or node_modules: not a storefront resource. */
    static boolean notStorefrontStatic(String lowerRel) {
        return lowerRel.startsWith("backoffice/") || lowerRel.contains("smartedit") || lowerRel.contains("node_modules/");
    }

    static boolean testSource(String lowerRel) {
        return lowerRel.startsWith("testsrc/") || lowerRel.contains("/testsrc/");
    }

    static boolean builtinOcc(String ext, Scan s) {
        String n = ext.toLowerCase(Locale.ROOT);
        return BUILTIN_OCC_NAMES.contains(n) || n.endsWith("occ") || n.endsWith("occaddon") || s.occSpring;
    }

    /**
     * Classifies one *Controller.java. Returns null when it is not a controller class (no @Controller/@RestController
     * and no superclass whose name ends with Controller).
     */
    static Controller controller(String ext, String rel, String source, boolean occExtension) {
        String code = stripComments(source);
        Matcher decl = CLASS_DECL.matcher(code);
        String className = "", superClass = "";
        int declStart = 0;
        while (decl.find()) {
            if (decl.group(1).equals("class")) {
                className = decl.group(2);
                superClass = decl.group(3) == null ? "" : decl.group(3);
                declStart = decl.start();
                break;
            }
        }
        if (className.isEmpty()) return null;
        boolean rest = Pattern.compile("@(?:[\\w.]*\\.)?RestController\\b").matcher(code).find();
        boolean mvc = Pattern.compile("@(?:[\\w.]*\\.)?Controller\\b").matcher(code).find();
        String superSimple = superClass.substring(superClass.lastIndexOf('.') + 1);
        if (!rest && !mvc && !superSimple.endsWith("Controller")) return null;
        List<String> imports = new ArrayList<>();
        Matcher im = IMPORT.matcher(code);
        while (im.find()) imports.add(im.group(1));
        Matcher pm = PACKAGE.matcher(code);
        String pkg = pm.find() ? pm.group(1) : "";
        // REST: @RestController, @ResponseBody on the class, an OCC v2 package, Swagger or WsDTO types.
        boolean classResponseBody = code.substring(0, declStart).contains("@ResponseBody");
        boolean restLike = rest || classResponseBody || pkg.contains(".v2.") || pkg.endsWith(".v2")
                || imports.stream().anyMatch(i -> i.startsWith("io.swagger.") || i.endsWith("WsDTO"));
        List<String> ties = new ArrayList<>();
        if (ACCELERATOR_BASE_CONTROLLERS.contains(superSimple)) ties.add("extends " + superSimple);
        for (String p : ACCELERATOR_PACKAGES)
            if (imports.stream().anyMatch(i -> i.startsWith(p)) || superClass.startsWith(p))
                ties.add("import " + p.substring(0, p.length() - 1));
        for (String t : VIEW_TOKENS) if (code.contains(t)) ties.add(t.replace("\"", "") + (t.startsWith("\"") ? "..." : ""));
        String type = restLike ? "REST" : ties.isEmpty() ? "MVC" : "ACCELERATOR_MVC";
        boolean counted = !restLike && !occExtension;
        return new Controller(ext, rel, className, type, superClass, ties, occExtension, counted);
    }

    /** Removes comments; string literals are kept. */
    static String stripComments(String s) {
        StringBuilder b = new StringBuilder(s.length());
        int n = s.length();
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\'') {
                int j = i + 1;
                while (j < n && s.charAt(j) != c && s.charAt(j) != '\n') j += s.charAt(j) == '\\' ? 2 : 1;
                j = Math.min(j, n - 1);
                b.append(s, i, j + 1);
                i = j;
            } else if (c == '/' && i + 1 < n && s.charAt(i + 1) == '/') {
                while (i < n && s.charAt(i) != '\n') i++;
                if (i < n) b.append('\n');
            } else if (c == '/' && i + 1 < n && s.charAt(i + 1) == '*') {
                int end = s.indexOf("*/", i + 2);
                String skipped = s.substring(i, end < 0 ? n : end + 2);
                for (char k : skipped.toCharArray()) if (k == '\n') b.append('\n');
                i = end < 0 ? n : end + 1;
            } else {
                b.append(c);
            }
        }
        return b.toString();
    }

    /** UTF-8 when valid, otherwise ISO-8859-1 (only ASCII tokens are searched). */
    static String read(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (java.nio.charset.CharacterCodingException e) {
            return new String(bytes, StandardCharsets.ISO_8859_1);
        }
    }

    /** For DEPENDS_ON_ACCELERATOR_UI: Accelerator-specific evidence of an extension outside the name filter (files only). */
    private static boolean strongWithoutClassifying(String ext, Scan s, List<String> req, Map<String, Set<String>> copiedInto) {
        if (s.addonStructure > 0 || s.uiFolder > 0 || !s.addonCopies.isEmpty()) return true;
        Set<String> into = new TreeSet<>(copiedInto.getOrDefault(ext, Set.of()));
        into.remove(ext);
        if (!into.isEmpty()) return true;
        for (String r : req) if (ACCELERATOR_UI_BASES.contains(r)) return true;
        return false;
    }

    private static long counted(List<Controller> controllers, String ext, String type) {
        return controllers.stream().filter(c -> c.extension().equals(ext) && c.type().equals(type) && c.counted()).count();
    }

    private static boolean hasTier(List<Evidence> ev, String tier) {
        return ev.stream().anyMatch(e -> tier.equals(e.tier()));
    }

    private static void example(List<String> examples, String value) {
        if (examples.size() < EXAMPLES) examples.add(value);
    }

    private static String examples(List<String> examples) {
        return examples.isEmpty() ? "" : ", e.g. " + String.join(" | ", examples);
    }
}
