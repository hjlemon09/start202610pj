package com.javatool.search;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.io.*;
import java.util.zip.*;
import javax.tools.ToolProvider;

public final class SearchTest {
    public static void main(String[] args) throws Exception {
        Path base = Files.createTempDirectory("jar-search-test-");
        Path input = Files.createDirectories(base.resolve("input"));
        Path source = Files.createDirectories(base.resolve("source"));
        Path classes = Files.createDirectories(base.resolve("classes"));
        Path fixture = source.resolve("Caller.java");
        Files.writeString(fixture, """
                package demo;
                class PlatformInPlaceClassLoader { PlatformInPlaceClassLoader(String value) {} }
                public class Caller {
                    public Object create() { return new PlatformInPlaceClassLoader(""); }
                    public Object anonymous() { return new PlatformInPlaceClassLoader("") {}; }
                }
                """);
        int compiled = ToolProvider.getSystemJavaCompiler().run(null,null,null,"--release","21","-d",classes.toString(),fixture.toString());
        require(compiled==0,"compile fixture");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(input.resolve("fixture.jar")));
             var paths = Files.walk(classes)) {
            for (Path file : paths.filter(Files::isRegularFile).toList()) {
                out.putNextEntry(new ZipEntry(classes.relativize(file).toString().replace('\\','/')));
                Files.copy(file,out); out.closeEntry();
            }
            out.putNextEntry(new ZipEntry("config/test.xml"));
            out.write("new PlatformInPlaceClassLoader".getBytes(StandardCharsets.UTF_8)); out.closeEntry();
            out.putNextEntry(new ZipEntry("lib/nested.jar")); out.write(new byte[]{1,2}); out.closeEntry();
            out.putNextEntry(new ZipEntry("broken.class")); out.write(new byte[]{1,2,3}); out.closeEntry();
        }
        Files.copy(classes.resolve("demo/Caller.class"),input.resolve("Caller.class"));
        Files.writeString(input.resolve("sample.java"), "new\n    PlatformInPlaceClassLoader(\"\");\n한글");
        Files.writeString(input.resolve("utf16.txt"), "\ufeffnew PlatformInPlaceClassLoader", StandardCharsets.UTF_16LE);
        Files.write(input.resolve("binary.bin"),new byte[]{0,1,2});
        Files.writeString(input.resolve("damaged.jar"),"not a jar");
        Path output=base.resolve("output");
        var result = new JarCodeSearch(new JarCodeSearch.Options(input,"new PlatformInPlaceClassLoader",false,false,StandardCharsets.UTF_8,output),System.out::println).run();
        String hits=Files.readString(output.resolve("matches.csv"));
        String issues=Files.readString(output.resolve("issues.csv"));
        require(hits.contains("DECOMPILED_CLASS") && hits.contains("demo/Caller.class"),"JAR constructor call found");
        require(hits.contains("new PlatformInPlaceClassLoader(this,"),"anonymous constructor is searchable");
        require(hits.contains("sample.java") && hits.contains("ARCHIVE_TEXT") && hits.contains("utf16.txt"),"text, archive text, UTF16, flexible whitespace");
        require(issues.contains("NESTED_ARCHIVE_SKIPPED") && issues.contains("BINARY_SKIPPED") && issues.contains("damaged.jar") && issues.contains("broken.class"),"failures and skips recorded");
        require(result.classes() >= 4 && result.matches() >= 5,"expected coverage");
        Path regexOutput=base.resolve("regex");
        var regex = new JarCodeSearch(new JarCodeSearch.Options(input,"NEW\\s+PlatformInPlaceClassLoader",true,true,StandardCharsets.UTF_8,regexOutput),v -> {}).run();
        require(regex.matches() == result.matches(),"regex ignore case");
        boolean invalid=false;
        try { new JarCodeSearch(new JarCodeSearch.Options(input,"[",true,false,StandardCharsets.UTF_8,base.resolve("invalid")),v -> {}); }
        catch (IllegalArgumentException ex) { invalid=true; }
        require(invalid,"invalid regex rejected");
        decompiledFolder(base, input, classes);
        System.out.println("PASS: " + base);
    }

    /**
     * With a jar-decompiler output folder: input/fixture.jar is searched in decompiled/fixture/, input/sub/inner.jar in
     * decompiled/sub/inner/. A .class covered by a .java is not decompiled again; one without is. damaged.jar has no
     * folder, so the jar itself is read.
     */
    private static void decompiledFolder(Path base, Path input, Path classes) throws Exception {
        Files.createDirectories(input.resolve("sub"));
        Files.copy(input.resolve("fixture.jar"), input.resolve("sub/inner.jar"));
        Path decompiled = base.resolve("decompiled");
        for (Path folder : new Path[] {decompiled.resolve("fixture"), decompiled.resolve("sub/inner")}) {
            try (var paths = Files.walk(classes)) {
                for (Path file : paths.filter(Files::isRegularFile).toList()) {
                    Path to = folder.resolve(classes.relativize(file).toString());
                    Files.createDirectories(to.getParent());
                    Files.copy(file, to);
                }
            }
            // Only Caller has a .java (it also holds Caller$1); PlatformInPlaceClassLoader.class has none.
            Files.writeString(folder.resolve("demo/Caller.java"), "package demo;\n\nreturn new PlatformInPlaceClassLoader(\"\");\n");
            Files.createDirectories(folder.resolve("config"));
            Files.writeString(folder.resolve("config/test.xml"), "new PlatformInPlaceClassLoader");
            Files.createDirectories(folder.resolve("lib"));
            Files.write(folder.resolve("lib/nested.jar"), new byte[]{1,2});
        }
        Path output = base.resolve("decompiled-output");
        var result = new JarCodeSearch(new JarCodeSearch.Options(input, "new PlatformInPlaceClassLoader", false, false,
                StandardCharsets.UTF_8, output, decompiled), System.out::println).run();
        String hits = Files.readString(output.resolve("matches.csv"));
        String issues = Files.readString(output.resolve("issues.csv"));
        String summary = Files.readString(output.resolve("summary.txt"));
        String fixture = input.toRealPath().resolve("fixture.jar").toString(), inner = input.toRealPath().resolve("sub/inner.jar").toString();
        require(hits.contains("\"DECOMPILED_JAVA\",\"" + fixture + "\",\"demo/Caller.java\",\"3\"")
                && hits.contains("\"DECOMPILED_JAVA\",\"" + inner + "\",\"demo/Caller.java\",\"3\""), "decompiled .java searched with its line number");
        require(hits.contains(decompiled.toRealPath().resolve("sub/inner/demo/Caller.java").toString()), "decompiled_file column");
        require(hits.contains("\"ARCHIVE_TEXT\",\"" + fixture + "\",\"config/test.xml\""), "extracted text searched");
        require(!hits.contains(fixture + "\",\"demo/Caller.class") && !hits.contains(fixture + "\",\"demo/Caller$1.class"),
                "classes covered by Caller.java are not decompiled again");
        require(issues.contains("DECOMPILED_FOLDER_MISSING") && issues.contains("damaged.jar") && issues.contains(inner + "\",\"lib/nested.jar\",\"NESTED_ARCHIVE_SKIPPED"),
                "missing folder falls back to the jar; nested jar recorded");
        // Caller.class at the root + PlatformInPlaceClassLoader.class in each folder (no .java covers it).
        require(result.classes() == 3, "classes decompiled in memory: " + result.classes());
        require(summary.contains("Jars searched in decompiled folder: 2") && summary.contains("Decompiled .java files searched: 2"), summary);
        boolean missing = false;
        try { new JarCodeSearch(new JarCodeSearch.Options(input, "x", false, false, StandardCharsets.UTF_8, base.resolve("bad"), base.resolve("nope")), v -> {}).run(); }
        catch (java.io.IOException ex) { missing = true; }
        require(missing, "missing decompiled folder rejected");
    }
    private static void require(boolean value,String message) { if(!value) throw new AssertionError(message); }
}
