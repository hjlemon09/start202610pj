package execute;

import com.javatool.jardecompile.JarDecompiler;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Run class of jar-decompiler.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute &lt;SOURCE_ROOT&gt; [OUTPUT_ROOT] [--sub &lt;relative folder&gt; ...] [--exclude-dir &lt;name&gt; ...]
 *         [--no-decompile] [--report &lt;reports dir&gt;]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String SOURCE_ROOT = "C:/hybris";                    // [필수] 분석대상 루트 경로. 이 아래의 모든 *.jar를 찾음
    static final String OUTPUT_ROOT = null;                           // [필수] output 루트 경로. SOURCE_ROOT와 같은 폴더 구조로
                                                                      //   jar를 압축해제함(.../a.jar -> .../a/).
                                                                      //   null이면 SOURCE_ROOT와 같은 레벨에 "_jar"를 붙인 폴더
                                                                      //   (예: C:/hybris -> C:/hybris_jar)
    static final String[] TARGET_SUB_PATHS = {                        // (선택) SOURCE_ROOT 안에서 jar를 찾을 하위 폴더.
            // "bin/custom",                                          //   비워 두면({}) SOURCE_ROOT 전체. 시간을 줄일 때 사용
    };
    static final String[] EXCLUDED_DIRS = {                           // (선택) 들어가지 않을 폴더 이름(대소문자 무시)
            // "node_modules", ".git",
    };
    static final boolean DECOMPILE = true;                            // (선택) false: 압축해제만 하고 디컴파일하지 않음
    static final String REPORT_DIR = "reports";                       // (선택) 실행 결과 CSV의 상위 폴더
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
        JarDecompiler.Options options;
        if (args.length == 0) {
            if (SOURCE_ROOT == null || SOURCE_ROOT.isBlank())
                throw new IllegalArgumentException("SOURCE_ROOT is required (EDIT HERE of execute/Execute.java)");
            options = new JarDecompiler.Options(Path.of(SOURCE_ROOT), OUTPUT_ROOT == null ? null : Path.of(OUTPUT_ROOT),
                    List.of(TARGET_SUB_PATHS), new LinkedHashSet<>(List.of(EXCLUDED_DIRS)), DECOMPILE, Path.of(REPORT_DIR));
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        } else {
            List<String> positional = new ArrayList<>();
            List<String> subs = new ArrayList<>();
            Set<String> excluded = new LinkedHashSet<>();
            boolean decompile = true;
            Path report = Path.of("reports");
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--sub" -> subs.add(value(args, ++i, "--sub"));
                    case "--exclude-dir" -> excluded.add(value(args, ++i, "--exclude-dir"));
                    case "--no-decompile" -> decompile = false;
                    case "--report" -> report = Path.of(value(args, ++i, "--report"));
                    case "-h", "--help" -> {
                        usage();
                        return 0;
                    }
                    default -> {
                        if (args[i].startsWith("--")) throw new IllegalArgumentException("Unknown option: " + args[i]);
                        positional.add(args[i]);
                    }
                }
            }
            if (positional.isEmpty() || positional.size() > 2)
                throw new IllegalArgumentException("Give SOURCE_ROOT and optionally OUTPUT_ROOT");
            options = new JarDecompiler.Options(Path.of(positional.get(0)),
                    positional.size() == 2 ? Path.of(positional.get(1)) : null, subs, excluded, decompile, report);
        }
        Path output = options.outputRoot() != null ? options.outputRoot() : JarDecompiler.defaultOutputRoot(options.sourceRoot());
        System.err.println("[info]   source-root=" + abs(options.sourceRoot()) + ", output-root=" + abs(output)
                + (options.outputRoot() == null ? " (default)" : "") + ", sub-paths="
                + (options.targetSubPaths().isEmpty() ? "(all)" : options.targetSubPaths()) + ", excluded-dirs="
                + options.excludedDirs() + ", decompile=" + options.decompile() + ", report=" + abs(options.reportRoot()));

        JarDecompiler.Result r = JarDecompiler.run(options, System.err::println);
        for (String w : r.warnings()) System.err.println("[warn] " + w);
        for (JarDecompiler.JarResult j : r.jars())
            if (!"DONE".equals(j.status())) System.out.println("[" + j.status() + "] " + j.relativePath() + " - " + j.detail());
        System.out.println("jars: " + r.jars().size() + ", done: " + r.doneJars() + ", extracted files: "
                + r.sum(JarDecompiler.JarResult::files) + ", class files: " + r.sum(JarDecompiler.JarResult::classes)
                + ", decompiled .java: " + r.sum(JarDecompiler.JarResult::decompiled) + " (partial "
                + r.sum(JarDecompiler.JarResult::partial) + ", failed " + r.sum(JarDecompiler.JarResult::failed)
                + "), elapsed: " + r.elapsedMillis() / 1000 + "s");
        System.out.println("output: " + r.outputRoot());
        System.out.println("report: " + r.reportDir());
        if (!r.complete()) System.out.println("[WARN] Some jars or entries failed; see jars.csv and failures.csv.");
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
        System.err.println("       run.cmd <SOURCE_ROOT> [OUTPUT_ROOT] [--sub <relative folder>]... [--exclude-dir <name>]..."
                + " [--no-decompile] [--report <reports dir>]");
        System.err.println("       no OUTPUT_ROOT: sibling folder <SOURCE_ROOT>_jar");
    }
}
