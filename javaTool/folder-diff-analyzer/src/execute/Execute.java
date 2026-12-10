package execute;

import com.tools.folderdiff.FolderDiffAnalyzer;

import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Run class of folder-diff-analyzer.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute [--left] &lt;dir&gt; [--right] &lt;dir&gt; [--mode content|size|size-time] [--exclude-dir &lt;name&gt; ...]
 *         [--include-same] [--ignore-case] [--threads &lt;n&gt;] [--out &lt;reports dir&gt;]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String LEFT_DIR = "";                                // 비교할 첫째(왼쪽) 루트 폴더. 예: "C:/work/old"
    static final String RIGHT_DIR = "";                               // 비교할 둘째(오른쪽) 루트 폴더. 예: "C:/work/new"
                                                                      //   둘 중 하나라도 비어 있으면 실행하지 않음
    static final String MODE = "content";                             // 파일 비교 방법
                                                                      //   content  : 크기, 크기가 같으면 SHA-256(내용)으로 비교
                                                                      //   size     : 크기만 비교(빠름)
                                                                      //   size-time: 크기와 수정 시각으로 비교(빠름, 내용은 안 읽음)
    static final String[] EXCLUDED_DIRS = {                           // 이 이름의 폴더(대소문자 무시)는 양쪽 모두 들어가지 않음
            // ".git", "node_modules", "target", "bin",               //   전체 비교는 {} 그대로
    };
    static final boolean INCLUDE_SAME = false;                        // true: 같은 파일·폴더(SAME)도 diff.csv에 출력
    static final boolean IGNORE_CASE = false;                         // true: 대소문자만 다른 경로를 같은 경로로 맞춤
    static final int THREADS = 0;                                     // 내용 비교(해시) 스레드 수. 0이면 CPU 수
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
        FolderDiffAnalyzer.Options options;
        if (args.length == 0) {
            if (LEFT_DIR.isBlank() || RIGHT_DIR.isBlank())
                throw new IllegalArgumentException("LEFT_DIR and RIGHT_DIR must be set in the EDIT HERE block. Stopped.");
            options = new FolderDiffAnalyzer.Options(Path.of(LEFT_DIR), Path.of(RIGHT_DIR),
                    new LinkedHashSet<>(List.of(EXCLUDED_DIRS)), FolderDiffAnalyzer.Mode.parse(MODE), IGNORE_CASE,
                    INCLUDE_SAME, THREADS, Path.of(OUT_DIR));
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        } else {
            String left = null, right = null;
            Path out = Path.of("reports");
            FolderDiffAnalyzer.Mode mode = FolderDiffAnalyzer.Mode.CONTENT;
            boolean same = false, ignoreCase = false;
            int threads = 0;
            Set<String> excluded = new LinkedHashSet<>();
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--left" -> left = value(args, ++i, "--left");
                    case "--right" -> right = value(args, ++i, "--right");
                    case "--mode" -> mode = FolderDiffAnalyzer.Mode.parse(value(args, ++i, "--mode"));
                    case "--exclude-dir" -> excluded.add(value(args, ++i, "--exclude-dir"));
                    case "--include-same" -> same = true;
                    case "--ignore-case" -> ignoreCase = true;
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
                    default -> {
                        if (args[i].startsWith("--")) throw new IllegalArgumentException("Unknown option: " + args[i]);
                        if (left == null) left = args[i];
                        else if (right == null) right = args[i];
                        else throw new IllegalArgumentException("Only two folders can be given: " + args[i]);
                    }
                }
            }
            if (left == null || right == null || left.isBlank() || right.isBlank())
                throw new IllegalArgumentException("Two folders (left and right) are required");
            options = new FolderDiffAnalyzer.Options(Path.of(left), Path.of(right), excluded, mode, ignoreCase, same,
                    threads, out);
        }
        System.err.println("[info]   left=" + abs(options.left()) + ", right=" + abs(options.right()) + ", mode="
                + options.mode() + ", excluded-dirs=" + options.excludedDirs() + ", include-same=" + options.includeSame()
                + ", ignore-case=" + options.ignoreCase() + ", out=" + abs(options.outRoot()));

        FolderDiffAnalyzer.Result r = FolderDiffAnalyzer.run(options, System.err::println);
        System.out.println("left  : " + r.leftRoot() + " (" + r.leftFiles() + " files, " + r.leftDirs() + " folders)");
        System.out.println("right : " + r.rightRoot() + " (" + r.rightFiles() + " files, " + r.rightDirs() + " folders)");
        System.out.println("files : same " + r.fileCount(FolderDiffAnalyzer.SAME)
                + ", different " + r.fileCount(FolderDiffAnalyzer.DIFFERENT)
                + ", left only " + r.fileCount(FolderDiffAnalyzer.LEFT_ONLY)
                + ", right only " + r.fileCount(FolderDiffAnalyzer.RIGHT_ONLY)
                + (r.fileCount(FolderDiffAnalyzer.TYPE_DIFFERENT) > 0
                ? ", file/folder " + r.fileCount(FolderDiffAnalyzer.TYPE_DIFFERENT) : "")
                + (r.fileCount(FolderDiffAnalyzer.UNKNOWN) > 0 ? ", unknown " + r.fileCount(FolderDiffAnalyzer.UNKNOWN) : ""));
        System.out.println("folders: left only " + r.dirCount(FolderDiffAnalyzer.LEFT_ONLY) + ", right only "
                + r.dirCount(FolderDiffAnalyzer.RIGHT_ONLY));
        System.out.println(r.identical() ? "result: the two folders are identical" : "result: the two folders differ");
        System.out.println("report: " + r.reportDir().toAbsolutePath().normalize());
        if (!r.complete()) {
            System.out.println("[WARN] Some files or folders could not be read; see problems.csv.");
            return 1;
        }
        return 0;
    }

    private static String abs(Path p) {
        return p.toAbsolutePath().normalize().toString();
    }

    private static String value(String[] args, int i, String option) {
        if (i >= args.length || args[i].startsWith("--")) throw new IllegalArgumentException(option + " needs a value");
        return args[i];
    }

    private static void usage() {
        System.err.println("usage: run.cmd   (no arguments: EDIT HERE settings of execute/Execute.java)");
        System.err.println("       run.cmd [--left] <dir> [--right] <dir> [--mode content|size|size-time]"
                + " [--exclude-dir <name>]... [--include-same] [--ignore-case] [--threads <n>] [--out <reports dir>]");
    }
}
