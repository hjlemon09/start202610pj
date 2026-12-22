package com.sapcommerce.deprecation;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Japanese translation blocks for the "Reason for deprecation" and "Mitigation plan" texts of SAP's Deprecation Status
 * page (2211), as of 2026-12-22.
 * <p>
 * A block is chosen when the English text contains all of its keywords and has about its length (both compared without
 * white space and case), so a text that SAP rewrites or adds is shown as {@link #UNTRANSLATED} rather than with a wrong
 * translation. The length of such a text is in the warning of summary.csv. When a block is added or changed, change
 * teamShare/deprecation_status_ja.md too (the test compares them).
 */
final class JapaneseTranslations {
    static final String UNTRANSLATED = "(未翻訳)";

    /** length: number of characters of the English text without white space. */
    record Block(String id, int length, List<String> keywords, String japanese) {
    }

    // ===================== EDIT HERE: "Reason for deprecation" =====================
    static final List<Block> REASONS = List.of(
            new Block("R1", 145, List.of("Accelerator UI", "headless"),
                    "Accelerator UI と旧来の OCC テンプレート extension の非推奨化は、モダンでヘッドレスなコマース体験を提供するという SAP Commerce Cloud の方針に沿ったものです。"),
            new Block("R2", 316, List.of("Accelerator UI", "headless", "CAPTCHA plug-in point"),
                    "Accelerator UI と旧来の OCC テンプレート extension の非推奨化は、モダンでヘッドレスなコマース体験を提供するという SAP Commerce Cloud の方針に沿ったものです。"
                            + "代替として、より柔軟で現実的な Web サイト保護の手段である CAPTCHA プラグインポイントが提供されています。"
                            + "詳細は SAP ドキュメント「CAPTCHA OCC APIs」「Implementing CAPTCHA Plug-In Point」を参照してください。"),
            new Block("R3", 46, List.of("endpoint", "replaced"),
                    "このエンドポイントは、改良された新しいエンドポイントに置き換えられました。"),
            new Block("R4", 153, List.of("Event Tracking module", "outdated libraries", "does not scale"),
                    "Event Tracking モジュールは、古いライブラリを使った旧式の実装です。大量の顧客操作データを SAP Commerce Cloud のバックエンド経由で送る方式は、規模の拡大に対応できません。"),
            new Block("R5", 196, List.of("hybrisanalyticsaddon", "eventtrackingws", "does not scale"),
                    "hybrisanalyticsaddon は、Accelerator のイベントを取得して eventtrackingws AddOn に転送する古いモジュールです。大量の顧客操作データを SAP Commerce Cloud のバックエンド経由で送る方式は、規模の拡大に対応できません。"),
            new Block("R6", 37, List.of("no longer be supported"),
                    "この extension は、今後サポートされなくなる可能性があります。"),
            new Block("R7", 110, List.of("Promotion Engine", "legacy Promotion Module", "feature parity"),
                    "新しい Promotion Engine モジュールが、旧 Promotion モジュールと同等の機能を備え、さらに多くの改善も加えられているためです。"),
            new Block("R8", 131, List.of("Coupons", "legacy Voucher Module", "feature parity"),
                    "Promotion Engine モジュールの新しいクーポン機能が、旧 Voucher モジュールと同等の機能を備え、さらに多くの改善も加えられているためです。"),
            new Block("R9", 40, List.of("Dependency on deprecated parts"),
                    "製品の非推奨になった部分に依存しているためです。"));

    // ===================== EDIT HERE: "Mitigation plan" =====================
    static final List<Block> PLANS = List.of(
            new Block("M1", 399, List.of("Accelerator UI", "no date set", "Changes to Planned Removal Date", "2027"),
                    "Accelerator UI と旧来の OCC テンプレート extension の保守は、削除されるまで継続されます(削除日は現時点で未定)。ただし、よりモダンな代替手段への移行計画を始めることが推奨されています。"
                            + "移行の始め方は SAP ドキュメント「Changes to Planned Removal Date for Deprecated Accelerator UI and Extensions」"
                            + "「Deprecated AddOn-Based OCC V2 Extensions - Removal from SAP Commerce Cloud 2211 in 2027」を参照してください。"),
            new Block("M3", 335, List.of("scalable architecture", "Profile Tag", "composable storefront"),
                    "より拡張性の高い方式の一つは、ブラウザから該当エンドポイントへイベントを直接送ることです。例として、Intelligent Selling Services for SAP Commerce Cloud の Profile Tag(JavaScript)があります。"
                            + "Composable Storefront では、Event Tracking モジュールの extension が担っていた役割をイベントサービスが果たします。"),
            new Block("M4", 288, List.of("scalable architecture", "Profile Tag", "Spartacus"),
                    "より拡張性の高い方式の一つは、ブラウザから該当エンドポイントへイベントを直接送ることです。例として、Intelligent Selling Services の Profile Tag(JavaScript)があります。"
                            + "Spartacus では、Event Tracking モジュールの extension が担っていた役割をイベントサービスが果たします。"),
            new Block("M5", 88, List.of("Migrating to the Promotion Engine"),
                    "移行ガイドが製品ドキュメントで提供されています: 「Migrating to the Promotion Engine」"),
            new Block("M6", 151, List.of("Multi-Code Coupons", "Single-Code Coupon"),
                    "移行ガイドが製品ドキュメントで提供されています: 「Migrating Serial Vouchers to Multi-Code Coupons」「Migrating Promotional Voucher to Single-Code Coupon」"));

    /** M2: the plan of every deprecated endpoint; %s is the new endpoint. */
    static final String USE_ENDPOINT = "代わりに %s を使用してください。";
    // ===================== end of EDIT HERE =====================

    private static final Pattern USE_ENDPOINT_TEXT = Pattern.compile(
            "(?i)\\s*Please use\\s+(GET|POST|PUT|PATCH|DELETE)\\s*(/\\S+)\\s+instead\\.?\\s*");
    /** White space and invisible characters. */
    private static final Pattern IGNORED = Pattern.compile("[\\s\\p{Z}\\p{Cf}]+");
    /** Text for screen readers after an external link; some ways of copying the page include it. */
    private static final String LINK_NOTE = "informationpublishedonnon-sapsite";

    private JapaneseTranslations() {
    }

    static String reason(String english) {
        return translate(REASONS, english);
    }

    static String plan(String english) {
        Matcher m = USE_ENDPOINT_TEXT.matcher(english);
        if (m.matches()) return USE_ENDPOINT.formatted(m.group(1).toUpperCase(Locale.ROOT) + " " + m.group(2));
        return translate(PLANS, english);
    }

    /** Length as in {@link Block#length}. */
    static int length(String english) {
        return normalize(english).length();
    }

    /** Empty for an empty text, {@link #UNTRANSLATED} when no block fits. */
    private static String translate(List<Block> blocks, String english) {
        String text = normalize(english);
        if (text.isEmpty()) return "";
        for (Block b : blocks) {
            int tolerance = Math.max(5, b.length() / 20);
            if (Math.abs(text.length() - b.length()) <= tolerance
                    && b.keywords().stream().allMatch(k -> text.contains(normalize(k)))) return b.japanese();
        }
        return UNTRANSLATED;
    }

    private static String normalize(String text) {
        return IGNORED.matcher(text).replaceAll("").toLowerCase(Locale.ROOT).replace(LINK_NOTE, "");
    }
}
