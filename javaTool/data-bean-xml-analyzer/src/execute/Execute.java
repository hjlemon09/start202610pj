package execute;

import com.sapcommerce.databean.DataBeanXmlAnalyzer;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Run class of data-bean-xml-analyzer.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute [--resource-report &lt;csv|dir&gt;] [--exclude-dir &lt;name&gt; ...] [--out &lt;reports dir&gt;] [extension-name ...]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String[] TARGET_EXTENSIONS = {                       // 분석대상 extension 이름.
            // "mmmcore", "mmmfacades", "mmmocc",                     //   비워 두면({}) resource-files.csv에 있는 extension 전체
    };
    static final String RESOURCE_REPORT = "../extension-resource-analyzer/reports"; // extension-resource-analyzer의
                                                                      //   resource-files.csv, 결과 폴더, 또는 reports 폴더
                                                                      //   (최신 결과 폴더 자동 선택)
    static final String[] EXCLUDED_DIRS = {                           // relative_path 안에 이 이름의 폴더(대소문자 무시)가
            // "testsrc",                                             //   있는 *beans.xml은 제외. 전체 분석은 {} 그대로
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
        DataBeanXmlAnalyzer.Options options;
        if (args.length == 0) {
            options = new DataBeanXmlAnalyzer.Options(Path.of(RESOURCE_REPORT), List.of(TARGET_EXTENSIONS),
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
            options = new DataBeanXmlAnalyzer.Options(report, targets, excluded, out);
        }
        System.err.println("[info]   resource-report=" + abs(options.resourceReport()) + ", targets="
                + (options.targets().isEmpty() ? "(all in report)" : options.targets()) + ", excluded-dirs="
                + options.excludedDirs() + ", out=" + abs(options.outRoot()));

        DataBeanXmlAnalyzer.Result r = DataBeanXmlAnalyzer.run(options);
        for (String w : r.warnings()) System.err.println("[warn] " + w);
        System.out.println("resource-files.csv : " + r.resourceFilesCsv());
        for (DataBeanXmlAnalyzer.Target t : r.targets())
            System.out.println("[" + t.status() + "] " + t.name() + " : " + t.xmlFiles() + " *beans.xml files"
                    + (t.excludedXmlFiles() > 0 ? " (excluded " + t.excludedXmlFiles() + ")" : ""));
        Map<String, Long> statuses = r.files().stream()
                .collect(Collectors.groupingBy(f -> f.parsed().status(), TreeMap::new, Collectors.counting()));
        Map<String, Long> kinds = r.beans().stream()
                .collect(Collectors.groupingBy(b -> b.definition().kind(), TreeMap::new, Collectors.counting()));
        System.out.println("*beans.xml files: " + r.files().size() + " " + statuses);
        System.out.println("definitions: " + kinds);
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
