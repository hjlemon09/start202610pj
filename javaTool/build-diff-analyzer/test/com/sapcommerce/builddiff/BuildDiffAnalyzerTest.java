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
        System.out.println("PASS: created/modified (size and SHA-256)/deleted/unchanged files, created and deleted folders,"
                + " extensions from extensioninfo.xml, copies found in before, excluded folders, scope, CSVs. Fixtures: " + root);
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
