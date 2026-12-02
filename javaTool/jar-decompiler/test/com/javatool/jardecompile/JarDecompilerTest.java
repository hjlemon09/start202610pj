package com.javatool.jardecompile;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.tools.ToolProvider;

/** Plain-Java test (no JUnit): builds jars in a temp SOURCE_ROOT, runs the tool, checks the mirrored output. */
public final class JarDecompilerTest {
    private JarDecompilerTest() {
    }

    public static void main(String[] args) throws Exception {
        check(JarDecompiler.baseName("a.jar").equals("a") && JarDecompiler.baseName("B.JAR").equals("B")
                && JarDecompiler.baseName(".jar").equals(".jar"), "baseName");
        Path root = Files.createTempDirectory("jar-decompiler-test-");
        Path hybris = root.resolve("hybris");
        check(JarDecompiler.defaultOutputRoot(hybris).equals(root.resolve("hybris_jar").toAbsolutePath().normalize()),
                "default output root is <source>_jar beside the source");

        // Compile a class with an inner class, then pack it.
        Path classes = root.resolve("classes");
        Path src = root.resolve("src/com/example/Hello.java");
        Files.createDirectories(src.getParent());
        Files.writeString(src, "package com.example;\npublic class Hello {\n  public String greet(String n) { return \"Hello \" + n; }\n"
                + "  public static class Inner { public int answer() { return 42; } }\n}\n");
        Files.createDirectories(classes);
        int rc = ToolProvider.getSystemJavaCompiler().run(null, null, null, "-d", classes.toString(), src.toString());
        check(rc == 0, "javac fixture");
        Map<String, byte[]> entries = new java.util.LinkedHashMap<>();
        entries.put("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\n".getBytes(StandardCharsets.UTF_8));
        entries.put("com/example/Hello.class", Files.readAllBytes(classes.resolve("com/example/Hello.class")));
        entries.put("com/example/Hello$Inner.class", Files.readAllBytes(classes.resolve("com/example/Hello$Inner.class")));
        entries.put("config/app.properties", "a=b".getBytes(StandardCharsets.UTF_8));
        entries.put("lib/inner.jar", new byte[] {1, 2, 3});
        jar(hybris.resolve("bin/custom/aextension/lib/a.jar"), entries);
        jar(hybris.resolve("bin/custom/aextension/lib/Upper.JAR"), Map.of("x.txt", "x".getBytes(StandardCharsets.UTF_8)));
        jar(hybris.resolve("bin/custom/bext/evil.jar"), Map.of("../../../escaped.txt", "bad".getBytes(StandardCharsets.UTF_8),
                "ok.txt", "ok".getBytes(StandardCharsets.UTF_8)));
        Files.createDirectories(hybris.resolve("bin/platform/lib"));
        Files.writeString(hybris.resolve("bin/platform/lib/broken.jar"), "not a zip");
        jar(hybris.resolve("bin/custom/aextension/node_modules/skip.jar"), Map.of("y.txt", new byte[] {1}));
        Files.writeString(hybris.resolve("bin/custom/aextension/readme.txt"), "not a jar");

        Path reports = root.resolve("reports");
        List<String> log = new ArrayList<>();

        // 1) Whole source root, default output root, node_modules excluded.
        JarDecompiler.Result r = JarDecompiler.run(new JarDecompiler.Options(hybris, null, List.of(), Set.of("node_modules"),
                true, reports), log::add);
        Path out = root.resolve("hybris_jar");
        check(r.outputRoot().equals(out.toAbsolutePath().normalize()), "default output root used");
        Map<String, String> status = r.jars().stream()
                .collect(Collectors.toMap(JarDecompiler.JarResult::relativePath, JarDecompiler.JarResult::status));
        check(status.keySet().equals(Set.of("bin/custom/aextension/lib/Upper.JAR", "bin/custom/aextension/lib/a.jar",
                "bin/custom/bext/evil.jar", "bin/platform/lib/broken.jar")), "jars found (excluded dir skipped): " + status);
        check("BROKEN_JAR".equals(status.get("bin/platform/lib/broken.jar")), "broken jar");
        check(Files.isRegularFile(out.resolve("bin/custom/aextension/lib/Upper/x.txt")), "upper-case .JAR extension");

        Path a = out.resolve("bin/custom/aextension/lib/a");
        check(Files.isRegularFile(a.resolve("com/example/Hello.class")), "class extracted to mirrored folder");
        check(Files.isRegularFile(a.resolve("config/app.properties")) && Files.isRegularFile(a.resolve("lib/inner.jar")),
                "other files extracted");
        String java = Files.readString(a.resolve("com/example/Hello.java"));
        check(java.contains("class Hello") && java.contains("greet") && java.contains("class Inner") && java.contains("42"),
                "decompiled with inner class: " + java);
        check(!Files.exists(a.resolve("com/example/Hello$Inner.java")), "inner class merged into the outer .java");
        JarDecompiler.JarResult aResult = r.jars().stream().filter(j -> j.relativePath().endsWith("a.jar")).findFirst().orElseThrow();
        check(aResult.classes() == 2 && aResult.decompiled() == 1 && aResult.innerMerged() == 1 && aResult.nestedJars() == 1,
                "a.jar counts: " + aResult);

        check(!Files.exists(out.resolve("escaped.txt")) && !Files.exists(root.resolve("escaped.txt"))
                && !Files.exists(out.resolve("bin/escaped.txt")), "zip slip entry not extracted");
        check(Files.isRegularFile(out.resolve("bin/custom/bext/evil/ok.txt")), "safe entry of the same jar extracted");
        check(r.failures().stream().anyMatch(f -> "UNSAFE_ENTRY".equals(f.kind())), "unsafe entry recorded");
        check(!r.complete(), "not complete with broken/unsafe");
        for (String f : ReportWriter.FILES) check(Files.isRegularFile(r.reportDir().resolve(f)), f + " written");
        String summary = Files.readString(r.reportDir().resolve("summary.csv"), StandardCharsets.UTF_8);
        check(summary.contains("\"jars\",\"4\"") && summary.contains("\"decompiled_java_files\",\"1\""), "summary: " + summary);
        check(Files.readString(r.reportDir().resolve("jars.csv"), StandardCharsets.UTF_8).startsWith("﻿\"jar_relative_path\""),
                "jars.csv BOM + header");

        // 2) Sub path only, explicit output root, extract only.
        Path out2 = root.resolve("out2");
        r = JarDecompiler.run(new JarDecompiler.Options(hybris, out2, List.of("bin/custom/bext", "missing/dir"), Set.of(),
                false, reports), log::add);
        check(r.jars().size() == 1 && r.complete() == false, "sub path: only evil.jar (unsafe entry keeps it incomplete)");
        check(Files.isRegularFile(out2.resolve("bin/custom/bext/evil/ok.txt")), "explicit output root");
        check(r.warnings().stream().anyMatch(w -> w.contains("missing")), "missing sub path warned");
        r = JarDecompiler.run(new JarDecompiler.Options(hybris, root.resolve("out3"), List.of("bin/custom/aextension/lib"),
                Set.of(), false, reports), log::add);
        check(!Files.exists(root.resolve("out3/bin/custom/aextension/lib/a/com/example/Hello.java")), "no decompile when disabled");

        // 3) Output root inside the source root is refused (the source tree is never written).
        try {
            JarDecompiler.run(new JarDecompiler.Options(hybris, hybris.resolve("out"), List.of(), Set.of(), true, reports), log::add);
            check(false, "output inside source must fail");
        } catch (IllegalArgumentException expected) {
            check(expected.getMessage().contains("OUTPUT_ROOT"), "output inside source message");
        }
        System.out.println("PASS: default <source>_jar output, mirrored folders, jar search (excluded dir, links), extraction,"
                + " CFR decompile with inner classes merged, zip slip guard, broken jar, sub paths,"
                + " extract-only mode, CSV reports. Fixtures: " + root);
    }

    private static void jar(Path file, Map<String, byte[]> entries) throws IOException {
        Files.createDirectories(file.getParent());
        try (OutputStream os = Files.newOutputStream(file); ZipOutputStream zip = new ZipOutputStream(os)) {
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(e.getKey()));
                zip.write(e.getValue());
                zip.closeEntry();
            }
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
