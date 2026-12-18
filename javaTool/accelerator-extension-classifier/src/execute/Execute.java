package execute;

import com.sapcommerce.accelerator.AcceleratorClassifier;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Run class of accelerator-extension-classifier.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute [--resource-report &lt;csv|dir&gt;] [--occ-report &lt;csv|dir&gt; | --no-occ-report] [--out &lt;dir&gt;]
 *         [extension-name ...]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String RESOURCE_REPORT = "../extension-resource-analyzer/reports"; // extension-resource-analyzer의
                                                                                   //   resource-files.csv, 결과 폴더, 또는
                                                                                   //   reports 폴더(최신 결과 자동 선택).
                                                                                   //   --accelerator-only 없이 만든 것
    static final String OCC_REPORT = "../occ-extension-classifier/reports";       // occ-extension-classifier의
                                                                                   //   occ-extensions.csv, 결과 폴더, 또는
                                                                                   //   reports 폴더. null이면 쓰지 않음
                                                                                   //   (내장 규칙으로 OCC extension 판단)
    static final String[] TARGET_EXTENSIONS = {                                    // 판정할 extension.
            // "mmmstorefront", "mmmcore",                                         //   비워 두면({}) 리소스 결과의 extension 전체
    };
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
        AcceleratorClassifier.Options options;
        if (args.length == 0) {
            options = new AcceleratorClassifier.Options(Path.of(RESOURCE_REPORT), OCC_REPORT == null ? null : Path.of(OCC_REPORT),
                    List.of(TARGET_EXTENSIONS), Path.of(OUT_DIR));
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        } else {
            Path resource = Path.of("../extension-resource-analyzer/reports");
            Path occ = Path.of("../occ-extension-classifier/reports");
            Path out = Path.of("reports");
            List<String> names = new ArrayList<>();
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--resource-report" -> resource = Path.of(value(args, ++i, "--resource-report"));
                    case "--occ-report" -> occ = Path.of(value(args, ++i, "--occ-report"));
                    case "--no-occ-report" -> occ = null;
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
            options = new AcceleratorClassifier.Options(resource, occ, names, out);
        }
        System.err.println("[info]   resource-report=" + abs(options.resourceReport()) + ", occ-report="
                + abs(options.occReport()) + ", names=" + (options.names().isEmpty() ? "(all)" : options.names())
                + ", out=" + abs(options.outRoot()));

        AcceleratorClassifier.Result r = AcceleratorClassifier.run(options);
        for (String w : r.warnings()) System.err.println("[warn] " + w);
        System.out.println("resource-files.csv : " + r.resourceCsv());
        System.out.println("occ-extensions.csv : " + (r.occCsv() == null ? "(not used: built-in OCC rule)" : r.occCsv()));
        for (AcceleratorClassifier.Classified c : r.extensions()) {
            if (AcceleratorClassifier.NOT_ACCELERATOR_UI.equals(c.label())) continue;
            System.out.println("[" + c.label() + "] " + c.name()
                    + (c.reasonCodes().isEmpty() ? "" : " : " + String.join(", ", c.reasonCodes()))
                    + (AcceleratorClassifier.UNDETERMINED.equals(c.label()) ? " (resource report: " + c.resourceStatus() + ")" : ""));
        }
        StringBuilder counts = new StringBuilder("extensions: " + r.extensions().size());
        for (String label : AcceleratorClassifier.LABELS) counts.append(", ").append(label).append(": ").append(r.count(label));
        System.out.println(counts);
        System.out.println("report: " + r.reportDir());
        if (!r.complete())
            System.out.println("[WARN] Some inputs were incomplete, some files could not be read, or some extensions are"
                    + " UNDETERMINED; see summary.csv.");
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
        System.err.println("       run.cmd [--resource-report <csv|dir>] [--occ-report <csv|dir> | --no-occ-report]"
                + " [--out <reports dir>] [extension-name ...]");
    }
}
