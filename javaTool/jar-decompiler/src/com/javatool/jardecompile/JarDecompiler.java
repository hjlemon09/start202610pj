package com.javatool.jardecompile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

import org.benf.cfr.reader.api.CfrDriver;
import org.benf.cfr.reader.api.OutputSinkFactory;

/**
 * Finds every *.jar under a source root, extracts each one into the same relative folder under an output root
 * (C:/hybris/bin/custom/x/a.jar -&gt; C:/output/bin/custom/x/a/), then decompiles the extracted .class files into .java
 * files next to them with CFR. The source root is read only; links and junctions are not followed.
 */
public final class JarDecompiler {
    /** Suffix of the default output root: C:/hybris -&gt; C:/hybris_jar. */
    public static final String DEFAULT_OUTPUT_SUFFIX = "_jar";

    /**
     * @param sourceRoot     folder searched for *.jar
     * @param outputRoot     folder that mirrors the source tree; null = sibling "&lt;source name&gt;_jar"
     * @param targetSubPaths sub folders of sourceRoot to search (relative); empty = the whole sourceRoot
     * @param excludedDirs   directory names (case-insensitive) not to descend into
     * @param decompile      false: extract only
     * @param reportRoot     parent folder of the per-run report folder
     */
    public record Options(Path sourceRoot, Path outputRoot, List<String> targetSubPaths, Set<String> excludedDirs,
            boolean decompile, Path reportRoot) {
    }

    /** One jar. status: DONE, OUTPUT_CONFLICT, BROKEN_JAR, ERROR. */
    public record JarResult(Path jar, String relativePath, Path outputDir, String status, String detail, int entries,
            int files, long bytes, int nestedJars, int classes, int decompiled, int innerMerged, int partial,
            int failed) {
    }

    /** kind: UNSAFE_ENTRY, EXTRACT_ERROR, DECOMPILE_ERROR, NO_DECOMPILED_OUTPUT, PARTIAL_DECOMPILATION, SEARCH_ERROR. */
    public record Failure(Path jar, String entry, String kind, String message) {
    }

    public record Result(Path reportDir, Options options, Path sourceRoot, Path outputRoot, List<JarResult> jars,
            List<Failure> failures, List<String> warnings, long elapsedMillis) {
        public long sum(java.util.function.ToLongFunction<JarResult> f) {
            return jars.stream().mapToLong(f).sum();
        }

        public long doneJars() {
            return jars.stream().filter(j -> "DONE".equals(j.status())).count();
        }

        /** Every jar extracted and nothing failed (partly decompiled classes do not count as failures). */
        public boolean complete() {
            return doneJars() == jars.size()
                    && failures.stream().allMatch(f -> "PARTIAL_DECOMPILATION".equals(f.kind()));
        }
    }

    private static final String[] PARTIAL_MARKERS = {"/* Could not decompile", "Decompilation failed",
            "This method has failed to decompile"};

    private JarDecompiler() {
    }

    /** C:/hybris -&gt; C:/hybris_jar. */
    public static Path defaultOutputRoot(Path sourceRoot) {
        Path source = sourceRoot.toAbsolutePath().normalize();
        if (source.getParent() == null || source.getFileName() == null)
            throw new IllegalArgumentException("Cannot make a default output root beside " + source
                    + "; set OUTPUT_ROOT");
        return source.resolveSibling(source.getFileName() + DEFAULT_OUTPUT_SUFFIX);
    }

    public static Result run(Options options, Consumer<String> log) throws IOException {
        long start = System.currentTimeMillis();
        if (options.sourceRoot() == null) throw new IllegalArgumentException("SOURCE_ROOT is required");
        Path source = options.sourceRoot().toAbsolutePath().normalize();
        if (!Files.isDirectory(source)) throw new IOException("SOURCE_ROOT is not a folder: " + source);
        Path output = (options.outputRoot() == null ? defaultOutputRoot(source) : options.outputRoot())
                .toAbsolutePath().normalize();
        if (output.startsWith(source))
            throw new IllegalArgumentException("OUTPUT_ROOT must not be SOURCE_ROOT or inside it: " + output);
        if (source.startsWith(output))
            throw new IllegalArgumentException("SOURCE_ROOT must not be inside OUTPUT_ROOT: " + source);

        List<String> warnings = new ArrayList<>();
        Set<String> excluded = new TreeSet<>();
        for (String d : options.excludedDirs()) if (d != null && !d.isBlank()) excluded.add(d.trim().toLowerCase(Locale.ROOT));
        List<Failure> failures = new ArrayList<>();
        List<Path> jars = findJars(source, options.targetSubPaths(), excluded, warnings, failures);
        log.accept("[info] jars found: " + jars.size() + " under " + source);

        List<JarResult> results = new ArrayList<>();
        Map<Path, Path> claimed = new HashMap<>();
        int index = 0;
        for (Path jar : jars) {
            index++;
            String rel = source.relativize(jar).toString().replace('\\', '/');
            Path outDir = outputDir(output, source.relativize(jar));
            log.accept("[" + index + "/" + jars.size() + "] " + rel);
            // Windows paths are case-insensitive: a.jar and a.JAR would share one folder.
            Path key = Path.of(outDir.toString().toLowerCase(Locale.ROOT));
            Path owner = claimed.putIfAbsent(key, jar);
            if (owner != null) {
                results.add(new JarResult(jar, rel, outDir, "OUTPUT_CONFLICT", "same output folder as "
                        + source.relativize(owner).toString().replace('\\', '/'), 0, 0, 0, 0, 0, 0, 0, 0, 0));
                continue;
            }
            String detail = Files.isDirectory(jar.resolveSibling(baseName(jar.getFileName().toString())))
                    ? "a source folder with the same name exists; its mirrored jars share this output folder" : "";
            results.add(processJar(jar, rel, outDir, detail, options.decompile(), failures));
        }
        Path reportDir = ReportWriter.createDirectory(options.reportRoot());
        Result result = new Result(reportDir, options, source, output, results, failures, warnings,
                System.currentTimeMillis() - start);
        ReportWriter.write(reportDir, result);
        return result;
    }

    /** C:/output + bin/custom/x/a.jar -&gt; C:/output/bin/custom/x/a */
    static Path outputDir(Path outputRoot, Path relativeJar) {
        Path parent = relativeJar.getParent();
        String base = baseName(relativeJar.getFileName().toString());
        return (parent == null ? outputRoot : outputRoot.resolve(parent)).resolve(base).normalize();
    }

    /** a.jar -&gt; a, a.JAR -&gt; a, .jar -&gt; .jar */
    static String baseName(String fileName) {
        return fileName.length() > 4 && fileName.toLowerCase(Locale.ROOT).endsWith(".jar")
                ? fileName.substring(0, fileName.length() - 4) : fileName;
    }

    /** Regular *.jar files (case-insensitive) in path order. Links and excluded directories are not entered. */
    private static List<Path> findJars(Path source, List<String> subPaths, Set<String> excluded, List<String> warnings,
            List<Failure> failures) {
        List<Path> starts = new ArrayList<>();
        for (String sub : subPaths) {
            if (sub == null || sub.isBlank()) continue;
            Path start = source.resolve(sub.trim()).normalize();
            if (!start.startsWith(source)) warnings.add("TARGET_SUB_PATHS entry outside SOURCE_ROOT ignored: " + sub);
            else if (!Files.isDirectory(start, LinkOption.NOFOLLOW_LINKS)) warnings.add("TARGET_SUB_PATHS folder not found: " + start);
            else starts.add(start);
        }
        if (starts.isEmpty() && subPaths.stream().allMatch(s -> s == null || s.isBlank())) starts.add(source);
        Set<Path> found = new LinkedHashSet<>();
        for (Path start : starts) {
            Deque<Path> stack = new ArrayDeque<>();
            stack.push(start);
            while (!stack.isEmpty()) {
                Path dir = stack.pop();
                List<Path> children = new ArrayList<>();
                try (DirectoryStream<Path> s = Files.newDirectoryStream(dir)) {
                    for (Path c : s) children.add(c);
                } catch (IOException | RuntimeException e) {
                    failures.add(new Failure(dir, "", "SEARCH_ERROR", "cannot list directory: " + message(e)));
                    continue;
                }
                children.sort(Comparator.comparing(p -> p.getFileName().toString()));
                List<Path> subdirs = new ArrayList<>();
                for (Path c : children) {
                    BasicFileAttributes a;
                    try {
                        a = Files.readAttributes(c, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                    } catch (IOException | RuntimeException e) {
                        failures.add(new Failure(c, "", "SEARCH_ERROR", "cannot read attributes: " + message(e)));
                        continue;
                    }
                    if (a.isSymbolicLink() || a.isOther()) continue; // links and junctions are not followed
                    if (a.isDirectory()) {
                        if (!excluded.contains(c.getFileName().toString().toLowerCase(Locale.ROOT))) subdirs.add(c);
                    } else if (a.isRegularFile() && c.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
                        found.add(c.toAbsolutePath().normalize());
                    }
                }
                for (int i = subdirs.size() - 1; i >= 0; i--) stack.push(subdirs.get(i));
            }
        }
        List<Path> sorted = new ArrayList<>(found);
        sorted.sort(Comparator.comparing(p -> source.relativize(p).toString().replace('\\', '/')));
        return sorted;
    }

    private static JarResult processJar(Path jar, String rel, Path outDir, String detail, boolean decompile,
            List<Failure> failures) {
        int entries = 0, files = 0, nested = 0;
        long bytes = 0;
        List<Path> classFiles = new ArrayList<>();
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            Files.createDirectories(outDir);
            Enumeration<? extends ZipEntry> all = zip.entries();
            while (all.hasMoreElements()) {
                ZipEntry e = all.nextElement();
                entries++;
                String name = e.getName();
                Path target;
                try {
                    target = outDir.resolve(name).normalize();
                } catch (InvalidPathException ex) {
                    failures.add(new Failure(jar, name, "EXTRACT_ERROR", "invalid file name: " + message(ex)));
                    continue;
                }
                if (!target.startsWith(outDir)) { // zip slip: "../x", absolute paths
                    failures.add(new Failure(jar, name, "UNSAFE_ENTRY", "entry path leaves the output folder; not extracted"));
                    continue;
                }
                if (target.equals(outDir)) continue; // entry for the root folder itself ("./")
                try {
                    if (e.isDirectory()) {
                        Files.createDirectories(target);
                        continue;
                    }
                    Files.createDirectories(target.getParent());
                    try (InputStream in = zip.getInputStream(e)) {
                        bytes += Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                    }
                    files++;
                    String lower = name.toLowerCase(Locale.ROOT);
                    if (lower.endsWith(".jar")) nested++;
                    if (lower.endsWith(".class")) classFiles.add(target);
                } catch (IOException | RuntimeException ex) {
                    failures.add(new Failure(jar, name, "EXTRACT_ERROR", message(ex)));
                }
            }
        } catch (ZipException e) {
            return new JarResult(jar, rel, outDir, "BROKEN_JAR", message(e), entries, files, bytes, nested, 0, 0, 0, 0, 0);
        } catch (IOException | RuntimeException e) {
            return new JarResult(jar, rel, outDir, "ERROR", message(e), entries, files, bytes, nested, 0, 0, 0, 0, 0);
        }

        int decompiled = 0, merged = 0, partial = 0, failed = 0;
        if (decompile) {
            Set<Path> classSet = new HashSet<>(classFiles);
            for (Path cls : classFiles) {
                String fileName = cls.getFileName().toString();
                String base = fileName.substring(0, fileName.length() - ".class".length());
                int dollar = base.indexOf('$');
                // Inner/anonymous classes are written inside the outer class's .java when the outer class exists.
                if (dollar > 0 && classSet.contains(cls.resolveSibling(base.substring(0, dollar) + ".class"))) {
                    merged++;
                    continue;
                }
                String entry = outDir.relativize(cls).toString().replace('\\', '/');
                switch (decompileClass(jar, entry, cls, cls.resolveSibling(base + ".java"), failures)) {
                    case 0 -> decompiled++;
                    case 1 -> {
                        decompiled++;
                        partial++;
                    }
                    default -> failed++;
                }
            }
        }
        return new JarResult(jar, rel, outDir, "DONE", detail, entries, files, bytes, nested, classFiles.size(),
                decompiled, merged, partial, failed);
    }

    /** 0 = decompiled, 1 = decompiled with some parts that could not be reconstructed, 2 = failed. */
    private static int decompileClass(Path jar, String entry, Path cls, Path javaFile, List<Failure> failures) {
        StringBuilder java = new StringBuilder();
        List<String> errors = new ArrayList<>();
        OutputSinkFactory sink = new OutputSinkFactory() {
            @Override
            public List<SinkClass> getSupportedSinks(SinkType type, Collection<SinkClass> available) {
                return List.of(SinkClass.STRING);
            }

            @Override
            public <T> Sink<T> getSink(SinkType type, SinkClass clazz) {
                return value -> {
                    if (type == SinkType.JAVA) java.append(value).append('\n');
                    else if (type == SinkType.EXCEPTION) errors.add(String.valueOf(value));
                };
            }
        };
        try {
            new CfrDriver.Builder().withOutputSink(sink)
                    .withOptions(Map.of("silent", "true", "showversion", "false", "decompileinnerclasses", "true"))
                    .build().analyse(List.of(cls.toString()));
        } catch (RuntimeException | StackOverflowError e) {
            errors.add(e.toString());
        }
        for (String error : errors) failures.add(new Failure(jar, entry, "DECOMPILE_ERROR", error));
        if (java.isEmpty()) {
            if (errors.isEmpty()) failures.add(new Failure(jar, entry, "NO_DECOMPILED_OUTPUT", "CFR produced no Java"));
            return 2;
        }
        try {
            Files.writeString(javaFile, java, StandardCharsets.UTF_8);
        } catch (IOException e) {
            failures.add(new Failure(jar, entry, "DECOMPILE_ERROR", "cannot write " + javaFile + ": " + message(e)));
            return 2;
        }
        for (String marker : PARTIAL_MARKERS) {
            if (java.indexOf(marker) >= 0) {
                failures.add(new Failure(jar, entry, "PARTIAL_DECOMPILATION",
                        "some code could not be reconstructed (see comments in the .java)"));
                return 1;
            }
        }
        return 0;
    }

    private static String message(Throwable e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }
}
