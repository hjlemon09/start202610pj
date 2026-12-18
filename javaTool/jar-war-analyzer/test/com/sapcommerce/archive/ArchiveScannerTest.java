package com.sapcommerce.archive;

import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Comparator;
import java.util.List;
import java.util.jar.*;

public final class ArchiveScannerTest {
    public static void main(String[] args) throws Exception {
        Path temp = Files.createTempDirectory("jar-war-test-");
        try {
            Path root = Files.createDirectories(temp.resolve("input/한글, 폴더/nested"));
            Manifest m = new Manifest();
            m.getMainAttributes().putValue("Manifest-Version", "1.0");
            m.getMainAttributes().putValue("Implementation-Title", "Example, \"한글\"");
            m.getMainAttributes().putValue("Implementation-Version", "1.2.3");
            m.getMainAttributes().putValue("Implementation-Vendor", "Vendor");
            m.getMainAttributes().putValue("Main-Class", "example.Main");
            Path jar = root.resolve("library.JaR");
            try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar), m)) {
                out.putNextEntry(new JarEntry("a.txt"));
                out.write("test".getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
            Path war = root.getParent().resolve("web.WAR");
            try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(war))) {
                out.putNextEntry(new JarEntry("WEB-INF/lib/inside.jar"));
                out.write(Files.readAllBytes(jar));
                out.closeEntry();
            }
            Files.writeString(root.resolve("ignore.jar.txt"), "ignored");
            Files.createDirectories(root.resolve("directory.jar"));
            Path input = temp.resolve("input");
            ArchiveScanner.Result good = ArchiveScanner.scan(input);
            check(good.complete() && good.issues().isEmpty(), "clean scan");
            check(good.archives().size() == 2 && good.visitedFiles() == 3, "recursive discovery, case, suffix, nested scope");
            ArchiveScanner.Archive a = good.archives().stream().filter(it -> it.type().equals("JAR")).findFirst().orElseThrow();
            check(a.path().equals(jar) && a.relativePath().equals("한글, 폴더/nested/library.JaR"), "paths");
            check(a.sizeBytes() == Files.size(jar) && a.entryCount() == 2, "size and entries");
            check(a.title().equals("Example, \"한글\"") && a.version().equals("1.2.3")
                    && a.vendor().equals("Vendor") && a.mainClass().equals("example.Main"), "manifest");
            check(good.archives().stream().filter(it -> it.type().equals("WAR")).allMatch(it -> it.version().isEmpty()), "no manifest");
            Path out = temp.resolve("reports");
            Path report = ReportWriter.write(out, good);
            check(!report.equals(ReportWriter.write(out, good)), "unique run directories");
            String csv = Files.readString(report.resolve("archives.csv"));
            check(csv.startsWith("\uFEFF\"root_archive_path\",\"root_relative_path\",\"depth\",\"archive_path\"") && csv.contains("\"Example, \"\"한글\"\"\""), "BOM and escaping");
            check(!csv.replace("\r\n", "").contains("\n"), "CRLF");
            String summary = Files.readString(report.resolve("summary.csv"));
            check(summary.contains("\"archives.JAR\",\"1\"") && summary.contains("\"archives.WAR\",\"1\""), "counts");
            check(summary.contains("\"total_size_bytes\",\"" + (Files.size(jar) + Files.size(war)) + "\""), "total bytes");
            check(Files.readString(report.resolve("issues.csv")).lines().count() == 1, "empty issues header");
            Files.writeString(root.resolve("broken.jar"), "not a zip");
            ArchiveScanner.Result broken = ArchiveScanner.scan(input);
            check(broken.archives().size() == 3 && broken.issues().size() == 1 && broken.complete(), "corrupt archive remains inventoried");
            check(broken.archives().stream().anyMatch(it -> it.status().equals("READ_ERROR") && !it.error().isEmpty()), "read status");
            Path badReport = ReportWriter.write(out, broken);
            check(Files.readString(badReport.resolve("summary.csv")).contains("\"archive_metadata_complete\",\"false\""), "metadata incomplete");
            Path empty = Files.createDirectory(temp.resolve("empty"));
            check(ArchiveScanner.scan(empty).archives().isEmpty(), "empty root");
            try { ArchiveScanner.scan(temp.resolve("missing")); throw new AssertionError("missing root accepted"); }
            catch (IllegalArgumentException expected) { }
            try { ArchiveScanner.scan(jar); throw new AssertionError("file root accepted"); }
            catch (IllegalArgumentException expected) { }
            Path escape = temp.resolve("escaping.csv");
            try (BufferedWriter writer = Files.newBufferedWriter(escape)) { ReportWriter.row(writer, "a\nb", "c\"d", null); }
            check(Files.readString(escape).equals("\"a\nb\",\"c\"\"d\",\"\"\r\n"), "newline quote null escaping");
            testNested(temp);
            testLinks(temp);
            System.out.println("All ArchiveScanner tests passed.");
        } finally {
            try (var paths = Files.walk(temp)) {
                for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
            }
        }
    }

    private static void testLinks(Path temp) throws Exception {
        Path root = Files.createDirectory(temp.resolve("links"));
        Path target = Files.createDirectory(temp.resolve("link-target"));
        Files.writeString(target.resolve("must-not-be-scanned.jar"), "invalid archive");
        Path live = root.resolve("live");
        Path broken = root.resolve("broken");
        Path cycle = root.resolve("cycle");
        try {
            if (System.getProperty("os.name").startsWith("Windows")) {
                junction(live, target);
                junction(broken, target.resolve("missing"));
                junction(cycle, root);
            } else {
                Files.createSymbolicLink(live, target);
                Files.createSymbolicLink(broken, target.resolve("missing"));
                Files.createSymbolicLink(cycle, root);
            }
            ArchiveScanner.Result result = ArchiveScanner.scan(root);
            check(result.archives().isEmpty(), "link targets must not be scanned");
            check(result.issues().size() == 3 && result.issues().stream().allMatch(i -> i.operation().equals("LINK")),
                    "live, broken and cyclic links classified as LINK");
            check(result.complete() && result.metadataComplete(), "links do not affect completion");
            Path report = ReportWriter.write(temp.resolve("link-reports"), result);
            String summary = Files.readString(report.resolve("summary.csv"));
            check(summary.contains("\"scan_complete\",\"true\"")
                    && summary.contains("\"archive_metadata_complete\",\"true\""), "link summary flags");
            Process cli = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                    "-cp", System.getProperty("java.class.path"), "execute.Execute", "--root", root.toString(),
                    "--out", temp.resolve("cli-link-reports").toString()).redirectErrorStream(true).start();
            String cliOutput = new String(cli.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            check(cli.waitFor() == 0, "link-only CLI exits successfully: " + cliOutput);
            check(cliOutput.contains("archives: 0(jar:0, war:0), issues: 3(LINK:3)"), "console counts by type: " + cliOutput);
            check(execute.Execute.issueCounts(java.util.List.of()).equals("0")
                    && execute.Execute.issueCounts(java.util.List.of(new ArchiveScanner.Issue(root, "VISIT", ""),
                            new ArchiveScanner.Issue(root, "LINK", ""), new ArchiveScanner.Issue(root, "LINK", "")))
                            .equals("3(LINK:2, VISIT:1)"), "issue counts per operation");
            var failed = new ArchiveScanner.Result(root, result.started(), result.finished(), 0, java.util.List.of(),
                    java.util.List.of(new ArchiveScanner.Issue(root.resolve("missing"), "VISIT", "missing path")));
            check(!failed.complete() && !failed.metadataComplete(), "actual visit errors remain failures");
            System.out.println("Live, broken and cyclic link/junction tests passed.");
        } finally {
            // Delete the entries themselves before the general temporary-directory cleanup.
            Files.deleteIfExists(live);
            Files.deleteIfExists(broken);
            Files.deleteIfExists(cycle);
        }
    }

    /** JAR/WAR inside JAR/WAR, recursively: tree, CSV rows, broken nested archive, depth limit. */
    private static void testNested(Path temp) throws Exception {
        Path root = Files.createDirectories(temp.resolve("nested-input/app"));
        byte[] leaf = zip(new String[] {"a.txt"}, new byte[][] {"a".getBytes(StandardCharsets.UTF_8)});
        byte[] mid = zip(new String[] {"lib/leaf.JAR", "lib/broken.jar", "lib/dir.jar/", "Mid.class"},
                new byte[][] {leaf, "not a zip".getBytes(StandardCharsets.UTF_8), null, new byte[] {1}});
        byte[] plain = zip(new String[] {"p.txt"}, new byte[][] {new byte[] {2}});
        Files.write(root.resolve("outer.war"), zip(new String[] {"WEB-INF/lib/mid.jar", "WEB-INF/lib/plain.jar", "index.jsp"},
                new byte[][] {mid, plain, new byte[] {3}}));
        Files.write(root.resolve("flat.jar"), plain);
        byte[] deep = leaf; // 12 levels: level 11 is listed but not opened (MAX_DEPTH = 10)
        for (int i = 12; i >= 1; i--) deep = zip(new String[] {"d" + i + ".jar"}, new byte[][] {deep});
        Files.write(root.resolve("deep.jar"), deep);

        ArchiveScanner.Result scan = ArchiveScanner.scan(temp.resolve("nested-input"));
        NestedArchiveScanner.Result nested = NestedArchiveScanner.scan(scan);
        check(nested.trees().size() == 3 && nested.withNested().size() == 2, "flat.jar has no nested archive");
        NestedArchiveScanner.Node outer = nested.withNested().stream()
                .filter(t -> t.archive().path().endsWith("outer.war")).findFirst().orElseThrow().root();
        check(outer.children().stream().map(NestedArchiveScanner.Node::entryName).toList()
                .equals(java.util.List.of("WEB-INF/lib/mid.jar", "WEB-INF/lib/plain.jar")), "direct children in entry order");
        NestedArchiveScanner.Node midNode = outer.children().get(0);
        check(midNode.children().size() == 2 && outer.totalDescendants() == 4, "recursive: mid has leaf + broken");
        NestedArchiveScanner.Node leafNode = midNode.children().get(0);
        check(leafNode.type().equals("JAR") && leafNode.depth() == 2 && leafNode.sizeBytes() == leaf.length
                && leafNode.status().equals("OK") && leafNode.archivePath().endsWith("outer.war!/WEB-INF/lib/mid.jar!/lib/leaf.JAR"),
                "leaf node: " + leafNode.archivePath() + " " + leafNode.sizeBytes());
        check(midNode.children().get(1).status().equals("READ_ERROR"), "broken nested archive");
        check(midNode.sizeBytes() == mid.length && outer.children().get(1).sizeBytes() == plain.length, "nested sizes");
        NestedArchiveScanner.Node deepRoot = nested.withNested().stream()
                .filter(t -> t.archive().path().endsWith("deep.jar")).findFirst().orElseThrow().root();
        check(deepRoot.maxDepth() == NestedArchiveScanner.MAX_DEPTH + 1 && nested.maxDepth() == NestedArchiveScanner.MAX_DEPTH + 1,
                "depth limit node listed");
        check(deepRoot.flatten().get(NestedArchiveScanner.MAX_DEPTH + 1).status().equals("DEPTH_LIMIT"), "depth limit status");
        check(nested.issues().size() == 2, "broken + depth limit issues: " + nested.issues());

        Path report = ReportWriter.write(temp.resolve("nested-reports"), scan, nested);
        // archives.csv: every filesystem archive (depth 0) followed by the archives inside it (depth 1, 2, ...).
        String rows = Files.readString(report.resolve("archives.csv"));
        check(rows.startsWith("\ufeff\"root_archive_path\",\"root_relative_path\",\"depth\",\"archive_path\""), "archives csv header");
        check(rows.lines().count() == 1 + scan.archives().size() + 4 + 11, "one row per archive and nested archive: " + rows);
        check(!Files.exists(report.resolve("nested-archives.csv")), "no separate nested-archives.csv");
        List<String> outerRows = rows.lines().filter(l -> l.contains("\"app/outer.war\",")).toList();
        check(outerRows.size() == 5 && outerRows.get(0).contains("\"app/outer.war\",\"0\",") && outerRows.get(1).contains("\"app/outer.war\",\"1\",")
                && outerRows.get(2).contains("\"app/outer.war\",\"2\","), "depth 0 row first, then the tree: " + outerRows);
        check(rows.contains("\"app/outer.war\",\"2\"") && rows.contains("\"lib/leaf.JAR\",\"leaf.JAR\",\"JAR\",\"" + leaf.length + "\""),
                "nested row values");
        String tree = Files.readString(report.resolve("nested-archive-tree.txt"));
        check(tree.contains("outer.war  (WAR)\r\n├── WEB-INF/lib/mid.jar  (JAR)\r\n│   ├── lib/leaf.JAR  (JAR)\r\n"
                + "│   └── lib/broken.jar  (JAR)  [READ_ERROR") && tree.contains("└── WEB-INF/lib/plain.jar  (JAR)\r\n"),
                "tree text:\n" + tree);
        check(!tree.contains("flat.jar"), "archives without nested ones are not in the tree");
        check(rows.contains("\"nested_archives_direct\",\"nested_archives_total\",\"status\",\"error\"")
                && outerRows.get(0).endsWith("\"2\",\"4\",\"OK\",\"\""), "archives.csv nested counts: " + outerRows.get(0));
        String summary = Files.readString(report.resolve("summary.csv"));
        check(summary.contains("\"archives_with_nested\",\"2\"") && summary.contains("\"nested_archives_total\",\"15\""),
                "nested summary: " + summary);
        Path flatReport = ReportWriter.write(temp.resolve("nested-reports"), scan);
        check(Files.readString(flatReport.resolve("archives.csv")).lines().count() == 1 + scan.archives().size()
                && !Files.exists(flatReport.resolve("nested-archive-tree.txt")), "depth 0 rows only when the nested scan did not run");

        // Uncompressed (STORED) nested jars, as in Spring Boot style archives, at two levels.
        Path stored = Files.createDirectories(temp.resolve("stored-input"));
        byte[] inner = storedZip("BOOT-INF/lib/leaf.jar", leaf);
        Files.write(stored.resolve("boot.jar"), storedZip("BOOT-INF/lib/inner.jar", inner));
        NestedArchiveScanner.Node boot = NestedArchiveScanner.scan(ArchiveScanner.scan(stored)).trees().get(0).root();
        check(boot.totalDescendants() == 2 && boot.maxDepth() == 2 && boot.flatten().stream().allMatch(n -> n.status().equals("OK"))
                && boot.children().get(0).sizeBytes() == inner.length, "stored nested archives");
    }

    private static byte[] storedZip(String name, byte[] content) throws Exception {
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes)) {
            JarEntry e = new JarEntry(name);
            e.setMethod(JarEntry.STORED);
            e.setSize(content.length);
            e.setCompressedSize(content.length);
            java.util.zip.CRC32 crc = new java.util.zip.CRC32();
            crc.update(content);
            e.setCrc(crc.getValue());
            out.putNextEntry(e);
            out.write(content);
            out.closeEntry();
        }
        return bytes.toByteArray();
    }

    /** A ZIP in memory; a null content makes a directory entry. */
    private static byte[] zip(String[] names, byte[][] contents) throws Exception {
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes)) {
            for (int i = 0; i < names.length; i++) {
                out.putNextEntry(new JarEntry(names[i]));
                if (contents[i] != null) out.write(contents[i]);
                out.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private static void junction(Path link, Path target) throws Exception {
        Process process = new ProcessBuilder("cmd", "/c", "mklink", "/J", link.toString(), target.toString())
                .redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), java.nio.charset.Charset.defaultCharset());
        check(process.waitFor() == 0, "create test junction: " + output);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
