package execute;

import com.sapcommerce.ancestor.AncestorAnalyzer;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Run class of java-ancestor-analyzer.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute [--resource-report &lt;csv|dir&gt;] [--jar-report &lt;csv|dir&gt;] [--exclude-dir &lt;name&gt; ...] [--out &lt;reports dir&gt;] [extension-name ...]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String[] TARGET_EXTENSIONS = {                       // 결과를 낼 extension 이름.
            // "mmmcore", "mmmfacades", "mmmstorefront",              //   비워 두면({}) resource-files.csv에 있는 extension 전체.
    };                                                                //   부모 추적에는 지정과 관계없이 리포트의 모든 .java를 씀
    static final String RESOURCE_REPORT = "../extension-resource-analyzer/reports"; // extension-resource-analyzer의
                                                                      //   resource-files.csv, 결과 폴더, 또는 reports 폴더
                                                                      //   (최신 결과 폴더 자동 선택)
    static final String[] EXCLUDED_DIRS = {                           // relative_path 안에 이 이름의 폴더(대소문자 무시)가
            // "gensrc", "testsrc",                                   //   있는 .java는 결과에서 제외(부모 추적에는 사용)
    };
    static final String JAR_DECOMPILER_REPORT = null;                 // (선택) jar-decompiler의 jars.csv, 결과 폴더, 또는 reports
                                                                      //   폴더. 예: "../jar-decompiler/reports". null이면 쓰지 않음
                                                                      //   (소스·JDK에 없는 부모는 EXTERNAL로 남음)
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
        AncestorAnalyzer.Options options;
        if (args.length == 0) {
            options = new AncestorAnalyzer.Options(Path.of(RESOURCE_REPORT), List.of(TARGET_EXTENSIONS),
                    new LinkedHashSet<>(List.of(EXCLUDED_DIRS)), Path.of(OUT_DIR),
                    JAR_DECOMPILER_REPORT == null ? null : Path.of(JAR_DECOMPILER_REPORT));
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        } else {
            Path report = Path.of("../extension-resource-analyzer/reports");
            Path out = Path.of("reports");
            Path jarReport = null;
            Set<String> excluded = new LinkedHashSet<>();
            List<String> targets = new ArrayList<>();
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--resource-report" -> report = Path.of(value(args, ++i, "--resource-report"));
                    case "--exclude-dir" -> excluded.add(value(args, ++i, "--exclude-dir"));
                    case "--out" -> out = Path.of(value(args, ++i, "--out"));
                    case "--jar-report" -> jarReport = Path.of(value(args, ++i, "--jar-report"));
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
            options = new AncestorAnalyzer.Options(report, targets, excluded, out, jarReport);
        }
        System.err.println("[info]   resource-report=" + abs(options.resourceReport()) + ", targets="
                + (options.targets().isEmpty() ? "(all in report)" : options.targets()) + ", excluded-dirs="
                + options.excludedDirs() + ", jar-report=" + abs(options.jarReport()) + ", out=" + abs(options.outRoot()));

        AncestorAnalyzer.Result r = AncestorAnalyzer.run(options, System.err::println);
        for (String w : r.warnings()) System.err.println("[warn] " + w);
        System.out.println("resource-files.csv : " + r.resourceFilesCsv());
        System.out.println("indexed: " + r.indexedFiles() + " .java files, " + r.indexedTypes() + " types (read errors "
                + r.readErrors() + ", duplicate type names " + r.duplicates().size() + ")");
        for (AncestorAnalyzer.Target t : r.targets())
            System.out.println("[" + t.status() + "] " + t.name() + " : " + t.javaFiles() + " java files"
                    + (t.excludedJavaFiles() > 0 ? " (excluded " + t.excludedJavaFiles() + ")" : ""));
        System.out.println("reported: " + r.files().size() + " (OK " + r.count("OK") + ", NO_TYPE " + r.count("NO_TYPE")
                + ", READ_ERROR " + r.count("READ_ERROR") + ")");
        if (r.jars() != null)
            System.out.println("jars.csv : " + r.jars().jarsCsv() + " (" + r.jars().jars().size() + " jars, classes found "
                    + r.jars().foundCount() + ", in several jars " + r.jars().duplicates().size() + ")");
        System.out.println("root_ancestor_status: " + r.files().stream().filter(f -> "OK".equals(f.status()))
                .collect(java.util.stream.Collectors.groupingBy(com.sapcommerce.ancestor.ReportWriter::rootStatus,
                        java.util.TreeMap::new, java.util.stream.Collectors.counting())));
        System.out.println("report: " + r.reportDir());
        if (!r.complete()) System.out.println("[WARN] Some targets are not in the report, some files could not be read, or"
                + " the source report is incomplete; see targets.csv and summary.csv.");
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
                + " [--out <reports dir>] [--jar-report <jars.csv|dir>] [extension-name ...]");
        System.err.println("       no extension-name: every extension in resource-files.csv");
    }
}
