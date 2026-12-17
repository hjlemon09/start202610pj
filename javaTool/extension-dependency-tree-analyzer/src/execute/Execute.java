package execute;

import com.sapcommerce.deptree.ExtensionDependencyTree;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Run class of extension-dependency-tree-analyzer.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute [--extension-report &lt;csv|dir&gt;] [--scope bin/custom|bin/modules|bin/platform ...] [--only-active]
 *         [--out &lt;reports dir&gt;] [extension-name ...]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String EXTENSION_REPORT = "../extension-analyzer/reports";  // extension-analyzer의 extension-activation.csv,
                                                                             //   결과 폴더, 또는 reports 폴더(최신 결과 자동 선택)
    // 대상(시작) extension의 조건. 1과 2를 둘 다 쓰면 두 조건을 모두 만족하는 extension만 대상
    static final String[] TARGET_EXTENSIONS = {                              // 1. extension 이름을 직접 지정.
            // "mmmcore", "mmmfacades", "mmmocc",                            //    비워 두면({}) 이름 조건 없음
    };
    static final String[] TARGET_SCOPES = {                                  // 2. 이 폴더 아래의 extension만 대상.
            // "bin/custom",                                                 //    "bin/custom", "bin/modules", "bin/platform"
            // "bin/modules",                                                //    중에서 선택. 비워 두면({}) 폴더 조건 없음
            // "bin/platform",
    };
    static final boolean ONLY_ACTIVE_EXTENSIONS = false;                     // true: 활성 extension만 대상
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
        ExtensionDependencyTree.Options options;
        if (args.length == 0) {
            options = new ExtensionDependencyTree.Options(Path.of(EXTENSION_REPORT), List.of(TARGET_EXTENSIONS),
                    new LinkedHashSet<>(List.of(TARGET_SCOPES)), ONLY_ACTIVE_EXTENSIONS, Path.of(OUT_DIR));
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        } else {
            Path report = Path.of("../extension-analyzer/reports");
            Path out = Path.of("reports");
            Set<String> scopes = new LinkedHashSet<>();
            List<String> names = new ArrayList<>();
            boolean activeOnly = false;
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--extension-report" -> report = Path.of(value(args, ++i, "--extension-report"));
                    case "--scope" -> scopes.add(value(args, ++i, "--scope"));
                    case "--only-active" -> activeOnly = true;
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
            options = new ExtensionDependencyTree.Options(report, names, scopes, activeOnly, out);
        }
        System.err.println("[info]   extension-report=" + options.extensionReport().toAbsolutePath().normalize()
                + ", names=" + (options.names().isEmpty() ? "(any)" : options.names())
                + ", scopes=" + (options.scopes().isEmpty() ? "(any)" : options.scopes())
                + ", only-active=" + options.activeOnly() + ", out=" + options.outRoot().toAbsolutePath().normalize());

        ExtensionDependencyTree.Result r = ExtensionDependencyTree.run(options);
        for (String w : r.warnings()) System.err.println("[warn] " + w);
        System.out.println("extension-activation.csv : " + r.activationCsv());
        long found = r.targets().stream().filter(t -> t.status().equals("FOUND")).count();
        System.out.println("target extensions: " + found + ", routes: " + r.routes()
                + ", max depth: " + r.targets().stream().mapToInt(ExtensionDependencyTree.Target::maxDepth).max().orElse(0)
                + ", cycle routes: " + r.targets().stream().mapToLong(ExtensionDependencyTree.Target::cycleRoutes).sum()
                + ", depth-limit routes: " + r.targets().stream().mapToLong(ExtensionDependencyTree.Target::depthLimitRoutes).sum());
        System.out.println("report: " + r.reportDir());
        if (!r.complete()) System.out.println("[WARN] The extension-analyzer result is incomplete or some names are not in"
                + " it; see summary.csv and targets.csv.");
        return r.complete() ? 0 : 1;
    }

    private static String value(String[] args, int i, String option) {
        if (i >= args.length || args[i].startsWith("--")) throw new IllegalArgumentException(option + " needs a value");
        return args[i];
    }

    private static void usage() {
        System.err.println("usage: run.cmd   (no arguments: EDIT HERE settings of execute/Execute.java)");
        System.err.println("       run.cmd [--extension-report <csv|dir>] [--scope bin/custom|bin/modules|bin/platform]..."
                + " [--only-active] [--out <reports dir>] [extension-name ...]");
        System.err.println("       no extension-name and no --scope: every extension in extension-activation.csv");
    }
}
