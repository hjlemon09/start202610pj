package com.sapcommerce.javaname;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * Groups the Java file names of extensions by their trailing camel-case words, recursively.
 * <p>
 * Input is resource-files.csv of extension-resource-analyzer. For every {@code .java} file the type name (file name
 * without {@code .java}) is split into camel-case words. Level 1 groups files whose last word is the same, level 2
 * those whose last two words are the same inside a level-1 group, and so on: a suffix tree over the reversed words.
 */
public final class NamePatternAnalyzer {
    private static final Pattern REPORT_DIR = Pattern.compile("^\\d{8}_\\d{6}_.*");
    static final String RESOURCE_FILES = "resource-files.csv";

    /**
     * @param resourceReport resource-files.csv, one extension-resource-analyzer result folder, or its reports folder
     *                       (the latest result folder is used)
     * @param targets        extension names; empty = every extension in resource-files.csv
     * @param excludedDirs   folder names (case-insensitive) anywhere in relative_path whose files are ignored
     * @param minGroupSize   groups with fewer files are not written (1 = every suffix, even a single file)
     */
    public record Options(Path resourceReport, List<String> targets, Set<String> excludedDirs, int minGroupSize,
            Path outRoot) {
        public Options {
            targets = List.copyOf(new LinkedHashSet<>(targets.stream().map(String::trim).filter(s -> !s.isEmpty()).toList()));
            Set<String> lower = new LinkedHashSet<>();
            for (String d : excludedDirs) if (!d.isBlank()) lower.add(d.trim().toLowerCase(Locale.ROOT));
            excludedDirs = Collections.unmodifiableSet(lower);
            if (minGroupSize < 1) throw new IllegalArgumentException("MIN_GROUP_SIZE must be 1 or more: " + minGroupSize);
        }
    }

    /** One .java file of resource-files.csv. {@code words}: camel-case words of {@code className}. */
    public record JavaFile(String extension, String extensionRelativeDir, String relativePath, String filePath,
            String className, List<String> words) {
    }

    /**
     * One suffix group: every file whose name ends with {@code words} (level = number of words). {@code id} is
     * hierarchical ("3.1.2"); only groups with at least minGroupSize files get one.
     */
    public static final class Group {
        final List<String> words;
        final Group parent;
        final Map<String, Group> children = new HashMap<>();
        final List<JavaFile> files = new ArrayList<>();
        int exact;
        String id = "";
        List<Group> written = List.of();

        Group(List<String> words, Group parent) {
            this.words = words;
            this.parent = parent;
        }

        public List<String> words() { return words; }
        public int level() { return words.size(); }
        public String suffix() { return String.join("", words); }
        /** The word this level adds in front of the parent's suffix. */
        public String addedWord() { return words.isEmpty() ? "" : words.get(0); }
        public String id() { return id; }
        public Group parent() { return parent; }
        public List<JavaFile> files() { return files; }
        public int fileCount() { return files.size(); }
        /** Files whose whole name is this suffix (no word in front). */
        public int exactCount() { return exact; }
        public Set<String> classNames() {
            Set<String> s = new TreeSet<>();
            for (JavaFile f : files) s.add(f.className());
            return s;
        }
        public Set<String> extensions() {
            Set<String> s = new TreeSet<>();
            for (JavaFile f : files) s.add(f.extension());
            return s;
        }
        /** Sub-groups that reached minGroupSize, most files first. */
        public List<Group> subgroups() { return written; }
    }

    /** {@code status}: FOUND, NO_JAVA_FILES (extension in the report, no .java) or NOT_IN_REPORT. */
    public record Target(String name, String status, long reportFiles, int javaFiles, int excludedJavaFiles) {
    }

    public record Result(Path reportDir, Path resourceFilesCsv, Map<String, String> sourceSummary, Options options,
            List<Target> targets, List<JavaFile> files, List<Group> topGroups, int maxWords, List<String> warnings) {
        /** Every written group in tree order (parent first; siblings by file count, then suffix). */
        public List<Group> groupsInOrder() {
            List<Group> out = new ArrayList<>();
            for (Group g : topGroups) collect(g, out);
            return out;
        }

        private static void collect(Group g, List<Group> out) {
            out.add(g);
            for (Group c : g.written) collect(c, out);
        }

        /** Deepest written group that contains {@code f}, or null. */
        public Group deepestGroup(JavaFile f, Map<List<String>, Group> index) {
            for (int n = f.words().size(); n >= 1; n--) {
                Group g = index.get(f.words().subList(f.words().size() - n, f.words().size()));
                if (g != null && !g.id.isEmpty()) return g;
            }
            return null;
        }

        public boolean complete() {
            return targets.stream().noneMatch(t -> "NOT_IN_REPORT".equals(t.status()))
                    && !"false".equals(sourceSummary.get("scan_complete"));
        }
    }

    private NamePatternAnalyzer() {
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
        List<JavaFile> files = new ArrayList<>();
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
            String name = r.get("file_name");
            String className = name.substring(0, name.length() - ".java".length());
            List<String> words = CamelCase.split(className);
            if (words.isEmpty()) return;
            c[1]++;
            files.add(new JavaFile(ext, r.getOrDefault("extension_relative_dir", ""), rel, r.getOrDefault("file_path", ""),
                    className, List.copyOf(words)));
        }, "extension", "file_name", "file_extension", "relative_path");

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

        files.sort(Comparator.comparing(JavaFile::extension).thenComparing(JavaFile::relativePath));
        Group root = new Group(List.of(), null);
        int maxWords = 0;
        for (JavaFile f : files) {
            maxWords = Math.max(maxWords, f.words().size());
            Group g = root;
            for (int i = f.words().size() - 1; i >= 0; i--) {
                Group parent = g;
                List<String> suffix = f.words().subList(i, f.words().size());
                g = parent.children.computeIfAbsent(f.words().get(i), k -> new Group(List.copyOf(suffix), parent));
                g.files.add(f);
            }
            g.exact++;
        }
        List<Group> top = number(root, "", options.minGroupSize());
        Path dir = ReportWriter.createDirectory(options.outRoot());
        Result result = new Result(dir, csv, summary, options, List.copyOf(targets), List.copyOf(files), top, maxWords,
                List.copyOf(warnings));
        ReportWriter.write(dir, result);
        return result;
    }

    /** Orders children (most files first, then suffix), numbers those with at least minSize files, recursively. */
    private static List<Group> number(Group g, String prefix, int minSize) {
        List<Group> kept = g.children.values().stream().filter(c -> c.fileCount() >= minSize)
                .sorted(Comparator.comparingInt(Group::fileCount).reversed().thenComparing(Group::suffix)).toList();
        for (int i = 0; i < kept.size(); i++) {
            Group c = kept.get(i);
            c.id = prefix.isEmpty() ? String.valueOf(i + 1) : prefix + "." + (i + 1);
            c.written = number(c, c.id, minSize);
        }
        return kept;
    }

    /** Every group (written or not) by its word list, for looking up the groups of a file. */
    static Map<List<String>, Group> index(Result r) {
        Map<List<String>, Group> index = new HashMap<>();
        for (Group g : r.groupsInOrder()) index.put(g.words(), g);
        return index;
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
