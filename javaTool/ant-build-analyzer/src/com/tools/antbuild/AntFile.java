package com.tools.antbuild;

import java.nio.file.Path;

/** One parsed Ant build file (root element {@code <project>}). */
final class AntFile {
    final Path path;
    /** Path shown in the reports: relative to the scanned root folder, with '/'. */
    final String rel;
    final XmlNode root;

    AntFile(Path path, String rel, XmlNode root) {
        this.path = path;
        this.rel = rel;
        this.root = root;
        root.walk(n -> n.file = this);
    }

    String project() {
        String n = root.attr("name");
        return n == null ? "" : n;
    }
}
