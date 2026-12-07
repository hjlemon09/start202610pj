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

        tools();
        check(new WorkspaceSetup.Options(Path.of("r"), null, List.of(), " https://git-codecommit.ap-northeast-1.amazonaws.com/v1/repos/abcd// ",
                "develop", 0, "7z", "git", false, false, Path.of("o")).gitUrl()
                .equals("https://git-codecommit.ap-northeast-1.amazonaws.com/v1/repos/abcd"), "trailing slash removed");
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
        write(work.resolve("config/local-local.properties"), "b=1\r\nc=2"); // CRLF, no line break at the end
        write(work.resolve("bin/custom/myext/web/webroot/WEB-INF/config/basic-oauth.xml"), "<repo/>");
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

        // Root not empty: 1 asks before deleting (no: quit); with ALLOW_EXISTING_ROOT a repository root is refused.
        List<String> asked0 = new ArrayList<>();
        r = WorkspaceSetup.run(options(root, platformZip, List.of(), url, false, false, sevenZip, t), s -> { }, answers(asked0, "1", "n"));
        check(r.cancelled() && asked0.size() == 2 && asked0.get(1).contains("Delete everything")
                && read(root.resolve("bin/platform/build.xml")).equals("platform"), "1, no to delete: " + asked0);
        expectArgumentError(() -> WorkspaceSetup.run(options(root, platformZip, List.of(), url, true, false, sevenZip, t), s -> { },
                answers(new ArrayList<>(), "1")), "already a repository");
        expectArgumentError(() -> WorkspaceSetup.run(options(root, platformZip, List.of(), url, false, false, sevenZip, t), s -> { },
                answers(new ArrayList<>(), "2")), "2 after the checkout");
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

        // Wrong branch or repository: found by the check at the start, before anything is extracted (also in a dry run).
        Path wrong = t.resolve("wrong");
        for (boolean dryRun : List.of(false, true)) {
            r = WorkspaceSetup.run(new WorkspaceSetup.Options(wrong, ZipSource.parse(platformZip + "/hybris/bin"), List.of(), url,
                    "nobranch", 0, sevenZip, "git", false, dryRun, t.resolve("reports")), s -> { });
            WorkspaceSetup.Step last = r.steps().get(r.steps().size() - 1);
            check(!r.ok() && last.name().equals("check repository") && last.exitCode() == 2
                    && last.detail().equals("branch 'nobranch' not found in the repository") && !Files.exists(wrong),
                    "unknown branch (dry run " + dryRun + "): " + r.steps());
        }
        r = WorkspaceSetup.run(new WorkspaceSetup.Options(wrong, ZipSource.parse(platformZip + "/hybris/bin"), List.of(),
                t.resolve("no-such-repo.git").toUri().toString(), "develop", 0, sevenZip, "git", false, false,
                t.resolve("reports")), s -> { });
        check(!r.ok() && r.steps().get(r.steps().size() - 1).detail().startsWith("cannot read the repository")
                && !Files.exists(wrong), "unknown repository: " + r.steps());
        check(read(t.resolve("base").resolve(".git/HEAD")).contains("develop"), "base still fine");
        // A root whose git step failed half way: zips extracted, a .git without the checkout.
        r = WorkspaceSetup.run(options(wrong, platformZip, List.of(), "", false, false, sevenZip, t), s -> { });
        check(r.ok(), "extracted without git");
        git(wrong, "init", "-q");
        git(wrong, "remote", "add", "origin", url);
        extractedRoot(t, platformZip, module1, url, sevenZip, bad, wrong);
        credentials(t, platformZip, url, sevenZip);
        localConfig(t, platformZip, url, sevenZip);
        System.out.println("PASS: zip paths, URL masking, platform bin extraction, modules merged from several zips (replaced"
                + " files listed), git init/fetch/checkout into the filled root (shallow), dry run, setting errors, failed"
                + " steps, start menu (1 beginning with delete confirmation / 2 git step / 3 rename and file replacement, run again / 4 quit), credential CSV and git credential helper,"
                + " local-local.properties renamed and lines added, basic-oauth.xml replaced. Fixtures: " + t);
    }

    /** After the checkout: local-local.properties -> local.properties with lines added, basic-oauth.xml replaced. */
    private static void localConfig(Path t, Path platformZip, String url, String sevenZip) throws Exception {
        Path xml = t.resolve("files/basic-oauth.xml");
        write(xml, "<team/>");
        WorkspaceSetup.LocalConfig c = new WorkspaceSetup.LocalConfig(WorkspaceSetup.LocalConfig.DEFAULT_LINES, "\\myext\\", xml);
        check(c.oauthExtension().equals("myext"), "extension path cleaned: " + c.oauthExtension());

        Path root = t.resolve("cfg");
        WorkspaceSetup.Result r = WorkspaceSetup.run(withConfig(options(root, platformZip, List.of(), url, false, false, sevenZip, t), c),
                s -> { }, q -> null);
        check(r.ok(), "local config run: " + r.steps());
        String expected = "b=1\r\nc=2\r\n" + String.join("\r\n", WorkspaceSetup.LocalConfig.DEFAULT_LINES) + "\r\n";
        check(read(root.resolve("config/local.properties")).equals(expected) && !Files.exists(root.resolve("config/local-local.properties")),
                "local.properties:\n" + read(root.resolve("config/local.properties")));
        check(read(root.resolve("bin/custom/myext/web/webroot/WEB-INF/config/basic-oauth.xml")).equals("<team/>")
                && read(xml).equals("<team/>"), "basic-oauth.xml replaced (copy)");
        check(r.overwrites().stream().anyMatch(w -> w.relativePath().equals("config/local.properties"))
                && r.overwrites().stream().anyMatch(w -> w.relativePath().endsWith("WEB-INF/config/basic-oauth.xml")),
                "overwrites listed: " + r.overwrites());
        List<String> names = r.steps().stream().map(WorkspaceSetup.Step::name).toList();
        check(names.subList(names.size() - 3, names.size()).equals(List.of("rename local-local.properties",
                "add to local.properties", "replace basic-oauth.xml")), "steps after checkout: " + names);
        check(read(r.reportDir().resolve("summary.csv")).contains("\"oauth_extension\",\"myext\""), "summary");

        // Dry run: listed, nothing changed. No lines: nothing added.
        Path dry = t.resolve("cfg-dry");
        r = WorkspaceSetup.run(withConfig(options(dry, platformZip, List.of(), url, false, true, sevenZip, t), c), s -> { }, q -> null);
        check(r.ok() && !Files.exists(dry) && r.steps().stream().filter(s -> s.status().equals(WorkspaceSetup.DRY_RUN)
                && (s.name().contains("local") || s.name().contains("oauth"))).count() == 3, "dry run: " + r.steps());
        Path noLines = t.resolve("cfg-nolines");
        r = WorkspaceSetup.run(withConfig(options(noLines, platformZip, List.of(), url, false, false, sevenZip, t),
                new WorkspaceSetup.LocalConfig(List.of(), "", null)), s -> { }, q -> null);
        check(r.ok() && read(noLines.resolve("config/local.properties")).equals("b=1\r\nc=2")
                && read(noLines.resolve("bin/custom/myext/web/webroot/WEB-INF/config/basic-oauth.xml")).equals("<repo/>"),
                "rename only: " + r.steps());
        // No repository: skipped.
        r = WorkspaceSetup.run(withConfig(options(t.resolve("cfg-nogit"), platformZip, List.of(), "", false, false, sevenZip, t), c),
                s -> { }, q -> null);
        check(r.ok() && r.steps().stream().anyMatch(s -> s.name().equals("local config") && s.status().equals(WorkspaceSetup.SKIPPED)),
                "no repository: " + r.steps());

        // Wrong extension path: the step fails after the checkout.
        Path wrongExt = t.resolve("cfg-wrongext");
        r = WorkspaceSetup.run(withConfig(options(wrongExt, platformZip, List.of(), url, false, false, sevenZip, t),
                new WorkspaceSetup.LocalConfig(List.of("x=1"), "nosuch", xml)), s -> { }, q -> null);
        WorkspaceSetup.Step last = r.steps().get(r.steps().size() - 1);
        check(!r.ok() && last.name().equals("replace basic-oauth.xml") && last.detail().startsWith("folder not found"),
                "wrong extension: " + r.steps());
        // Run again with the right path, choosing 3 in the menu: rename and lines not done twice, basic-oauth.xml replaced.
        List<String> asked = new ArrayList<>();
        r = WorkspaceSetup.run(withConfig(options(wrongExt, platformZip, List.of(), url, false, false, sevenZip, t),
                new WorkspaceSetup.LocalConfig(List.of("x=1"), "myext", xml)), s -> { }, answers(asked, "3"));
        check(r.ok() && r.choice() == WorkspaceSetup.Choice.CONFIG && asked.size() == 1
                && read(wrongExt.resolve("config/local.properties")).equals("b=1\r\nc=2\r\nx=1\r\n")
                && read(wrongExt.resolve("bin/custom/myext/web/webroot/WEB-INF/config/basic-oauth.xml")).equals("<team/>")
                && r.steps().stream().filter(s -> s.status().equals(WorkspaceSetup.SKIPPED)).count() == 2
                && r.steps().stream().noneMatch(s -> s.name().startsWith("git") || s.name().startsWith("check")),
                "3 again: " + r.steps());
        // 3 with other lines: local-local.properties gone and the lines missing -> fails with a hint.
        r = WorkspaceSetup.run(start(withConfig(options(wrongExt, platformZip, List.of(), url, false, false, sevenZip, t),
                new WorkspaceSetup.LocalConfig(List.of("y=2"), "", null)), WorkspaceSetup.Choice.CONFIG), s -> { }, q -> null);
        check(!r.ok() && r.steps().get(r.steps().size() - 1).detail().contains("git checkout -- config/local-local.properties"),
                "3 without local-local.properties: " + r.steps());

        // Setting errors, found before anything is changed.
        Path none = t.resolve("cfg-none");
        for (WorkspaceSetup.LocalConfig bad : List.of(new WorkspaceSetup.LocalConfig(List.of(), "myext", null),
                new WorkspaceSetup.LocalConfig(List.of(), "", xml),
                new WorkspaceSetup.LocalConfig(List.of(), "myext", t.resolve("files/none.xml")),
                new WorkspaceSetup.LocalConfig(List.of(), "../../config", xml)))
            expectArgumentError(() -> WorkspaceSetup.run(withConfig(options(none, platformZip, List.of(), url, false, false, sevenZip, t),
                    bad), s -> { }, q -> null), "local config setting: " + bad);
        check(!Files.exists(none), "nothing made on setting errors");
    }

    private static WorkspaceSetup.Options start(WorkspaceSetup.Options o, WorkspaceSetup.Choice c) {
        return new WorkspaceSetup.Options(o.root(), o.platformZip(), o.moduleZips(), o.gitUrl(), o.gitBranch(), o.gitDepth(),
                o.sevenZip(), o.git(), o.allowExistingRoot(), o.dryRun(), o.outRoot(), c, o.credential(), o.localConfig());
    }

    private static WorkspaceSetup.Options withConfig(WorkspaceSetup.Options o, WorkspaceSetup.LocalConfig c) {
        return new WorkspaceSetup.Options(o.root(), o.platformZip(), o.moduleZips(), o.gitUrl(), o.gitBranch(), o.gitDepth(),
                o.sevenZip(), o.git(), o.allowExistingRoot(), o.dryRun(), o.outRoot(), o.startFrom(), o.credential(), c);
    }

    /**
     * Roots left by the failed runs above have bin/platform and bin/modules but no bin/custom: {@code bad} (modules zip
     * failed, no .git) and {@code wrong} (git fetch failed, half-made .git).
     */
    private static void extractedRoot(Path t, Path platformZip, Path module1, String url, String sevenZip, Path bad, Path wrong)
            throws Exception {
        check(WorkspaceSetup.Choice.parse(" 2 ") == WorkspaceSetup.Choice.GIT
                && WorkspaceSetup.Choice.parse("config") == WorkspaceSetup.Choice.CONFIG
                && WorkspaceSetup.Choice.parse("4") == WorkspaceSetup.Choice.EXIT
                && WorkspaceSetup.Choice.parse("5") == null, "choice parse");
        check(WorkspaceSetup.state(bad) == WorkspaceSetup.State.EXTRACTED && WorkspaceSetup.state(wrong) == WorkspaceSetup.State.EXTRACTED
                && WorkspaceSetup.state(t.resolve("base")) == WorkspaceSetup.State.CHECKED_OUT
                && WorkspaceSetup.state(t.resolve("none")) == WorkspaceSetup.State.EMPTY
                && WorkspaceSetup.state(t.resolve("repo-work")) == WorkspaceSetup.State.CHECKED_OUT, "root state");

        // 4: quit, nothing changed (after an invalid answer).
        List<String> asked = new ArrayList<>();
        WorkspaceSetup.Result r = WorkspaceSetup.run(options(bad, platformZip, List.of(), url, false, false, sevenZip, t), s -> { },
                answers(asked, "x", "4"));
        check(r.cancelled() && r.ok() && asked.size() == 2 && r.steps().size() == 1
                && r.steps().get(0).status().equals(WorkspaceSetup.SKIPPED) && Files.exists(bad.resolve("bin/platform/build.xml")),
                "quit: " + r.steps());
        // No input (end of stream): quit.
        r = WorkspaceSetup.run(options(bad, platformZip, List.of(), url, false, false, sevenZip, t), s -> { }, q -> null);
        check(r.cancelled(), "no input quits");
        // 2 without a repository: setting error.
        expectArgumentError(() -> WorkspaceSetup.run(options(bad, platformZip, List.of(), "", false, false, sevenZip, t), s -> { },
                answers(new ArrayList<>(), "2")), "git only without a repository");

        // 2 in a dry run: nothing changed.
        r = WorkspaceSetup.run(options(wrong, platformZip, List.of(), url, false, true, sevenZip, t), s -> { }, answers(asked, "2"));
        check(r.ok() && Files.isDirectory(wrong.resolve(".git")) && !Files.exists(wrong.resolve("bin/custom"))
                && r.steps().stream().anyMatch(s -> s.name().equals("clean up") && s.status().equals(WorkspaceSetup.DRY_RUN)),
                "git only, dry run: " + r.steps());
        // 2: the half-made .git is set up again, extracted files kept.
        r = WorkspaceSetup.run(options(wrong, platformZip, List.of(), url, false, false, sevenZip, t), s -> { }, answers(asked, "2"));
        check(r.ok() && r.choice() == WorkspaceSetup.Choice.GIT && read(wrong.resolve("bin/custom/myext/a.txt")).equals("custom")
                && read(wrong.resolve("bin/platform/build.xml")).equals("platform")
                && gitOut(wrong, "rev-parse", "--abbrev-ref", "HEAD").equals("develop")
                && r.steps().stream().noneMatch(s -> s.name().startsWith("extract")), "git only: " + r.steps());
        check(read(r.reportDir().resolve("summary.csv")).contains("\"start_from\",\"2 GIT\""), "choice in summary");

        // 1 (from the settings, no menu): the delete is still confirmed; everything deleted and set up again.
        write(bad.resolve("leftover.txt"), "x");
        WorkspaceSetup.Options o = options(bad, platformZip, List.of(module1), url, false, false, sevenZip, t);
        o = new WorkspaceSetup.Options(o.root(), o.platformZip(), o.moduleZips(), o.gitUrl(), o.gitBranch(), o.gitDepth(), o.sevenZip(),
                o.git(), o.allowExistingRoot(), o.dryRun(), o.outRoot(), WorkspaceSetup.Choice.FULL);
        asked.clear();
        r = WorkspaceSetup.run(o, s -> { }, answers(asked, "y"));
        check(r.ok() && asked.size() == 1 && asked.get(0).contains("Delete everything") && !Files.exists(bad.resolve("leftover.txt"))
                && read(bad.resolve("bin/modules/m2/sub/y.txt")).equals("module1-m2")
                && read(bad.resolve("bin/custom/myext/a.txt")).equals("custom")
                && r.steps().stream().anyMatch(s -> s.name().equals("empty root") && s.status().equals(WorkspaceSetup.DONE)),
                "start over: " + r.steps());
        // 3 or 2 (from the settings) on an empty root: setting errors, nothing made.
        for (WorkspaceSetup.Choice c : List.of(WorkspaceSetup.Choice.CONFIG, WorkspaceSetup.Choice.GIT))
            expectArgumentError(() -> WorkspaceSetup.run(start(withConfig(options(t.resolve("none"), platformZip, List.of(), url, false,
                    false, sevenZip, t), new WorkspaceSetup.LocalConfig(List.of(), "", null)), c), s -> { }, q -> null), c + " on an empty root");
        check(!Files.exists(t.resolve("none")), "nothing made");
    }

    /** Executables: found on the PATH, by path, or in the candidate folders; otherwise a setting error that says what to set. */
    private static void tools() throws Exception {
        Path dir = Files.createTempDirectory("workspace-setup-tools");
        Path fake = Files.writeString(dir.resolve("git.exe"), "");
        List<String> logged = new ArrayList<>();
        check(Tools.resolve(fake.toString(), List.of(), "GIT", logged::add).equals(fake.toString()) && logged.isEmpty(),
                "existing path used as is");
        check(Tools.resolve("no-such-tool-xyz", List.of(dir.resolve("none.exe").toString(), fake.toString()), "GIT", logged::add)
                .equals(fake.toString()) && logged.size() == 1 && logged.get(0).contains("not found on the PATH; using"),
                "candidate used: " + logged);
        check(Tools.resolve("C:/no/such/git.exe", List.of(fake.toString()), "GIT", s -> { }).equals(fake.toString()),
                "missing path, candidate used");
        try {
            Tools.resolve("no-such-tool-xyz", List.of(dir.resolve("none.exe").toString()), "GIT", s -> { });
            throw new AssertionError("expected not found");
        } catch (IllegalArgumentException e) {
            check(e.getMessage().contains("Set GIT to the full path") && e.getMessage().contains("restart Eclipse"),
                    "message: " + e.getMessage());
        }
        if (java.io.File.separatorChar == '\\') check(Tools.runnable("cmd") && !Tools.runnable("no-such-tool-xyz"), "PATH lookup");
    }

    private static final String PASSWORD ="p@ss+/=,x\"y $HOME 'q' %PATH% !a&b";

    /** Credential CSV reading, the helper answering git, and a run that uses it without saving it anywhere. */
    private static void credentials(Path t, Path platformZip, String url, String sevenZip) throws Exception {
        Path csv = t.resolve("cred/credentials.csv");
        write(csv, "﻿User Name,Password\r\n\"hj-at-123\",\"" + PASSWORD.replace("\"", "\"\"") + "\"\r\n");
        GitCredential c = GitCredential.read(new GitCredential.Source(csv, null, null, null));
        check(c.user().equals("hj-at-123") && c.password().equals(PASSWORD) && !c.toString().contains("hj-at"), "AWS CSV: " + c);
        Path multi = t.resolve("cred/multi.csv");
        write(multi, "name,user name,PASSWORD\nA,u1,p1\nB,u2,p2\n");
        check(GitCredential.read(new GitCredential.Source(multi, "User Name", "password", "u2")).password().equals("p2"),
                "row picked by user, columns ignore case");
        expectArgumentError(() -> GitCredential.read(new GitCredential.Source(multi, null, null, "")), "several rows");
        expectArgumentError(() -> GitCredential.read(new GitCredential.Source(multi, null, null, "u9")), "user not found");
        expectArgumentError(() -> GitCredential.read(new GitCredential.Source(multi, "login", null, "u1")), "column missing");
        Path empty = t.resolve("cred/empty.csv");
        write(empty, "User Name,Password\nu1,\n");
        expectArgumentError(() -> GitCredential.read(new GitCredential.Source(empty, null, null, null)), "empty password");
        expectArgumentError(() -> GitCredential.read(new GitCredential.Source(t.resolve("cred/none.csv"), null, null, null)),
                "no CSV");
        Path sjis = t.resolve("cred/sjis.csv");
        Files.write(sjis, "User Name,Password,メモ\nu1,p1,テスト\n".getBytes(java.nio.charset.Charset.forName("windows-31j")));
        check(GitCredential.read(new GitCredential.Source(sjis, null, null, null)).password().equals("p1"), "non-UTF-8 CSV");

        // The helper answers git's "get" with the values from the environment, special characters included.
        Path helper = t.resolve("cred/helper.sh");
        Files.writeString(helper, WorkspaceSetup.HELPER_SCRIPT, StandardCharsets.US_ASCII);
        List<String> cmd = new ArrayList<>(List.of("git"));
        cmd.addAll(WorkspaceSetup.helperArgs(helper));
        cmd.addAll(List.of("credential", "fill"));
        ProcessBuilder pb = new ProcessBuilder(cmd).redirectErrorStream(true);
        pb.environment().putAll(Map.of(WorkspaceSetup.USER_ENV, "hj-at-123", WorkspaceSetup.PASSWORD_ENV, PASSWORD,
                "GIT_TERMINAL_PROMPT", "0", "GCM_INTERACTIVE", "never"));
        Process p = pb.start();
        try (OutputStream in = p.getOutputStream()) {
            in.write("protocol=https\nhost=git-codecommit.example.com\n\n".getBytes(StandardCharsets.UTF_8));
        }
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        check(p.waitFor() == 0 && out.contains("username=hj-at-123\n") && out.contains("password=" + PASSWORD + "\n"),
                "credential helper:\n" + out);

        // A run with the CSV: nothing of the credential in the command lines, reports or .git/config.
        Path root = t.resolve("withcred");
        WorkspaceSetup.Options o = options(root, platformZip, List.of(), url, false, false, sevenZip, t);
        o = new WorkspaceSetup.Options(o.root(), o.platformZip(), o.moduleZips(), o.gitUrl(), o.gitBranch(), o.gitDepth(),
                o.sevenZip(), o.git(), false, false, o.outRoot(), null, new GitCredential.Source(csv, null, null, null));
        WorkspaceSetup.Result r = WorkspaceSetup.run(o, s -> { }, q -> null);
        check(r.ok() && read(root.resolve("bin/custom/myext/a.txt")).equals("custom"), "run with credential CSV: " + r.steps());
        WorkspaceSetup.Step fetch = r.steps().stream().filter(s -> s.name().equals("git fetch")).findFirst().orElseThrow();
        check(fetch.command().contains("credential.helper=") && !fetch.command().contains("p@ss"), "fetch command: " + fetch.command());
        String reports = read(r.reportDir().resolve("steps.csv")) + read(r.reportDir().resolve("summary.csv"))
                + read(root.resolve(".git/config"));
        check(!reports.contains("p@ss") && !reports.contains("hj-at-123") && reports.contains("credentials.csv"),
                "credential saved nowhere:\n" + reports);
        String helperPath = fetch.command().replaceAll("(?s).*credential\\.helper=!sh '([^']+)'.*", "$1");
        check(!Files.exists(Path.of(helperPath)), "helper script deleted: " + helperPath);
        expectArgumentError(() -> WorkspaceSetup.run(new WorkspaceSetup.Options(t.resolve("x2"), ZipSource.parse(platformZip
                + "/hybris/bin"), List.of(), "", "", 0, sevenZip, "git", false, false, t.resolve("reports"), null,
                new GitCredential.Source(csv, null, null, null)), s -> { }, q -> null), "credential without repository");
    }

    private static WorkspaceSetup.Prompt answers(List<String> asked, String... lines) {
        java.util.Iterator<String> it = List.of(lines).iterator();
        return q -> {
            asked.add(q);
            return it.hasNext() ? it.next() : null;
        };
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
