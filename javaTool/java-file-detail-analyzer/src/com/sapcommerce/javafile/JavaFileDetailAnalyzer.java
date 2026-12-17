package com.sapcommerce.javafile;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * For the .java files of extensions: the kind of the file's type (class, interface, enum, record, annotation), every
 * annotation used (resolved to a qualified name where the imports allow it) and every import declaration.
 * <p>
 * The file list comes from resource-files.csv of extension-resource-analyzer; the source of each file is read from its
 * {@code file_path}.
 */
public final class JavaFileDetailAnalyzer {
    private static final Pattern REPORT_DIR = Pattern.compile("^\\d{8}_\\d{6}_.*");
    static final String RESOURCE_FILES = "resource-files.csv";
    /** Annotations of java.lang (implicitly imported). */
    static final Set<String> JAVA_LANG = Set.of("Override", "Deprecated", "SuppressWarnings", "SafeVarargs",
            "FunctionalInterface");

    /** Read status of a file. */
    static final String OK = "OK", NON_UTF8 = "NON_UTF8", NOT_FOUND = "NOT_FOUND", READ_ERROR = "READ_ERROR",
            PARSE_ERROR = "PARSE_ERROR";

    /** How an annotation name was resolved. */
    static final String SAME_FILE = "SAME_FILE", IMPORT = "IMPORT", QUALIFIED = "QUALIFIED", SAME_PACKAGE = "SAME_PACKAGE",
            WILDCARD_IMPORT = "WILDCARD_IMPORT", JAVA_LANG_RESOLVED = "JAVA_LANG", UNRESOLVED = "UNRESOLVED";

    /** Kind of an import declaration (JLS 7.5). */
    static final String SINGLE_TYPE = "SINGLE_TYPE", TYPE_ON_DEMAND = "TYPE_ON_DEMAND", SINGLE_STATIC = "SINGLE_STATIC",
            STATIC_ON_DEMAND = "STATIC_ON_DEMAND";

    /**
     * @param resourceReport resource-files.csv, one extension-resource-analyzer result folder, or its reports folder
     *                       (the latest result folder is used)
     * @param targets        extension names; empty = every extension in resource-files.csv
     * @param excludedDirs   folder names (case-insensitive) anywhere in relative_path whose files are ignored
     */
    public record Options(Path resourceReport, List<String> targets, Set<String> excludedDirs, Path outRoot) {
        public Options {
            targets = List.copyOf(new LinkedHashSet<>(targets.stream().map(String::trim).filter(s -> !s.isEmpty()).toList()));
            Set<String> lower = new LinkedHashSet<>();
            for (String d : excludedDirs) if (!d.isBlank()) lower.add(d.trim().toLowerCase(Locale.ROOT));
            excludedDirs = Collections.unmodifiableSet(lower);
        }
    }

    /** One .java row of resource-files.csv. */
    public record JavaFile(String extension, String extensionRelativeDir, String relativePath, String filePath,
            String generatedSource, String fileName) {
        public String baseName() {
            return fileName.substring(0, fileName.length() - ".java".length());
        }
    }

    /** {@code status}: FOUND, NO_JAVA_FILES (extension in the report, no .java) or NOT_IN_REPORT. */
    public record Target(String name, String status, long reportFiles, int javaFiles, int excludedJavaFiles) {
    }

    /** One analyzed file. {@code parsed} is null unless the file could be read. */
    public static final class FileResult {
        final JavaFile file;
        final String status;
        final String message;
        final JavaSourceScanner.Parsed parsed;
        final List<Usage> usages = new ArrayList<>();
        final List<ImportUse> imports = new ArrayList<>();

        FileResult(JavaFile file, String status, String message, JavaSourceScanner.Parsed parsed) {
            this.file = file;
            this.status = status;
            this.message = message;
            this.parsed = parsed;
        }

        public JavaFile file() { return file; }
        public String status() { return status; }
        public String message() { return message; }
        public JavaSourceScanner.Parsed parsed() { return parsed; }
        public List<Usage> usages() { return usages; }
        public List<ImportUse> imports() { return imports; }
        public boolean read() { return parsed != null; }

        public List<JavaSourceScanner.TypeDecl> topLevelTypes() {
            return parsed == null ? List.of() : parsed.types().stream().filter(JavaSourceScanner.TypeDecl::topLevel).toList();
        }

        /** The top-level type named like the file, else the first top-level type, else null. */
        public JavaSourceScanner.TypeDecl primaryType() {
            List<JavaSourceScanner.TypeDecl> top = topLevelTypes();
            for (JavaSourceScanner.TypeDecl d : top) if (d.name().equals(file.baseName())) return d;
            return top.isEmpty() ? null : top.get(0);
        }

        /**
         * class, interface, enum, record, annotation; package-info / module-info for those files; NONE when no type is
         * declared; empty when the file was not read.
         */
        public String typeKind() {
            if (parsed == null) return "";
            if (file.baseName().equals("package-info")) return "package-info";
            if (file.baseName().equals("module-info")) return "module-info";
            JavaSourceScanner.TypeDecl d = primaryType();
            return d == null ? "NONE" : d.kind();
        }
    }

    /** One annotation occurrence. {@code annotation}: qualified name, or the name as written when unresolved. */
    public record Usage(FileResult file, JavaSourceScanner.Annotation found, String annotation, String resolution,
            String candidates) {
        public String simpleName() {
            return annotation.substring(annotation.lastIndexOf('.') + 1);
        }
    }

    /**
     * One import declaration. {@code importedType}: the imported type (SINGLE_TYPE), the type whose members are
     * imported (SINGLE_STATIC, STATIC_ON_DEMAND), or empty (TYPE_ON_DEMAND: {@code onDemandOf} is the package or type
     * before {@code .*}). {@code declaredIn}: {@code extension:relative_path} of the scanned files that declare the
     * imported type (or the on-demand type); empty when it is not declared in them (SAP platform, libraries, JDK).
     */
    public record ImportUse(FileResult file, JavaSourceScanner.ImportDecl decl, String kind, String importedType,
            String onDemandOf, String declaredIn) {
        public String simpleName() {
            return importedType.substring(importedType.lastIndexOf('.') + 1);
        }
    }

    public record Result(Path reportDir, Path resourceFilesCsv, Map<String, String> sourceSummary, Options options,
            List<Target> targets, List<FileResult> files, Map<String, List<String>> declaredAnnotations,
            List<String> warnings) {
        public List<Usage> usages() {
            List<Usage> out = new ArrayList<>();
            for (FileResult f : files) out.addAll(f.usages());
            return out;
        }

        public List<ImportUse> imports() {
            List<ImportUse> out = new ArrayList<>();
            for (FileResult f : files) out.addAll(f.imports());
            return out;
        }

        public long unreadFiles() {
            return files.stream().filter(f -> !f.read()).count();
        }

        public boolean complete() {
            return targets.stream().noneMatch(t -> "NOT_IN_REPORT".equals(t.status())) && unreadFiles() == 0
                    && !"false".equals(sourceSummary.get("scan_complete"));
        }
    }

    private JavaFileDetailAnalyzer() {
    }

    public static Result run(Options options) throws IOException {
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
        List<JavaFile> javaFiles = new ArrayList<>();
        Csv.stream(csv, r -> {
            String ext = r.get("extension");
            if (!wanted.isEmpty() && !wanted.contains(ext)) return;
            long[] c = perExtension.computeIfAbsent(ext, k -> new long[3]);
            c[0]++;
            if (!"java".equalsIgnoreCase(r.get("file_extension"))) return;
            String rel = r.getOrDefault("relative_path", "");
            if (excluded(rel, options.excludedDirs())) {
                c[2]++;
                return;
            }
            c[1]++;
            javaFiles.add(new JavaFile(ext, r.getOrDefault("extension_relative_dir", ""), rel,
                    r.getOrDefault("file_path", ""), r.getOrDefault("generated_source", ""), r.get("file_name")));
        }, "extension", "file_name", "file_extension", "relative_path", "file_path");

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

        // Pass 1: read and scan every file.
        javaFiles.sort(Comparator.comparing(JavaFile::extension).thenComparing(JavaFile::relativePath));
        List<FileResult> files = new ArrayList<>();
        int done = 0;
        for (JavaFile f : javaFiles) {
            files.add(read(f));
            if (++done % 5000 == 0) System.err.println("[info] read " + done + " / " + javaFiles.size() + " java files");
        }
        long unread = files.stream().filter(f -> !f.read()).count();
        if (unread > 0)
            warnings.add(unread + " java file(s) could not be read (read_status NOT_FOUND / READ_ERROR / PARSE_ERROR in"
                    + " java-files.csv); their annotations are missing");

        // Pass 2: resolve names. Types declared in the scanned files decide same-package names; those and the
        // single-type imports of any scanned file decide wildcard-import names.
        Set<String> declaredTypes = new HashSet<>();
        Set<String> knownTypes = new HashSet<>();
        Map<String, List<String>> declaredAnnotations = new TreeMap<>();
        Map<String, Set<String>> typeLocations = new HashMap<>();
        for (FileResult f : files) {
            if (!f.read()) continue;
            for (JavaSourceScanner.TypeDecl d : f.parsed().types()) {
                if (d.local()) continue;
                declaredTypes.add(d.fqn());
                typeLocations.computeIfAbsent(d.fqn(), k -> new LinkedHashSet<>())
                        .add(f.file().extension() + ":" + f.file().relativePath());
                knownTypes.add(d.fqn());
                if (d.kind().equals("annotation"))
                    declaredAnnotations.computeIfAbsent(d.fqn(), k -> new ArrayList<>())
                            .add(f.file().extension() + ":" + f.file().relativePath());
            }
            knownTypes.addAll(f.parsed().imports().values());
        }
        for (FileResult f : files) {
            if (!f.read()) continue;
            for (JavaSourceScanner.Annotation a : f.parsed().annotations()) {
                String[] r = resolveName(a.written(), f.parsed(), declaredTypes, knownTypes);
                f.usages.add(new Usage(f, a, r[0], r[1], r[2]));
            }
            for (JavaSourceScanner.ImportDecl d : f.parsed().importDeclarations())
                f.imports.add(importUse(f, d, typeLocations));
        }

        Path dir = ReportWriter.createDirectory(options.outRoot());
        Result result = new Result(dir, csv, summary, options, List.copyOf(targets), List.copyOf(files),
                Collections.unmodifiableMap(declaredAnnotations), List.copyOf(warnings));
        ReportWriter.write(dir, result);
        return result;
    }

    static ImportUse importUse(FileResult f, JavaSourceScanner.ImportDecl d, Map<String, Set<String>> typeLocations) {
        String name = d.name();
        String head = d.onDemand() ? name.substring(0, name.length() - 2) : name;
        String kind, type, onDemandOf = "";
        if (d.isStatic()) {
            kind = d.onDemand() ? STATIC_ON_DEMAND : SINGLE_STATIC;
            type = d.onDemand() ? head : head.substring(0, Math.max(0, head.lastIndexOf('.')));
        } else if (d.onDemand()) {
            kind = TYPE_ON_DEMAND;
            type = "";
            onDemandOf = head;
        } else {
            kind = SINGLE_TYPE;
            type = head;
        }
        Set<String> where = typeLocations.getOrDefault(type.isEmpty() ? onDemandOf : type, Set.of());
        return new ImportUse(f, d, kind, type, onDemandOf, String.join(";", where));
    }

    static FileResult read(JavaFile f) {
        if (f.filePath().isEmpty()) return new FileResult(f, NOT_FOUND, "file_path is empty in resource-files.csv", null);
        Path path = Path.of(f.filePath());
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(path);
        } catch (NoSuchFileException e) {
            return new FileResult(f, NOT_FOUND, "no such file", null);
        } catch (IOException | RuntimeException e) {
            return new FileResult(f, READ_ERROR, String.valueOf(e.getMessage()), null);
        }
        String status = OK;
        String source;
        try {
            source = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            // Not UTF-8 (e.g. MS932 comments). Annotations and declarations are ASCII, so a byte-per-char decoding is enough.
            source = new String(bytes, StandardCharsets.ISO_8859_1);
            status = NON_UTF8;
        }
        try {
            return new FileResult(f, status, "", JavaSourceScanner.parse(source));
        } catch (RuntimeException e) {
            return new FileResult(f, PARSE_ERROR, e.toString(), null);
        }
    }

    /**
     * {qualified name (or the name as written), resolution, candidates}. Follows Java's order: types of the same file,
     * single-type imports, the same package, wildcard imports, java.lang. A wildcard import supplies the name only
     * when exactly one of its packages has a type of that name in {@code knownTypes}.
     */
    static String[] resolveName(String written, JavaSourceScanner.Parsed p, Set<String> declaredTypes,
            Set<String> knownTypes) {
        int dot = written.indexOf('.');
        String first = dot < 0 ? written : written.substring(0, dot);
        String rest = dot < 0 ? "" : written.substring(dot);
        String pkgPrefix = p.packageName().isEmpty() ? "" : p.packageName() + ".";
        for (JavaSourceScanner.TypeDecl d : p.types())
            if (!d.local() && d.name().equals(first) && (!rest.isEmpty() || d.kind().equals("annotation")))
                return new String[] {d.fqn() + rest, SAME_FILE, ""};
        String imported = p.imports().get(first);
        if (imported != null) return new String[] {imported + rest, IMPORT, ""};
        if (dot >= 0 && Character.isLowerCase(first.charAt(0))) return new String[] {written, QUALIFIED, ""};
        if (declaredTypes.contains(pkgPrefix + written)) return new String[] {pkgPrefix + written, SAME_PACKAGE, ""};
        List<String> hits = new ArrayList<>();
        for (String w : p.wildcardImports()) if (knownTypes.contains(w + "." + written)) hits.add(w + "." + written);
        if (hits.size() == 1) return new String[] {hits.get(0), WILDCARD_IMPORT, ""};
        if (rest.isEmpty() && JAVA_LANG.contains(written) && hits.isEmpty())
            return new String[] {"java.lang." + written, JAVA_LANG_RESOLVED, ""};
        if (p.wildcardImports().isEmpty()) // nothing else can supply the name: it is in the same package
            return new String[] {pkgPrefix + written, SAME_PACKAGE, ""};
        List<String> candidates = new ArrayList<>();
        if (hits.isEmpty()) {
            candidates.add(pkgPrefix + written);
            for (String w : p.wildcardImports()) candidates.add(w + "." + written);
        } else {
            candidates.addAll(hits);
        }
        return new String[] {written, UNRESOLVED, String.join(";", candidates)};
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
        Path p = spec.toAbsolutePath().normalize();
        if (Files.isRegularFile(p)) return p;
        if (!Files.isDirectory(p)) return null;
        if (Files.isRegularFile(p.resolve(RESOURCE_FILES))) return p.resolve(RESOURCE_FILES);
        List<Path> candidates = new ArrayList<>();
        try (var s = Files.list(p)) {
            s.filter(d -> Files.isRegularFile(d.resolve(RESOURCE_FILES))).forEach(candidates::add);
        }
        if (candidates.isEmpty()) return null;
        // Result folders are named yyyyMMdd_HHmmss_<id>: the largest name is the latest run.
        List<Path> named = candidates.stream().filter(d -> REPORT_DIR.matcher(d.getFileName().toString()).matches()).toList();
        Path latest = !named.isEmpty() ? Collections.max(named, Comparator.comparing(d -> d.getFileName().toString()))
                : Collections.max(candidates, Comparator.comparing(d -> {
                    try {
                        return Files.getLastModifiedTime(d.resolve(RESOURCE_FILES)).toMillis();
                    } catch (IOException e) {
                        return 0L;
                    }
                }));
        return latest.resolve(RESOURCE_FILES);
    }
}
