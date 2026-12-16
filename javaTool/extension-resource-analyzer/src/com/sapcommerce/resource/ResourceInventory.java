package com.sapcommerce.resource;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Lists every file inside the target extensions (activated ones only, or every defined one) with its path and file
 * extension.
 * The SAP Commerce directory is read only; links and junctions are not followed.
 */
public final class ResourceInventory {

    /**
     * @param extensionsCsv  extension-analyzer extensions.csv, result folder, or reports folder (latest result)
     * @param base           HYBRIS_HOME for relative_dir, or null for hybris_home of the summary.csv
     * @param targets        extension names to scan; empty = every activated extension
     * @param includeNested  true: also list files of another extension folder inside a target folder
     * @param excludedDirs   directory names (case-insensitive) not to descend into
     * @param outRoot        parent folder of the per-run result folder
     * @param activeOnly     true: only activated extensions (extensions.csv); false: every extension of
     *                       extension-activation.csv, selected or not
     * @param acceleratorOnly true: report only extensions that have at least one Accelerator resource file
     *                       ({@link AcceleratorFileExtensions}); the others get status NO_ACCELERATOR_RESOURCE
     */
    public record Options(Path extensionsCsv, Path base, List<String> targets, boolean includeNested,
            Set<String> excludedDirs, Path outRoot, boolean activeOnly, boolean acceleratorOnly) {
        /** Every scanned extension is reported. */
        public Options(Path extensionsCsv, Path base, List<String> targets, boolean includeNested, Set<String> excludedDirs,
                Path outRoot, boolean activeOnly) {
            this(extensionsCsv, base, targets, includeNested, excludedDirs, outRoot, activeOnly, false);
        }

        /** Activated extensions only. */
        public Options(Path extensionsCsv, Path base, List<String> targets, boolean includeNested, Set<String> excludedDirs,
                Path outRoot) {
            this(extensionsCsv, base, targets, includeNested, excludedDirs, outRoot, true);
        }
    }

    /** One requested (or activated) extension and what happened to it. */
    public record Target(String name, String status, String detail, Path dir, String relativeDir, String selectionStatus,
            long files, long bytes, int skipped, int failures, long acceleratorFiles, String acceleratorExtensions) {
        Target(String name, String status, String detail, Path dir, String relativeDir, String selectionStatus) {
            this(name, status, detail, dir, relativeDir, selectionStatus, 0, 0, 0, 0, 0, "");
        }
    }

    /** A path that was intentionally not listed. kind: NESTED_EXTENSION, EXCLUDED_DIR, LINK, OTHER. */
    public record Skipped(String extension, Path path, String kind, String detail) {
    }

    /** A path that could not be read. */
    public record Failure(String extension, Path path, String message) {
    }

    public record Result(Path reportDir, Path extensionsCsv, Path hybrisHome, String selectionComplete,
            boolean allActive, Options options, List<Target> targets, long files, long bytes, List<Skipped> skipped,
            List<Failure> failures, Map<String, Map<String, long[]>> counts, List<String> warnings) {
        /** Targets whose folder was walked (SCANNED, and NO_ACCELERATOR_RESOURCE of the accelerator-only option). */
        public long scanned() {
            return targets.stream().filter(t -> SCANNED_STATUSES.contains(t.status())).count();
        }

        /** Scanned targets left out of the report because they have no Accelerator resource file. */
        public long noAcceleratorResource() {
            return targets.stream().filter(t -> NO_ACCELERATOR_RESOURCE.equals(t.status())).count();
        }

        public long notScanned() {
            return targets.size() - scanned();
        }

        /** Every target was scanned and nothing failed. */
        public boolean complete() {
            return failures.isEmpty() && notScanned() == 0;
        }
    }

    /** Status of a scanned target that the accelerator-only option leaves out of the report. */
    public static final String NO_ACCELERATOR_RESOURCE = "NO_ACCELERATOR_RESOURCE";
    private static final Set<String> SCANNED_STATUSES = Set.of("SCANNED", NO_ACCELERATOR_RESOURCE);

    private ResourceInventory() {
    }

    public static Result run(Options options) throws IOException {
        ActiveExtensions active = ActiveExtensions.load(options.extensionsCsv(), options.base(), options.activeOnly());
        List<String> warnings = new ArrayList<>(active.warnings());
        Set<String> excluded = new TreeSet<>();
        for (String d : options.excludedDirs()) if (d != null && !d.isBlank()) excluded.add(d.trim().toLowerCase(Locale.ROOT));
        // Extensions that may be scanned: activated ones, or every defined one when activeOnly=false.
        Map<String, ActiveExtensions.Active> scannable = options.activeOnly() ? active.active() : active.all();

        Set<String> names = new LinkedHashSet<>();
        for (String t : options.targets()) if (t != null && !t.isBlank()) names.add(t.trim());
        boolean allActive = names.isEmpty();
        if (allActive) names.addAll(scannable.keySet());

        Path dir = ReportWriter.createDirectory(options.outRoot());
        List<Target> targets = new ArrayList<>();
        List<Skipped> skipped = new ArrayList<>();
        List<Failure> failures = new ArrayList<>();
        Map<String, Map<String, long[]>> counts = new TreeMap<>();
        long files = 0, bytes = 0;
        try (BufferedWriter out = ReportWriter.openFiles(dir)) {
            for (String name : names) {
                ActiveExtensions.Active a = scannable.get(name);
                if (a == null && !options.activeOnly()) {
                    targets.add(new Target(name, "UNKNOWN_EXTENSION", "not defined in extension-activation.csv", null, "",
                            ""));
                    continue;
                }
                if (a == null) {
                    String status = active.inactiveStatus(name);
                    String detail = "NOT_ACTIVE".equals(status)
                            ? "selection_status=" + active.statusOf(name) + " in extension-activation.csv"
                            : "UNKNOWN_EXTENSION".equals(status) ? "not defined in extension-activation.csv"
                                    : "not in extensions.csv (extension-activation.csv not found)";
                    targets.add(new Target(name, status, detail, null, "", active.statusOf(name)));
                    continue;
                }
                if (!Files.isDirectory(a.dir(), LinkOption.NOFOLLOW_LINKS)) {
                    targets.add(new Target(name, "FOLDER_NOT_FOUND", "extension folder does not exist", a.dir(),
                            a.relativeDir(), a.selectionStatus()));
                    continue;
                }
                Map<String, long[]> perExtension = new TreeMap<>();
                int skippedBefore = skipped.size(), failuresBefore = failures.size();
                long[] total;
                if (!options.acceleratorOnly()) {
                    total = scan(a, extensionRelativeDir(a, active.hybrisHome()), options.includeNested(), excluded,
                            out, perExtension, skipped, failures);
                } else {
                    // Rows go to a part file first; they are copied into resource-files.csv only when the extension
                    // turns out to have an Accelerator resource file.
                    Path part = dir.resolve(".part-resource-files.csv");
                    try (BufferedWriter partOut = Files.newBufferedWriter(part, StandardCharsets.UTF_8)) {
                        total = scan(a, extensionRelativeDir(a, active.hybrisHome()), options.includeNested(), excluded,
                                partOut, perExtension, skipped, failures);
                    }
                    if (acceleratorFiles(perExtension) > 0) {
                        try (BufferedReader in = Files.newBufferedReader(part, StandardCharsets.UTF_8)) {
                            in.transferTo(out);
                        }
                    }
                    Files.delete(part);
                }
                long accelerator = acceleratorFiles(perExtension);
                String acceleratorExtensions = acceleratorExtensions(perExtension);
                if (options.acceleratorOnly() && accelerator == 0) {
                    // Left out of every report except target-extensions.csv; read failures are still reported.
                    skipped.subList(skippedBefore, skipped.size()).clear();
                    targets.add(new Target(name, NO_ACCELERATOR_RESOURCE,
                            "no file with an Accelerator file extension " + AcceleratorFileExtensions.EXTENSIONS,
                            a.dir(), a.relativeDir(), a.selectionStatus(), total[0], total[1], 0,
                            failures.size() - failuresBefore, 0, ""));
                    continue;
                }
                counts.put(name, perExtension);
                files += total[0];
                bytes += total[1];
                targets.add(new Target(name, "SCANNED", "", a.dir(), a.relativeDir(), a.selectionStatus(), total[0], total[1],
                        skipped.size() - skippedBefore, failures.size() - failuresBefore, accelerator,
                        acceleratorExtensions));
            }
        } catch (IOException e) {
            throw new IOException("Report write failed; partial files may exist at " + dir + ": " + e.getMessage(), e);
        }
        Result result = new Result(dir, active.csv(), active.hybrisHome(), active.selectionComplete(), allActive, options,
                targets, files, bytes, skipped, failures, counts, warnings);
        ReportWriter.writeRest(dir, result);
        return result;
    }

    /** Number of files whose file extension is an Accelerator resource ({@link AcceleratorFileExtensions}). */
    static long acceleratorFiles(Map<String, long[]> countsByFileExtension) {
        long n = 0;
        for (Map.Entry<String, long[]> e : countsByFileExtension.entrySet())
            if (AcceleratorFileExtensions.contains(e.getKey())) n += e.getValue()[0];
        return n;
    }

    /** Accelerator file extensions found, ';' separated in {@link AcceleratorFileExtensions} order ("" when none). */
    static String acceleratorExtensions(Map<String, long[]> countsByFileExtension) {
        List<String> found = new ArrayList<>();
        for (String e : AcceleratorFileExtensions.EXTENSIONS) if (countsByFileExtension.containsKey(e)) found.add(e);
        return String.join(";", found);
    }

    /**
     * Extension folder relative to HYBRIS_HOME ('/' separated): relative_dir of the input CSV, else the folder relativized
     * against HYBRIS_HOME when it lies inside it, else "".
     */
    static String extensionRelativeDir(ActiveExtensions.Active ext, Path hybrisHome) {
        if (!ext.relativeDir().isEmpty()) return ext.relativeDir();
        if (hybrisHome == null) return "";
        Path home = hybrisHome.toAbsolutePath().normalize();
        return ext.dir().startsWith(home) ? home.relativize(ext.dir()).toString().replace('\\', '/') : "";
    }

    /** Walks one extension folder in name order (depth first). Returns {files, bytes}. */
    private static long[] scan(ActiveExtensions.Active ext, String extensionRelativeDir, boolean includeNested, Set<String> excluded, BufferedWriter out,
            Map<String, long[]> counts, List<Skipped> skipped, List<Failure> failures) throws IOException {
        Path root = ext.dir();
        long files = 0, bytes = 0;
        Deque<Path> stack = new ArrayDeque<>();
        stack.push(root);
        while (!stack.isEmpty()) {
            Path directory = stack.pop();
            List<Path> children = new ArrayList<>();
            try (DirectoryStream<Path> s = Files.newDirectoryStream(directory)) {
                for (Path child : s) children.add(child);
            } catch (IOException | RuntimeException e) {
                failures.add(new Failure(ext.name(), directory, "cannot list directory: " + message(e)));
                continue;
            }
            children.sort(Comparator.comparing(p -> p.getFileName().toString()));
            List<Path> subdirectories = new ArrayList<>();
            for (Path child : children) {
                BasicFileAttributes attrs;
                try {
                    attrs = Files.readAttributes(child, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                } catch (IOException | RuntimeException e) {
                    failures.add(new Failure(ext.name(), child, "cannot read attributes: " + message(e)));
                    continue;
                }
                // Windows junctions report isDirectory and isOther; check links first so they are never followed.
                if (attrs.isSymbolicLink()) {
                    skipped.add(new Skipped(ext.name(), child, "LINK", "symbolic link (not followed)"));
                } else if (attrs.isOther()) {
                    skipped.add(new Skipped(ext.name(), child, attrs.isDirectory() ? "LINK" : "OTHER",
                            attrs.isDirectory() ? "junction or reparse point (not followed)" : "not a regular file"));
                } else if (attrs.isDirectory()) {
                    String dirName = child.getFileName().toString();
                    if (excluded.contains(dirName.toLowerCase(Locale.ROOT))) {
                        skipped.add(new Skipped(ext.name(), child, "EXCLUDED_DIR", "directory name in EXCLUDED_DIRS"));
                    } else if (!includeNested && Files.isRegularFile(child.resolve("extensioninfo.xml"))) {
                        skipped.add(new Skipped(ext.name(), child, "NESTED_EXTENSION",
                                "contains its own extensioninfo.xml (belongs to another extension)"));
                    } else {
                        subdirectories.add(child);
                    }
                } else if (attrs.isRegularFile()) {
                    String relative = root.relativize(child).toString().replace('\\', '/');
                    String fileName = child.getFileName().toString();
                    String fileExtension = fileExtension(fileName);
                    int slash = relative.indexOf('/');
                    String topDir = slash < 0 ? "" : relative.substring(0, slash);
                    long size = attrs.size();
                    String[] generated = generatedColumns(relative);
                    Csv.row(out, ext.name(), extensionRelativeDir, ext.selectionStatus(), ext.reason(), ext.selectedBy(),
                            ext.coreModule(), ext.webModule(), ext.platformExtension(), child.toAbsolutePath().normalize(), relative, fileName, fileExtension, topDir,
                            size, generated[0], generated[1]);
                    long[] c = counts.computeIfAbsent(fileExtension, k -> new long[2]);
                    c[0]++;
                    c[1] += size;
                    files++;
                    bytes += size;
                } else {
                    skipped.add(new Skipped(ext.name(), child, "OTHER", "not a regular file"));
                }
            }
            for (int i = subdirectories.size() - 1; i >= 0; i--) stack.push(subdirectories.get(i));
        }
        return new long[] {files, bytes};
    }

    /**
     * For a file the build copied in from another extension, that extension's name; null for any other file.
     * "web/addonsrc/&lt;ext&gt;/..." (AddOn web sources) and "web/commonwebsrc/&lt;ext&gt;/..." (common web sources such as
     * acceleratorstorefrontcommons) give "&lt;ext&gt;"; a file directly in web/addonsrc or web/commonwebsrc gives "".
     */
    static String originalExtension(String relativePath) {
        for (String prefix : new String[]{"web/addonsrc/", "web/commonwebsrc/"}) {
            if (!relativePath.startsWith(prefix)) continue;
            String rest = relativePath.substring(prefix.length());
            int slash = rest.indexOf('/');
            return slash < 0 ? "" : rest.substring(0, slash);
        }
        return null;
    }

    /** {generated_source, original_extension} of a path relative to its extension folder ('/' separated). */
    static String[] generatedColumns(String relativePath) {
        String original = originalExtension(relativePath);
        return original == null ? new String[] {"FALSE", ""} : new String[] {"TRUE", original};
    }

    /**
     * {generated_source, original_extension} of a path inside an extension folder; both empty when the folder is unknown
     * or the path is not inside it.
     */
    static String[] generatedColumns(Path extensionDir, Path path) {
        if (extensionDir == null || path == null) return new String[] {"", ""};
        Path dir = extensionDir.toAbsolutePath().normalize(), p = path.toAbsolutePath().normalize();
        if (!p.startsWith(dir)) return new String[] {"", ""};
        return generatedColumns(dir.relativize(p).toString().replace('\\', '/'));
    }

    /**
     * Lower-case text after the last dot of the file name; "" when there is none or the only dot is the first character
     * (".gitignore" -&gt; "", "items.xml" -&gt; "xml", "a.tar.gz" -&gt; "gz", "README" -&gt; "").
     */
    static String fileExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        if (dot <= 0 || dot == fileName.length() - 1) return "";
        return fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String message(Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }
}
