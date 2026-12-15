package com.javatool.search;

import org.benf.cfr.reader.api.*;
import org.benf.cfr.reader.bytecode.analysis.parse.utils.Pair;
import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Consumer;
import java.util.regex.*;
import java.util.zip.*;

/** Read-only source / archive code search. Never loads or executes searched classes. */
public final class JarCodeSearch {
    private static final int LIMIT = 32 * 1024 * 1024;
    /**
     * @param decompiled optional jar-decompiler output folder that mirrors {@code root}: the jar {@code root/a/b.jar} is
     *                   searched in {@code decompiled/a/b/} (its .java files and other extracted files) instead of being
     *                   decompiled again. {@code null}: every archive is read and decompiled in memory.
     */
    public record Options(Path root, String keyword, boolean regex, boolean ignoreCase, Charset charset, Path output,
                          Path decompiled) {
        public Options(Path root, String keyword, boolean regex, boolean ignoreCase, Charset charset, Path output) {
            this(root, keyword, regex, ignoreCase, charset, output, null);
        }
    }
    public record Result(Path output, long files, long classes, long matches, long issues) {}
    private final Options options;
    private final Consumer<String> log;
    private final Pattern pattern;
    private long files, classes, matches, issues, skipped, decompiledJars, decompiledJava;
    private Path decompiled;
    private BufferedWriter hits, errors;
    private Path output;

    public JarCodeSearch(Options options, Consumer<String> log) {
        this.options = options;
        this.log = log;
        if (options.keyword().isBlank()) throw new IllegalArgumentException("Keyword must not be blank");
        String expression = options.regex() ? options.keyword() : Arrays.stream(options.keyword().strip().split("\\s+"))
                .map(Pattern::quote).reduce((a,b) -> a + "\\s+" + b).orElseThrow();
        pattern = Pattern.compile(expression, options.ignoreCase() ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0);
    }

    public Result run() throws IOException {
        Path root = options.root().toRealPath();
        if (!Files.isDirectory(root)) throw new IOException("Not a directory: " + root);
        output = options.output().toAbsolutePath().normalize();
        if (root.startsWith(output)) throw new IOException("Output must not contain the search root");
        if (options.decompiled() != null) {
            if (!Files.isDirectory(options.decompiled())) throw new IOException("Decompiled folder not found: " + options.decompiled());
            decompiled = options.decompiled().toRealPath();
        }
        Files.createDirectories(output);
        try (BufferedWriter h = csv(output.resolve("matches.csv")); BufferedWriter e = csv(output.resolve("issues.csv"))) {
            hits = h; errors = e;
            row(hits, "kind", "file_or_jar", "entry", "line", "matched_text", "context", "decompiled_file");
            row(errors, "file_or_jar", "entry", "status", "detail");
            log.accept("Searching: " + root);
            if (decompiled != null) log.accept("Decompiled folder: " + decompiled);
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    if (Thread.currentThread().isInterrupted()) return FileVisitResult.TERMINATE;
                    String name = dir.getFileName() == null ? "" : dir.getFileName().toString();
                    Path normalized = dir.toAbsolutePath().normalize();
                    return normalized.startsWith(output) || name.equals(".git") || (decompiled != null && normalized.startsWith(decompiled))
                            ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    if (Thread.currentThread().isInterrupted()) return FileVisitResult.TERMINATE;
                    if (!attrs.isRegularFile()) return FileVisitResult.CONTINUE;
                    files++;
                    String name = file.toString().toLowerCase(Locale.ROOT);
                    try {
                        if (name.endsWith(".jar") && decompiled != null) decompiledJar(root, file);
                        else if (name.endsWith(".jar") || name.endsWith(".zip") || name.endsWith(".war") || name.endsWith(".ear")) archive(file);
                        else if (name.endsWith(".class")) decompile(file, "", null, file);
                        else try (InputStream in = Files.newInputStream(file)) { text(file, "", in, options.charset(), "TEXT", null); }
                    } catch (Exception ex) { issue(file, "", "READ_ERROR", ex.toString()); }
                    if (files % 100 == 0) log.accept("Files: " + files + ", classes: " + classes + ", matches: " + matches);
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult visitFileFailed(Path file, IOException ex) throws IOException {
                    issue(file, "", "ACCESS_ERROR", ex.toString());
                    return FileVisitResult.CONTINUE;
                }
            });
            if (Thread.currentThread().isInterrupted()) issue(root, "", "CANCELLED", "Search was interrupted; results are partial");
        }
        String summary = "Files: " + files + "\nClasses attempted: " + classes + "\nMatches: " + matches
                + (decompiled == null ? "" : "\nJars searched in decompiled folder: " + decompiledJars
                        + "\nDecompiled .java files searched: " + decompiledJava)
                + "\nIssues / skips: " + issues + "\nBinary / undecodable files skipped: " + skipped
                + "\nOutput: " + output + "\nClass line numbers refer to decompiled code, not original source.\n"
                + (decompiled == null ? "" : "DECOMPILED_JAVA line numbers are those of the .java file in decompiled_file.\n");
        Files.writeString(output.resolve("summary.txt"), summary, StandardCharsets.UTF_8);
        log.accept(summary);
        return new Result(output, files, classes, matches, issues);
    }

    private void archive(Path file) throws IOException {
        log.accept("Archive: " + file);
        try (ZipFile zip = new ZipFile(file.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements() && !Thread.currentThread().isInterrupted()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) continue;
                String lower = entry.getName().toLowerCase(Locale.ROOT);
                try {
                    if (lower.endsWith(".class")) decompile(file, entry.getName(), zip, null);
                    else if (lower.endsWith(".jar") || lower.endsWith(".zip") || lower.endsWith(".war") || lower.endsWith(".ear"))
                        issue(file, entry.getName(), "NESTED_ARCHIVE_SKIPPED", "Nested archives are not traversed; unpack explicitly and search that folder");
                    else try (InputStream in = zip.getInputStream(entry)) { text(file, entry.getName(), in, options.charset(), "ARCHIVE_TEXT", null); }
                } catch (Exception ex) { issue(file, entry.getName(), "ENTRY_ERROR", ex.toString()); }
            }
        }
    }

    /**
     * Searches the jar-decompiler output of {@code jar}: {@code decompiled} + the jar's folder relative to the root + the
     * jar name without ".jar". .java files are searched as written there; a .class is decompiled in memory only when no
     * .java covers it (no .java of its own and, for an inner class, none of its outer class). Missing folder: the jar
     * itself is searched.
     */
    private void decompiledJar(Path root, Path jar) throws IOException {
        String jarName = jar.getFileName().toString();
        Path folder = decompiled.resolve(root.relativize(jar.getParent()).toString())
                .resolve(jarName.substring(0, jarName.length() - ".jar".length()));
        if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) {
            issue(jar, "", "DECOMPILED_FOLDER_MISSING", "Not found: " + folder + "; the jar itself was searched");
            archive(jar);
            return;
        }
        log.accept("Decompiled jar: " + jar + " -> " + folder);
        decompiledJars++;
        List<Path> list;
        try (var stream = Files.walk(folder)) {
            list = stream.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)).sorted().toList();
        }
        for (Path file : list) {
            if (Thread.currentThread().isInterrupted()) return;
            String entry = folder.relativize(file).toString().replace('\\', '/');
            String lower = entry.toLowerCase(Locale.ROOT);
            try {
                if (lower.endsWith(".java")) {
                    decompiledJava++;
                    // jar-decompiler writes .java as UTF-8.
                    try (InputStream in = Files.newInputStream(file)) { text(jar, entry, in, StandardCharsets.UTF_8, "DECOMPILED_JAVA", file); }
                } else if (lower.endsWith(".class")) {
                    if (!coveredByJava(file)) decompile(jar, entry, null, file);
                } else if (lower.endsWith(".jar") || lower.endsWith(".zip") || lower.endsWith(".war") || lower.endsWith(".ear")) {
                    issue(jar, entry, "NESTED_ARCHIVE_SKIPPED", "Nested archives are not traversed; unpack explicitly and search that folder");
                } else try (InputStream in = Files.newInputStream(file)) { text(jar, entry, in, options.charset(), "ARCHIVE_TEXT", file); }
            } catch (Exception ex) { issue(jar, entry, "ENTRY_ERROR", ex.toString()); }
        }
    }

    /** True if X.java (or, for X$Inner.class, the outer X.java that holds it) is next to the class file. */
    private static boolean coveredByJava(Path classFile) {
        String name = classFile.getFileName().toString();
        name = name.substring(0, name.length() - ".class".length());
        if (Files.isRegularFile(classFile.resolveSibling(name + ".java"))) return true;
        int dollar = name.indexOf('$');
        return dollar > 0 && Files.isRegularFile(classFile.resolveSibling(name.substring(0, dollar) + ".java"));
    }

    private byte[] bounded(InputStream in) throws IOException {
        byte[] bytes = in.readNBytes(LIMIT + 1);
        if (bytes.length > LIMIT) throw new IOException("File / entry exceeds 32 MiB limit");
        return bytes;
    }

    /** {@code extracted}: the file in the decompiled folder that was read, or null. */
    private void text(Path file, String entry, InputStream in, Charset charset, String kind, Path extracted) throws IOException {
        byte[] bytes = bounded(in);
        Charset encoding = charset;
        int offset = 0;
        if (bytes.length >= 2 && bytes[0] == (byte)0xff && bytes[1] == (byte)0xfe) { encoding = StandardCharsets.UTF_16LE; offset = 2; }
        else if (bytes.length >= 2 && bytes[0] == (byte)0xfe && bytes[1] == (byte)0xff) { encoding = StandardCharsets.UTF_16BE; offset = 2; }
        else {
            if (bytes.length >= 3 && bytes[0] == (byte)0xef && bytes[1] == (byte)0xbb && bytes[2] == (byte)0xbf) { encoding = StandardCharsets.UTF_8; offset = 3; }
            for (byte b : bytes) if (b == 0) { skipped++; issue(file, entry, "BINARY_SKIPPED", "Contains NUL bytes; no text search"); return; }
        }
        try {
            String value = encoding.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes, offset, bytes.length - offset)).toString();
            if (kind.equals("DECOMPILED_JAVA") && (value.contains("/* Could not decompile") || value.contains("Decompilation failed")))
                issue(file, entry, "PARTIAL_DECOMPILATION", "Some method bodies could not be reconstructed: " + extracted);
            search(kind, file, entry, value, extracted);
        } catch (CharacterCodingException ex) {
            skipped++; issue(file, entry, "ENCODING_SKIPPED", "Cannot decode as " + encoding + "; use --charset for legacy text");
        }
    }

    /** {@code source}: the class file on disk, or null when it is read from {@code zip}. */
    private void decompile(Path file, String entry, ZipFile zip, Path source) throws IOException {
        classes++;
        if (classes % 100 == 0) log.accept("Classes attempted: " + classes + ", matches: " + matches + " (" + file + ")");
        StringBuilder java = new StringBuilder();
        List<String> failures = new ArrayList<>();
        OutputSinkFactory sink = new OutputSinkFactory() {
            public List<SinkClass> getSupportedSinks(SinkType type, Collection<SinkClass> available) { return List.of(SinkClass.STRING); }
            public <T> Sink<T> getSink(SinkType type, SinkClass clazz) {
                return value -> {
                    if (type == SinkType.JAVA) java.append(value).append('\n');
                    else if (type == SinkType.EXCEPTION) failures.add(String.valueOf(value));
                };
            }
        };
        CfrDriver.Builder builder = new CfrDriver.Builder().withOutputSink(sink)
                .withOptions(Map.of("silent", "true", "decompileinnerclasses", "false", "showversion", "false"));
        String target = source != null ? source.toString() : entry;
        if (zip != null) builder.withClassFileSource(new ClassFileSource() {
            public void informAnalysisRelativePathDetail(String use, String actual) {}
            public Collection<String> addJar(String path) { return List.of(); }
            public String getPossiblyRenamedPath(String path) { return path; }
            public Pair<byte[],String> getClassFileContent(String path) throws IOException {
                ZipEntry found = zip.getEntry(path);
                if (found == null) throw new FileNotFoundException(path);
                try (InputStream in = zip.getInputStream(found)) { return Pair.make(bounded(in), path); }
            }
        });
        else if (Files.size(source) > LIMIT) { issue(file, entry, "CLASS_TOO_LARGE", "Exceeds 32 MiB"); return; }
        try { builder.build().analyse(List.of(target)); }
        catch (RuntimeException ex) { failures.add(ex.toString()); }
        for (String failure : failures) issue(file, entry, "DECOMPILE_ERROR", failure);
        if (java.isEmpty()) {
            if (failures.isEmpty()) issue(file, entry, "NO_DECOMPILED_OUTPUT", "No Java output; class was not searched");
            return;
        }
        if (java.indexOf("/* Could not decompile") >= 0 || java.indexOf("Decompilation failed") >= 0)
            issue(file, entry, "PARTIAL_DECOMPILATION", "Some method bodies could not be reconstructed");
        search("DECOMPILED_CLASS", file, entry, java.toString(), source == null || source.equals(file) ? null : source);
    }

    private void search(String kind, Path file, String entry, String text, Path extracted) throws IOException {
        Matcher matcher = pattern.matcher(text);
        int cursor = 0, line = 1;
        while (matcher.find()) {
            while (cursor < matcher.start()) if (text.charAt(cursor++) == '\n') line++;
            int from = text.lastIndexOf('\n', Math.max(0, matcher.start() - 1)) + 1;
            int to = text.indexOf('\n', matcher.end());
            if (to < 0) to = text.length();
            String context = text.substring(from, Math.min(to, from + 4000)).strip();
            row(hits, kind, file.toAbsolutePath().toString(), entry, Integer.toString(line), matcher.group(), context,
                    extracted == null ? "" : extracted.toAbsolutePath().toString());
            matches++;
            if (matches <= 100) log.accept(file + (entry.isEmpty() ? "" : "!/" + entry) + ":" + line + "  " + context);
        }
    }

    private void issue(Path file, String entry, String status, String detail) throws IOException {
        row(errors, file.toString(), entry, status, detail);
        issues++;
    }
    private static BufferedWriter csv(Path path) throws IOException {
        BufferedWriter writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        writer.write('\ufeff'); return writer;
    }
    private static void row(BufferedWriter writer, String... cells) throws IOException {
        for (int i=0; i<cells.length; i++) {
            if (i>0) writer.write(',');
            String cell = cells[i];
            // Prevent spreadsheet formula evaluation of searched text.
            if (!cell.isEmpty() && "=+-@\t\r".indexOf(cell.charAt(0)) >= 0) cell = "'" + cell;
            writer.write('"'); writer.write(cell.replace("\"", "\"\"")); writer.write('"');
        }
        writer.newLine();
    }
    public static Path newOutput() {
        return Path.of("reports", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + "_" + UUID.randomUUID().toString().substring(0,8));
    }
}
