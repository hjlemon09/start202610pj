package com.tools.antbuild;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/** Plain-Java test (no JUnit): writes a small Ant build (made up for the test) and checks the reports. */
public final class AntBuildAnalyzerTest {
    private AntBuildAnalyzerTest() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("ant-build-test");
        Path src = root.resolve("src");
        write(src, "platform/build.xml", """
                <?xml version="1.0"?>
                <!-- <beans> in a comment does not hide the project -->
                <project name="platform" default="all" basedir=".">
                    <import file="resources/ant/macros.xml"/>
                    <property name="ext.shop.webmodule.available" value="true"/>
                    <target name="all" depends="build" description="build everything"/>
                    <target name="build" depends="init">
                        <for list="shop,core" param="ext">
                            <sequential>
                                <compile_ext extname="@{ext}"/><callback extname="@{ext}" target="before_build"/>
                            </sequential>
                        </for>
                        <antcall target="${dynamic.target}"/>
                        <callback extname="shop" target="before_build"/>
                        <mytask dir="x"/>
                    </target>
                    <target name="init">
                        <condition property="is.windows">
                            <os family="windows"/>
                        </condition>
                        <echo>init done</echo>
                    </target>
                </project>
                """);
        write(src, "platform/resources/ant/macros.xml", """
                <project name="macros">
                    <taskdef name="mytask" classname="example.MyTask"/>
                    <macrodef name="compile_ext">
                        <attribute name="extname"/>
                        <sequential>
                            <if>
                                <isset property="ext.@{extname}.webmodule.available"/>
                                <then>
                                    <copy_commonweb extname="@{extname}"/>
                                </then>
                                <else>
                                    <echo message="no web module"/>
                                </else>
                            </if>
                        </sequential>
                    </macrodef>
                    <macrodef name="copy_commonweb">
                        <attribute name="extname"/>
                        <attribute name="dest" default="web/commonwebsrc"/>
                        <sequential>
                            <copy todir="${ext.@{extname}.path}/@{dest}">
                                <fileset dir="${common.path}/commonweb/src"/>
                            </copy>
                        </sequential>
                    </macrodef>
                </project>
                """);
        write(src, "custom/shop/buildcallbacks.xml", """
                <project name="shop_buildcallbacks">
                    <macrodef name="shop_before_build">
                        <sequential><echo>shop callback</echo></sequential>
                    </macrodef>
                </project>
                """);
        write(src, "custom/core/buildcallbacks.xml", """
                <project name="core_buildcallbacks">
                    <macrodef name="core_before_build">
                        <sequential><echo>core callback</echo></sequential>
                    </macrodef>
                    <macrodef name="core_after_clean">
                        <sequential><echo>never called from the scanned xml</echo></sequential>
                    </macrodef>
                </project>
                """);
        write(src, "custom/shop/external-dependencies.xml", """
                <project xmlns="http://maven.apache.org/POM/4.0.0"><modelVersion>4.0.0</modelVersion></project>
                """);
        write(src, "custom/shop/resources/shop-spring.xml", "<beans><bean id=\"a\"/></beans>");
        write(src, "custom/shop/broken.xml", "<project name=\"broken\"><target name=\"x\"></project>");
        write(src, "node_modules/pkg/build.xml", "<project name=\"skipped\"><target name=\"all\"/></project>");

        AntBuildAnalyzer.Result r = AntBuildAnalyzer.run(new AntBuildAnalyzer.Options(List.of(src),
                List.of("commonweb", "nothing-matches"), List.of("all", "missing"), Set.of(".git", "node_modules"), 20, 40,
                root.resolve("reports")), s -> { });

        check(r.scannedXml() == 7, "xml read: " + r.scannedXml());
        check(r.antFiles() == 4, "ant files: " + r.antFiles());
        check(r.targets() == 3 && r.macros() == 5, "defs: " + r.targets() + " targets, " + r.macros() + " macros");
        check(r.hitsByKeyword().get("commonweb") == 4 && r.hitsByKeyword().get("nothing-matches") == 0,
                "hits: " + r.hitsByKeyword());
        check(r.problems() == 2 && !r.complete(), "problems (broken.xml, missing start): " + r.problems());

        Path dir = r.reportDir();
        String problems = read(dir.resolve("problems.csv"));
        check(problems.contains("\"custom/shop/broken.xml\",\"PARSE_ERROR\"")
                && problems.contains("\"START_TARGET_NOT_FOUND\",\"missing\""), "problems.csv:\n" + problems);

        String hits = read(dir.resolve("hits.csv"));
        check(hits.startsWith("﻿\"keyword\",\"file\",\"line\",\"element\""), "hits header");
        check(hits.contains("\"commonweb\",\"platform/resources/ant/macros.xml\"") && hits.contains("\"attribute dir\"")
                && hits.contains("\"macrodef\",\"copy_commonweb\""), "hits rows:\n" + hits);
        check(hits.contains("all > build > compile_ext() > copy_commonweb()"), "reached_from:\n" + hits);

        String calls = read(dir.resolve("calls.csv"));
        check(calls.contains("\"macrodef\",\"compile_ext\",\"platform/resources/ant/macros.xml\",\"9\",\"macro\","
                + "\"copy_commonweb\",\"yes\"") && calls.contains("IF isset(property=ext.@{extname}.webmodule.available)"),
                "macro call with condition:\n" + calls);
        check(calls.contains("\"antcall\",\"${dynamic.target}\",\"dynamic\""), "dynamic antcall");
        check(calls.contains("\"callback\",\"before_build\",\"yes\",\"macrodef shop_before_build (custom/shop/buildcallbacks.xml:2)\""),
                "callback with a literal extname resolves to that extension's callback macro:\n" + calls);
        check(calls.contains("\"callback\",\"before_build\",\"yes\",\"macrodef core_before_build (custom/core/buildcallbacks.xml:2); "
                + "macrodef shop_before_build (custom/shop/buildcallbacks.xml:2)\""),
                "callback with extname=@{ext} resolves to every *_before_build:\n" + calls);
        check(calls.contains("\"task\",\"mytask\",\"yes\""), "custom task");
        check(calls.contains("FOR EACH(list=shop,core, param=ext)"), "loop condition");

        String defs = read(dir.resolve("definitions.csv"));
        check(defs.contains("\"macrodef\",\"copy_commonweb\",\"platform/resources/ant/macros.xml\"")
                && defs.contains("extname, dest=\"\"web/commonwebsrc\"\"") && defs.contains("\"example.MyTask\""),
                "definitions:\n" + defs);

        String props = read(dir.resolve("properties.csv"));
        check(props.contains("\"is.windows\",\"condition\",\"WHEN os(family=windows)\"")
                && props.contains("\"ext.shop.webmodule.available\",\"property\",\"true\""), "properties:\n" + props);

        String trace = read(dir.resolve("trace.md"));
        check(trace.contains("## 키워드 `commonweb`: 일치 4곳, 정의 2개") && trace.contains("- all > build > compile_ext() > copy_commonweb()")
                && trace.contains("17 >> MACRO copy_commonweb(extname, dest=\"web/commonwebsrc\")")
                && trace.contains("22 >>     fileset dir=\"${common.path}/commonweb/src\"")
                && trace.contains(" 9 >>     CALL MACRO copy_commonweb extname=\"@{extname}\"")
                && trace.contains("- all > build > compile_ext()\n"), "trace.md:\n" + trace);
        String trace2 = trace.substring(trace.indexOf("#2."));
        check(trace2.contains("17 >> MACRO") && !trace2.contains("19 >>"), "param hit marks the macro header:\n" + trace2);

        String tree = read(dir.resolve("calltree-all.txt"));
        check(tree.contains("TARGET all  [platform/build.xml:6]") && tree.contains("  depends -> TARGET build")
                && tree.contains("    depends -> TARGET init"), "tree depends:\n" + tree);
        check(tree.contains("macro -> MACRO copy_commonweb  [platform/resources/ant/macros.xml:17]   when: IF isset(property=ext.@{extname}.webmodule.available)"),
                "tree macro with condition:\n" + tree);
        check(tree.contains("antcall -> ${dynamic.target}   (dynamic name") && tree.contains("callback -> MACRO shop_before_build")
                && tree.contains("callback -> *_before_build   (2 targets: core_before_build, shop_before_build)")
                && tree.contains("task -> mytask   (custom task: java class example.MyTask)"), "tree other calls:\n" + tree);
        check(read(dir.resolve("calltree-missing.txt")).contains("was not found"), "missing start target");

        String map = read(dir.resolve("build-map.html"));
        check(map.startsWith("<!DOCTYPE html>") && map.contains("\"n\":\"copy_commonweb\"") && map.contains("\"n\":\"all\"")
                && map.contains("\"c\":\"IF isset(property=ext.@{extname}.webmodule.available)\"")
                && map.contains("\"def\":\"all\"") && map.indexOf("</script>") > map.indexOf("id=\"data\"")
                && !map.substring(map.indexOf("id=\"data\""), map.indexOf("</script>")).contains("<"),
                "build-map.html data");
        check(map.contains("\"n\":\"core_after_clean\"") && map.contains("\"cb\":\"after_clean\"")
                && map.contains("\"n\":\"all\"") && !map.contains("\"cb\":\"\""), "build-map.html callback stage");

        String outline = read(dir.resolve("outline/platform/build.xml.txt"));
        check(outline.contains("IMPORT file=\"resources/ant/macros.xml\"") && outline.contains("PROPERTY ext.shop.webmodule.available = \"true\"")
                && outline.contains("SET is.windows = true WHEN os(family=windows)") && outline.contains("ECHO init done")
                && outline.contains("CALL MACRO compile_ext extname=\"@{ext}\"")
                && outline.contains("CALL CALLBACK shop_before_build   # macro (or target) <extname>_before_build") && outline.contains("FOR EACH (for) list=\"shop,core\""),
                "outline:\n" + outline);
        String macros = read(dir.resolve("outline/platform/resources/ant/macros.xml.txt"));
        check(macros.contains("IF isset(property=ext.@{extname}.webmodule.available)") && macros.contains("ELSE")
                && macros.contains("TASKDEF mytask -> java class example.MyTask"), "macros outline:\n" + macros);
        check(!Files.exists(dir.resolve("outline/node_modules")) && read(dir.resolve("files.csv")).split("\r\n").length == 5,
                "excluded folder and non-Ant files are not reported");
        System.out.println("OK: all checks passed (" + dir + ")");
    }

    private static void write(Path base, String rel, String text) throws Exception {
        Path p = base.resolve(rel);
        Files.createDirectories(p.getParent());
        Files.writeString(p, text, StandardCharsets.UTF_8);
    }

    private static String read(Path p) throws Exception {
        return Files.readString(p, StandardCharsets.UTF_8);
    }

    private static void check(boolean ok, String message) {
        if (!ok) {
            System.err.println("FAILED: " + message);
            System.exit(1);
        }
    }
}
