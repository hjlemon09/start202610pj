package com.sapcommerce.builddiff;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Set;

/** Plain-Java test (no JUnit): builds a before and an after folder and checks the reports. */
public final class BuildDiffAnalyzerTest {
    private BuildDiffAnalyzerTest() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("build-diff-test");
        Path base = root.resolve("base"), after = root.resolve("after1");
        for (Path p : List.of(base, after)) {
            write(p, "hybris/bin/custom/myaddon/extensioninfo.xml",
                    "<extensioninfo>\n  <extension abstractclassprefix=\"Generated\" name=\"myaddon\">\n</extensioninfo>");
            write(p, "hybris/bin/custom/myaddon/acceleratoraddon/web/src/a/B.java", "package a; public class B {}");
            write(p, "hybris/bin/custom/store/extensioninfo.xml", "<extensioninfo><extension name='mystorefront'/></extensioninfo>");
            write(p, "hybris/bin/custom/store/web/src/x/C.java", "package x; public class C {}");
            write(p, "hybris/bin/custom/store/same.txt", "same");
        }
        write(base, "hybris/config/local.properties", "a=1");
        write(after, "hybris/config/local.properties", "a=2"); // same size, other content
        write(base, "hybris/config/size.properties", "x=1");
        write(after, "hybris/config/size.properties", "x=100");
        write(base, "hybris/bin/custom/store/old.txt", "old");
        write(base, "hybris/bin/custom/store/olddir/gone.txt", "gone");
        Files.createDirectories(base.resolve("hybris/bin/custom/store/emptydir"));
        write(after, "hybris/bin/custom/store/web/addonsrc/myaddon/a/B.java", "package a; public class B {}"); // copy
        write(after, "hybris/bin/custom/store/gensrc/x/Gen.java", "package x; public class Gen {}");
        write(after, "hybris/bin/custom/store/empty.txt", "");
        write(after, "hybris/log/console.log", "log"); // excluded
        Files.createDirectories(after.resolve("hybris/bin/custom/store/classes"));
        Files.setLastModifiedTime(after.resolve("hybris/bin/custom/store/same.txt"), FileTime.fromMillis(1_000_000_000_000L));

        BuildDiffAnalyzer.Result r = BuildDiffAnalyzer.run(new BuildDiffAnalyzer.Options(base, after, "", "reinstall_addons_result.csv",
                Set.of("LOG"), false, true, 2, root.resolve("reports")), s -> { });
        check(r.count("CREATED") == 3 && r.count("MODIFIED") == 2 && r.count("DELETED") == 2 && r.count("UNCHANGED") == 5
                && r.count("UNKNOWN") == 0, "counts: " + r.counts());
        check(r.unchangedWithDifferentTime() >= 1, "unchanged with another time");
        check(r.createdDirs().equals(Set.of("hybris/bin/custom/store/web/addonsrc", "hybris/bin/custom/store/web/addonsrc/myaddon",
                "hybris/bin/custom/store/web/addonsrc/myaddon/a", "hybris/bin/custom/store/gensrc", "hybris/bin/custom/store/gensrc/x",
                "hybris/bin/custom/store/classes")), "created dirs: " + r.createdDirs());
        check(r.deletedDirs().equals(Set.of("hybris/bin/custom/store/olddir", "hybris/bin/custom/store/emptydir")),
                "deleted dirs: " + r.deletedDirs());
        check(r.excludedDirs() == 1 && r.complete(), "excluded log, complete");

        String main = read(r.reportDir().resolve("reinstall_addons_result.csv"));
        check(main.startsWith("﻿\"change\",\"relative_path\",\"parent_dir\""), "header");
        check(main.contains("\"CREATED\",\"hybris/bin/custom/store/web/addonsrc/myaddon/a/B.java\",\"hybris/bin/custom/store/web/"
                + "addonsrc/myaddon/a\",\"B.java\",\"java\",\"mystorefront\",\"hybris/bin/custom/store\","
                + "\"web/addonsrc/myaddon/a/B.java\",\"web\",\"\",\"28\""), "copied file row:\n" + main);
        check(main.contains("\"1\",\"hybris/bin/custom/myaddon/acceleratoraddon/web/src/a/B.java\""), "copy source:\n" + main);
        check(main.contains("\"CREATED\",\"hybris/bin/custom/store/gensrc/x/Gen.java\"")
                && main.contains("\"gensrc\",\"\",\"30\""), "generated file");
        check(main.contains("\"MODIFIED\",\"hybris/config/local.properties\",\"hybris/config\",\"local.properties\",\"properties\","
                + "\"\",\"\",\"hybris/config/local.properties\",\"hybris/config\",\"3\",\"3\""), "same size modified:\n" + main);
        check(main.contains("\"DELETED\",\"hybris/bin/custom/store/olddir/gone.txt\""), "deleted");
        check(!main.contains("UNCHANGED") && !main.contains("console.log"), "unchanged and excluded not written");
        check(main.contains(after.toAbsolutePath().normalize().resolve("hybris/bin/custom/store/empty.txt").toString()),
                "after path");

        String ext = read(r.reportDir().resolve("extension-summary.csv"));
        check(ext.contains("\"mystorefront\",\"hybris/bin/custom/store\",\"web\",\"1\",\"0\",\"0\",\"1\",\"0\",\"1\"")
                && ext.contains("\"mystorefront\",\"hybris/bin/custom/store\",\"gensrc\",\"1\",\"0\",\"0\",\"0\",\"0\",\"0\"")
                && ext.contains("\"\",\"\",\"hybris/config\",\"0\",\"2\",\"0\",\"0\",\"0\",\"0\"")
                && !ext.contains("\"myaddon\""), "extension summary:\n" + ext);
        String dirs = read(r.reportDir().resolve("directory-summary.csv"));
        check(dirs.contains("\"hybris/bin/custom/store/classes\",\"CREATED\",\"mystorefront\",\"hybris/bin/custom/store\",\"0\"")
                && dirs.contains("\"hybris/bin/custom/store/olddir\",\"DELETED\",\"mystorefront\",\"hybris/bin/custom/store\",\"0\",\"0\",\"1\"")
                && dirs.contains("\"hybris/bin/custom/store\",\"\",\"mystorefront\",\"hybris/bin/custom/store\",\"1\",\"0\",\"1\",\"2\""),
                "directory summary:\n" + dirs);
        String summary = read(r.reportDir().resolve("summary.csv"));
        check(summary.contains("\"result_file\",\"reinstall_addons_result.csv\"") && summary.contains("\"created_files\",\"3\"")
                && summary.contains("\"created_files_with_same_content_in_before\",\"1\"") && summary.contains("\"complete\",\"true\""),
                "summary:\n" + summary);
        for (String f : ReportWriter.FILES) check(Files.isRegularFile(r.reportDir().resolve(f)), f + " written");

        // Scope and unchanged rows.
        r = BuildDiffAnalyzer.run(new BuildDiffAnalyzer.Options(base, after, "hybris/config/", null, Set.of(), true, false, 0,
                root.resolve("reports")), s -> { });
        main = read(r.reportDir().resolve("build_diff_result.csv"));
        check(r.count("MODIFIED") == 2 && r.entries().size() == 2 && main.contains("\"MODIFIED\",\"local.properties\""),
                "scope:\n" + main);
        r = BuildDiffAnalyzer.run(new BuildDiffAnalyzer.Options(base, after, "", "u", Set.of(), true, false, 0,
                root.resolve("reports")), s -> { });
        check(read(r.reportDir().resolve("u.csv")).contains("\"UNCHANGED\",\"hybris/bin/custom/store/same.txt\""), "unchanged written");

        // Argument errors.
        expectArgumentError(() -> BuildDiffAnalyzer.run(new BuildDiffAnalyzer.Options(base, base, "", "x", Set.of(), false, true, 0,
                root.resolve("reports")), s -> { }), "same folder");
        expectArgumentError(() -> BuildDiffAnalyzer.run(new BuildDiffAnalyzer.Options(base, root.resolve("none"), "", "x", Set.of(),
                false, true, 0, root.resolve("reports")), s -> { }), "missing folder");
        if (java.io.File.separatorChar == '\\') {
            build(root);
            template(root);
        }
        System.out.println("PASS: created/modified (size and SHA-256)/deleted/unchanged files, created and deleted folders,"
                + " extensions from extensioninfo.xml, copies found in before, excluded folders, scope, CSVs, build command"
                + " (.bat) before comparing. Fixtures: " + root);
    }

    /** A .bat run in the after folder (paths with spaces and parentheses), then the comparison; failures. */
    private static void build(Path root) throws Exception {
        Path base = root.resolve("build base"), after = root.resolve("build after (1)"), bats = root.resolve("bat dir (x86)");
        for (Path p : List.of(base, after)) {
            write(p, "bin/platform/build.xml", "platform");
            write(p, "config/local.properties", "a=1");
        }
        Path ok = bats.resolve("clean all.bat");
        bat(ok, "@echo off",
                "if not \"%CD%\"==\"%~1\" exit /b 9",
                "if not \"%BUILD_ROOT%\"==\"%~1\" exit /b 8",
                "mkdir \"%~1\\bin\\custom\\gensrc\"",
                "echo built> \"%~1\\bin\\custom\\gensrc\\Built.java\"",
                "echo %BUILD_BEFORE_ROOT%> \"%~1\\before.txt\"",
                "del \"%~1\\config\\local.properties\"",
                "echo BUILD SUCCESSFUL",
                "exit /b 0");
        check(BuildStep.bat(" \"" + ok + "\" ").equals(ok), "quoted path accepted");
        expectArgumentError(() -> BuildStep.bat(root.resolve("x.txt").toString()), "not a bat");
        expectArgumentError(() -> BuildStep.bat(bats.resolve("none.bat").toString()), "missing bat");
        expectArgumentError(() -> BuildStep.bat("  "), "empty");

        BuildDiffAnalyzer.Options o = new BuildDiffAnalyzer.Options(base, after, "", "clean_all_result", Set.of(), false, true, 0,
                root.resolve("reports"));
        BuildDiffAnalyzer.Result r = BuildDiffAnalyzer.run(o, s -> { }, ok, () -> {
            throw new AssertionError("asked although the build succeeded");
        });
        check(r.compared() && r.complete() && r.build().ok() && r.build().exitCode() == 0, "build ok: " + r.build());
        check(r.count("CREATED") == 2 && r.count("DELETED") == 1 && r.count("UNCHANGED") == 1, "diff after build: " + r.counts());
        check(read(after.resolve("before.txt")).trim().equals(base.toAbsolutePath().normalize().toString()), "BUILD_BEFORE_ROOT");
        check(read(r.reportDir().resolve(BuildStep.LOG)).contains("BUILD SUCCESSFUL")
                && read(r.reportDir().resolve("clean_all_result.csv")).contains("\"CREATED\",\"bin/custom/gensrc/Built.java\""),
                "log and result");
        String summary = read(r.reportDir().resolve("summary.csv"));
        check(summary.contains("\"build_status\",\"DONE\"") && summary.contains("\"compared\",\"true\"")
                && summary.contains("\"build_bat\",\"" + ok + "\""), "summary:\n" + summary);

        // "BUILD FAILED" with exit code 0: failed; not compared when the answer is no.
        Path failed = bats.resolve("failed.bat");
        bat(failed, "@echo off", "echo BUILD FAILED", "exit /b 0");
        r = BuildDiffAnalyzer.run(o, s -> { }, failed, () -> false);
        check(!r.compared() && !r.complete() && r.build().failedInOutput() && r.entries().isEmpty()
                && !Files.exists(r.reportDir().resolve("clean_all_result.csv")), "failed build, not compared");
        summary = read(r.reportDir().resolve("summary.csv"));
        check(summary.contains("\"build_status\",\"FAILED\"") && summary.contains("\"compared\",\"false\"")
                && summary.contains("BUILD FAILED in the output"), "failed summary:\n" + summary);
        // Exit code 3, compared anyway when the answer is yes.
        Path exit3 = bats.resolve("exit3.cmd");
        bat(exit3, "@echo off", "exit /b 3");
        r = BuildDiffAnalyzer.run(o, s -> { }, exit3, () -> true);
        check(r.compared() && !r.complete() && r.build().exitCode() == 3 && r.build().detail().equals("exit code 3")
                && Files.exists(r.reportDir().resolve("clean_all_result.csv")), "compared after a failed build: " + r.build());
    }

    /**
     * otherTool/execute_template.bat (copied, its log folder moved into the fixtures) builds the after folder given in
     * EXECUTE_HYBRIS_ROOT, not its own default C:\hybris. setantenv.bat and ant.bat are stubs in bin/platform.
     */
    private static void template(Path root) throws Exception {
        Path source = Path.of("../../otherTool/execute_template.bat");
        if (!Files.isRegularFile(source)) {
            System.out.println("SKIP: " + source.toAbsolutePath().normalize() + " not found");
            return;
        }
        Path base = root.resolve("tpl base"), after = root.resolve("tpl after");
        for (Path p : List.of(base, after)) { // like the real setantenv.bat, the stub puts ant on the PATH
            write(p, "bin/platform/build.xml", "platform");
            bat(p.resolve("bin/platform/setantenv.bat"), "@echo off", "echo setantenv",
                    "set \"PATH=%~dp0apache-ant\\bin;%PATH%\"");
            bat(p.resolve("bin/platform/apache-ant/bin/ant.bat"), "@echo off", "echo ant %*", "echo built> \"%CD%\\..\\custom\\built.txt\"",
                    "echo BUILD SUCCESSFUL", "exit /b 0");
            Files.createDirectories(p.resolve("bin/custom"));
        }
        String text = Files.readString(source, StandardCharsets.US_ASCII);
        check(text.contains("if not defined EXECUTE_HYBRIS_ROOT set \"EXECUTE_HYBRIS_ROOT="), "template keeps a given root");
        Path logs = root.resolve("tpl logs");
        Path copy = root.resolve("tpl bat/execute_template.bat");
        Files.createDirectories(copy.getParent());
        Files.writeString(copy, text.replaceFirst("set \"EXECUTE_LOG_DIRECTORY=[^\"]*\"",
                java.util.regex.Matcher.quoteReplacement("set \"EXECUTE_LOG_DIRECTORY=" + logs + "\"")), StandardCharsets.US_ASCII);
        BuildDiffAnalyzer.Result r = BuildDiffAnalyzer.run(new BuildDiffAnalyzer.Options(base, after, "", "tpl", Set.of(), false,
                true, 0, root.resolve("reports")), s -> { }, copy, () -> false);
        String log = read(r.reportDir().resolve(BuildStep.LOG));
        check(r.build().ok() && r.compared() && r.count("CREATED") == 1 && read(after.resolve("bin/custom/built.txt")).trim()
                .equals("built") && log.contains("ant reinstall_addons") && log.contains("BUILD SUCCESSFUL"),
                "template build in the after folder: " + r.build() + "\n" + log);
        try (var s = Files.list(logs)) {
            check(s.anyMatch(p -> p.getFileName().toString().startsWith("tpl after_execute_template_")),
                    "template log written, named after the hybris root");
        }
    }

    private static void bat(Path file, String... lines) throws Exception {
        Files.createDirectories(file.getParent());
        Files.writeString(file, String.join("\r\n", lines) + "\r\n", StandardCharsets.US_ASCII);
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

    private static void write(Path root, String rel, String content) throws Exception {
        Path f = root.resolve(rel);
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
