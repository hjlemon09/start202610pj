package execute;

import com.sapcommerce.archive.ArchiveScanner;
import com.sapcommerce.archive.NestedArchiveScanner;
import com.sapcommerce.archive.ReportWriter;
import java.nio.file.Path;

public final class Execute {
    // ===================== EDIT HERE: settings used without program arguments =====================
    static final String ROOT = "C:/hybris";       // JAR/WAR 파일을 조사할 루트 폴더
    static final String OUT_DIR = "reports";     // 실행마다 yyyyMMdd_HHmmss_고유값 폴더 생성
    static final boolean NESTED_SCAN = true;     // true: jar/war 안의 jar/war를 재귀 조사하여 트리 작성
                                                 //   (archives.csv의 depth 1 이상 행, nested-archive-tree.txt).
                                                 //   false: 조사 안 함(archives.csv는 depth 0 행만)
    // ===================== end of EDIT HERE =====================

    private Execute() { }

    public static void main(String[] args) {
        try {
            int status = run(args);
            if (status != 0) System.exit(status);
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
        Path root = null, out = Path.of("reports");
        boolean nestedScan = true;
        if (args.length == 0) {
            root = Path.of(ROOT);
            out = Path.of(OUT_DIR);
            nestedScan = NESTED_SCAN;
            System.err.println("[info] no program arguments: using EDIT HERE in execute/Execute.java");
        } else {
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--root" -> root = Path.of(value(args, ++i, "--root"));
                    case "--out" -> out = Path.of(value(args, ++i, "--out"));
                    case "--no-nested" -> nestedScan = false;
                    case "-h", "--help" -> { usage(); return 0; }
                    default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
                }
            }
            if (root == null) throw new IllegalArgumentException("--root is required");
        }
        System.err.println("[info] root=" + root.toAbsolutePath().normalize() + ", out=" + out.toAbsolutePath().normalize()
                + ", nested-scan=" + nestedScan);
        ArchiveScanner.Result result = ArchiveScanner.scan(root);
        NestedArchiveScanner.Result nested = nestedScan ? NestedArchiveScanner.scan(result) : null;
        Path report = ReportWriter.write(out, result, nested);
        System.out.println("archives: " + result.archives().size()
                + "(jar:" + result.archives().stream().filter(a -> a.type().equals("JAR")).count()
                + ", war:" + result.archives().stream().filter(a -> a.type().equals("WAR")).count() + ")"
                + ", issues: " + issueCounts(result.issues())
                + ", scan_complete: " + result.complete());
        if (nested != null)
            System.out.println("archives with nested jar/war: " + nested.withNested().size() + ", nested archives: "
                    + nested.nestedTotal() + ", max depth: " + nested.maxDepth() + ", nested issues: "
                    + issueCounts(nested.issues()));
        System.out.println("report: " + report);
        return result.metadataComplete() && (nested == null || nested.issues().isEmpty()) ? 0 : 1;
    }

    /** "387(LINK:380, READ_ARCHIVE:7)": total, then the count per operation (as in issues.csv) in name order. */
    public static String issueCounts(java.util.List<ArchiveScanner.Issue> issues) {
        if (issues.isEmpty()) return "0";
        java.util.Map<String, Long> counts = new java.util.TreeMap<>();
        for (ArchiveScanner.Issue i : issues) counts.merge(i.operation(), 1L, Long::sum);
        StringBuilder s = new StringBuilder().append(issues.size()).append('(');
        counts.forEach((op, n) -> s.append(s.charAt(s.length() - 1) == '(' ? "" : ", ").append(op).append(':').append(n));
        return s.append(')').toString();
    }

    private static String value(String[] args, int i, String option) {
        if (i >= args.length || args[i].isBlank() || args[i].startsWith("--"))
            throw new IllegalArgumentException(option + " needs a value");
        return args[i];
    }

    private static void usage() {
        System.err.println("usage: run.cmd  (no arguments: EDIT HERE settings of execute/Execute.java)");
        System.err.println("       run.cmd --root <directory> [--out <reports directory>] [--no-nested]");
    }
}
