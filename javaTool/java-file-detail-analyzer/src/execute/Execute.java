package execute;

import com.sapcommerce.javafile.JavaFileDetailAnalyzer;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Run class of java-file-detail-analyzer.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute [--resource-report &lt;csv|dir&gt;] [--exclude-dir &lt;name&gt; ...] [--out &lt;reports dir&gt;] [extension-name ...]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String[] TARGET_EXTENSIONS = {                       // 분석대상 extension 이름.
            // "mmmcore", "mmmfacades", "mmmstorefront",              //   비워 두면({}) resource-files.csv에 있는 extension 전체
    };
    static final String RESOURCE_REPORT = "../extension-resource-analyzer/reports"; // extension-resource-analyzer의
                                                                      //   resource-files.csv, 결과 폴더, 또는 reports 폴더
                                                                      //   (최신 결과 폴더 자동 선택)
    static final String[] EXCLUDED_DIRS = {                           // relative_path 안에 이 이름의 폴더(대소문자 무시)가
            // "gensrc", "testsrc", "addonsrc",                       //   있는 .java는 제외. 전체 분석은 {} 그대로
    };
    static final String OUT_DIR = "reports";                          // 결과 상위 폴더. 실행마다 yyyyMMdd_HHmmss_고유값 폴더를 만듦
    // ===================== end of EDIT HERE =====================

    /** Annotations printed on the console (the full list is annotations.csv). */
    private static final int CONSOLE_TOP = 15;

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
        JavaFileDetailAnalyzer.Options options;
        if (args.length == 0) {
            options = new JavaFileDetailAnalyzer.Options(Path.of(RESOURCE_REPORT), List.of(TARGET_EXTENSIONS),
                    new LinkedHashSet<>(List.of(EXCLUDED_DIRS)), Path.of(OUT_DIR));
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        } else {
            Path report = Path.of("../extension-resource-analyzer/reports");
            Path out = Path.of("reports");
            Set<String> excluded = new LinkedHashSet<>();
            List<String> targets = new ArrayList<>();
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--resource-report" -> report = Path.of(value(args, ++i, "--resource-report"));
                    case "--exclude-dir" -> excluded.add(value(args, ++i, "--exclude-dir"));
                    case "--out" -> out = Path.of(value(args, ++i, "--out"));
                    case "-h", "--help" -> {
                        usage();
                        return 0;
                    }
                    default -> {
                        if (args[i].startsWith("--")) throw new IllegalArgumentException("Unknown option: " + args[i]);
                        targets.add(args[i]);
                    }
                }
            }
            options = new JavaFileDetailAnalyzer.Options(report, targets, excluded, out);
        }
        System.err.println("[info]   resource-report=" + abs(options.resourceReport()) + ", targets="
                + (options.targets().isEmpty() ? "(all in report)" : options.targets()) + ", excluded-dirs="
                + options.excludedDirs() + ", out=" + abs(options.outRoot()));

        JavaFileDetailAnalyzer.Result r = JavaFileDetailAnalyzer.run(options);
        for (String w : r.warnings()) System.err.println("[warn] " + w);
        System.out.println("resource-files.csv : " + r.resourceFilesCsv());
        for (JavaFileDetailAnalyzer.Target t : r.targets())
            System.out.println("[" + t.status() + "] " + t.name() + " : " + t.javaFiles() + " java files"
                    + (t.excludedJavaFiles() > 0 ? " (excluded " + t.excludedJavaFiles() + ")" : ""));
        Map<String, Long> kinds = r.files().stream().filter(JavaFileDetailAnalyzer.FileResult::read)
                .collect(Collectors.groupingBy(JavaFileDetailAnalyzer.FileResult::typeKind, TreeMap::new, Collectors.counting()));
        System.out.println("java files: " + r.files().size() + " " + kinds
                + (r.unreadFiles() > 0 ? ", unread: " + r.unreadFiles() : ""));
        List<JavaFileDetailAnalyzer.Usage> usages = r.usages();
        Map<String, Long> counts = usages.stream()
                .collect(Collectors.groupingBy(JavaFileDetailAnalyzer.Usage::annotation, Collectors.counting()));
        System.out.println("annotation usages: " + usages.size() + ", distinct annotations: " + counts.size());
        counts.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry::getKey))
                .limit(CONSOLE_TOP).forEach(e -> System.out.println("  " + e.getKey() + " : " + e.getValue()));
        System.out.println("import declarations: " + r.imports().size());
        System.out.println("report: " + r.reportDir());
        if (!r.complete()) System.out.println("[WARN] Some targets are not in the report, some files could not be read,"
                + " or the source report is incomplete; see targets.csv and summary.csv.");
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
        System.err.println("       run.cmd [--resource-report <resource-files.csv|dir>] [--exclude-dir <name>]..."
                + " [--out <reports dir>] [extension-name ...]");
        System.err.println("       no extension-name: every extension in resource-files.csv");
    }
}
