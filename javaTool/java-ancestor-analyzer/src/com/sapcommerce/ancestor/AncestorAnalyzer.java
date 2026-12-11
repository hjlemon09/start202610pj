package com.sapcommerce.ancestor;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * For every .java file of the target extensions, finds its type's topmost ancestor by following {@code extends}.
 * <p>
 * Input is resource-files.csv of extension-resource-analyzer. Every .java file listed there (all extensions, not only
 * the targets) is read and indexed so that a parent declared in another extension is followed too.
 */
public final class AncestorAnalyzer {
    private static final Pattern REPORT_DIR = Pattern.compile("^\\d{8}_\\d{6}_.*");
    static final String RESOURCE_FILES = "resource-files.csv";

    /**
     * @param resourceReport resource-files.csv, one extension-resource-analyzer result folder, or its reports folder
     *                       (the latest result folder is used)
     * @param targets        extensions whose files are reported; empty = every extension in resource-files.csv
     * @param excludedDirs   folder names (case-insensitive) in relative_path whose files are not reported (still indexed)
     * @param jarReport      jar-decompiler's jars.csv, one result folder, or its reports folder (the latest result folder
     *                       is used); null: not used, types outside the sources and the JDK stay EXTERNAL
     */
    public record Options(Path resourceReport, List<String> targets, Set<String> excludedDirs, Path outRoot, Path jarReport) {
        public Options(Path resourceReport, List<String> targets, Set<String> excludedDirs, Path outRoot) {
            this(resourceReport, targets, excludedDirs, outRoot, null);
        }

        public Options {
            targets = List.copyOf(new LinkedHashSet<>(targets.stream().map(String::trim).filter(s -> !s.isEmpty()).toList()));
            Set<String> lower = new LinkedHashSet<>();
            for (String d : excludedDirs) if (!d.isBlank()) lower.add(d.trim().toLowerCase(Locale.ROOT));
            excludedDirs = Collections.unmodifiableSet(lower);
        }
    }

    /**
     * {generated_source, original_extension} of a path relative to its extension folder, by the rule of
     * resource-files.csv: under "web/addonsrc/&lt;ext&gt;/" or "web/commonwebsrc/&lt;ext&gt;/" (copied in by the build from
     * another extension) gives {"TRUE", "&lt;ext&gt;"}; a file directly in those folders {"TRUE", ""}; else {"FALSE", ""}.
     */
    public static String[] generatedColumns(String relativePath) {
        String rel = relativePath == null ? "" : relativePath.replace('\\', '/');
        for (String prefix : new String[] {"web/addonsrc/", "web/commonwebsrc/"}) {
            if (!rel.startsWith(prefix)) continue;
            String rest = rel.substring(prefix.length());
            int slash = rest.indexOf('/');
            return new String[] {"TRUE", slash < 0 ? "" : rest.substring(0, slash)};
        }
        return new String[] {"FALSE", ""};
    }

    /** One .java row of resource-files.csv. */
    public record JavaFile(String extension, String extensionRelativeDir, String relativePath, String filePath) {
        String baseName() {
            String name = relativePath.substring(relativePath.lastIndexOf('/') + 1);
            return name.substring(0, name.length() - ".java".length());
        }
    }

    /**
     * Result for one reported file. {@code status}: OK, NO_TYPE (no class/interface/enum/record, e.g. package-info),
     * READ_ERROR. {@code type}: the file's main type (same name as the file, else its first top-level type).
     */
    public record FileResult(JavaFile file, String status, String detail, String packageName,
            JavaSourceParser.TypeDecl type, List<TypeResolver.Ref> parents, List<TypeResolver.Ref> interfaces,
            TypeResolver.Ancestry ancestry) {
    }

    /** {@code status}: FOUND, NO_JAVA_FILES (extension in the report, no .java) or NOT_IN_REPORT. */
    public record Target(String name, String status, long reportFiles, int javaFiles, int excludedJavaFiles) {
    }

    public record Result(Path reportDir, Path resourceFilesCsv, Map<String, String> sourceSummary, Options options,
            List<Target> targets, List<FileResult> files, int indexedFiles, int indexedTypes, int readErrors,
            Map<String, List<JavaSourceParser.TypeDecl>> duplicates, JarClassIndex jars, Dependencies dependencies,
            List<String> warnings) {
        public long count(String status) {
            return files.stream().filter(f -> f.status().equals(status)).count();
        }

        public boolean complete() {
            return targets.stream().noneMatch(t -> "NOT_IN_REPORT".equals(t.status())) && readErrors == 0
                    && !"false".equals(sourceSummary.get("scan_complete")) && (jars == null || jars.headerErrors().isEmpty());
        }
    }

    private AncestorAnalyzer() {
    }

    public static Result run(Options options, Consumer<String> progress) throws IOException {
        Path csv = resolve(options.resourceReport());
        if (csv == null)
            throw new IOException(RESOURCE_FILES + " not found for " + options.resourceReport().toAbsolutePath().normalize()
                    + " (run extension-resource-analyzer first)");
        List<String> warnings = new ArrayList<>();
        Map<String, String> summary = new LinkedHashMap<>();
        Path summaryFile = csv.resolveSibling("summary.csv");
        if (Files.isRegularFile(summaryFile)) {
            for (Map<String, String> r : Csv.read(summaryFile, "metric", "value")) summary.put(r.get("metric"), r.get("value"));
            if ("false".equals(summary.get("scan_complete")))
                warnings.add("extension-resource-analyzer summary.csv says scan_complete=false; some files may be missing"
                        + " (see its scan-failures.csv)");
        } else {
            warnings.add("summary.csv not found next to " + csv + "; completeness of the source report not checked");
        }

        Set<String> wanted = new LinkedHashSet<>(options.targets());
        Map<String, long[]> perExtension = new LinkedHashMap<>(); // {report files, java files, excluded java files}
        List<JavaFile> all = new ArrayList<>();
        List<JavaFile> reported = new ArrayList<>();
        Map<String, Path> extensionDirs = new LinkedHashMap<>(); // for extensioninfo.xml when dependencies.csv is missing
        Csv.stream(csv, r -> {
            String ext = r.get("extension");
            if (!extensionDirs.containsKey(ext)) {
                Path dir = extensionDir(r.getOrDefault("file_path", ""), r.getOrDefault("relative_path", ""));
                if (dir != null) extensionDirs.put(ext, dir);
            }
            boolean target = wanted.isEmpty() || wanted.contains(ext);
            long[] c = target ? perExtension.computeIfAbsent(ext, k -> new long[3]) : null;
            if (c != null) c[0]++;
            if (!"java".equalsIgnoreCase(r.get("file_extension"))) return;
            String rel = r.getOrDefault("relative_path", "");
            if (!rel.toLowerCase(Locale.ROOT).endsWith(".java")) return;
            JavaFile f = new JavaFile(ext, r.getOrDefault("extension_relative_dir", ""), rel, r.getOrDefault("file_path", ""));
            all.add(f);
            if (c == null) return;
            if (excluded(rel, options.excludedDirs())) c[2]++;
            else {
                c[1]++;
                reported.add(f);
            }
        }, "extension", "file_path", "relative_path", "file_extension");

        List<Target> targets = new ArrayList<>();
        for (String name : wanted.isEmpty() ? perExtension.keySet() : wanted) {
            long[] c = perExtension.get(name);
            if (c == null) targets.add(new Target(name, "NOT_IN_REPORT", 0, 0, 0));
            else targets.add(new Target(name, c[1] > 0 ? "FOUND" : "NO_JAVA_FILES", c[0], (int) c[1], (int) c[2]));
        }
        for (Target t : targets)
            if ("NOT_IN_REPORT".equals(t.status()))
                warnings.add("extension '" + t.name() + "' has no row in " + csv
                        + " (not scanned by extension-resource-analyzer, or misspelled)");

        JarClassIndex jars = null;
        if (options.jarReport() != null) {
            jars = JarClassIndex.load(options.jarReport(), progress);
            progress.accept("[info] jar-decompiler jars.csv: " + jars.jarsCsv() + " (" + jars.jars().size() + " jars, "
                    + jars.packageCount() + " package folders)");
            if ("false".equals(jars.sourceSummary().get("complete")))
                warnings.add("jar-decompiler summary.csv says complete=false; some jars may be missing (see its jars.csv)");
            if (jars.skippedJars() > 0)
                warnings.add(jars.skippedJars() + " rows of " + jars.jarsCsv() + " are not DONE or have no output folder;"
                        + " their classes are not looked up");
            if (jars.walkErrors() > 0)
                warnings.add(jars.walkErrors() + " files or folders under the jar output folders could not be listed");
        }

        Dependencies deps = Dependencies.load(summary, csv, extensionDirs);
        if (deps.source().isEmpty())
            warnings.add("requires-extension not found (no dependencies.csv of extension-analyzer next to the extensions_csv"
                    + " of " + summaryFile + ", and no extensioninfo.xml read); a type declared in several files is taken"
                    + " from the same extension, else from the first in resource-files.csv order");
        warnings.addAll(deps.warnings());
        progress.accept("[info] requires-extension: " + (deps.source().isEmpty() ? "(none)" : deps.source()) + " ("
                + deps.edgeCount() + " edges)");

        // Read and index every .java file of the report (parents may live in other extensions).
        TypeResolver resolver = new TypeResolver(jars, deps.requires());
        Map<JavaFile, JavaSourceParser.SourceFile> parsed = new java.util.IdentityHashMap<>();
        Map<JavaFile, String> errors = new java.util.IdentityHashMap<>();
        int done = 0;
        for (JavaFile f : all) {
            try {
                JavaSourceParser.SourceFile s = JavaSourceParser.parse(read(Path.of(f.filePath())));
                parsed.put(f, s);
                resolver.add(s, f, f.extension());
            } catch (IOException | RuntimeException e) {
                errors.put(f, e.toString());
            }
            if (++done % 5000 == 0) progress.accept("[info] read " + done + " / " + all.size() + " .java files");
        }
        if (!errors.isEmpty())
            warnings.add(errors.size() + " .java files could not be read (status READ_ERROR in java-ancestors.csv for"
                    + " reported ones; unreadable files cannot be followed as parents)");
        if (!resolver.duplicates().isEmpty())
            warnings.add(resolver.duplicates().size() + " type names are declared in more than one file; the one in the"
                    + " referring file's extension, else in its nearest required extension, else the first in"
                    + " resource-files.csv order is used (direct_parent_selected_by), see duplicate-types.csv");

        reported.sort(Comparator.comparing(JavaFile::extension).thenComparing(JavaFile::relativePath));
        List<FileResult> results = new ArrayList<>();
        for (JavaFile f : reported) {
            if (errors.containsKey(f)) {
                results.add(new FileResult(f, "READ_ERROR", errors.get(f), "", null, List.of(), List.of(), null));
                continue;
            }
            JavaSourceParser.SourceFile s = parsed.get(f);
            JavaSourceParser.TypeDecl main = s.types().stream().filter(t -> t.name().equals(f.baseName())).findFirst()
                    .orElse(s.types().isEmpty() ? null : s.types().get(0));
            if (main == null) {
                results.add(new FileResult(f, "NO_TYPE", "no class, interface, enum or record declaration", s.packageName(),
                        null, List.of(), List.of(), null));
                continue;
            }
            results.add(new FileResult(f, "OK", "", s.packageName(), main, resolver.parents(main), resolver.interfaces(main),
                    resolver.ancestry(main)));
        }
        if (jars != null) {
            if (!jars.duplicates().isEmpty())
                warnings.add(jars.duplicates().size() + " classes are in more than one jar; the first (jars.csv order) is used,"
                        + " see jar-duplicate-classes.csv");
            if (!jars.headerErrors().isEmpty())
                warnings.add(jars.headerErrors().size() + " class files could not be read; their parents are not followed: "
                        + jars.headerErrors().values().stream().limit(3).toList());
        }
        Path dir = ReportWriter.createDirectory(options.outRoot());
        Result result = new Result(dir, csv, summary, options, List.copyOf(targets), List.copyOf(results), all.size(),
                resolver.typeCount(), errors.size(), resolver.duplicates(), jars, deps, List.copyOf(warnings));
        ReportWriter.write(dir, result);
        return result;
    }

    /** Extension folder of a resource-files.csv row: file_path without its relative_path, or null. */
    static Path extensionDir(String filePath, String relativePath) {
        if (filePath.isEmpty() || relativePath.isEmpty()) return null;
        try {
            Path file = Path.of(filePath).toAbsolutePath().normalize();
            Path rel = Path.of(relativePath);
            if (!file.endsWith(rel)) return null;
            Path dir = file;
            for (int i = 0; i < rel.getNameCount(); i++) dir = dir.getParent();
            return dir;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * requires-extension of every extension: extension-analyzer's dependencies.csv next to the extensions.csv that
     * extension-resource-analyzer used (its summary.csv extensions_csv), else the extensioninfo.xml of each extension
     * folder in resource-files.csv. {@code source}: the dependencies.csv path, "extensioninfo.xml", or "" when none.
     */
    public record Dependencies(Map<String, List<String>> requires, String source, int edgeCount, List<String> warnings) {
        private static final Pattern COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
        private static final Pattern REQUIRES = Pattern.compile(
                "<requires-extension\\b[^>]*?\\bname\\s*=\\s*[\"']([^\"']+)[\"']");

        static Dependencies load(Map<String, String> summary, Path resourceFilesCsv, Map<String, Path> extensionDirs)
                throws IOException {
            List<String> warnings = new ArrayList<>();
            String extensionsCsv = summary.getOrDefault("extensions_csv", "");
            if (!extensionsCsv.isBlank()) {
                Path deps = resourceFilesCsv.resolveSibling(Path.of(extensionsCsv)).resolveSibling("dependencies.csv")
                        .toAbsolutePath().normalize();
                if (Files.isRegularFile(deps)) {
                    Map<String, List<String>> requires = new LinkedHashMap<>();
                    int[] edges = {0};
                    Csv.stream(deps, r -> {
                        requires.computeIfAbsent(r.get("source_extension"), k -> new ArrayList<>()).add(r.get("dependency_extension"));
                        edges[0]++;
                    }, "source_extension", "dependency_extension");
                    return new Dependencies(requires, deps.toString(), edges[0], warnings);
                }
                warnings.add("dependencies.csv not found next to " + extensionsCsv + "; requires-extension read from"
                        + " extensioninfo.xml of the extensions in resource-files.csv");
            }
            Map<String, List<String>> requires = new LinkedHashMap<>();
            int edges = 0, read = 0, missing = 0;
            for (Map.Entry<String, Path> e : extensionDirs.entrySet()) {
                Path xml = e.getValue().resolve("extensioninfo.xml");
                if (!Files.isRegularFile(xml)) {
                    missing++;
                    continue;
                }
                read++;
                String text = COMMENT.matcher(read(xml)).replaceAll("");
                var m = REQUIRES.matcher(text);
                while (m.find()) {
                    requires.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(m.group(1).trim());
                    edges++;
                }
            }
            if (missing > 0)
                warnings.add(missing + " extension folders of resource-files.csv have no extensioninfo.xml; their"
                        + " requires-extension is unknown");
            if (read > 0)
                warnings.add("requires-extension read from extensioninfo.xml (" + read + " extensions); extensions not in"
                        + " resource-files.csv are not followed, so indirect dependencies through them are missed");
            return new Dependencies(requires, read > 0 ? "extensioninfo.xml" : "", edges, warnings);
        }
    }

    /** UTF-8, or ISO-8859-1 when the file is not valid UTF-8 (only declarations are read, so the text stays usable). */
    static String read(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, StandardCharsets.ISO_8859_1);
        }
    }

    static boolean excluded(String relativePath, Set<String> excludedDirs) {
        if (excludedDirs.isEmpty()) return false;
        String[] parts = relativePath.split("/");
        for (int i = 0; i < parts.length - 1; i++)
            if (excludedDirs.contains(parts[i].toLowerCase(Locale.ROOT))) return true;
        return false;
    }

    /** resource-files.csv itself, a result folder that has one, or the latest result folder under a reports folder. */
    static Path resolve(Path spec) throws IOException {
        return resolve(spec, RESOURCE_FILES);
    }

    /** {@code fileName} itself, a result folder that has one, or the latest result folder under a reports folder. */
    static Path resolve(Path spec, String fileName) throws IOException {
        Path p = spec.toAbsolutePath().normalize();
        if (Files.isRegularFile(p)) return p;
        if (!Files.isDirectory(p)) return null;
        if (Files.isRegularFile(p.resolve(fileName))) return p.resolve(fileName);
        List<Path> candidates = new ArrayList<>();
        try (var s = Files.list(p)) {
            s.filter(d -> Files.isRegularFile(d.resolve(fileName))).forEach(candidates::add);
        }
        if (candidates.isEmpty()) return null;
        // Result folders are named yyyyMMdd_HHmmss_<id>: the largest name is the latest run.
        List<Path> named = candidates.stream().filter(d -> REPORT_DIR.matcher(d.getFileName().toString()).matches()).toList();
        Path latest = !named.isEmpty() ? Collections.max(named, Comparator.comparing(d -> d.getFileName().toString()))
                : Collections.max(candidates, Comparator.comparing(d -> {
                    try {
                        return Files.getLastModifiedTime(d.resolve(fileName)).toMillis();
                    } catch (IOException e) {
                        return 0L;
                    }
                }));
        return latest.resolve(fileName);
    }
}
