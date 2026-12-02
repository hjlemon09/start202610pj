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
        public boolean complete() { return issues.stream().noneMatch(i -> !i.operation().equals("READ_ARCHIVE")); }
    }

    private ArchiveScanner() { }

    public static Result scan(Path input) throws IOException {
        Path root = input.toAbsolutePath().normalize();
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS))
            throw new IllegalArgumentException("Root must be an existing directory (not a symbolic link): " + root);
        Instant started = Instant.now();
        List<Archive> archives = new ArrayList<>();
        List<Issue> issues = new ArrayList<>();
        long[] visited = {0};
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (attrs.isSymbolicLink() || attrs.isOther()) {
                    issues.add(new Issue(file, "SKIP_LINK_OR_SPECIAL", "Not followed; target may contain archives"));
                } else if (attrs.isRegularFile()) {
                    visited[0]++;
                    String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
                    if (name.endsWith(".jar") || name.endsWith(".war")) {
                        String type = name.endsWith(".jar") ? "JAR" : "WAR";
                        archives.add(inspect(root, file, type, attrs, issues));
                    }
                }
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFileFailed(Path file, IOException exc) {
                issues.add(new Issue(file, "VISIT", exc.toString()));
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path dir, IOException exc) {
                if (exc != null) issues.add(new Issue(dir, "LIST_DIRECTORY", exc.toString()));
                return FileVisitResult.CONTINUE;
            }
        });
        archives.sort(Comparator.comparing(a -> a.path().toString()));
        issues.sort(Comparator.comparing(i -> i.path().toString()));
        return new Result(root, started, Instant.now(), visited[0], List.copyOf(archives), List.copyOf(issues));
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
