package com.sapcommerce.overlap;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * For each target extension, lists the resources (files) of the extensions it depends on, directly or indirectly (every
 * extension on its requires-extension routes), whose file name equals the
 * file name of a resource of the target (case ignored; the file extension is part of the name, so it must be the same
 * too). Dependencies, routes and the absolute folder of each extension come from extension-dependency-tree-analyzer
 * (dependency-routes.csv), files from extension-resource-analyzer. A file is a file of an extension only when its
 * absolute path is under the absolute folder of that extension, so that another folder holding an extension of the same
 * name (an old copy, a deprecated folder ...) is not mixed in.
 */
public final class ResourceOverlap {
    /** Folders that a target scope may name. */
    public static final List<String> SCOPES = List.of("bin/custom", "bin/modules", "bin/platform");
    public static final String DIRECT = "DIRECT", INDIRECT = "INDIRECT";
    public static final String ROUTE_SEPARATOR = " > ";
    static final String ROUTE_ENDS_CSV = "route-ends.csv", ROUTES_CSV = "dependency-routes.csv";
    static final String TREE_TOOL = "extension-dependency-tree-analyzer", RESOURCE_TOOL = "extension-resource-analyzer";
    private static final Pattern LABEL = Pattern.compile("\\s*\\([^()]*\\)\\s*$");

    /**
     * @param dependencyTree   route-ends.csv (or dependency-routes.csv), a result folder, or the reports folder
     * @param resourceReport   resource-files.csv, a result folder, or the reports folder
     * @param names            target extensions by name; empty = no name condition
     * @param scopes           targets whose relative path is under one of {@link #SCOPES}; empty = no folder condition
     * @param excludedNames    file names never compared (case ignored), e.g. extensioninfo.xml
     * @param excludedDirs     folder names (any level of relative_path, case ignored) whose files are never compared
     * @param includeGenerated true: also compare build copies (web/addonsrc, web/commonwebsrc, generated_source=TRUE)
     * @param allResources     true: also write all-resources.csv (every file of the targets and their dependencies,
     *                         with its compare status and whether it overlaps)
     * @param outRoot          parent of the result folder
     */
    public record Options(Path dependencyTree, Path resourceReport, List<String> names, Set<String> scopes,
                          Set<String> excludedNames, Set<String> excludedDirs, boolean includeGenerated,
                          boolean allResources, Path outRoot) {
        public Options {
            names = List.copyOf(new LinkedHashSet<>(names.stream().map(String::trim).filter(s -> !s.isEmpty()).toList()));
            Set<String> normalized = new LinkedHashSet<>();
            for (String s : scopes) {
                if (s == null || s.isBlank()) continue;
                String n = s.trim().replace('\\', '/').toLowerCase(Locale.ROOT);
                while (n.endsWith("/")) n = n.substring(0, n.length() - 1);
                if (!n.startsWith("bin/")) n = "bin/" + n;
                if (!SCOPES.contains(n)) throw new IllegalArgumentException("Unknown scope '" + s + "': use one of " + SCOPES);
                normalized.add(n);
            }
            scopes = Collections.unmodifiableSet(normalized);
            excludedNames = lower(excludedNames);
            excludedDirs = lower(excludedDirs);
        }

        private static Set<String> lower(Set<String> values) {
            Set<String> s = new LinkedHashSet<>();
            for (String v : values) if (v != null && !v.isBlank()) s.add(v.trim().toLowerCase(Locale.ROOT));
            return Collections.unmodifiableSet(s);
        }
    }

    /** Compare status of a file. Only COMPARED files are compared. */
    public static final String COMPARED = "COMPARED", OTHER_FOLDER = "OTHER_FOLDER", GENERATED_SOURCE = "GENERATED_SOURCE",
            EXCLUDED_NAME = "EXCLUDED_NAME", EXCLUDED_DIR = "EXCLUDED_DIR";

    /** One file of resource-files.csv. */
    record FileEntry(String name, String fileExtension, String relativePath, String filePath, String status) {
        String key() {
            return name.toLowerCase(Locale.ROOT);
        }
    }

    /** One row of all-resources.csv. role: TARGET or DEPENDENCY. */
    record ResourceRow(String target, String role, String extension, String extensionAbsolute, int depth, String route,
                       FileEntry file, boolean overlap, String overlapWith) {
    }

    /** Files of one extension (in its absolute folder), by lower case file name. */
    static final class ExtensionFiles {
        String relativeDir = "";
        final Map<String, List<FileEntry>> byName = new LinkedHashMap<>();
        /** Every file of this name in resource-files.csv, compared or not (also those of another folder). */
        final List<FileEntry> all = new ArrayList<>();
        long files, compared, otherFolder;
        final Set<String> otherFolders = new java.util.TreeSet<>();
    }

    /** One row of overlaps.csv. */
    public record Overlap(String target, String targetDir, String targetAbsolute, FileEntry targetFile, String dependency,
                          String dependencyDir, String dependencyAbsolute, FileEntry dependencyFile, String type, int depth,
                          String route) {
    }

    /** One target. status: FOUND, NOT_IN_TREE or NO_RESOURCE_FILES. */
    public record Target(String name, String relativeDir, String absolutePath, String status, int dependencies,
                         int dependenciesWithOverlaps, int overlapFileNames, int overlapRows,
                         List<String> dependenciesWithoutFiles) {
    }

    public record Result(Path reportDir, Path routesCsv, Path resourceCsv, List<Target> targets, List<Overlap> overlaps,
                         List<ResourceRow> resources, long otherFolderFiles, List<String> warnings,
                         boolean inputsComplete) {
        /** False when the inputs are incomplete, or a target or a dependency has no file list. */
        public boolean complete() {
            return inputsComplete && targets.stream().allMatch(t -> t.status().equals("FOUND") && t.dependenciesWithoutFiles().isEmpty());
        }
    }

    /** Shortest route to an extension, its order of appearance and its absolute folder ("" when unknown). */
    record Reach(int depth, String route, int order, String absolutePath) {
        String name() {
            int i = route.lastIndexOf(ROUTE_SEPARATOR);
            return i < 0 ? route : route.substring(i + ROUTE_SEPARATOR.length());
        }
    }

    private ResourceOverlap() {
    }

    public static Result run(Options o) throws IOException {
        List<String> warnings = new ArrayList<>();
        boolean inputsComplete = true;

        // 1) extension-dependency-tree-analyzer
        // dependency-routes.csv first: it has the absolute folder of every level (route-ends.csv only of both ends).
        Path routesCsv = ReportLocator.locate(o.dependencyTree(), List.of(ROUTES_CSV, ROUTE_ENDS_CSV), TREE_TOOL);
        Path treeDir = routesCsv.getParent();
        if (routesCsv.getFileName().toString().equalsIgnoreCase(ROUTE_ENDS_CSV) && Files.isRegularFile(treeDir.resolve(ROUTES_CSV)))
            routesCsv = treeDir.resolve(ROUTES_CSV);
        Map<String, String> treeSummary = ReportLocator.summary(treeDir);
        if ("false".equalsIgnoreCase(treeSummary.get("inputs_complete"))) {
            warnings.add(TREE_TOOL + " summary.csv: inputs_complete=false (some dependencies may be missing)");
            inputsComplete = false;
        }
        String depthLimit = treeSummary.get("routes_DEPTH_LIMIT");
        if (depthLimit != null && !depthLimit.equals("0"))
            warnings.add(TREE_TOOL + " summary.csv: routes_DEPTH_LIMIT=" + depthLimit + " (extensions below level30 were not followed)");
        Map<String, Map<String, Reach>> routes = readRoutes(routesCsv);
        // Absolute folder of each extension (one folder per name in the tree).
        Map<String, String> folders = new LinkedHashMap<>();
        for (Map<String, Reach> reaches : routes.values())
            for (Map.Entry<String, Reach> e : reaches.entrySet())
                if (!e.getValue().absolutePath().isEmpty()) folders.putIfAbsent(e.getKey(), e.getValue().absolutePath());
        Map<String, String> treeDirs = readTreeTargets(treeDir);
        if (!o.scopes().isEmpty() && treeDirs.isEmpty())
            throw new IOException("no relative path of the start extensions (targets.csv or dependency-routes.csv of "
                    + TREE_TOOL + ") in " + treeDir + ": the scope condition cannot be used");

        // 2) targets
        List<String[]> targets = new ArrayList<>(); // {name, status}
        Set<String> wanted = new LinkedHashSet<>();
        for (String n : o.names()) wanted.add(key(n));
        for (Map<String, Reach> reaches : routes.values()) {
            String name = reaches.values().iterator().next().route();
            if (!wanted.isEmpty() && !wanted.contains(key(name))) continue;
            if (!o.scopes().isEmpty() && o.scopes().stream().noneMatch(s -> under(treeDirs.getOrDefault(key(name), ""), s)))
                continue;
            targets.add(new String[]{name, "FOUND"});
        }
        for (String n : o.names())
            if (!routes.containsKey(key(n))) {
                targets.add(new String[]{n, "NOT_IN_TREE"});
                warnings.add("'" + n + "' is not a start extension of " + routesCsv + ": no dependency is known");
            }
        if (targets.isEmpty()) warnings.add("no target extension matches the conditions (names, scopes)");

        // Dependencies of each target (every extension on its routes), and every extension whose files are needed.
        Map<String, List<Reach>> deps = new LinkedHashMap<>();
        Set<String> needed = new LinkedHashSet<>();
        for (String[] t : targets) {
            List<Reach> list = new ArrayList<>();
            for (Map.Entry<String, Reach> e : routes.getOrDefault(key(t[0]), Map.of()).entrySet()) {
                Reach r = e.getValue();
                if (r.depth() == 0) continue;
                list.add(r);
                needed.add(e.getKey());
            }
            list.sort((a, b) -> a.depth() != b.depth() ? Integer.compare(a.depth(), b.depth()) : Integer.compare(a.order(), b.order()));
            deps.put(t[0], list);
            needed.add(key(t[0]));
        }

        // 3) extension-resource-analyzer (only the extensions needed)
        Path resourceCsv = ReportLocator.locate(o.resourceReport(), "resource-files.csv", RESOURCE_TOOL);
        Map<String, String> resourceSummary = ReportLocator.summary(resourceCsv.getParent());
        if ("false".equalsIgnoreCase(resourceSummary.get("scan_complete"))) {
            warnings.add(RESOURCE_TOOL + " summary.csv: scan_complete=false (some folders could not be read)");
            inputsComplete = false;
        }
        if ("true".equalsIgnoreCase(resourceSummary.get("accelerator_resource_only")))
            warnings.add(RESOURCE_TOOL + " was run with --accelerator-only: extensions without jsp/css/js files have no file list");
        Map<String, ExtensionFiles> files = new LinkedHashMap<>();
        try (Csv.Reader reader = Csv.open(resourceCsv)) {
            Map<String, Integer> h = header(reader, resourceCsv, "extension", "file_path", "relative_path", "file_name");
            List<String> r;
            while ((r = reader.next()) != null) {
                if (Csv.blank(r)) continue;
                String ext = key(get(r, h, "extension"));
                if (!needed.contains(ext)) continue;
                ExtensionFiles f = files.computeIfAbsent(ext, k -> new ExtensionFiles());
                String folder = folders.get(ext);
                String filePath = get(r, h, "file_path");
                String rel = get(r, h, "relative_path").replace('\\', '/');
                String name = get(r, h, "file_name");
                String lowerName = name.toLowerCase(Locale.ROOT);
                String fileExt = get(r, h, "file_extension");
                if (!h.containsKey("file_extension")) {
                    int dot = name.lastIndexOf('.');
                    fileExt = dot > 0 && dot < name.length() - 1 ? name.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
                }
                String status;
                if (folder != null && !inFolder(filePath, folder)) {
                    // Same extension name, another folder: not this extension.
                    status = OTHER_FOLDER;
                    f.otherFolder++;
                    String extDir = get(r, h, "extension_relative_dir");
                    f.otherFolders.add(extDir.isEmpty() ? parentOf(filePath, rel) : extDir);
                } else {
                    if (f.relativeDir.isEmpty()) f.relativeDir = get(r, h, "extension_relative_dir");
                    f.files++;
                    if (!o.includeGenerated() && generated(rel, get(r, h, "generated_source"))) status = GENERATED_SOURCE;
                    else if (o.excludedNames().contains(lowerName)) status = EXCLUDED_NAME;
                    else if (inExcludedDir(rel, o.excludedDirs())) status = EXCLUDED_DIR;
                    else status = COMPARED;
                }
                FileEntry entry = new FileEntry(name, fileExt, rel, filePath, status);
                if (o.allResources()) f.all.add(entry);
                if (!status.equals(COMPARED)) continue;
                f.compared++;
                f.byName.computeIfAbsent(lowerName, k -> new ArrayList<>()).add(entry);
            }
        }
        long otherFolderFiles = 0;
        for (Map.Entry<String, ExtensionFiles> e : files.entrySet()) {
            ExtensionFiles f = e.getValue();
            otherFolderFiles += f.otherFolder;
            if (f.otherFolder > 0)
                warnings.add(e.getKey() + ": " + f.otherFolder + " file(s) of the same extension name in another folder ("
                        + String.join(";", f.otherFolders) + ") are not compared; its folder in " + TREE_TOOL + " is "
                        + folders.get(e.getKey()));
        }
        List<String> unchecked = new ArrayList<>();
        for (String ext : needed) if (!folders.containsKey(ext) && files.containsKey(ext)) unchecked.add(ext);
        if (!unchecked.isEmpty())
            warnings.add("absolute folder unknown in " + routesCsv.getFileName() + " (run " + TREE_TOOL + " again for the"
                    + " level paths), compared by name only: " + String.join(";", unchecked));

        // 4) overlaps
        List<Target> result = new ArrayList<>();
        List<Overlap> overlaps = new ArrayList<>();
        List<ResourceRow> resources = new ArrayList<>();
        for (String[] t : targets) {
            String name = t[0];
            ExtensionFiles own = present(files.get(key(name)));
            String dir = own != null && !own.relativeDir.isEmpty() ? own.relativeDir : treeDirs.getOrDefault(key(name), "");
            String abs = folders.getOrDefault(key(name), "");
            String status = t[1];
            if (status.equals("FOUND") && own == null) {
                status = "NO_RESOURCE_FILES";
                warnings.add("'" + name + "' has no files in " + resourceCsv.getFileName() + " (not scanned by " + RESOURCE_TOOL + ")");
            }
            List<String> withoutFiles = new ArrayList<>();
            Set<String> overlapNames = new LinkedHashSet<>();
            int depsWithOverlaps = 0, rows = 0;
            if (o.allResources() && files.containsKey(key(name))) {
                for (FileEntry fe : files.get(key(name)).all) {
                    List<String> with = new ArrayList<>();
                    if (fe.status().equals(COMPARED))
                        for (Reach dep : deps.getOrDefault(name, List.of())) {
                            ExtensionFiles other = present(files.get(key(dep.name())));
                            if (other != null && other.byName.containsKey(fe.key())) with.add(dep.name());
                        }
                    resources.add(new ResourceRow(name, "TARGET", name, abs, 0, name, fe, !with.isEmpty(), String.join(";", with)));
                }
            }
            for (Reach dep : deps.getOrDefault(name, List.of())) {
                if (o.allResources() && files.containsKey(key(dep.name())))
                    for (FileEntry fe : files.get(key(dep.name())).all) {
                        boolean hit = fe.status().equals(COMPARED) && own != null && own.byName.containsKey(fe.key());
                        resources.add(new ResourceRow(name, "DEPENDENCY", dep.name(), folders.getOrDefault(key(dep.name()), ""),
                                dep.depth(), dep.route(), fe, hit, hit ? name : ""));
                    }
                ExtensionFiles other = present(files.get(key(dep.name())));
                if (other == null) {
                    withoutFiles.add(dep.name());
                    continue;
                }
                if (own == null) continue;
                boolean any = false;
                for (Map.Entry<String, List<FileEntry>> e : own.byName.entrySet()) {
                    List<FileEntry> theirs = other.byName.get(e.getKey());
                    if (theirs == null) continue;
                    any = true;
                    overlapNames.add(e.getKey());
                    for (FileEntry mine : e.getValue())
                        for (FileEntry their : theirs) {
                            overlaps.add(new Overlap(name, dir, abs, mine, dep.name(), other.relativeDir,
                                    folders.getOrDefault(key(dep.name()), ""), their, dep.depth() == 1 ? DIRECT : INDIRECT,
                                    dep.depth(), dep.route()));
                            rows++;
                        }
                }
                if (any) depsWithOverlaps++;
            }
            if (!withoutFiles.isEmpty())
                warnings.add("'" + name + "': dependencies without files in " + resourceCsv.getFileName() + " (not compared): "
                        + String.join(";", withoutFiles));
            result.add(new Target(name, dir, abs, status, deps.getOrDefault(name, List.of()).size(), depsWithOverlaps,
                    overlapNames.size(), rows, withoutFiles));
        }

        Result r = new Result(null, routesCsv, resourceCsv, result, overlaps, resources, otherFolderFiles, warnings, inputsComplete);
        Path dir = write(r, o);
        return new Result(dir, routesCsv, resourceCsv, result, overlaps, resources, otherFolderFiles, warnings, inputsComplete);
    }

    /** The files of an extension, or null when it has none in its folder. */
    private static ExtensionFiles present(ExtensionFiles f) {
        return f == null || f.files == 0 ? null : f;
    }

    /** Whether the file is under the folder (separators and case ignored). */
    static boolean inFolder(String filePath, String folder) {
        String f = normalize(filePath), d = normalize(folder);
        return f.startsWith(d + "/");
    }

    static String normalize(String path) {
        String p = path.trim().replace('\\', '/').toLowerCase(Locale.ROOT);
        while (p.endsWith("/")) p = p.substring(0, p.length() - 1);
        return p;
    }

    /** Folder of the extension from a file path and its path relative to the extension. */
    private static String parentOf(String filePath, String relativePath) {
        String f = filePath.replace('\\', '/'), rel = relativePath.replace('\\', '/');
        return f.toLowerCase(Locale.ROOT).endsWith("/" + rel.toLowerCase(Locale.ROOT))
                ? f.substring(0, f.length() - rel.length() - 1) : f;
    }

    static boolean generated(String rel, String generatedSource) {
        return "TRUE".equalsIgnoreCase(generatedSource) || rel.startsWith("web/addonsrc/") || rel.startsWith("web/commonwebsrc/");
    }

    static boolean inExcludedDir(String rel, Set<String> excludedDirs) {
        if (excludedDirs.isEmpty()) return false;
        String[] parts = rel.toLowerCase(Locale.ROOT).split("/");
        for (int i = 0; i < parts.length - 1; i++) if (excludedDirs.contains(parts[i])) return true;
        return false;
    }

    /**
     * Start extension -> every extension on its routes (key: lower case name; the start extension first, depth 0)
     * with the shortest route to it (the first one in the file among those of that length). Reads route-ends.csv
     * (column route) or dependency-routes.csv (level1, level2, ...). Labels such as " (custom)" are removed.
     */
    static Map<String, Map<String, Reach>> readRoutes(Path csv) throws IOException {
        Map<String, Map<String, Reach>> routes = new LinkedHashMap<>();
        try (Csv.Reader reader = Csv.open(csv)) {
            List<String> header = reader.next();
            if (header == null) throw new IOException("Empty CSV: " + csv);
            int extension = header.indexOf("extension");
            if (extension < 0) throw new IOException("Column 'extension' missing in " + csv);
            int route = header.indexOf("route");
            List<Integer> levels = new ArrayList<>(), levelPaths = new ArrayList<>();
            for (int i = 1; header.contains("level" + i); i++) {
                levels.add(header.indexOf("level" + i));
                levelPaths.add(header.indexOf("level" + i + "_absolute_path"));
            }
            if (route < 0 && levels.isEmpty())
                throw new IOException("Column 'route' (" + ROUTE_ENDS_CSV + ") or 'level1' (" + ROUTES_CSV + ") missing in " + csv);
            int startPath = header.indexOf("absolute_path"), endPath = header.indexOf("route_end_absolute_path");
            List<String> record;
            while ((record = reader.next()) != null) {
                if (Csv.blank(record) || extension >= record.size()) continue;
                String start = name(record.get(extension));
                if (start.isEmpty()) continue;
                String startAbs = value(record, startPath);
                List<String> path = new ArrayList<>(), paths = new ArrayList<>();
                if (route >= 0) {
                    String[] parts = route < record.size() ? record.get(route).split(Pattern.quote(ROUTE_SEPARATOR.trim())) : new String[0];
                    for (int i = 1; i < parts.length; i++) {
                        path.add(name(parts[i]));
                        paths.add(i == parts.length - 1 ? value(record, endPath) : ""); // route-ends.csv: only the end
                    }
                } else {
                    for (int i = 0; i < levels.size(); i++) {
                        path.add(value(record, levels.get(i)).isEmpty() ? "" : name(record.get(levels.get(i))));
                        paths.add(value(record, levelPaths.get(i)));
                    }
                }
                Map<String, Reach> reaches = routes.computeIfAbsent(key(start),
                        k -> new LinkedHashMap<>(Map.of(k, new Reach(0, start, 0, startAbs))));
                StringBuilder joined = new StringBuilder(start);
                int depth = 0;
                for (int i = 0; i < path.size(); i++) {
                    String n = path.get(i);
                    if (n.isEmpty()) break;
                    depth++;
                    joined.append(ROUTE_SEPARATOR).append(n);
                    Reach old = reaches.get(key(n));
                    String abs = paths.get(i);
                    if (old == null) reaches.put(key(n), new Reach(depth, joined.toString(), reaches.size(), abs));
                    else if (depth < old.depth())
                        reaches.put(key(n), new Reach(depth, joined.toString(), old.order(), abs.isEmpty() ? old.absolutePath() : abs));
                    else if (old.absolutePath().isEmpty() && !abs.isEmpty())
                        reaches.put(key(n), new Reach(old.depth(), old.route(), old.order(), abs));
                }
            }
        }
        return routes;
    }

    private static String value(List<String> record, int index) {
        return index < 0 || index >= record.size() ? "" : record.get(index).trim();
    }

    /** Start extension (key) -> relative path, from targets.csv of the tree result, else dependency-routes.csv. */
    static Map<String, String> readTreeTargets(Path treeDir) throws IOException {
        Map<String, String> paths = new LinkedHashMap<>();
        Path targets = treeDir.resolve("targets.csv");
        Path source = Files.isRegularFile(targets) ? targets : treeDir.resolve(ROUTES_CSV);
        if (!Files.isRegularFile(source)) return paths;
        try (Csv.Reader reader = Csv.open(source)) {
            List<String> header = reader.next();
            if (header == null) return paths;
            int ext = header.indexOf("extension"), rel = header.indexOf("relative_path");
            if (ext < 0 || rel < 0) return paths;
            List<String> r;
            while ((r = reader.next()) != null)
                if (!Csv.blank(r) && r.size() > Math.max(ext, rel))
                    paths.putIfAbsent(key(name(r.get(ext))), r.get(rel).replace('\\', '/'));
        }
        return paths;
    }

    private static Path write(Result r, Options o) throws IOException {
        Files.createDirectories(o.outRoot());
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Path dir = Files.createTempDirectory(o.outRoot(), timestamp + "_").toAbsolutePath().normalize();
        try (BufferedWriter out = Csv.writer(dir.resolve("overlaps.csv"))) {
            Csv.row(out, "overlap_file_name", "file_extension", "target_extension", "target_extension_relative_dir",
                    "target_extension_absolute_path", "target_relative_path", "target_file_path", "dependency_extension",
                    "dependency_extension_relative_dir", "dependency_extension_absolute_path", "dependency_relative_path",
                    "dependency_file_path", "dependency_type", "depth", "route");
            for (Overlap v : r.overlaps())
                Csv.row(out, v.targetFile().name(), v.targetFile().fileExtension(), v.target(), v.targetDir(),
                        v.targetAbsolute(), v.targetFile().relativePath(), v.targetFile().filePath(), v.dependency(),
                        v.dependencyDir(), v.dependencyAbsolute(), v.dependencyFile().relativePath(),
                        v.dependencyFile().filePath(), v.type(), v.depth(), v.route());
        }
        if (o.allResources())
            try (BufferedWriter out = Csv.writer(dir.resolve("all-resources.csv"))) {
                Csv.row(out, "target_extension", "role", "extension", "extension_absolute_path", "depth", "route",
                        "file_name", "file_extension", "relative_path", "file_path", "compare_status", "overlap", "overlap_with");
                for (ResourceRow v : r.resources())
                    Csv.row(out, v.target(), v.role(), v.extension(), v.extensionAbsolute(), v.depth(), v.route(),
                            v.file().name(), v.file().fileExtension(), v.file().relativePath(), v.file().filePath(),
                            v.file().status(), v.overlap() ? "TRUE" : "FALSE", v.overlapWith());
            }
        try (BufferedWriter out = Csv.writer(dir.resolve("targets.csv"))) {
            Csv.row(out, "target_extension", "relative_dir", "absolute_path", "status", "dependencies",
                    "dependencies_with_overlaps", "overlap_file_names", "overlap_rows", "dependencies_without_files");
            for (Target t : r.targets())
                Csv.row(out, t.name(), t.relativeDir(), t.absolutePath(), t.status(), t.dependencies(), t.dependenciesWithOverlaps(),
                        t.overlapFileNames(), t.overlapRows(), String.join(";", t.dependenciesWithoutFiles()));
        }
        try (BufferedWriter out = Csv.writer(dir.resolve("summary.csv"))) {
            Csv.row(out, "metric", "value");
            Csv.row(out, "routes_csv", r.routesCsv());
            Csv.row(out, "resource_files_csv", r.resourceCsv());
            Csv.row(out, "condition_names", String.join(";", o.names()));
            Csv.row(out, "condition_scopes", String.join(";", o.scopes()));
            Csv.row(out, "excluded_file_names", String.join(";", o.excludedNames()));
            Csv.row(out, "excluded_dirs", String.join(";", o.excludedDirs()));
            Csv.row(out, "include_generated_sources", o.includeGenerated());
            Csv.row(out, "all_resources", o.allResources());
            Csv.row(out, "all_resources_rows", r.resources().size());
            Csv.row(out, "target_extensions", r.targets().size());
            Csv.row(out, "targets_with_overlaps", r.targets().stream().filter(t -> t.overlapRows() > 0).count());
            Csv.row(out, "overlap_rows", r.overlaps().size());
            Csv.row(out, "files_in_other_folders", r.otherFolderFiles());
            Csv.row(out, "inputs_complete", r.inputsComplete());
            Csv.row(out, "complete", r.complete());
            for (String w : r.warnings()) Csv.row(out, "warning", w);
        }
        return dir;
    }

    private static Map<String, Integer> header(Csv.Reader reader, Path file, String... required) throws IOException {
        List<String> h = reader.next();
        if (h == null) throw new IOException("Empty CSV: " + file);
        Map<String, Integer> index = new LinkedHashMap<>();
        for (int i = 0; i < h.size(); i++) index.putIfAbsent(h.get(i).trim(), i);
        for (String c : required) if (!index.containsKey(c)) throw new IOException("Column '" + c + "' missing in " + file);
        return index;
    }

    private static String get(List<String> r, Map<String, Integer> h, String column) {
        Integer i = h.get(column);
        return i == null || i >= r.size() ? "" : r.get(i);
    }

    static boolean under(String relativeDir, String scope) {
        String r = relativeDir.toLowerCase(Locale.ROOT);
        return r.equals(scope) || r.startsWith(scope + "/");
    }

    /** Extension name without the label of extension-dependency-tree-analyzer. */
    static String name(String labelled) {
        return LABEL.matcher(labelled.trim()).replaceFirst("").trim();
    }

    private static String key(String name) {
        return name(name).toLowerCase(Locale.ROOT);
    }
}
