package com.sapcommerce.deptree;

import java.io.BufferedWriter;
import java.io.IOException;

/** Writes targets.csv and summary.csv (the tree and the routes are written while walking). */
final class ReportWriter {
    private ReportWriter() {
    }

    static void write(ExtensionDependencyTree.Result r) throws IOException {
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("targets.csv"))) {
            Csv.row(out, "extension_no", "extension", "label", "status", "selection_status", "relative_path", "absolute_path",
                    "route_count", "max_depth", "leaf_routes", "not_found_routes", "cycle_routes", "depth_limit_routes",
                    "reachable_extension_count");
            for (ExtensionDependencyTree.Target t : r.targets()) {
                ExtensionDependencyTree.Extension e = t.extension;
                Csv.row(out, t.number() == 0 ? "" : t.number(), t.name(), e == null ? "" : e.label(), t.status(), e == null ? "" : e.selectionStatus(), e == null ? "" : e.relativeDir(),
                        e == null ? "" : e.absolutePath(), t.routes(), t.maxDepth(), t.leaf, t.notFound, t.cycle,
                        t.depthLimit, t.reachableCount());
            }
        }
        ExtensionDependencyTree.Options o = r.options();
        try (BufferedWriter out = Csv.writer(r.reportDir().resolve("summary.csv"))) {
            Csv.row(out, "metric", "value");
            Csv.row(out, "extension_activation_csv", r.activationCsv());
            Csv.row(out, "dependencies_csv", r.dependenciesCsv());
            Csv.row(out, "condition_names", String.join(";", o.names()));
            Csv.row(out, "condition_scopes", String.join(";", o.scopes()));
            Csv.row(out, "condition_active_only", o.activeOnly());
            Csv.row(out, "max_levels", ExtensionDependencyTree.MAX_LEVELS);
            Csv.row(out, "target_extensions", r.targets().stream().filter(t -> t.status().equals("FOUND")).count());
            Csv.row(out, "targets_not_in_report", r.targets().stream().filter(t -> t.status().equals("NOT_IN_REPORT")).count());
            Csv.row(out, "routes", r.routes());
            Csv.row(out, "routes_LEAF", r.targets().stream().mapToLong(t -> t.leaf).sum());
            Csv.row(out, "routes_NOT_FOUND", r.targets().stream().mapToLong(t -> t.notFound).sum());
            Csv.row(out, "routes_CYCLE", r.targets().stream().mapToLong(t -> t.cycle).sum());
            Csv.row(out, "routes_DEPTH_LIMIT", r.targets().stream().mapToLong(t -> t.depthLimit).sum());
            Csv.row(out, "max_depth", r.targets().stream().mapToInt(ExtensionDependencyTree.Target::maxDepth).max().orElse(0));
            Csv.row(out, "inputs_complete", r.inputsComplete());
            Csv.row(out, "complete", r.complete());
            for (String w : r.warnings()) Csv.row(out, "warning", w);
        }
    }
}
