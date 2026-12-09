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
 * <pre>Execute [--root] &lt;folder&gt; [--exclude-dir &lt;name&gt; ...] [--out &lt;reports dir&gt;]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String ROOT_DIR = "";                                // 파일 목록을 만들 루트 폴더. 예: "C:/work/project"
                                                                      //   비어 있으면 실행하지 않음
    static final String[] EXCLUDED_DIRS = {                           // 이 이름의 폴더(대소문자 무시) 아래는 건너뜀
            // ".git", "node_modules",                                //   전체를 보려면 {} 그대로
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

    static int run(String[] args) throws Exception {
        FileListAnalyzer.Options options;
        if (args.length == 0) {
            if (ROOT_DIR.isBlank())
                throw new IllegalArgumentException("ROOT_DIR is not set in the EDIT HERE block. Stopped.");
            options = new FileListAnalyzer.Options(Path.of(ROOT_DIR), new LinkedHashSet<>(List.of(EXCLUDED_DIRS)),
                    Path.of(OUT_DIR));
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        } else {
            String root = null;
            Path out = Path.of("reports");
            Set<String> excluded = new LinkedHashSet<>();
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--root" -> root = value(args, ++i, "--root");
                    case "--exclude-dir" -> excluded.add(value(args, ++i, "--exclude-dir"));
                    case "--out" -> out = Path.of(value(args, ++i, "--out"));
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
            options = new FileListAnalyzer.Options(Path.of(root), excluded, out);
        }
        System.err.println("[info]   root=" + options.root().toAbsolutePath().normalize() + ", excluded-dirs="
                + options.excludedDirs() + ", out=" + options.outRoot().toAbsolutePath().normalize());

        FileListAnalyzer.Result r = FileListAnalyzer.run(options);
        for (FileListAnalyzer.Failure f : r.failures()) System.err.println("[warn] " + f.path() + " : " + f.error());
        System.out.println("root: " + r.root());
        System.out.println("files: " + r.files().size() + ", total size: " + r.totalSize() + " bytes, extensions: "
                + r.extensions().size() + (r.excludedDirCount() > 0 ? ", excluded folders: " + r.excludedDirCount() : ""));
        for (FileListAnalyzer.ExtensionStat s : r.extensions().stream().limit(10).toList())
            System.out.println("  " + (s.extension().isEmpty() ? "(none)" : s.extension()) + " : " + s.fileCount()
                    + " files, " + s.totalSize() + " bytes");
        System.out.println("report: " + r.reportDir().toAbsolutePath().normalize());
        if (!r.failures().isEmpty()) {
            System.out.println("[WARN] " + r.failures().size() + " paths could not be read; see errors.csv.");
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
        System.err.println("       run.cmd [--root] <folder> [--exclude-dir <name>]... [--out <reports dir>]");
    }
}
