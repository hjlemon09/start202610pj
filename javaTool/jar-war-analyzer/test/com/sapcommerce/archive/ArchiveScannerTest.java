package com.sapcommerce.archive;

import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Comparator;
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
            check(csv.startsWith("\uFEFF\"absolute_path\"") && csv.contains("\"Example, \"\"한글\"\"\""), "BOM and escaping");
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
