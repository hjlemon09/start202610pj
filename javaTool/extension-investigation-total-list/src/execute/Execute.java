package execute;

import com.sapcommerce.investigation.InvestigationTotalList;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Run class of extension-investigation-total-list.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute [--dependency-tree-report &lt;csv|dir&gt;] [--deprecation-report &lt;csv|dir&gt;]
 *         [--accelerator-report &lt;csv|dir&gt;] [--scope bin/custom|bin/modules|bin/platform]... [--out &lt;dir&gt;]
 *         [extension-name ...]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String DEPENDENCY_TREE_REPORT = "../extension-dependency-tree-analyzer/reports";
                                                                             // route-ends.csv, 결과 폴더, 또는
                                                                             //   reports 폴더(최신 결과 자동 선택)
    static final String DEPRECATION_REPORT = "../extension-deprecation-by-sap/reports";
                                                                             // extension-deprecation-by-sap의 targets.csv,
                                                                             //   결과 폴더, 또는 reports 폴더
    static final String ACCELERATOR_REPORT = "../accelerator-extension-classifier/reports";
                                                                             // accelerator-extensions.csv, 결과 폴더,
                                                                             //   또는 reports 폴더
    // 조사 대상 extension의 조건. 1과 2를 둘 다 쓰면 두 조건을 모두 만족하는 extension만 대상
    static final String[] TARGET_EXTENSIONS = {                              // 1. extension 이름. 비워 두면 이름 조건 없음
            // "mmmcore", "mmmstorefront",
    };
    static final String[] TARGET_SCOPES = {                                  // 2. 이 폴더 아래의 extension만. 비워 두면 폴더 조건 없음
            // "bin/custom",                                                 //    "bin/custom", "bin/modules", "bin/platform" 중에서 선택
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
        InvestigationTotalList.Options options;
        if (args.length == 0) {
            options = new InvestigationTotalList.Options(Path.of(DEPENDENCY_TREE_REPORT), Path.of(DEPRECATION_REPORT),
                    Path.of(ACCELERATOR_REPORT), List.of(TARGET_EXTENSIONS), new LinkedHashSet<>(List.of(TARGET_SCOPES)),
                    Path.of(OUT_DIR));
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        } else {
            Path tree = Path.of("../extension-dependency-tree-analyzer/reports");
            Path deprecation = Path.of("../extension-deprecation-by-sap/reports");
            Path accelerator = Path.of("../accelerator-extension-classifier/reports");
            Path out = Path.of("reports");
            List<String> names = new ArrayList<>();
            Set<String> scopes = new LinkedHashSet<>();
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--dependency-tree-report" -> tree = Path.of(value(args, ++i, "--dependency-tree-report"));
                    case "--deprecation-report" -> deprecation = Path.of(value(args, ++i, "--deprecation-report"));
                    case "--accelerator-report" -> accelerator = Path.of(value(args, ++i, "--accelerator-report"));
                    case "--scope" -> scopes.add(value(args, ++i, "--scope"));
                    case "--out" -> out = Path.of(value(args, ++i, "--out"));
                    case "-h", "--help" -> {
                        usage();
                        return 0;
                    }
                    default -> {
                        if (args[i].startsWith("--")) throw new IllegalArgumentException("Unknown argument: " + args[i]);
                        names.add(args[i]);
                    }
                }
            }
            options = new InvestigationTotalList.Options(tree, deprecation, accelerator, names, scopes, out);
        }
        System.err.println("[info]   dependency-tree-report=" + abs(options.dependencyTree())
                + ", deprecation-report=" + abs(options.deprecationReport())
                + ", accelerator-report=" + abs(options.acceleratorReport())
                + ", names=" + (options.names().isEmpty() ? "(any)" : options.names())
                + ", scopes=" + (options.scopes().isEmpty() ? "(any)" : options.scopes())
                + ", out=" + abs(options.outRoot()));

        InvestigationTotalList.Result r = InvestigationTotalList.run(options);
        for (String w : r.warnings()) System.err.println("[warn] " + w);
        System.out.println("routes                     : " + r.routesCsv());
        System.out.println("extension-deprecation-by-sap      : " + r.deprecationCsv());
        System.out.println("accelerator-extensions.csv : " + r.acceleratorCsv());
        System.out.println("target extensions: " + r.targets().size()
                + ", with impacts: " + r.targets().stream().filter(t -> t.impacted() > 0).count()
                + ", total-list rows: " + r.impacts().size());
        System.out.println("report: " + r.reportDir());
        if (!r.complete()) System.out.println("[WARN] Some targets are not in the dependency tree or in the"
                + " extension-deprecation-by-sap result; see targets.csv.");
        return r.complete() ? 0 : 1;
    }

    private static String abs(Path p) {
        return p.toAbsolutePath().normalize().toString();
    }

    private static String value(String[] args, int i, String option) {
        if (i >= args.length || args[i].startsWith("--")) throw new IllegalArgumentException(option + " needs a value");
        return args[i];
    }

    private static void usage() {
        System.err.println("usage: run.cmd   (no arguments: EDIT HERE settings of execute/Execute.java)");
        System.err.println("       run.cmd [--dependency-tree-report <csv|dir>] [--deprecation-report <csv|dir>]"
                + " [--accelerator-report <csv|dir>] [--scope bin/custom|bin/modules|bin/platform]... [--out <reports dir>]"
                + " [extension-name ...]");
        System.err.println("       no extension-name and no --scope: every start extension of the dependency tree");
    }
}
