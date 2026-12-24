package execute;

import com.sapcommerce.storefront.StorefrontRelatedExtensions;

import java.nio.file.Path;

/**
 * Run class of storefront-related-extensions.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute [--tree-report &lt;csv|dir&gt;] [--extension-report &lt;csv|dir&gt;] [--out &lt;reports dir&gt;]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String TREE_REPORT = "../extension-dependency-tree-analyzer/reports";
                                                                             // all-routes.csv, 결과 폴더, 또는
                                                                             //   reports 폴더(최신 결과 자동 선택)
    static final String EXTENSION_REPORT = "../extension-analyzer/reports";  // extension-activation.csv, 결과 폴더, 또는
                                                                             //   reports 폴더(최신 결과 자동 선택)
    static final String OUT_DIR = "reports";                                 // 결과 상위 폴더. 실행마다 yyyyMMdd_HHmmss_고유값 폴더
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
        Path tree = Path.of("../extension-dependency-tree-analyzer/reports");
        Path extension = Path.of("../extension-analyzer/reports");
        Path out = Path.of("reports");
        if (args.length == 0) {
            tree = Path.of(TREE_REPORT);
            extension = Path.of(EXTENSION_REPORT);
            out = Path.of(OUT_DIR);
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        }
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--tree-report" -> tree = Path.of(value(args, ++i, "--tree-report"));
                case "--extension-report" -> extension = Path.of(value(args, ++i, "--extension-report"));
                case "--out" -> out = Path.of(value(args, ++i, "--out"));
                case "-h", "--help" -> {
                    usage();
                    return 0;
                }
                default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
            }
        }

        StorefrontRelatedExtensions.Result r = StorefrontRelatedExtensions.run(
                new StorefrontRelatedExtensions.Options(tree, extension, out));
        for (String w : r.warnings()) System.err.println("[warn] " + w);
        System.out.println("all-routes.csv           : " + r.routesCsv() + " (" + r.routes() + " routes)");
        System.out.println("extension-activation.csv : " + r.activationCsv());
        System.out.println("storefronts: " + r.storefronts().stream().map(e -> e.name() + " [" + e.selectionStatus() + "]").toList());
        System.out.println(StorefrontRelatedExtensions.DEPENDENT_CSV + ": " + r.dependents().size() + " extensions");
        System.out.println(StorefrontRelatedExtensions.DEPENDENCIES_CSV + ": " + r.dependencies().size() + " extensions");
        System.out.println(StorefrontRelatedExtensions.LIST_CSV + ": " + r.judged().size() + " bin/custom extensions, TRUE: "
                + r.judged().stream().filter(j -> j.value().equals("TRUE")).count());
        System.out.println("report: " + r.reportDir());
        return r.complete() ? 0 : 1;
    }

    private static String value(String[] args, int i, String option) {
        if (i >= args.length || args[i].startsWith("--")) throw new IllegalArgumentException(option + " needs a value");
        return args[i];
    }

    private static void usage() {
        System.err.println("usage: run.cmd   (no arguments: EDIT HERE settings of execute/Execute.java)");
        System.err.println("       run.cmd [--tree-report <csv|dir>] [--extension-report <csv|dir>] [--out <reports dir>]");
    }
}
