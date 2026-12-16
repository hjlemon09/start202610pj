package execute;

import com.tools.filelist.FileListAnalyzer;

import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Run class of file-list-analyzer.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute [--root] &lt;folder&gt; [--exclude-dir &lt;name&gt; ...] [--hash] [--dirs] [--threads &lt;n&gt;] [--out &lt;reports dir&gt;]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String ROOT_DIR = "";                                // 파일 목록을 만들 루트 폴더. 예: "C:/work/project"
                                                                      //   비어 있으면 실행하지 않음
    static final String[] EXCLUDED_DIRS = {                           // 이 이름의 폴더(대소문자 무시) 아래는 건너뜀
            // ".git", "node_modules",                                //   전체를 보려면 {} 그대로
    };
    static final boolean HASH = false;                                // true: 파일마다 SHA-256을 계산해 files.csv의 sha256 열에 기록
                                                                      //   (빌드 전후 리포트를 file-list-diff-analyzer로 비교할 때 켬)
    static final boolean INCLUDE_DIRS = false;                        // true: 폴더 목록을 dirs.csv로 출력(빈 폴더의 생성·삭제 비교용)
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
        FileListAnalyzer.Options options;
        if (args.length == 0) {
            if (ROOT_DIR.isBlank())
                throw new IllegalArgumentException("ROOT_DIR is not set in the EDIT HERE block. Stopped.");
            options = new FileListAnalyzer.Options(Path.of(ROOT_DIR), new LinkedHashSet<>(List.of(EXCLUDED_DIRS)),
                    Path.of(OUT_DIR), HASH, INCLUDE_DIRS, THREADS);
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        } else {
            String root = null;
            Path out = Path.of("reports");
            Set<String> excluded = new LinkedHashSet<>();
            boolean hash = false, dirs = false;
            int threads = 0;
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--root" -> root = value(args, ++i, "--root");
                    case "--exclude-dir" -> excluded.add(value(args, ++i, "--exclude-dir"));
                    case "--out" -> out = Path.of(value(args, ++i, "--out"));
                    case "--hash" -> hash = true;
                    case "--dirs" -> dirs = true;
                    case "--threads" -> threads = number(value(args, ++i, "--threads"), "--threads");
                    case "-h", "--help" -> {
                        usage();
                        return 0;
                    }
                    default -> {
                        if (args[i].startsWith("--")) throw new IllegalArgumentException("Unknown option: " + args[i]);
                        if (root != null) throw new IllegalArgumentException("Only one root folder can be given");
                        root = args[i];
                    }
                }
            }
            if (root == null || root.isBlank()) throw new IllegalArgumentException("Root folder is not given");
            options = new FileListAnalyzer.Options(Path.of(root), excluded, out, hash, dirs, threads);
        }
        System.err.println("[info]   root=" + options.root().toAbsolutePath().normalize() + ", excluded-dirs="
                + options.excludedDirs() + ", hash=" + options.hash() + ", dirs=" + options.includeDirs() + ", out="
                + options.outRoot().toAbsolutePath().normalize());

        FileListAnalyzer.Result r = FileListAnalyzer.run(options);
        for (FileListAnalyzer.Failure f : r.failures())
            if (!f.kind().equals(FileListAnalyzer.LINK)) System.err.println("[warn] " + f.kind() + " " + f.path() + " : " + f.error());
        System.out.println("root: " + r.root());
        System.out.println("files: " + r.files().size() + ", total size: " + r.totalSize() + " bytes, extensions: "
                + r.extensions().size() + (r.excludedDirCount() > 0 ? ", excluded folders: " + r.excludedDirCount() : "")
                + (r.includeDirs() ? ", folders: " + r.dirs().size() : "") + (r.hashed() ? ", hashed: " + r.hashedCount() : "")
                + (r.count(FileListAnalyzer.LINK) > 0 ? ", links not followed: " + r.count(FileListAnalyzer.LINK) : ""));
        for (FileListAnalyzer.ExtensionStat s : r.extensions().stream().limit(10).toList())
            System.out.println("  " + (s.extension().isEmpty() ? "(none)" : s.extension()) + " : " + s.fileCount()
                    + " files, " + s.totalSize() + " bytes");
        System.out.println("report: " + r.reportDir().toAbsolutePath().normalize());
        if (r.errorCount() > 0) {
            System.out.println("[WARN] " + r.errorCount() + " paths could not be read; see errors.csv.");
            return 1;
        }
        return 0;
    }

    private static String value(String[] args, int i, String option) {
        if (i >= args.length || args[i].startsWith("--")) throw new IllegalArgumentException(option + " needs a value");
        return args[i];
    }

    private static int number(String v, String option) {
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(option + " needs a number: " + v);
        }
    }

    private static void usage() {
        System.err.println("usage: run.cmd   (no arguments: EDIT HERE settings of execute/Execute.java)");
        System.err.println("       run.cmd [--root] <folder> [--exclude-dir <name>]... [--hash] [--dirs] [--threads <n>] [--out <reports dir>]");
    }
}
