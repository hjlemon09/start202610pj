package execute;

import com.sapcommerce.brokeconnections.BrokeConnections;

import java.nio.file.Path;

/**
 * Run class of broke-connections-finder.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute [--all-routes &lt;csv|dir&gt;] [--max-cell-chars &lt;n&gt;] [--out &lt;reports dir&gt;]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String ALL_ROUTES = "../extension-deprecation-by-sap/reports";  // all_routes.csv, 결과 폴더, 또는
                                                                                 //   reports 폴더(최신 결과 자동 선택)
    static final int MAX_CELL_CHARS = BrokeConnections.EXCEL_CELL;               // alternative-routes 한 칸의 최대 글자 수
                                                                                 //   (Excel의 상한 32767). 0이면 제한 없음
    static final String OUT_DIR = "reports";                                     // 결과 상위 폴더. 실행마다 yyyyMMdd_HHmmss_고유값 폴더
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
        BrokeConnections.Options options;
        if (args.length == 0) {
            options = new BrokeConnections.Options(Path.of(ALL_ROUTES), MAX_CELL_CHARS, Path.of(OUT_DIR));
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        } else {
            Path allRoutes = Path.of("../extension-deprecation-by-sap/reports"), out = Path.of("reports");
            int max = BrokeConnections.EXCEL_CELL;
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--all-routes" -> allRoutes = Path.of(value(args, ++i, "--all-routes"));
                    case "--max-cell-chars" -> {
                        String n = value(args, ++i, "--max-cell-chars");
                        if (!n.matches("\\d{1,9}")) throw new IllegalArgumentException("--max-cell-chars needs a number: " + n);
                        max = Integer.parseInt(n);
                    }
                    case "--out" -> out = Path.of(value(args, ++i, "--out"));
                    case "-h", "--help" -> {
                        usage();
                        return 0;
                    }
                    default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
                }
            }
            options = new BrokeConnections.Options(allRoutes, max, out);
        }
        System.err.println("[info]   all-routes=" + options.allRoutes().toAbsolutePath().normalize()
                + ", max-cell-chars=" + options.maxCellChars() + ", out=" + options.outRoot().toAbsolutePath().normalize());

        BrokeConnections.Result r = BrokeConnections.run(options);
        for (String w : r.warnings()) System.err.println("[warn] " + w);
        System.out.println("all_routes.csv: " + r.inputCsv() + " (" + r.inputRows() + " routes, is_deprecated_in_route=TRUE: "
                + r.deprecatedRoutes() + ")");
        System.out.println("rows: " + r.rows() + ", has-alternative-route=TRUE: " + r.rowsWithAlternative()
                + ", FALSE: " + (r.rows() - r.rowsWithAlternative()));
        System.out.println("different route_start + breakable-connections: " + r.pairs() + ", TRUE: "
                + r.pairsWithAlternative() + ", FALSE: " + (r.pairs() - r.pairsWithAlternative()));
        System.out.println("report: " + r.reportDir().resolve(BrokeConnections.OUTPUT_CSV));
        return 0;
    }

    private static String value(String[] args, int i, String option) {
        if (i >= args.length || args[i].startsWith("--")) throw new IllegalArgumentException(option + " needs a value");
        return args[i];
    }

    private static void usage() {
        System.err.println("usage: run.cmd   (no arguments: EDIT HERE settings of execute/Execute.java)");
        System.err.println("       run.cmd [--all-routes <csv|dir>] [--max-cell-chars <n>] [--out <reports dir>]");
    }
}
