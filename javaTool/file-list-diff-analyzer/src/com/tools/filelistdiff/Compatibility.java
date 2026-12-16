package com.tools.filelistdiff;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Checks whether two reports can be compared, and decides how files are compared ({@link Basis}). Problems that make
 * the comparison meaningless are errors (exit code 2); the rest are warnings written to summary.csv and the console.
 */
final class Compatibility {
    /** How a file present in both reports with the same size is judged. */
    enum Basis {
        /** Both reports have SHA-256: same hash = UNCHANGED. */
        SHA256,
        /** No hash, same root folder: same modified time = UNCHANGED. */
        SIZE_TIME,
        /** No hash and different root folders (modified times mean nothing): same size = UNCHANGED. */
        SIZE;

        String label() {
            return name().toLowerCase(Locale.ROOT).replace('_', '-');
        }
    }

    final Basis basis;
    /** Folder creation and deletion are judged only when both reports list their folders. */
    final boolean compareDirs;
    final boolean sameRoot;
    final Set<String> excludedOnlyInBefore, excludedOnlyInAfter;
    final List<String> warnings;

    private Compatibility(Basis basis, boolean compareDirs, boolean sameRoot, Set<String> excludedOnlyInBefore,
                          Set<String> excludedOnlyInAfter, List<String> warnings) {
        this.basis = basis;
        this.compareDirs = compareDirs;
        this.sameRoot = sameRoot;
        this.excludedOnlyInBefore = excludedOnlyInBefore;
        this.excludedOnlyInAfter = excludedOnlyInAfter;
        this.warnings = List.copyOf(warnings);
    }

    /** Fails with IllegalArgumentException when the two paths are the same report. */
    static void checkDistinct(Path before, Path after) {
        if (ReportSnapshot.locate(before).equals(ReportSnapshot.locate(after)))
            throw new IllegalArgumentException("before and after are the same report: " + ReportSnapshot.locate(before));
    }

    static Compatibility check(ReportSnapshot b, ReportSnapshot a, Set<String> excludedAtComparison) {
        List<String> w = new ArrayList<>();
        for (ReportSnapshot s : List.of(b, a)) {
            if (!s.hasSummary) w.add(s.side + " report has no summary.csv: its root, settings and completeness are unknown");
            if (!s.complete) w.add(s.side + " report is not complete (some paths could not be read when it was made; see problems.csv)");
        }

        boolean sameRoot = !b.root.isEmpty() && b.root.equalsIgnoreCase(a.root);
        if (!b.root.isEmpty() && !a.root.isEmpty() && !sameRoot)
            w.add("the reports list different root folders (" + b.root + " / " + a.root + ")");

        Set<String> onlyB = new TreeSet<>(b.excludedDirs), onlyA = new TreeSet<>(a.excludedDirs);
        onlyB.removeAll(a.excludedDirs);
        onlyA.removeAll(b.excludedDirs);
        onlyB.removeAll(excludedAtComparison);
        onlyA.removeAll(excludedAtComparison);
        if (!onlyB.isEmpty() || !onlyA.isEmpty())
            w.add("the reports skipped different folders (before only: " + String.join(";", onlyB) + ", after only: "
                    + String.join(";", onlyA) + "); files under them show as created or deleted. Exclude them here too (--exclude-dir)");

        Basis basis;
        if (b.hashed && a.hashed) basis = Basis.SHA256;
        else {
            String which = !b.hashed && !a.hashed ? "neither report has" : (!b.hashed ? "the before" : "the after") + " report has no";
            if (sameRoot) {
                basis = Basis.SIZE_TIME;
                w.add(which + " SHA-256 (make reports with --hash): files are compared by size and modified time");
            } else {
                basis = Basis.SIZE;
                w.add(which + " SHA-256 and the root folders differ: files are compared by size only (a changed file of the same size shows as UNCHANGED)");
            }
        }
        if (basis == Basis.SIZE_TIME && (!b.hasMillis || !a.hasMillis))
            w.add("modified times are compared to the second (a report has no last_modified_ms)");

        boolean compareDirs = b.hasDirs && a.hasDirs;
        if (!compareDirs) w.add("folder creation and deletion are not compared (make both reports with --dirs)");

        if (!b.createdAt.isEmpty() && !a.createdAt.isEmpty() && b.createdAt.compareTo(a.createdAt) > 0)
            w.add("the before report was made after the after report (" + b.createdAt + " > " + a.createdAt + "); were they swapped?");
        return new Compatibility(basis, compareDirs, sameRoot, onlyB, onlyA, w);
    }
}
