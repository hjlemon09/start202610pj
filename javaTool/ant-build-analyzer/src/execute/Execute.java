package execute;

import com.tools.antbuild.AntBuildAnalyzer;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Run class of ant-build-analyzer.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute [--root] &lt;dir or file&gt; ... [--keyword &lt;text&gt; ...] [--start &lt;target&gt; ...]
 *         [--exclude-dir &lt;name&gt; ...] [--max-chains &lt;n&gt;] [--max-depth &lt;n&gt;] [--out &lt;reports dir&gt;]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String[] ROOTS = {                                   // 스캔할 폴더 또는 Ant xml 파일. 하위 폴더 포함
            "C:/hybris/bin/platform",                                 //   플랫폼 빌드(build.xml, resources/ant/*.xml)
            "C:/hybris/bin/modules",                                  //   SAP 기본 extension의 buildcallbacks.xml
            "C:/hybris/bin/custom",                                   //   우리 extension의 buildcallbacks.xml
    };                                                                //   비어 있으면 실행하지 않음. 없는 경로는 problems.csv에 기록
    // 빌드 지도(build-map.html)는 ROOTS만 지정하면 항상 만들어짐. 아래 두 항목은 비워 둬도 됨(선택)
    static final String[] KEYWORDS = {                                // (선택) 특정 단어가 나오는 곳만 추려 볼 때. 대소문자 무시
            // "commonweb",                                           //   결과: hits.csv, trace.md
    };
    static final String[] START_TARGETS = {                           // (선택) 호출 트리를 텍스트로도 저장할 target. 예: "all"
            // "all",                                                 //   결과: calltree-<target>.txt
    };
    static final String[] EXCLUDED_DIRS = {                           // 이 이름의 폴더(대소문자 무시)는 들어가지 않음
            ".git", "node_modules",
    };
    static final int MAX_CHAINS = 20;                                 // 정의 하나에 표시할 호출 경로 최대 개수
    static final int MAX_DEPTH = 40;                                  // 호출 경로·호출 트리의 최대 깊이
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
            System.err.println("[ERROR] " + e);
            System.exit(1);
        }
    }

    static int run(String[] args) throws Exception {
        AntBuildAnalyzer.Options options;
        if (args.length == 0) {
            if (ROOTS.length == 0)
                throw new IllegalArgumentException("ROOTS must be set in the EDIT HERE block. Stopped.");
            options = new AntBuildAnalyzer.Options(paths(List.of(ROOTS)), List.of(KEYWORDS), List.of(START_TARGETS),
                    new LinkedHashSet<>(List.of(EXCLUDED_DIRS)), MAX_CHAINS, MAX_DEPTH, Path.of(OUT_DIR));
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        } else {
            List<String> roots = new ArrayList<>(), keywords = new ArrayList<>(), starts = new ArrayList<>();
            Set<String> excluded = new LinkedHashSet<>(List.of(".git", "node_modules"));
            int maxChains = 20, maxDepth = 40;
            Path out = Path.of("reports");
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--root" -> roots.add(value(args, ++i, "--root"));
                    case "--keyword" -> keywords.add(value(args, ++i, "--keyword"));
                    case "--start" -> starts.add(value(args, ++i, "--start"));
                    case "--exclude-dir" -> excluded.add(value(args, ++i, "--exclude-dir"));
                    case "--max-chains" -> maxChains = number(value(args, ++i, "--max-chains"), "--max-chains");
                    case "--max-depth" -> maxDepth = number(value(args, ++i, "--max-depth"), "--max-depth");
                    case "--out" -> out = Path.of(value(args, ++i, "--out"));
                    case "-h", "--help" -> {
                        usage();
                        return 0;
                    }
                    default -> {
                        if (args[i].startsWith("--")) throw new IllegalArgumentException("Unknown option: " + args[i]);
                        roots.add(args[i]);
                    }
                }
            }
            if (roots.isEmpty()) throw new IllegalArgumentException("At least one root folder or file is required");
            options = new AntBuildAnalyzer.Options(paths(roots), keywords, starts, excluded, maxChains, maxDepth, out);
        }
        System.err.println("[info]   roots=" + options.roots() + ", keywords=" + options.keywords() + ", start="
                + options.startTargets() + ", excluded-dirs=" + options.excludedDirs() + ", out="
                + options.outRoot().toAbsolutePath().normalize());

        AntBuildAnalyzer.Result r = AntBuildAnalyzer.run(options, System.err::println);
        System.out.println("xml files : " + r.scannedXml() + " read, " + r.antFiles() + " Ant build files");
        System.out.println("defs      : " + r.targets() + " targets, " + r.macros() + " macros");
        System.out.println("calls     : " + r.calls() + " (" + r.unresolvedCalls() + " not resolved)");
        for (Map.Entry<String, Integer> e : r.hitsByKeyword().entrySet())
            System.out.println("keyword   : " + e.getKey() + " -> " + e.getValue() + " hits (hits.csv, trace.md)");
        for (Map.Entry<String, Integer> e : r.startTargetsFound().entrySet())
            System.out.println("start     : " + e.getKey() + (e.getValue() == 0 ? " -> NOT FOUND" : " -> calltree-"
                    + e.getKey() + ".txt"));
        System.out.println("report    : " + r.reportDir().toAbsolutePath().normalize());
        System.out.println("map       : " + r.reportDir().resolve("build-map.html").toAbsolutePath().normalize()
                + "   <- open this in a browser");
        if (r.antFiles() == 0) {
            System.out.println("[WARN] No Ant build file (root element <project>) was found under the roots.");
            return 1;
        }
        if (!r.complete()) {
            System.out.println("[WARN] Some files could not be read or a start target was not found; see problems.csv.");
            return 1;
        }
        return 0;
    }

    private static List<Path> paths(List<String> list) {
        List<Path> out = new ArrayList<>();
        for (String s : list) if (!s.isBlank()) out.add(Path.of(s));
        return out;
    }

    private static int number(String v, String option) {
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(option + " needs a number: " + v);
        }
    }

    private static String value(String[] args, int i, String option) {
        if (i >= args.length || args[i].startsWith("--")) throw new IllegalArgumentException(option + " needs a value");
        return args[i];
    }

    private static void usage() {
        System.err.println("usage: run.cmd   (no arguments: EDIT HERE settings of execute/Execute.java)");
        System.err.println("       run.cmd [--root] <dir or file>... [--keyword <text>]... [--start <target>]..."
                + " [--exclude-dir <name>]... [--max-chains <n>] [--max-depth <n>] [--out <reports dir>]");
    }
}
