package execute;

import com.sapcommerce.deprecation.ExtensionDeprecation;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Run class of extension-deprecation-by-sap.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute [--input &lt;csv|dir&gt;] [--dependency-tree-report &lt;csv|dir&gt;] [--extension-report &lt;csv|dir&gt;]
 * [--out &lt;reports dir&gt;] [extension-name ...]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String INPUT = "input";                                     // deprecation 목록 CSV, 또는 그 CSV가
                                                                             //   하나만 있는 폴더
    static final String DEPENDENCY_TREE_REPORT = "../extension-dependency-tree-analyzer/reports";
                                                                             // route-ends.csv, 결과 폴더, 또는
                                                                             //   reports 폴더(최신 결과 자동 선택)
    static final String EXTENSION_REPORT = "../extension-analyzer/reports";  // extension-activation.csv, 결과 폴더, 또는
                                                                             //   reports 폴더(최신 결과 자동 선택)
    static final String[] TARGET_EXTENSIONS = {                              // 조사 대상 extension.
            // "mmmcore", "mmmfacades", "mmmocc",                            //   비워 두면({}) report의 extension 전체
    };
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
        ExtensionDeprecation.Options options;
        if (args.length == 0) {
            options = new ExtensionDeprecation.Options(Path.of(INPUT), Path.of(DEPENDENCY_TREE_REPORT), Path.of(EXTENSION_REPORT),
                    List.of(TARGET_EXTENSIONS), Path.of(OUT_DIR));
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        } else {
            Path input = Path.of("input");
            Path report = Path.of("../extension-dependency-tree-analyzer/reports");
            Path extension = Path.of("../extension-analyzer/reports");
            Path out = Path.of("reports");
            List<String> names = new ArrayList<>();
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--input" -> input = Path.of(value(args, ++i, "--input"));
                    case "--dependency-tree-report" -> report = Path.of(value(args, ++i, "--dependency-tree-report"));
                    case "--extension-report" -> extension = Path.of(value(args, ++i, "--extension-report"));
                    case "--out" -> out = Path.of(value(args, ++i, "--out"));
                    case "-h", "--help" -> {
                        usage();
                        return 0;
                    }
                    default -> {
                        if (args[i].startsWith("--")) throw new IllegalArgumentException("Unknown option: " + args[i]);
                        names.add(args[i]);
                    }
                }
            }
            options = new ExtensionDeprecation.Options(input, report, extension, names, out);
        }
        System.err.println("[info]   input=" + options.input().toAbsolutePath().normalize()
                + ", dependency-tree-report=" + options.dependencyTree().toAbsolutePath().normalize()
                + ", extension-report=" + options.extensionReport().toAbsolutePath().normalize()
                + ", names=" + (options.names().isEmpty() ? "(all in report)" : options.names())
                + ", out=" + options.outRoot().toAbsolutePath().normalize());

        ExtensionDeprecation.Result r = ExtensionDeprecation.run(options);
        for (String w : r.warnings()) System.err.println("[warn] " + w);
        System.out.println("input                 : " + r.inputCsv() + " (" + r.inputCharset().name() + ", "
                + r.inputRows() + " rows: " + (r.inputRows() - r.otherRows()) + " EXTENSION, "
                + r.otherRows() + " other -> " + ExtensionDeprecation.AGG_OTHER + ")");
        System.out.println("routes                : " + r.routesCsv());
        System.out.println("extension status      : " + r.activationCsv());
        System.out.println("target extensions: " + r.targets().size()
                + ", with deprecated components: " + r.targets().stream().filter(t -> t.matchedRows() > 0).count()
                + ", matched rows (in_route=TRUE): " + r.targets().stream().mapToInt(ExtensionDeprecation.Target::matchedRows).sum());
        System.out.println("all routes: " + r.routeCounts().routes() + " (active: "
                + r.routeCounts().activeRoutes() + "), with deprecated extensions: "
                + r.routeCounts().deprecatedRoutes() + " (active: " + r.routeCounts().activeDeprecatedRoutes() + "; " + r.routeCounts().affectedStarts() + " start extensions, "
                + r.routeCounts().deprecatedExtensions() + " deprecated extensions) -> " + ExtensionDeprecation.ALL_ROUTES);
        System.out.println("report: " + r.reportDir());
        if (!r.complete()) System.out.println("[WARN] Some names are not start extensions of " + r.routesCsv().getFileName() + ";"
                + " see targets.csv.");
        return r.complete() ? 0 : 1;
    }

    private static String value(String[] args, int i, String option) {
        if (i >= args.length || args[i].startsWith("--")) throw new IllegalArgumentException(option + " needs a value");
        return args[i];
    }

    private static void usage() {
        System.err.println("usage: run.cmd   (no arguments: EDIT HERE settings of execute/Execute.java)");
        System.err.println("       run.cmd [--input <csv|dir>] [--dependency-tree-report <csv|dir>] [--extension-report <csv|dir>]"
                + " [--out <reports dir>] [extension-name ...]");
        System.err.println("       no extension-name: every start extension in route-ends.csv (dependency-routes.csv)");
    }
}
