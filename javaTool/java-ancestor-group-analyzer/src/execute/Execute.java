package execute;

import com.sapcommerce.ancestorgroup.AncestorGroupAnalyzer;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Run class of java-ancestor-group-analyzer.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute --extension &lt;name&gt; [--ancestor-report &lt;csv|dir&gt;] [--compound-word &lt;word&gt; ...] [--out &lt;reports dir&gt;]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String TARGET_EXTENSION = "";                        // 그룹화 대상 extension 이름(하나). 예: "mmmstorefront"
                                                                      //   비어 있으면 실행하지 않음
    static final String ANCESTOR_REPORT = "../java-ancestor-analyzer/reports"; // java-ancestor-analyzer의
                                                                      //   java-ancestors.csv, 결과 폴더, 또는 reports 폴더
                                                                      //   (최신 결과 폴더 자동 선택)
    static final String[] COMPOUND_WORDS = {                          // 카멜케이스로 나누지 않고 한 단어로 보는 말
            "LogIn",
    };
    static final String OUT_DIR = "reports";                          // 결과 상위 폴더. 실행마다 yyyyMMdd_HHmmss_고유값 폴더를 만듦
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

    static int run(String[] args) throws Exception {
        AncestorGroupAnalyzer.Options options;
        if (args.length == 0) {
            options = new AncestorGroupAnalyzer.Options(Path.of(ANCESTOR_REPORT), TARGET_EXTENSION,
                    List.of(COMPOUND_WORDS), Path.of(OUT_DIR));
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        } else {
            Path report = Path.of(ANCESTOR_REPORT);
            Path out = Path.of(OUT_DIR);
            String extension = null;
            List<String> compound = new ArrayList<>(List.of(COMPOUND_WORDS));
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--extension" -> extension = value(args, ++i, "--extension");
                    case "--ancestor-report" -> report = Path.of(value(args, ++i, "--ancestor-report"));
                    case "--compound-word" -> compound.add(value(args, ++i, "--compound-word"));
                    case "--out" -> out = Path.of(value(args, ++i, "--out"));
                    case "-h", "--help" -> {
                        usage();
                        return 0;
                    }
                    default -> {
                        if (args[i].startsWith("--")) throw new IllegalArgumentException("Unknown option: " + args[i]);
                        if (extension != null) throw new IllegalArgumentException("Only one extension can be given");
                        extension = args[i];
                    }
                }
            }
            options = new AncestorGroupAnalyzer.Options(report, extension, compound, out);
        }
        if (options.extension() == null || options.extension().isBlank())
            throw new IllegalArgumentException("Target extension is not set (TARGET_EXTENSION in EDIT HERE, or --extension)."
                    + " Stopped.");
        System.err.println("[info]   ancestor-report=" + abs(options.ancestorReport()) + ", extension="
                + options.extension() + ", compound-words=" + options.compoundWords() + ", out=" + abs(options.outRoot()));

        AncestorGroupAnalyzer.Result r = AncestorGroupAnalyzer.run(options);
        System.out.println("java-ancestors.csv : " + r.inputCsv().toAbsolutePath().normalize());
        System.out.println("extension " + r.extension() + " : " + r.rows().size() + " files, " + r.nameGroups().size()
                + " name groups, " + r.routeGroups().size() + " route groups");
        System.out.println("top name groups:");
        for (AncestorGroupAnalyzer.Group g : r.nameGroups().stream().limit(10).toList())
            System.out.println("  " + g.key() + " : " + g.count());
        System.out.println("top route groups:");
        for (AncestorGroupAnalyzer.Group g : r.routeGroups().stream().limit(10).toList())
            System.out.println("  " + g.key() + " : " + g.count());
        System.out.println("report: " + r.reportDir().toAbsolutePath().normalize());
        return 0;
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
        System.err.println("       run.cmd --extension <name> [--ancestor-report <java-ancestors.csv|dir>]"
                + " [--compound-word <word>]... [--out <reports dir>]");
    }
}
