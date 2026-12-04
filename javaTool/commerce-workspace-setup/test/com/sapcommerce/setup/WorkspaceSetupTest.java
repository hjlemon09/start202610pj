package com.sapcommerce.setup;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Plain-Java test (no JUnit). Builds zips and a git repository in a temporary folder and runs the setup with the real
 * 7-Zip (C:/Program Files/7-Zip/7z.exe, or the SEVEN_ZIP environment variable) and git.
 */
public final class WorkspaceSetupTest {
    private WorkspaceSetupTest() {
    }

    public static void main(String[] args) throws Exception {
        // Zip paths.
        ZipSource z = ZipSource.parse("C:\\dl\\CXCOMM2211.ZIP\\hybris\\bin\\");
        check(z.zip().equals(Path.of("C:/dl/CXCOMM2211.ZIP")) && z.inner().equals("hybris/bin"), "zip path: " + z);
        z = ZipSource.parse("C:/a.zip.d/b.zip/hybris/bin");
        check(z.zip().equals(Path.of("C:/a.zip.d/b.zip")) && z.inner().equals("hybris/bin"), "last .zip: " + z);
        expectArgumentError(() -> ZipSource.parse("C:/dl/CXCOMM2211.ZIP"), "no folder in the zip");
        expectArgumentError(() -> ZipSource.parse("C:/dl/hybris/bin"), "no zip");
        check(WorkspaceSetup.maskUrl("https://user:tok@github.com/a/b.git").equals("https://***@github.com/a/b.git")
                && WorkspaceSetup.maskUrl("https://github.com/a/b.git").equals("https://github.com/a/b.git"), "mask URL");

        String sevenZip = System.getenv().getOrDefault("SEVEN_ZIP", "C:/Program Files/7-Zip/7z.exe");
        if (!Files.isRegularFile(Path.of(sevenZip))) {
            System.out.println("SKIP: 7-Zip not found at " + sevenZip + " (set SEVEN_ZIP); only zip path tests ran");
            return;
        }
        Path t = Files.createTempDirectory("workspace-setup-test");
        Path platformZip = zip(t.resolve("CXCOMM.ZIP"), Map.of(
                "hybris/bin/platform/build.xml", "platform",
                "hybris/bin/modules/m1/x.txt", "platform-m1",
                "hybris/bin/modules/m1/keep.txt", "keep",
                "hybris/readme.txt", "not extracted",
                "licenses/x.txt", "not extracted"));
        Path module1 = zip(t.resolve("module1.zip"), Map.of(
                "hybris/bin/modules/m1/x.txt", "module1-m1",
                "hybris/bin/modules/m2/sub/y.txt", "module1-m2",
                "hybris/bin/other/q.txt", "not extracted"));
        Path module2 = zip(t.resolve("module2.zip"), Map.of("hybris/bin/modules/m3/z.txt", "module2-m3"));
        Path noModules = zip(t.resolve("nomodules.zip"), Map.of("hybris/bin/other/q.txt", "x"));

        // Repository with a develop branch.
        Path work = t.resolve("repo-work"), bare = t.resolve("repo.git");
        write(work.resolve("bin/custom/myext/a.txt"), "custom");
        write(work.resolve("config/local.properties"), "a=1");
        git(work.getParent(), "init", "-q", work.toString());
        git(work, "checkout", "-q", "-b", "develop");
        git(work, "add", ".");
        git(work, "-c", "user.name=t", "-c", "user.email=t@example.com", "commit", "-q", "-m", "first");
        write(work.resolve("config/local.properties"), "a=2");
        git(work, "-c", "user.name=t", "-c", "user.email=t@example.com", "commit", "-q", "-am", "second");
        git(t, "clone", "-q", "--bare", work.toString(), bare.toString());
        String url = bare.toUri().toString(); // file:///... (shallow fetch needs the file protocol)

        Path root = t.resolve("base");
        WorkspaceSetup.Result r = WorkspaceSetup.run(new WorkspaceSetup.Options(root, ZipSource.parse(platformZip + "/hybris/bin"),
                List.of(ZipSource.parse(module1 + "/hybris/bin"), ZipSource.parse(module2 + "/hybris/bin")), url, "develop", 1,
                sevenZip, "git", false, false, t.resolve("reports")), s -> { });
        check(r.ok(), "setup ok: " + r.steps());
        check(read(root.resolve("bin/platform/build.xml")).equals("platform") && read(root.resolve("bin/modules/m1/keep.txt")).equals("keep")
                && read(root.resolve("bin/modules/m1/x.txt")).equals("module1-m1")
                && read(root.resolve("bin/modules/m2/sub/y.txt")).equals("module1-m2")
                && read(root.resolve("bin/modules/m3/z.txt")).equals("module2-m3"), "extracted and merged");
        check(!Files.exists(root.resolve("readme.txt")) && !Files.exists(root.resolve("bin/other"))
                && !Files.exists(root.resolve("licenses")) && !Files.exists(root.resolve(WorkspaceSetup.STAGING)),
                "only the bin folders, staging removed");
        check(read(root.resolve("bin/custom/myext/a.txt")).equals("custom") && read(root.resolve("config/local.properties")).equals("a=2")
                && gitOut(root, "rev-parse", "--abbrev-ref", "HEAD").equals("develop")
                && gitOut(root, "rev-list", "--count", "HEAD").equals("1")
                && gitOut(root, "rev-parse", "--abbrev-ref", "develop@{upstream}").equals("origin/develop"), "git checkout");
        check(r.overwrites().size() == 1 && r.overwrites().get(0).relativePath().equals("bin/modules/m1/x.txt")
                && r.overwrites().get(0).module().equals("module1.zip"), "overwrites: " + r.overwrites());
        String steps = read(r.reportDir().resolve("steps.csv"));
        check(steps.contains("\"merge modules 1\",\"DONE\"") && steps.contains("\"git checkout\",\"DONE\""), "steps:\n" + steps);
        String summary = read(r.reportDir().resolve("summary.csv"));
        check(summary.contains("\"overwritten_files\",\"1\"") && summary.contains("\"complete\",\"true\""), "summary:\n" + summary);
        for (String f : ReportWriter.FILES) check(Files.isRegularFile(r.reportDir().resolve(f)), f + " written");

        // Root not empty, already a repository.
        expectArgumentError(() -> WorkspaceSetup.run(options(root, platformZip, List.of(), url, false, false, sevenZip, t), s -> { }),
                "root not empty");
        expectArgumentError(() -> WorkspaceSetup.run(options(root, platformZip, List.of(), url, true, false, sevenZip, t), s -> { }),
                "already a repository");
        expectArgumentError(() -> WorkspaceSetup.run(options(t.resolve("x"), t.resolve("none.zip"), List.of(), "", false, false,
                sevenZip, t), s -> { }), "zip not found");

        // Dry run changes nothing.
        Path dry = t.resolve("dry");
        r = WorkspaceSetup.run(options(dry, platformZip, List.of(module1), url, false, true, sevenZip, t), s -> { });
        check(r.ok() && !Files.exists(dry) && r.steps().stream().filter(s -> s.status().equals(WorkspaceSetup.DRY_RUN)).count() == 8,
                "dry run: " + r.steps());

        // A module zip without modules: the run stops.
        Path bad = t.resolve("bad");
        r = WorkspaceSetup.run(options(bad, platformZip, List.of(noModules), "", false, false, sevenZip, t), s -> { });
        check(!r.ok() && r.steps().get(r.steps().size() - 1).status().equals(WorkspaceSetup.FAILED)
                && Files.exists(bad.resolve("bin/platform/build.xml")), "missing modules folder: " + r.steps());

        // Wrong branch: git fetch fails.
        Path wrong = t.resolve("wrong");
        r = WorkspaceSetup.run(new WorkspaceSetup.Options(wrong, ZipSource.parse(platformZip + "/hybris/bin"), List.of(), url, "nobranch",
                0, sevenZip, "git", false, false, t.resolve("reports")), s -> { });
        check(!r.ok() && r.steps().stream().anyMatch(s -> s.name().equals("git fetch") && s.status().equals(WorkspaceSetup.FAILED)),
                "unknown branch: " + r.steps());
        System.out.println("PASS: zip paths, URL masking, platform bin extraction, modules merged from several zips (replaced"
                + " files listed), git init/fetch/checkout into the filled root (shallow), dry run, setting errors, failed"
                + " steps. Fixtures: " + t);
    }

    private static WorkspaceSetup.Options options(Path root, Path platformZip, List<Path> modules, String url, boolean existing,
            boolean dry, String sevenZip, Path t) {
        List<ZipSource> m = new ArrayList<>();
        for (Path p : modules) m.add(ZipSource.parse(p + "/hybris/bin"));
        return new WorkspaceSetup.Options(root, ZipSource.parse(platformZip + "/hybris/bin"), m, url, url.isEmpty() ? "" : "develop",
                0, sevenZip, "git", existing, dry, t.resolve("reports"));
    }

    private static Path zip(Path file, Map<String, String> entries) throws Exception {
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(file))) {
            for (Map.Entry<String, String> e : new java.util.TreeMap<>(entries).entrySet()) {
                out.putNextEntry(new ZipEntry(e.getKey()));
                out.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
        return file;
    }

    private static void git(Path dir, String... args) throws Exception {
        List<String> c = new ArrayList<>(List.of("git"));
        c.addAll(List.of(args));
        Process p = new ProcessBuilder(c).directory(dir.toFile()).redirectErrorStream(true).start();
        try (OutputStream ignored = p.getOutputStream()) {
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            check(p.waitFor() == 0, "git " + String.join(" ", args) + ": " + out);
        }
    }

    private static String gitOut(Path dir, String... args) throws Exception {
        List<String> c = new ArrayList<>(List.of("git", "-C", dir.toString()));
        c.addAll(List.of(args));
        Process p = new ProcessBuilder(c).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        p.waitFor();
        return out;
    }

    private interface Call {
        Object call() throws Exception;
    }

    private static void expectArgumentError(Call c, String what) throws Exception {
        try {
            c.call();
        } catch (IllegalArgumentException e) {
            return;
        }
        throw new AssertionError("expected an argument error: " + what);
    }

    private static void write(Path f, String content) throws Exception {
        Files.createDirectories(f.getParent());
        Files.writeString(f, content, StandardCharsets.UTF_8);
    }

    private static String read(Path p) throws Exception {
        return Files.readString(p, StandardCharsets.UTF_8);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError("FAIL: " + message);
    }
}
