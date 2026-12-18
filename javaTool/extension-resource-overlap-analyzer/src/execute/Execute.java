package execute;

import com.sapcommerce.overlap.ResourceOverlap;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Run class of extension-resource-overlap-analyzer.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute [--dependency-tree-report &lt;csv|dir&gt;] [--resource-report &lt;csv|dir&gt;]
 *         [--scope bin/custom|bin/modules|bin/platform]... [--exclude-name &lt;file name&gt;]...
 *         [--exclude-dir &lt;folder name&gt;]... [--no-default-excludes] [--include-generated] [--no-all-resources]
 *         [--out &lt;dir&gt;]
 *         [extension-name ...]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    /** File names that every extension has: never compared unless --no-default-excludes. */
    static final String[] DEFAULT_EXCLUDED_NAMES = {"extensioninfo.xml", "project.properties", "buildcallbacks.xml",
            "external-dependencies.xml", "unmanaged-dependencies.txt", ".classpath", ".project", ".springBeans",
            ".pmd", ".checkstyle", ".gitignore"};
    /** Build output folders: never compared unless --no-default-excludes. */
    static final String[] DEFAULT_EXCLUDED_DIRS = {"classes", "testclasses", "eclipsebin", ".settings"};

    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String DEPENDENCY_TREE_REPORT = "../extension-dependency-tree-analyzer/reports";
                                                                             // route-ends.csv, 결과 폴더, 또는
                                                                             //   reports 폴더(최신 결과 자동 선택)
    static final String RESOURCE_REPORT = "../extension-resource-analyzer/reports";
                                                                             // resource-files.csv, 결과 폴더, 또는
                                                                             //   reports 폴더(최신 결과 자동 선택)
    // 대상 extension의 조건. 1과 2를 둘 다 쓰면 두 조건을 모두 만족하는 extension만 대상
    static final String[] TARGET_EXTENSIONS = {                              // 1. extension 이름. 비워 두면 이름 조건 없음
            // "mmmcore", "mmmstorefront",
    };
    static final String[] TARGET_SCOPES = {                                  // 2. 이 폴더 아래의 extension만. 비워 두면 폴더 조건 없음
            // "bin/custom",                                                 //    "bin/custom", "bin/modules", "bin/platform" 중에서 선택
    };
    static final String[] EXCLUDED_FILE_NAMES = DEFAULT_EXCLUDED_NAMES;      // 비교하지 않을 파일 이름(대소문자 무시).
                                                                             //   모두 비교하려면 {}
    static final String[] EXCLUDED_DIRS = DEFAULT_EXCLUDED_DIRS;             // 이 이름의 폴더 아래 파일은 비교하지 않음
    static final boolean INCLUDE_GENERATED_SOURCES = false;                  // true: web/addonsrc, web/commonwebsrc의
                                                                             //   빌드 복사본도 비교
    static final boolean OUTPUT_ALL_RESOURCES = true;                        // true: 대상과 의존 extension의 모든 파일을
                                                                             //   all-resources.csv에 겹침 여부와 함께 출력
    static final String OUT_DIR = "reports";                                 // 결과 상위 폴더. 실행마다 yyyyMMdd_HHmmss_고유값 폴더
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
        ResourceOverlap.Options options;
        if (args.length == 0) {
            options = new ResourceOverlap.Options(Path.of(DEPENDENCY_TREE_REPORT), Path.of(RESOURCE_REPORT),
                    List.of(TARGET_EXTENSIONS), new LinkedHashSet<>(List.of(TARGET_SCOPES)),
                    new LinkedHashSet<>(List.of(EXCLUDED_FILE_NAMES)), new LinkedHashSet<>(List.of(EXCLUDED_DIRS)),
                    INCLUDE_GENERATED_SOURCES, OUTPUT_ALL_RESOURCES, Path.of(OUT_DIR));
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        } else {
            Path tree = Path.of("../extension-dependency-tree-analyzer/reports");
            Path resource = Path.of("../extension-resource-analyzer/reports");
            Path out = Path.of("reports");
            List<String> names = new ArrayList<>();
            Set<String> scopes = new LinkedHashSet<>();
            Set<String> excludedNames = new LinkedHashSet<>(), excludedDirs = new LinkedHashSet<>();
            boolean defaults = true, generated = false, all = true;
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--dependency-tree-report" -> tree = Path.of(value(args, ++i, "--dependency-tree-report"));
                    case "--resource-report" -> resource = Path.of(value(args, ++i, "--resource-report"));
                    case "--scope" -> scopes.add(value(args, ++i, "--scope"));
                    case "--exclude-name" -> excludedNames.add(value(args, ++i, "--exclude-name"));
                    case "--exclude-dir" -> excludedDirs.add(value(args, ++i, "--exclude-dir"));
                    case "--no-default-excludes" -> defaults = false;
                    case "--include-generated" -> generated = true;
                    case "--no-all-resources" -> all = false;
                    case "--out" -> out = Path.of(value(args, ++i, "--out"));
                    case "-h", "--help" -> {
                        usage();
                        return 0;
                    }
                    default -> {
                        if (args[i].startsWith("--")) throw new IllegalArgumentException("Unknown argument: " + args[i]);
                        names.add(args[i]);
                    }
                }
            }
            if (defaults) {
                excludedNames.addAll(List.of(DEFAULT_EXCLUDED_NAMES));
                excludedDirs.addAll(List.of(DEFAULT_EXCLUDED_DIRS));
            }
            options = new ResourceOverlap.Options(tree, resource, names, scopes, excludedNames, excludedDirs,
                    generated, all, out);
        }
        System.err.println("[info]   dependency-tree-report=" + abs(options.dependencyTree())
                + ", resource-report=" + abs(options.resourceReport())
                + ", names=" + (options.names().isEmpty() ? "(any)" : options.names())
                + ", scopes=" + (options.scopes().isEmpty() ? "(any)" : options.scopes())
                + ", excluded-names=" + options.excludedNames()
                + ", excluded-dirs=" + options.excludedDirs() + ", include-generated=" + options.includeGenerated() + ", all-resources=" + options.allResources()
                + ", out=" + abs(options.outRoot()));

        ResourceOverlap.Result r = ResourceOverlap.run(options);
        for (String w : r.warnings()) System.err.println("[warn] " + w);
        System.out.println("routes             : " + r.routesCsv());
        System.out.println("resource-files.csv : " + r.resourceCsv());
        System.out.println("target extensions: " + r.targets().size()
                + ", with overlaps: " + r.targets().stream().filter(t -> t.overlapRows() > 0).count()
                + ", overlap rows: " + r.overlaps().size());
        System.out.println("report: " + r.reportDir());
        if (!r.complete()) System.out.println("[WARN] Some inputs were incomplete, or some targets or dependencies have no"
                + " file list; see targets.csv and summary.csv.");
        return r.complete() ? 0 : 1;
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
        System.err.println("       run.cmd [--dependency-tree-report <csv|dir>] [--resource-report <csv|dir>]"
                + " [--scope bin/custom|bin/modules|bin/platform]... [--exclude-name <file name>]..."
                + " [--exclude-dir <folder name>]... [--no-default-excludes] [--include-generated] [--no-all-resources] [--out <reports dir>]"
                + " [extension-name ...]");
        System.err.println("       no extension-name and no --scope: every start extension of the dependency tree");
    }
}
