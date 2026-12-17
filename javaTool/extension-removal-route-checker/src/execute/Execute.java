package execute;

import com.sapcommerce.removal.RemovalRouteChecker;

import java.nio.file.Path;

/**
 * Run class of extension-removal-route-checker.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute --removal-list &lt;csv&gt; [--removal-column &lt;name&gt; | --no-header] [--route-report &lt;csv|dir&gt;]
 *         [--out &lt;reports dir&gt;]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String REMOVAL_LIST = "input/removal-extensions.csv";       // 삭제 대상 extension 목록 CSV(UTF-8 또는 MS932)
    static final boolean REMOVAL_LIST_HAS_HEADER = true;                     // true: 첫 행이 헤더. false: 헤더 없이 첫 열이 이름
    static final String REMOVAL_COLUMN = "extension";                        // 헤더가 있을 때 extension 이름이 든 열 이름
                                                                             //   (대소문자 무시). 다른 열은 removal_info로 옮겨 적음
    static final String ROUTE_REPORT = "../extension-dependency-tree-analyzer/reports"; // extension-dependency-tree-analyzer의
                                                                             //   dependency-routes.csv, 결과 폴더, 또는 reports 폴더
                                                                             //   (최신 결과 자동 선택)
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
        RemovalRouteChecker.Options options;
        if (args.length == 0) {
            options = new RemovalRouteChecker.Options(Path.of(REMOVAL_LIST), REMOVAL_COLUMN, REMOVAL_LIST_HAS_HEADER,
                    Path.of(ROUTE_REPORT), Path.of(OUT_DIR));
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        } else {
            Path list = null;
            String column = "extension";
            boolean header = true;
            Path routes = Path.of("../extension-dependency-tree-analyzer/reports");
            Path out = Path.of("reports");
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--removal-list" -> list = Path.of(value(args, ++i, "--removal-list"));
                    case "--removal-column" -> column = value(args, ++i, "--removal-column");
                    case "--no-header" -> header = false;
                    case "--route-report" -> routes = Path.of(value(args, ++i, "--route-report"));
                    case "--out" -> out = Path.of(value(args, ++i, "--out"));
                    case "-h", "--help" -> {
                        usage();
                        return 0;
                    }
                    default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
                }
            }
            options = new RemovalRouteChecker.Options(list, column, header, routes, out);
        }
        System.err.println("[info]   removal-list=" + abs(options.removalList()) + ", header=" + options.hasHeader()
                + (options.hasHeader() ? ", column=" + options.removalColumn() : "") + ", route-report="
                + abs(options.routeReport()) + ", out=" + abs(options.outRoot()));

        RemovalRouteChecker.Result r = RemovalRouteChecker.run(options);
        for (String w : r.warnings()) System.err.println("[warn] " + w);
        System.out.println("removal list         : " + r.removalList() + " (" + r.removalEncoding() + ", "
                + r.removals().size() + " extensions)");
        System.out.println("dependency-routes.csv: " + r.routesCsv());
        System.out.println("routes: " + r.routes() + ", " + RemovalRouteChecker.REMOVAL_WARNING + " routes: " + r.warningRoutes()
                + ", start extensions: " + r.starts().size() + ", with " + RemovalRouteChecker.REMOVAL_WARNING + ": "
                + r.warningStarts());
        System.out.println("report: " + r.reportDir());
        if (!r.complete()) System.out.println("[WARN] The dependency route result is incomplete; see summary.csv.");
        return r.complete() ? 0 : 1;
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
        System.err.println("       run.cmd --removal-list <csv> [--removal-column <name> | --no-header]"
                + " [--route-report <csv|dir>] [--out <reports dir>]");
    }
}
