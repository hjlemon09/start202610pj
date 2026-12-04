package execute;

import com.sapcommerce.javaname.NamePatternAnalyzer;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Run class of java-name-pattern-analyzer.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute [--resource-report &lt;csv|dir&gt;] [--min-group-size &lt;n&gt;] [--exclude-dir &lt;name&gt; ...]
 *         [--out &lt;reports dir&gt;] [extension-name ...]</pre>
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
    static final int MIN_GROUP_SIZE = 2;                              // 파일이 이 수 이상인 그룹만 출력.
                                                                      //   1이면 파일 1개뿐인 접미사까지 모두 출력
    static final String[] EXCLUDED_DIRS = {                           // relative_path 안에 이 이름의 폴더(대소문자 무시)가
            // "gensrc", "testsrc",                                   //   있는 .java는 제외. 전체 분석은 {} 그대로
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

    private static int run(String[] args) throws Exception {
        NamePatternAnalyzer.Options options;
        if (args.length == 0) {
            options = new NamePatternAnalyzer.Options(Path.of(RESOURCE_REPORT), List.of(TARGET_EXTENSIONS),
                    new LinkedHashSet<>(List.of(EXCLUDED_DIRS)), MIN_GROUP_SIZE, Path.of(OUT_DIR));
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        } else {
            Path report = Path.of("../extension-resource-analyzer/reports");
            Path out = Path.of("reports");
            int min = 2;
            Set<String> excluded = new LinkedHashSet<>();
            List<String> targets = new ArrayList<>();
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--resource-report" -> report = Path.of(value(args, ++i, "--resource-report"));
                    case "--min-group-size" -> {
                        String v = value(args, ++i, "--min-group-size");
                        try {
                            min = Integer.parseInt(v);
                        } catch (NumberFormatException e) {
                            throw new IllegalArgumentException("--min-group-size needs a number: " + v);
                        }
                    }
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
            options = new NamePatternAnalyzer.Options(report, targets, excluded, min, out);
        }
        System.err.println("[info]   resource-report=" + abs(options.resourceReport()) + ", targets="
                + (options.targets().isEmpty() ? "(all in report)" : options.targets()) + ", min-group-size="
                + options.minGroupSize() + ", excluded-dirs=" + options.excludedDirs() + ", out=" + abs(options.outRoot()));

        NamePatternAnalyzer.Result r = NamePatternAnalyzer.run(options);
        for (String w : r.warnings()) System.err.println("[warn] " + w);
        System.out.println("resource-files.csv : " + r.resourceFilesCsv());
        for (NamePatternAnalyzer.Target t : r.targets())
            System.out.println("[" + t.status() + "] " + t.name() + " : " + t.javaFiles() + " java files"
                    + (t.excludedJavaFiles() > 0 ? " (excluded " + t.excludedJavaFiles() + ")" : ""));
        List<NamePatternAnalyzer.Group> groups = r.groupsInOrder();
        System.out.println("java files: " + r.files().size() + ", groups: " + groups.size() + " (level 1: "
                + r.topGroups().size() + ", deepest level: "
                + groups.stream().mapToInt(NamePatternAnalyzer.Group::level).max().orElse(0) + ")");
        for (NamePatternAnalyzer.Group g : r.topGroups().stream().limit(10).toList())
            System.out.println("  " + g.suffix() + " : " + g.fileCount() + " files, " + g.subgroups().size() + " sub-groups");
        System.out.println("report: " + r.reportDir());
        if (!r.complete()) System.out.println("[WARN] Some targets are not in the report or the source report is incomplete;"
                + " see targets.csv and summary.csv.");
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
        System.err.println("       run.cmd [--resource-report <resource-files.csv|dir>] [--min-group-size <n>]"
                + " [--exclude-dir <name>]... [--out <reports dir>] [extension-name ...]");
        System.err.println("       no extension-name: every extension in resource-files.csv");
    }
}
