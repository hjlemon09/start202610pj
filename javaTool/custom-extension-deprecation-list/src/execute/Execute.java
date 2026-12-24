package execute;

import com.sapcommerce.customlist.CustomExtensionList;

import java.nio.file.Path;

/**
 * Run class of custom-extension-deprecation-list.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument the paths of that block are ignored (REASON is always used):
 * <pre>Execute [--deprecation-report &lt;csv|dir&gt;] [--extension-report &lt;csv|dir&gt;] [--out &lt;reports dir&gt;]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String DEPRECATION_REPORT = "../extension-deprecation-by-sap/reports";
                                                                             // agg_extension_result.csv, 결과 폴더, 또는
                                                                             //   reports 폴더(최신 결과 자동 선택)
    static final String EXTENSION_REPORT = "../extension-analyzer/reports";  // extension-activation.csv, 결과 폴더, 또는
                                                                             //   reports 폴더(최신 결과 자동 선택)
    static final String OUT_DIR = "reports";                                 // 결과 상위 폴더. 실행마다 yyyyMMdd_HHmmss_고유값 폴더
    // 추출할 Reason for deprecation(전문. 대소문자와 공백, 줄바꿈의 차이는 무시). 명령행 인자로 실행해도 이 값을 씀
    static final String REASON = "The deprecation of the Accelerator UI and older OCC template extensions is aligned with"
            + " the SAP Commerce Cloud vision to provide a modern and headless commerce experience.";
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
        Path deprecation = Path.of("../extension-deprecation-by-sap/reports");
        Path extension = Path.of("../extension-analyzer/reports");
        Path out = Path.of("reports");
        if (args.length == 0) {
            deprecation = Path.of(DEPRECATION_REPORT);
            extension = Path.of(EXTENSION_REPORT);
            out = Path.of(OUT_DIR);
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        }
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--deprecation-report" -> deprecation = Path.of(value(args, ++i, "--deprecation-report"));
                case "--extension-report" -> extension = Path.of(value(args, ++i, "--extension-report"));
                case "--out" -> out = Path.of(value(args, ++i, "--out"));
                case "-h", "--help" -> {
                    usage();
                    return 0;
                }
                default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
            }
        }

        CustomExtensionList.Result r = CustomExtensionList.run(new CustomExtensionList.Options(deprecation, extension, REASON, out));
        for (String w : r.warnings()) System.err.println("[warn] " + w);
        System.out.println("agg_extension_result.csv : " + r.aggCsv() + " (" + r.aggRows() + " rows, extracted: " + r.filteredRows() + ")");
        System.out.println("extension-activation.csv : " + r.activationCsv());
        System.out.println("bin/custom extensions: " + r.extensions().size()
                + ", active: " + r.extensions().stream().filter(CustomExtensionList.Extension::active).count()
                + ", is-deprecated-effected: " + r.extensions().stream().filter(CustomExtensionList.Extension::effected).count()
                + ", active and is-deprecated-effected: " + r.extensions().stream().filter(CustomExtensionList.Extension::investigationNeeded).count());
        System.out.println("report: " + r.reportDir().resolve(CustomExtensionList.LIST_CSV));
        return r.complete() ? 0 : 1;
    }

    private static String value(String[] args, int i, String option) {
        if (i >= args.length || args[i].startsWith("--")) throw new IllegalArgumentException(option + " needs a value");
        return args[i];
    }

    private static void usage() {
        System.err.println("usage: run.cmd   (no arguments: EDIT HERE settings of execute/Execute.java)");
        System.err.println("       run.cmd [--deprecation-report <csv|dir>] [--extension-report <csv|dir>] [--out <reports dir>]");
    }
}
