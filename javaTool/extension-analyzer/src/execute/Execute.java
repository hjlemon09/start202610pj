package execute;

import java.nio.file.Path;

import com.sapcommerce.extension.ExtensionAnalyzer;

/**
 * Run class of extension-analyzer.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute &lt;HYBRIS_HOME&gt; [extension-name]</pre>
 * In both cases the VM options {@code -Dextractor.localextensions=<file>} and {@code -Dextractor.output=<dir>} override
 * the localextensions.xml and the output folder. Relative paths are relative to the working directory
 * (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String HYBRIS_HOME = "C:/hybris";      // 분석할 hybris 폴더 (bin, config 상위)
    static final String EXTENSION_NAME = null;          // requires-extension 트리를 콘솔에 추가로 출력할 extension 이름.
                                                        //   null이면 출력하지 않음 (예: "mmmcore")
    static final String LOCAL_EXTENSIONS = null;        // 판정에 쓸 localextensions.xml.
                                                        //   null이면 <HYBRIS_HOME>/config/localextensions.xml
    static final String OUT_DIR = "reports";            // 결과 상위 폴더. 실행마다 yyyyMMdd_HHmmss_고유값 폴더를 만듦
    // ===================== end of EDIT HERE =====================

    private static final String LOCAL_EXTENSIONS_PROPERTY = "extractor.localextensions";
    private static final String OUTPUT_PROPERTY = "extractor.output";

    private Execute() {
    }

    public static void main(String[] args) {
        if (args.length > 2 || (args.length >= 1 && ("--help".equals(args[0]) || "-h".equals(args[0])))) {
            usage();
            return;
        }
        try {
            Path home;
            String extensionName;
            String localExtensions;
            String outDir;
            if (args.length == 0) {
                home = Path.of(HYBRIS_HOME);
                extensionName = EXTENSION_NAME;
                localExtensions = LOCAL_EXTENSIONS;
                outDir = OUT_DIR;
                System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
            } else {
                home = Path.of(args[0]);
                extensionName = args.length == 2 ? args[1] : null;
                localExtensions = null;
                outDir = "reports";
            }
            localExtensions = System.getProperty(LOCAL_EXTENSIONS_PROPERTY, localExtensions);
            outDir = System.getProperty(OUTPUT_PROPERTY, outDir);
            int result = ExtensionAnalyzer.run(home, extensionName,
                    localExtensions == null ? null : Path.of(localExtensions), Path.of(outDir));
            if (result != 0) {
                System.exit(result);
            }
        } catch (Exception e) {
            System.err.println("[ERROR] " + e.getMessage());
            System.exit(1);
        }
    }

    private static void usage() {
        System.out.println("Usage: run.cmd                              (no arguments: EDIT HERE settings of execute/Execute.java)");
        System.out.println("       run.cmd <HYBRIS_HOME> [extension-name]");
        System.out.println("EDIT HERE HYBRIS_HOME: " + HYBRIS_HOME);
        System.out.println("extension-name: optional. Also prints its requires-extension tree.");
        System.out.println("Config : <HYBRIS_HOME>/config/localextensions.xml "
                + "(override: -D" + LOCAL_EXTENSIONS_PROPERTY + "=<file>)");
        System.out.println("Reports: ./reports/<timestamp>_<id>/ (override: -D" + OUTPUT_PROPERTY + "=<directory>)");
    }
}
