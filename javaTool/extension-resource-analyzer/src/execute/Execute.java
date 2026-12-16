package execute;

import com.sapcommerce.resource.AcceleratorFileExtensions;
import com.sapcommerce.resource.ResourceInventory;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Run class of extension-resource-analyzer.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute [--extensions-csv &lt;csv|dir&gt;] [--base &lt;HYBRIS_HOME&gt;] [--exclude-dir &lt;name&gt; ...]
 *         [--include-nested] [--all-extensions] [--accelerator-only] [--out &lt;reports dir&gt;] [extension-name ...]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final boolean ONLY_ACTIVE_EXTENSIONS = true;               // true: 활성화된 extension만 조사(extensions.csv)
                                                                      // false: 활성 여부와 관계없이 발견된 모든 extension을
                                                                      //   조사(extension-activation.csv)
    static final String[] TARGET_EXTENSIONS = {                       // 조사대상 extension 이름. ONLY_ACTIVE_EXTENSIONS가
            // "mmmcore", "mmmstorefront",                            //   true면 활성화된 것만 조사함.
    };                                                                //   비워 두면({}) 위 범위의 extension 전체를 조사
    static final String EXTENSIONS_CSV = "../extension-analyzer/reports"; // extension-analyzer의 extensions.csv, 결과 폴더,
                                                                      //   또는 reports 폴더(최신 결과 폴더 자동 선택)
    static final String HYBRIS_HOME = null;                           // relative_dir의 기준 hybris 폴더.
                                                                      //   null이면 extension-analyzer summary.csv의 hybris_home
    static final String[] EXCLUDED_DIRS = {                           // 들어가지 않을 폴더 이름(대소문자 무시). 전수조사는 {} 그대로
            // "node_modules", ".git", "classes", "testclasses", "eclipsebin",
    };
    static final boolean INCLUDE_NESTED_EXTENSIONS = false;           // false: 대상 폴더 안의 다른 extension 폴더(자체
                                                                      //   extensioninfo.xml 보유, 예: bin/custom/aaa 안의 bin/custom/aaa/bbb)는 건너뜀
    static final boolean ACCELERATOR_RESOURCE_ONLY = false;           // true: Accelerator 화면 리소스(jsp, less, css, js 등.
                                                                      //   목록은 AcceleratorFileExtensions.java)가 하나라도 있는
                                                                      //   extension만 리포트에 출력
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
        ResourceInventory.Options options;
        if (args.length == 0) {
            options = new ResourceInventory.Options(Path.of(EXTENSIONS_CSV), HYBRIS_HOME == null ? null : Path.of(HYBRIS_HOME),
                    List.of(TARGET_EXTENSIONS), INCLUDE_NESTED_EXTENSIONS, new LinkedHashSet<>(List.of(EXCLUDED_DIRS)),
                    Path.of(OUT_DIR), ONLY_ACTIVE_EXTENSIONS, ACCELERATOR_RESOURCE_ONLY);
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        } else {
            Path extensions = Path.of("../extension-analyzer/reports");
            Path base = null;
            Path out = Path.of("reports");
            boolean nested = false;
            boolean activeOnly = true;
            boolean acceleratorOnly = false;
            Set<String> excluded = new LinkedHashSet<>();
            List<String> targets = new ArrayList<>();
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--extensions-csv" -> extensions = Path.of(value(args, ++i, "--extensions-csv"));
                    case "--base" -> base = Path.of(value(args, ++i, "--base"));
                    case "--out" -> out = Path.of(value(args, ++i, "--out"));
                    case "--exclude-dir" -> excluded.add(value(args, ++i, "--exclude-dir"));
                    case "--include-nested" -> nested = true;
                    case "--all-extensions" -> activeOnly = false;
                    case "--accelerator-only" -> acceleratorOnly = true;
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
            options = new ResourceInventory.Options(extensions, base, targets, nested, excluded, out, activeOnly,
                    acceleratorOnly);
        }
        System.err.println("[info]   extensions-csv=" + abs(options.extensionsCsv()) + ", base=" + abs(options.base())
                + ", only-active=" + options.activeOnly()
                + ", targets=" + (!options.targets().isEmpty() ? options.targets()
                        : options.activeOnly() ? "(all activated)" : "(all extensions)")
                + ", excluded-dirs=" + options.excludedDirs() + ", include-nested=" + options.includeNested()
                + ", accelerator-only=" + options.acceleratorOnly()
                + (options.acceleratorOnly() ? " " + AcceleratorFileExtensions.EXTENSIONS : "")
                + ", out=" + abs(options.outRoot()));

        ResourceInventory.Result result = ResourceInventory.run(options);
        for (String w : result.warnings()) System.err.println("[warn] " + w);
        System.out.println("extensions.csv : " + result.extensionsCsv());
        System.out.println("HYBRIS_HOME    : " + (result.hybrisHome() == null ? "(none)" : result.hybrisHome()));
        for (ResourceInventory.Target t : result.targets()) {
            if ("SCANNED".equals(t.status())) {
                System.out.println("[SCANNED] " + t.name() + " : " + t.files() + " files, " + t.bytes() + " bytes"
                        + (t.acceleratorFiles() > 0 ? ", accelerator files " + t.acceleratorFiles() + " ("
                                + t.acceleratorExtensions() + ")" : "")
                        + (t.skipped() > 0 ? ", skipped paths " + t.skipped() : "")
                        + (t.failures() > 0 ? ", failures " + t.failures() : ""));
            } else {
                System.out.println("[" + t.status() + "] " + t.name() + " - " + t.detail());
            }
        }
        System.out.println("targets: " + result.targets().size() + ", scanned: " + result.scanned() + ", not scanned: "
                + result.notScanned()
                + (options.acceleratorOnly() ? ", no accelerator resource (not reported): " + result.noAcceleratorResource() : "")
                + ", files: " + result.files() + ", skipped paths: " + result.skipped().size()
                + ", failures: " + result.failures().size());
        System.out.println("report: " + result.reportDir());
        if (!result.complete())
            System.out.println("[WARN] Some targets were not scanned or some paths failed; see target-extensions.csv and"
                    + " scan-failures.csv.");
        return result.complete() ? 0 : 1;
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
        System.err.println("       run.cmd [--extensions-csv <extensions.csv|dir>] [--base <HYBRIS_HOME>]"
                + " [--exclude-dir <name>]... [--include-nested] [--all-extensions] [--accelerator-only]"
                + " [--out <reports dir>]"
                + " [extension-name ...]");
        System.err.println("       no extension-name: every activated extension of extensions.csv");
        System.err.println("       --all-extensions: every extension of extension-activation.csv, activated or not");
        System.err.println("       --accelerator-only: report only extensions having an Accelerator resource file "
                + AcceleratorFileExtensions.EXTENSIONS);
    }
}
