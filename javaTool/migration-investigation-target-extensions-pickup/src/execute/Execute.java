package execute;

import com.sapcommerce.pickup.InvestigationTargetPickup;

import java.nio.file.Path;

/**
 * Run class of migration-investigation-target-extensions-pickup.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument its paths are ignored (the METHOD_ texts are always used):
 * <pre>Execute [--deprecated-report &lt;csv|dir&gt;] [--storefront-report &lt;csv|dir&gt;] [--out &lt;reports dir&gt;]</pre>
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    // CSV 파일, 결과 폴더, 또는 reports 폴더(최신 결과 자동 선택)
    static final String DEPRECATED_REPORT = "../deprecated_related_extensions/reports";  // deprecated_related_extensions.csv
    static final String STOREFRONT_REPORT = "../storefront-related-extensions/reports";  // storefront_related_extensions.csv
    static final String OUT_DIR = "reports";               // 결과 상위 폴더. 실행마다 yyyyMMdd_HHmmss_고유값 폴더

    // migration-method의 문장. 이름은 METHOD_<is-deprecated-effected>_<is-storefront-related>. 인자가 있어도 항상 사용
    static final String METHOD_TRUE_TRUE =
            "SAP公式ドキュメントに代替可能なextensionに関する記述があるかを調査し、ない場合は個別検討が必要。"
            + "(ファイル 1.1.9.deprecated_related_extensions_how_to_migrate_ja.md)\n"
            + "storefrontで使用するリソースをリストアップして調査する必要あり。";
    static final String METHOD_TRUE_FALSE =
            "移行目的であるヘッドレス化とは関係のないextensionと判定。\n"
            + "例外的に、SAPで削除日が決まった場合は移行検討が必要。";
    static final String METHOD_FALSE_TRUE = "storefrontで使用するリソースをリストアップして調査する必要あり。";
    static final String METHOD_FALSE_FALSE = "移行検討不要(そのまま移行)";
    static final String METHOD_NOT_ACTIVE = "なし";        // 비활성 extension(is-investigation-needed가 (Not Active))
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
        Path deprecated = Path.of("../deprecated_related_extensions/reports");
        Path storefront = Path.of("../storefront-related-extensions/reports");
        Path out = Path.of("reports");
        if (args.length == 0) {
            deprecated = Path.of(DEPRECATED_REPORT);
            storefront = Path.of(STOREFRONT_REPORT);
            out = Path.of(OUT_DIR);
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        }
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--deprecated-report" -> deprecated = Path.of(value(args, ++i, "--deprecated-report"));
                case "--storefront-report" -> storefront = Path.of(value(args, ++i, "--storefront-report"));
                case "--out" -> out = Path.of(value(args, ++i, "--out"));
                case "-h", "--help" -> {
                    usage();
                    return 0;
                }
                default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
            }
        }

        InvestigationTargetPickup.Result r = InvestigationTargetPickup.run(new InvestigationTargetPickup.Options(
                deprecated, storefront, new InvestigationTargetPickup.Methods(
                METHOD_TRUE_TRUE, METHOD_TRUE_FALSE, METHOD_FALSE_TRUE, METHOD_FALSE_FALSE, METHOD_NOT_ACTIVE), out));
        for (String w : r.warnings()) System.err.println("[warn] " + w);
        System.out.println("deprecated_related_extensions.csv : " + r.deprecatedCsv());
        System.out.println("storefront_related_extensions.csv : " + r.storefrontCsv());
        System.out.println("extensions: " + r.rows().size() + ", is-investigation-needed TRUE: " + r.count("TRUE")
                + ", FALSE: " + r.count("FALSE") + ", " + InvestigationTargetPickup.NOT_ACTIVE + ": "
                + r.count(InvestigationTargetPickup.NOT_ACTIVE) + ", not judged: " + r.count(""));
        System.out.println("report: " + r.reportDir());
        return r.complete() ? 0 : 1;
    }

    private static String value(String[] args, int i, String option) {
        if (i >= args.length || args[i].startsWith("--")) throw new IllegalArgumentException(option + " needs a value");
        return args[i];
    }

    private static void usage() {
        System.err.println("usage: run.cmd   (no arguments: EDIT HERE settings of execute/Execute.java)");
        System.err.println("       run.cmd [--deprecated-report <csv|dir>] [--storefront-report <csv|dir>] [--out <reports dir>]");
    }
}
