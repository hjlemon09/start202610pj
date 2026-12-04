package com.sapcommerce.archive;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Finds JAR/WAR files stored inside JAR/WAR files, recursively, and builds one tree per filesystem archive.
 * <p>
 * Nothing is extracted to disk and no code is executed: the top-level archive is listed through its central directory,
 * and each nested archive is read as a stream inside its parent's stream. Recursion stops at {@link #MAX_DEPTH}.
 */
public final class NestedArchiveScanner {
    /** Deepest nesting level that is opened (1 = an archive directly inside the filesystem archive). */
    public static final int MAX_DEPTH = 10;

    /**
     * One archive in the tree. {@code depth} 0 is the filesystem archive itself; {@code entryName} is the entry name
     * inside the parent ("" for depth 0); {@code archivePath} is the full chain, e.g. {@code C:/x/a.war!/WEB-INF/lib/b.jar}.
     */
    public static final class Node {
        private final String archivePath, entryName, type;
        private final int depth;
        private long sizeBytes = -1;
        private String status = "OK", error = "";
        private final List<Node> children = new ArrayList<>();

        Node(String archivePath, String entryName, String type, int depth) {
            this.archivePath = archivePath;
            this.entryName = entryName;
            this.type = type;
            this.depth = depth;
        }

        public String archivePath() { return archivePath; }
        public String entryName() { return entryName; }
        public String fileName() {
            int slash = entryName.lastIndexOf('/');
            return slash < 0 ? entryName : entryName.substring(slash + 1);
        }
        public String type() { return type; }
        public int depth() { return depth; }
        /** Uncompressed size in bytes; -1 when unknown. */
        public long sizeBytes() { return sizeBytes; }
        /** OK, READ_ERROR or DEPTH_LIMIT (nested archive found but not opened). */
        public String status() { return status; }
        public String error() { return error; }
        public List<Node> children() { return Collections.unmodifiableList(children); }
        public int totalDescendants() {
            int n = children.size();
            for (Node c : children) n += c.totalDescendants();
            return n;
        }
        public int maxDepth() {
            int d = depth;
            for (Node c : children) d = Math.max(d, c.maxDepth());
            return d;
        }
        /** This node and every descendant in pre-order (parent before children, entry order). */
        public List<Node> flatten() {
            List<Node> out = new ArrayList<>();
            flattenInto(out);
            return out;
        }
        private void flattenInto(List<Node> out) {
            out.add(this);
            for (Node c : children) c.flattenInto(out);
        }
    }

    /** {@code root}: tree of one filesystem archive; {@code archive}: its row in archives.csv. */
    public record Tree(ArchiveScanner.Archive archive, Node root) {
        public boolean hasNested() { return !root.children().isEmpty(); }
    }

    public record Result(List<Tree> trees, List<ArchiveScanner.Issue> issues) {
        public List<Tree> withNested() { return trees.stream().filter(Tree::hasNested).toList(); }
        public long nestedTotal() { return trees.stream().mapToLong(t -> t.root().totalDescendants()).sum(); }
        public int maxDepth() { return trees.stream().mapToInt(t -> t.root().maxDepth()).max().orElse(0); }
        public Tree treeOf(ArchiveScanner.Archive a) {
            return trees.stream().filter(t -> t.archive() == a).findFirst().orElse(null);
        }
    }

    private NestedArchiveScanner() { }

    /** Builds a tree for every readable archive of {@code scan}; unreadable ones were already reported by the scan. */
    public static Result scan(ArchiveScanner.Result scan) {
        List<Tree> trees = new ArrayList<>();
        List<ArchiveScanner.Issue> issues = new ArrayList<>();
        for (ArchiveScanner.Archive a : scan.archives()) {
            Node root = new Node(ArchiveScanner.slash(a.path()), "", a.type(), 0);
            root.sizeBytes = a.sizeBytes();
            if (!"OK".equals(a.status())) {
                root.status = a.status();
                root.error = a.error();
            } else {
                scanFile(a.path(), root, issues);
            }
            trees.add(new Tree(a, root));
        }
        return new Result(List.copyOf(trees), List.copyOf(issues));
    }

    private static void scanFile(Path file, Node root, List<ArchiveScanner.Issue> issues) {
        try (ZipFile zip = new ZipFile(file.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                String type = archiveType(e);
                if (type == null) continue;
                Node child = child(root, e.getName(), type);
                if (child.depth > MAX_DEPTH) {
                    limit(child, file, issues);
                    continue;
                }
                try (InputStream in = zip.getInputStream(e)) {
                    scanStream(in, child, file, issues);
                } catch (IOException | RuntimeException ex) {
                    fail(child, file, ex, issues);
                }
            }
        } catch (IOException | RuntimeException e) {
            root.status = "READ_ERROR";
            root.error = e.toString();
            issues.add(new ArchiveScanner.Issue(file, "READ_NESTED_ARCHIVE", root.archivePath + ": " + e));
        }
    }

    /** Reads one nested archive from {@code in} (its parent's entry stream), recursing into its own nested archives. */
    private static void scanStream(InputStream in, Node node, Path file, List<ArchiveScanner.Issue> issues) {
        CountingInputStream counted = new CountingInputStream(in);
        try {
            ZipInputStream zip = new ZipInputStream(new NonClosingInputStream(counted));
            boolean any = false;
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                any = true;
                String type = archiveType(e);
                if (type == null) continue;
                Node child = child(node, e.getName(), type);
                if (child.depth > MAX_DEPTH) {
                    limit(child, file, issues);
                    continue;
                }
                scanStream(zip, child, file, issues);
            }
            if (!any) throw new IOException("no ZIP entries (not a ZIP archive, or empty)");
            counted.transferTo(java.io.OutputStream.nullOutputStream()); // remaining bytes (central directory) for the size
            node.sizeBytes = counted.count;
        } catch (IOException | RuntimeException e) {
            fail(node, file, e, issues);
        }
    }

    private static Node child(Node parent, String entryName, String type) {
        Node child = new Node(parent.archivePath + "!/" + entryName, entryName, type, parent.depth + 1);
        parent.children.add(child);
        return child;
    }

    private static void limit(Node node, Path file, List<ArchiveScanner.Issue> issues) {
        node.status = "DEPTH_LIMIT";
        node.error = "nesting deeper than " + MAX_DEPTH + " is not opened";
        issues.add(new ArchiveScanner.Issue(file, "NESTED_DEPTH_LIMIT", node.archivePath));
    }

    private static void fail(Node node, Path file, Exception e, List<ArchiveScanner.Issue> issues) {
        node.status = "READ_ERROR";
        node.error = e.toString();
        issues.add(new ArchiveScanner.Issue(file, "READ_NESTED_ARCHIVE", node.archivePath + ": " + e));
    }

    /** "JAR" / "WAR" for a file entry named *.jar / *.war (case-insensitive), else null. */
    static String archiveType(ZipEntry e) {
        if (e.isDirectory()) return null;
        String name = e.getName().toLowerCase(Locale.ROOT);
        return name.endsWith(".jar") ? "JAR" : name.endsWith(".war") ? "WAR" : null;
    }

    private static final class CountingInputStream extends FilterInputStream {
        long count;

        CountingInputStream(InputStream in) { super(in); }

        @Override public int read() throws IOException {
            int b = super.read();
            if (b >= 0) count++;
            return b;
        }

        @Override public int read(byte[] b, int off, int len) throws IOException {
            int n = super.read(b, off, len);
            if (n > 0) count += n;
            return n;
        }

        @Override public long skip(long n) throws IOException {
            long s = super.skip(n);
            count += s;
            return s;
        }
    }

    /** Lets a nested ZipInputStream be abandoned without closing the parent's stream. */
    private static final class NonClosingInputStream extends FilterInputStream {
        NonClosingInputStream(InputStream in) { super(in); }

        @Override public void close() { }
    }
}
