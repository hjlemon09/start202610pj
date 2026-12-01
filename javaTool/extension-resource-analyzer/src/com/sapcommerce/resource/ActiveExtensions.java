package com.sapcommerce.resource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Activated extensions read from extension-analyzer's report (extensions.csv = selected extensions only).
 * extension-activation.csv of the same folder, when present, tells an inactive extension from an unknown name.
 */
final class ActiveExtensions {
    private static final Pattern REPORT_DIR = Pattern.compile("^\\d{8}_\\d{6}_.*");

    /** One activated extension. {@code dir} is absolute and normalized. */
    record Active(String name, Path dir, String relativeDir, String selectionStatus) {
    }

    private final Path csv;
    private Path hybrisHome;
    private String selectionComplete = "";
    private final Map<String, Active> active = new LinkedHashMap<>();
    private final Map<String, String> allStatuses = new HashMap<>();
    private boolean activationListRead;
    private final List<String> warnings = new ArrayList<>();

    private ActiveExtensions(Path csv) {
        this.csv = csv;
    }

    /**
     * {@code spec}: extensions.csv, one extension-analyzer result folder, or its reports folder (latest result folder).
     * {@code base}: HYBRIS_HOME that relative_dir is relative to; null takes hybris_home from the sibling summary.csv.
     */
    static ActiveExtensions load(Path spec, Path base) throws IOException {
        Path csv = resolve(spec);
        if (csv == null)
            throw new IOException("extensions.csv not found for " + spec.toAbsolutePath().normalize()
                    + " (run extension-analyzer first)");
        ActiveExtensions result = new ActiveExtensions(csv);

        Path summaryFile = csv.resolveSibling("summary.csv");
        Map<String, String> summary = new HashMap<>();
        if (Files.isRegularFile(summaryFile)) {
            for (Map<String, String> r : Csv.read(summaryFile, "metric", "value")) summary.put(r.get("metric"), r.get("value"));
            if ("false".equals(summary.get("scan_complete")))
                throw new IOException("extension-analyzer summary.csv says scan_complete=false (" + summaryFile
                        + "); some extensioninfo.xml could not be read, so the activated list is not reliable");
            result.selectionComplete = summary.getOrDefault("selection_complete", "");
            if ("false".equals(result.selectionComplete))
                result.warnings.add("extension-analyzer summary.csv selection_complete=false; see activation-issues.csv");
        } else {
            result.warnings.add("summary.csv not found next to " + csv + "; scan completeness not checked");
        }
        if (base == null && summary.get("hybris_home") != null && !summary.get("hybris_home").isBlank())
            base = Path.of(summary.get("hybris_home"));
        result.hybrisHome = base == null ? null : base.toAbsolutePath().normalize();

        for (Map<String, String> r : Csv.read(csv, "extension")) {
            String name = r.get("extension");
            if (name == null || name.isBlank()) continue;
            String rel = r.getOrDefault("relative_dir", "");
            String xml = r.getOrDefault("xml_path", "");
            Path dir;
            if (!rel.isEmpty()) {
                Path rp = Path.of(rel);
                if (!rp.isAbsolute() && result.hybrisHome == null)
                    throw new IOException("extensions.csv has relative_dir but HYBRIS_HOME is unknown: set HYBRIS_HOME"
                            + " in EDIT HERE (or --base)");
                dir = rp.isAbsolute() ? rp : result.hybrisHome.resolve(rp);
            } else if (!xml.isEmpty()) {
                dir = Path.of(xml).getParent();
            } else {
                result.warnings.add("extensions.csv row of '" + name + "' has neither relative_dir nor xml_path; ignored");
                continue;
            }
            result.active.put(name, new Active(name, dir.toAbsolutePath().normalize(), rel.replace('\\', '/'),
                    r.getOrDefault("selection_status", "")));
        }
        if (result.active.isEmpty())
            throw new IOException("No activated extension in " + csv + " (extension-analyzer selected_extensions="
                    + summary.getOrDefault("selected_extensions", "?") + ", selection_complete="
                    + summary.getOrDefault("selection_complete", "?") + "; see its activation-issues.csv)");

        Path activation = csv.resolveSibling("extension-activation.csv");
        if (Files.isRegularFile(activation)) {
            for (Map<String, String> r : Csv.read(activation, "extension", "selection_status"))
                result.allStatuses.put(r.get("extension"), r.get("selection_status"));
            result.activationListRead = true;
        }
        return result;
    }

    Path csv() {
        return csv;
    }

    /** HYBRIS_HOME used for relative_dir, or null. */
    Path hybrisHome() {
        return hybrisHome;
    }

    String selectionComplete() {
        return selectionComplete;
    }

    /** Activated extensions in extensions.csv order. */
    Map<String, Active> active() {
        return active;
    }

    List<String> warnings() {
        return warnings;
    }

    /**
     * Why a name is not activated: NOT_ACTIVE (defined but not selected), UNKNOWN_EXTENSION (not defined anywhere),
     * or NOT_ACTIVE_OR_UNKNOWN when extension-activation.csv is not available.
     */
    String inactiveStatus(String name) {
        if (!activationListRead) return "NOT_ACTIVE_OR_UNKNOWN";
        return allStatuses.containsKey(name) ? "NOT_ACTIVE" : "UNKNOWN_EXTENSION";
    }

    /** selection_status of extension-activation.csv for an inactive name, or "". */
    String statusOf(String name) {
        return allStatuses.getOrDefault(name, "");
    }

    private static Path resolve(Path spec) throws IOException {
        Path p = spec.toAbsolutePath().normalize();
        if (Files.isRegularFile(p)) return p;
        if (!Files.isDirectory(p)) return null;
        if (Files.isRegularFile(p.resolve("extensions.csv"))) return p.resolve("extensions.csv");
        List<Path> candidates = new ArrayList<>();
        try (var s = Files.list(p)) {
            s.filter(d -> Files.isRegularFile(d.resolve("extensions.csv"))).forEach(candidates::add);
        }
        if (candidates.isEmpty()) return null;
        // Result folders are named yyyyMMdd_HHmmss_<id>: the largest name is the latest run.
        List<Path> named = candidates.stream().filter(d -> REPORT_DIR.matcher(d.getFileName().toString()).matches()).toList();
        Path latest = !named.isEmpty() ? Collections.max(named, Comparator.comparing(d -> d.getFileName().toString()))
                : Collections.max(candidates, Comparator.comparing(d -> {
                    try {
                        return Files.getLastModifiedTime(d.resolve("extensions.csv")).toMillis();
                    } catch (IOException e) {
                        return 0L;
                    }
                }));
        return latest.resolve("extensions.csv");
    }
}
