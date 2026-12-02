package com.sapcommerce.archive;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.*;
import java.util.jar.*;

/** Filesystem inventory; archives are inspected without extracting or executing entries. */
public final class ArchiveScanner {
    public record Archive(Path path, String relativePath, String type, long sizeBytes,
                          String modifiedUtc, Integer entryCount, String title, String version,
                          String vendor, String mainClass, String status, String error) { }
    public record Issue(Path path, String operation, String detail) { }
    public record Result(Path root, Instant started, Instant finished, long visitedFiles,
                         List<Archive> archives, List<Issue> issues) {
        public boolean complete() {
            return issues.stream().noneMatch(i -> !i.operation().equals("READ_ARCHIVE") && !i.operation().equals("LINK"));
        }
        public boolean metadataComplete() { return issues.stream().allMatch(i -> i.operation().equals("LINK")); }
    }

    private ArchiveScanner() { }

    public static Result scan(Path input) throws IOException {
        Path root = input.toAbsolutePath().normalize();
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS))
            throw new IllegalArgumentException("Root must be an existing directory (not a symbolic link): " + root);
        Instant started = Instant.now();
        List<Archive> archives = new ArrayList<>();
        List<Issue> issues = new ArrayList<>();
        long visited = 0;
        Deque<Path> pending = new ArrayDeque<>();
        pending.push(root);
        while (!pending.isEmpty()) {
            Path path = pending.pop();
            BasicFileAttributes attrs;
            try {
                // Inspect the entry itself before opening directories. In particular, do not
                // resolve broken junction targets while deciding whether to skip a path.
                attrs = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            } catch (IOException | SecurityException e) {
                issues.add(new Issue(path, "VISIT", e.toString()));
                continue;
            }
            // Windows junctions have both isOther and isDirectory set (same as resource-analyzer).
            if (attrs.isSymbolicLink() || (attrs.isOther() && attrs.isDirectory())) {
                issues.add(new Issue(path, "LINK", "Symbolic link or junction (not followed)"));
            } else if (attrs.isOther()) {
                issues.add(new Issue(path, "OTHER", "Not a regular file or directory"));
            } else if (attrs.isDirectory()) {
                try (DirectoryStream<Path> children = Files.newDirectoryStream(path)) {
                    for (Path child : children) pending.push(child);
                } catch (IOException | DirectoryIteratorException | SecurityException e) {
                    issues.add(new Issue(path, "LIST_DIRECTORY", e.toString()));
                }
            } else if (attrs.isRegularFile()) {
                visited++;
                String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
                if (name.endsWith(".jar") || name.endsWith(".war")) {
                    String type = name.endsWith(".jar") ? "JAR" : "WAR";
                    archives.add(inspect(root, path, type, attrs, issues));
                }
            }
        }
        archives.sort(Comparator.comparing(a -> a.path().toString()));
        issues.sort(Comparator.comparing(i -> i.path().toString()));
        return new Result(root, started, Instant.now(), visited, List.copyOf(archives), List.copyOf(issues));
    }

    private static Archive inspect(Path root, Path file, String type, BasicFileAttributes attrs, List<Issue> issues) {
        Integer entries = null;
        String title = "", version = "", vendor = "", mainClass = "", status = "OK", error = "";
        try (JarFile jar = new JarFile(file.toFile(), false)) {
            entries = jar.size();
            Manifest manifest = jar.getManifest();
            if (manifest != null) {
                Attributes a = manifest.getMainAttributes();
                title = value(a, Attributes.Name.IMPLEMENTATION_TITLE);
                version = value(a, Attributes.Name.IMPLEMENTATION_VERSION);
                vendor = value(a, Attributes.Name.IMPLEMENTATION_VENDOR);
                mainClass = value(a, Attributes.Name.MAIN_CLASS);
            }
        } catch (IOException | SecurityException e) {
            status = "READ_ERROR";
            error = e.toString();
            issues.add(new Issue(file, "READ_ARCHIVE", error));
        }
        return new Archive(file, slash(root.relativize(file)), type, attrs.size(),
                attrs.lastModifiedTime().toInstant().toString(), entries, title, version, vendor, mainClass, status, error);
    }

    private static String value(Attributes a, Attributes.Name name) {
        return Objects.toString(a.getValue(name), "");
    }

    public static String slash(Path path) { return path.toString().replace('\\', '/'); }
}
