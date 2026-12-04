package execute;

import com.sapcommerce.builddiff.BuildDiffAnalyzer;

import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Run class of build-diff-analyzer.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute --before &lt;dir&gt; --after &lt;dir&gt; [--name &lt;result name&gt;] [--scope &lt;sub folder&gt;]
 *         [--exclude-dir &lt;name&gt; ...] [--include-unchanged] [--no-copies] [--threads &lt;n&gt;] [--out &lt;reports dir&gt;]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String BEFORE_DIR = "C:/work/base";                  // 빌드 단계 전 폴더 (예: base, after1, after2)
    static final String AFTER_DIR = "C:/work/after1";                 // 빌드 단계 후 폴더 (예: after1, after2, after3)
    static final String RESULT_NAME = "reinstall_addons_result";      // 본 결과 CSV 이름(.csv 생략).
                                                                      //   예: reinstall_addons_result, clean_all_result,
                                                                      //   initialize_result
    static final String SCOPE = "";                                   // 두 폴더 안에서 비교할 하위 폴더 (예: "hybris").
                                                                      //   "" 이면 폴더 전체
    static final String[] EXCLUDED_DIRS = {                           // 이 이름의 폴더(대소문자 무시)는 양쪽 모두 들어가지 않음.
            // "log", "temp",                                         //   전체 비교는 {} 그대로
    };
    static final boolean INCLUDE_UNCHANGED = false;                   // true: 바뀌지 않은 파일(UNCHANGED)도 본 결과 CSV에 출력
    static final boolean FIND_COPIES = true;                          // true: 생성된 파일과 내용이 같은 파일을 전(before) 폴더에서
                                                                      //   찾음(이름·크기가 같은 파일만 비교)
    static final int THREADS = 0;                                     // 해시 계산 스레드 수. 0이면 CPU 수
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
        BuildDiffAnalyzer.Options options;
        if (args.length == 0) {
            options = new BuildDiffAnalyzer.Options(Path.of(BEFORE_DIR), Path.of(AFTER_DIR), SCOPE, RESULT_NAME,
                    new LinkedHashSet<>(List.of(EXCLUDED_DIRS)), INCLUDE_UNCHANGED, FIND_COPIES, THREADS, Path.of(OUT_DIR));
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        } else {
            Path before = null, after = null, out = Path.of("reports");
            String name = "build_diff_result", scope = "";
            boolean unchanged = false, copies = true;
            int threads = 0;
            Set<String> excluded = new LinkedHashSet<>();
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--before" -> before = Path.of(value(args, ++i, "--before"));
                    case "--after" -> after = Path.of(value(args, ++i, "--after"));
                    case "--name" -> name = value(args, ++i, "--name");
                    case "--scope" -> scope = value(args, ++i, "--scope");
                    case "--exclude-dir" -> excluded.add(value(args, ++i, "--exclude-dir"));
                    case "--include-unchanged" -> unchanged = true;
                    case "--no-copies" -> copies = false;
                    case "--threads" -> {
                        String v = value(args, ++i, "--threads");
                        try {
                            threads = Integer.parseInt(v);
                        } catch (NumberFormatException e) {
                            throw new IllegalArgumentException("--threads needs a number: " + v);
                        }
                    }
                    case "--out" -> out = Path.of(value(args, ++i, "--out"));
                    case "-h", "--help" -> {
                        usage();
                        return 0;
                    }
                    default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
                }
            }
            if (before == null || after == null) throw new IllegalArgumentException("--before and --after are required");
            options = new BuildDiffAnalyzer.Options(before, after, scope, name, excluded, unchanged, copies, threads, out);
        }
        if (options.threads() < 0) throw new IllegalArgumentException("threads must be 0 or more: " + options.threads());
        System.err.println("[info]   before=" + abs(options.before()) + ", after=" + abs(options.after()) + ", scope="
                + (options.scope().isEmpty() ? "(all)" : options.scope()) + ", name=" + options.resultName()
                + ", excluded-dirs=" + options.excludedDirs() + ", include-unchanged=" + options.includeUnchanged()
                + ", find-copies=" + options.findCopies() + ", out=" + abs(options.outRoot()));

        BuildDiffAnalyzer.Result r = BuildDiffAnalyzer.run(options, System.err::println);
        System.out.println("before : " + r.beforeRoot() + " (" + r.beforeFiles() + " files)");
        System.out.println("after  : " + r.afterRoot() + " (" + r.afterFiles() + " files)");
        System.out.println("created " + r.count(BuildDiffAnalyzer.CREATED) + ", modified " + r.count(BuildDiffAnalyzer.MODIFIED)
                + ", deleted " + r.count(BuildDiffAnalyzer.DELETED) + ", unchanged " + r.count(BuildDiffAnalyzer.UNCHANGED)
                + (r.count(BuildDiffAnalyzer.UNKNOWN) > 0 ? ", unknown " + r.count(BuildDiffAnalyzer.UNKNOWN) : "")
                + " files; created dirs " + r.createdDirs().size() + ", deleted dirs " + r.deletedDirs().size());
        long copies = r.entries().stream().filter(e -> !e.sameContentInBefore().isEmpty()).count();
        if (options.findCopies()) System.out.println("created files with the same content in before: " + copies);
        System.out.println("report: " + r.reportDir().resolve(options.resultName() + ".csv"));
        if (!r.complete()) System.out.println("[WARN] Some files or folders could not be read; see problems.csv.");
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
        System.err.println("       run.cmd --before <dir> --after <dir> [--name <result name>] [--scope <sub folder>]"
                + " [--exclude-dir <name>]... [--include-unchanged] [--no-copies] [--threads <n>] [--out <reports dir>]");
    }
}
