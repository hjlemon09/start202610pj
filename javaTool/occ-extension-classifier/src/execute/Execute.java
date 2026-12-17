package execute;

import com.sapcommerce.occ.OccClassifier;

import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Run class of occ-extension-classifier.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute [--extension-report &lt;csv|dir&gt;] [--resource-report &lt;csv|dir&gt;] [--ancestor-report &lt;csv|dir&gt;]
 *         [--spring-bean-report &lt;csv|dir&gt;] [--annotation-report &lt;csv|dir&gt;]
 *         [--data-bean-report &lt;csv|dir&gt;] [--occ-web-extension &lt;name&gt; ...] [--only-active] [--out &lt;dir&gt;]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String EXTENSION_REPORT = "../extension-analyzer/reports";        // extension-analyzer의
                                                                                   //   extension-activation.csv, 결과 폴더,
                                                                                   //   또는 reports 폴더(최신 결과 자동 선택)
    static final String RESOURCE_REPORT = "../extension-resource-analyzer/reports"; // extension-resource-analyzer의
                                                                                   //   resource-files.csv, 결과 폴더, 또는 reports 폴더.
                                                                                   //   --all-extensions로, accelerator-only 없이 만든 것
    static final String ANCESTOR_REPORT = "../java-ancestor-analyzer/reports";     // java-ancestor-analyzer의
                                                                                   //   java-ancestors.csv, 결과 폴더, 또는 reports 폴더
    static final String SPRING_BEAN_REPORT = "../spring-bean-analyzer-from-xml/reports"; // spring-bean-analyzer-from-xml의
                                                                                   //   spring-beans.csv, 결과 폴더, 또는 reports 폴더
    static final String ANNOTATION_REPORT = "../java-file-detail-analyzer/reports"; // java-file-detail-analyzer의
                                                                                   //   annotation-usages.csv, 결과 폴더, 또는 reports 폴더
    static final String DATA_BEAN_REPORT = "../data-bean-xml-analyzer/reports";   // data-bean-xml-analyzer의
                                                                                   //   data-beans.csv, 결과 폴더, 또는 reports 폴더
    static final String[] OCC_WEB_EXTENSIONS = {                                   // ycommercewebservices로 만든 프로젝트의
            // "mycommercewebservices",                                            //   웹 서비스 extension 이름(OCC AddOn 설치 대상).
    };                                                                             //   commercewebservices, ycommercewebservices는 항상 포함
    static final boolean ONLY_ACTIVE_EXTENSIONS = false;                           // true: 활성 extension만 판정
                                                                                   // false: 발견된 모든 extension을 판정
    static final String OUT_DIR = "reports";                                       // 결과 상위 폴더. 실행마다 yyyyMMdd_HHmmss_고유값 폴더
    // ===================== end of EDIT HERE =====================

    private Execute() {
    }

    public static void main(String[] args) {
        try {
            System.exit(run(args));
        } catch (IllegalArgumentException e) {
            System.err.println("[ERROR] " + e.getMessage());
            usage();
            System.exit(2);
        } catch (Exception e) {
            System.err.println("[ERROR] " + e.getMessage());
            System.exit(1);
        }
    }

    private static int run(String[] args) throws Exception {
        OccClassifier.Options options;
        if (args.length == 0) {
            options = new OccClassifier.Options(Path.of(EXTENSION_REPORT), Path.of(RESOURCE_REPORT),
                    Path.of(ANCESTOR_REPORT), Path.of(SPRING_BEAN_REPORT), Path.of(ANNOTATION_REPORT),
                    Path.of(DATA_BEAN_REPORT),
                    new LinkedHashSet<>(List.of(OCC_WEB_EXTENSIONS)), ONLY_ACTIVE_EXTENSIONS, Path.of(OUT_DIR));
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        } else {
            Path extension = Path.of("../extension-analyzer/reports");
            Path resource = Path.of("../extension-resource-analyzer/reports");
            Path ancestor = Path.of("../java-ancestor-analyzer/reports");
            Path springBean = Path.of("../spring-bean-analyzer-from-xml/reports");
            Path annotation = Path.of("../java-file-detail-analyzer/reports");
            Path dataBean = Path.of("../data-bean-xml-analyzer/reports");
            Path out = Path.of("reports");
            Set<String> occWeb = new LinkedHashSet<>();
            boolean activeOnly = false;
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--extension-report" -> extension = Path.of(value(args, ++i, "--extension-report"));
                    case "--resource-report" -> resource = Path.of(value(args, ++i, "--resource-report"));
                    case "--ancestor-report" -> ancestor = Path.of(value(args, ++i, "--ancestor-report"));
                    case "--spring-bean-report" -> springBean = Path.of(value(args, ++i, "--spring-bean-report"));
                    case "--annotation-report" -> annotation = Path.of(value(args, ++i, "--annotation-report"));
                    case "--data-bean-report" -> dataBean = Path.of(value(args, ++i, "--data-bean-report"));
                    case "--occ-web-extension" -> occWeb.add(value(args, ++i, "--occ-web-extension"));
                    case "--only-active" -> activeOnly = true;
                    case "--out" -> out = Path.of(value(args, ++i, "--out"));
                    case "-h", "--help" -> {
                        usage();
                        return 0;
                    }
                    default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
                }
            }
            options = new OccClassifier.Options(extension, resource, ancestor, springBean, annotation, dataBean, occWeb, activeOnly, out);
        }
        System.err.println("[info]   extension-report=" + abs(options.extensionReport()) + ", resource-report="
                + abs(options.resourceReport()) + ", ancestor-report=" + abs(options.ancestorReport())
                + ", spring-bean-report=" + abs(options.springBeanReport())
                + ", annotation-report=" + abs(options.annotationReport())
                + ", data-bean-report=" + abs(options.dataBeanReport()) + ", occ-web-extensions(extra)="
                + options.occWebExtensions() + ", only-active=" + options.activeOnly() + ", out=" + abs(options.outRoot()));

        OccClassifier.Result result = OccClassifier.run(options);
        for (String w : result.warnings()) System.err.println("[warn] " + w);
        System.out.println("extension-activation.csv : " + result.extensionCsv());
        System.out.println("resource-files.csv       : " + result.resourceCsv());
        System.out.println("java-ancestors.csv       : " + result.ancestorCsv());
        System.out.println("spring-beans.csv         : " + result.springBeanCsv());
        System.out.println("annotation-usages.csv    : " + result.annotationCsv());
        System.out.println("imports.csv              : " + result.importsCsv());
        System.out.println("data-beans.csv           : " + result.dataBeanCsv());
        for (OccClassifier.Classified c : result.extensions()) {
            if (OccClassifier.NOT_OCC.equals(c.label())) continue;
            System.out.println("[" + c.label() + "] " + c.name()
                    + (c.reasonCodes().isEmpty() ? "" : " : " + String.join(", ", c.reasonCodes()))
                    + (OccClassifier.UNDETERMINED.equals(c.label()) ? " (resource report: " + c.resourceStatus() + ")" : ""));
        }
        System.out.println("extensions: " + result.extensions().size()
                + ", OCC_OFFICIAL: " + result.count(OccClassifier.OCC_OFFICIAL)
                + ", OCC_STRUCTURE: " + result.count(OccClassifier.OCC_STRUCTURE)
                + ", OCC_RELATED: " + result.count(OccClassifier.OCC_RELATED)
                + ", NOT_OCC: " + result.count(OccClassifier.NOT_OCC)
                + ", UNDETERMINED: " + result.count(OccClassifier.UNDETERMINED));
        System.out.println("report: " + result.reportDir());
        if (!result.complete())
            System.out.println("[WARN] Some inputs were incomplete or some extensions are UNDETERMINED; see summary.csv.");
        return result.complete() ? 0 : 1;
    }

    private static String abs(Path p) {
        return p == null ? "(none)" : p.toAbsolutePath().normalize().toString();
    }

    private static String value(String[] args, int i, String option) {
        if (i >= args.length || args[i].startsWith("--")) throw new IllegalArgumentException(option + " needs a value");
        return args[i];
    }

    private static void usage() {
        System.err.println("usage: run.cmd   (no arguments: EDIT HERE settings of execute/Execute.java)");
        System.err.println("       run.cmd [--extension-report <csv|dir>] [--resource-report <csv|dir>]"
                + " [--ancestor-report <csv|dir>] [--spring-bean-report <csv|dir>] [--annotation-report <csv|dir>]"
                + " [--data-bean-report <csv|dir>]"
                + " [--occ-web-extension <name>]... [--only-active] [--out <reports dir>]");
    }
}
