package execute;

import com.tools.filelistdiff.FileListDiffAnalyzer;

import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Run class of file-list-diff-analyzer.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute [--before] &lt;report&gt; [--after] &lt;report&gt; [--name &lt;result name&gt;] [--scope &lt;sub folder&gt;]
 *         [--exclude-dir &lt;name&gt; ...] [--include-unchanged] [--no-copies] [--hybris-root &lt;folder&gt;] [--out &lt;reports dir&gt;]</pre>
 * A report is a report folder of file-list-analyzer, or its files.csv.
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String BEFORE_REPORT = "";                           // 빌드 전 리포트: file-list-analyzer의 결과 폴더 또는 그 안의 files.csv
                                                                      //   예: "../file-list-analyzer/reports/20261216_100000_ab12cd34"
    static final String AFTER_REPORT = "";                            // 빌드 후 리포트. 위와 같음
    static final String RESULT_NAME = "report_diff_result";           // 본 결과 CSV 이름(.csv 생략). 예: clean_all_result
    static final String SCOPE = "";                                   // 리포트 안에서 비교할 하위 폴더(예: "bin/custom"). "" 이면 전체
    static final String[] EXCLUDED_DIRS = {                           // 이 이름의 폴더(대소문자 무시) 아래는 비교에서 뺌
            // "log", "temp",                                         //   전체 비교는 {} 그대로
    };
    static final boolean INCLUDE_UNCHANGED = false;                   // true: 바뀌지 않은 파일(UNCHANGED)도 본 결과 CSV에 출력
    static final boolean FIND_COPIES = true;                          // true: 생성된 파일과 SHA-256이 같은 파일을 빌드 전 리포트에서 찾음
    static final String HYBRIS_ROOT = "";                             // (선택) 리포트를 만든 실제 폴더. 주면 extensioninfo.xml에서
                                                                      //   extension 이름을 읽음. "" 이면 폴더 이름을 extension 이름으로 씀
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
        FileListDiffAnalyzer.Options options;
        if (args.length == 0) {
            if (BEFORE_REPORT.isBlank() || AFTER_REPORT.isBlank())
                throw new IllegalArgumentException("BEFORE_REPORT and AFTER_REPORT must be set in the EDIT HERE block. Stopped.");
            options = new FileListDiffAnalyzer.Options(Path.of(BEFORE_REPORT), Path.of(AFTER_REPORT), RESULT_NAME, SCOPE,
                    new LinkedHashSet<>(List.of(EXCLUDED_DIRS)), INCLUDE_UNCHANGED, FIND_COPIES,
                    HYBRIS_ROOT.isBlank() ? null : Path.of(HYBRIS_ROOT), Path.of(OUT_DIR));
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        } else {
            String before = null, after = null, name = null, scope = "", hybrisRoot = null;
            Path out = Path.of("reports");
            Set<String> excluded = new LinkedHashSet<>();
            boolean includeUnchanged = false, findCopies = true;
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--before" -> before = value(args, ++i, "--before");
                    case "--after" -> after = value(args, ++i, "--after");
                    case "--name" -> name = value(args, ++i, "--name");
                    case "--scope" -> scope = value(args, ++i, "--scope");
                    case "--exclude-dir" -> excluded.add(value(args, ++i, "--exclude-dir"));
                    case "--include-unchanged" -> includeUnchanged = true;
                    case "--no-copies" -> findCopies = false;
                    case "--hybris-root" -> hybrisRoot = value(args, ++i, "--hybris-root");
                    case "--out" -> out = Path.of(value(args, ++i, "--out"));
                    case "-h", "--help" -> {
                        usage();
                        return 0;
                    }
                    default -> {
                        if (args[i].startsWith("--")) throw new IllegalArgumentException("Unknown option: " + args[i]);
                        if (before == null) before = args[i];
                        else if (after == null) after = args[i];
                        else throw new IllegalArgumentException("Only two reports can be given");
                    }
                }
            }
            if (before == null || after == null) throw new IllegalArgumentException("Give two reports (--before and --after)");
            options = new FileListDiffAnalyzer.Options(Path.of(before), Path.of(after), name, scope, excluded, includeUnchanged,
                    findCopies, hybrisRoot == null ? null : Path.of(hybrisRoot), out);
        }

        FileListDiffAnalyzer.Result r = FileListDiffAnalyzer.run(options, System.err::println);
        for (String w : r.warnings()) System.err.println("[warn] " + w);
        System.out.println("before: " + r.beforeReport() + (r.beforeRoot().isEmpty() ? "" : "  (" + r.beforeRoot() + ")"));
        System.out.println("after : " + r.afterReport() + (r.afterRoot().isEmpty() ? "" : "  (" + r.afterRoot() + ")"));
        System.out.println("basis : " + r.basis() + (r.compareDirs() ? ", folders compared" : ", folders not compared"));
        System.out.println("files : created " + r.count(FileListDiffAnalyzer.CREATED) + ", modified " + r.count(FileListDiffAnalyzer.MODIFIED)
                + ", deleted " + r.count(FileListDiffAnalyzer.DELETED) + ", unchanged " + r.count(FileListDiffAnalyzer.UNCHANGED)
                + " (rewritten " + r.rewritten() + ")" + (r.count(FileListDiffAnalyzer.UNKNOWN) > 0
                ? ", unknown " + r.count(FileListDiffAnalyzer.UNKNOWN) : ""));
        if (r.compareDirs())
            System.out.println("folders: created " + r.createdDirs().size() + ", deleted " + r.deletedDirs().size());
        System.out.println("report: " + r.reportDir());
        if (!r.complete()) {
            System.out.println("[WARN] the comparison is not complete (a report is incomplete, has bad rows, or a file could not be judged); see summary.csv and problems.csv.");
            return 1;
        }
        return 0;
    }

    private static String value(String[] args, int i, String option) {
        if (i >= args.length || args[i].startsWith("--")) throw new IllegalArgumentException(option + " needs a value");
        return args[i];
    }

    private static void usage() {
        System.err.println("usage: run.cmd   (no arguments: EDIT HERE settings of execute/Execute.java)");
        System.err.println("       run.cmd [--before] <report> [--after] <report> [--name <result name>] [--scope <sub folder>]");
        System.err.println("               [--exclude-dir <name>]... [--include-unchanged] [--no-copies] [--hybris-root <folder>] [--out <reports dir>]");
        System.err.println("       <report>: a report folder of file-list-analyzer, or its files.csv");
    }
}
