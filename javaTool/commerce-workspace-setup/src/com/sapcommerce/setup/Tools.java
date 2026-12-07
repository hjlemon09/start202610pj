package com.sapcommerce.setup;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Finds the executables. A bare name ({@code git}) is looked up on the PATH of this Java process; a path must exist.
 * When neither works, the usual install folders are tried, since a Java process (e.g. Eclipse started before git was
 * installed) may not have git on its PATH.
 */
final class Tools {
    private Tools() {
    }

    static List<String> gitCandidates() {
        List<String> c = new ArrayList<>(List.of("C:/Program Files/Git/cmd/git.exe", "C:/Program Files (x86)/Git/cmd/git.exe"));
        String local = System.getenv("LOCALAPPDATA"), home = System.getProperty("user.home");
        if (local != null) c.add(local + "/Programs/Git/cmd/git.exe");
        if (home != null) c.add(home + "/scoop/apps/git/current/cmd/git.exe");
        c.add("C:/Program Files/Git/bin/git.exe");
        return c;
    }

    static List<String> sevenZipCandidates() {
        return List.of("C:/Program Files/7-Zip/7z.exe", "C:/Program Files (x86)/7-Zip/7z.exe", "7z");
    }

    /**
     * The executable to run for {@code configured}: itself when it is found, otherwise the first candidate found.
     *
     * @param setting the EDIT HERE name, for the error message
     * @throws IllegalArgumentException when nothing is found
     */
    static String resolve(String configured, List<String> candidates, String setting, Consumer<String> log) {
        if (runnable(configured)) return configured;
        for (String c : candidates) {
            if (runnable(c)) {
                log.accept("[info] " + configured + " not found" + (isPath(configured) ? "" : " on the PATH") + "; using " + c);
                return c;
            }
        }
        throw new IllegalArgumentException(configured + " not found" + (isPath(configured) ? "" : " on the PATH")
                + ". Set " + setting + " to the full path of the executable (check with 'where' in a command prompt; looked"
                + " also in " + candidates + "). If it was installed after Eclipse was started, restart Eclipse.");
    }

    static boolean isPath(String s) {
        return s.contains("/") || s.contains("\\");
    }

    /** A path that exists, or a bare name found on the PATH (with the PATHEXT extensions on Windows). */
    static boolean runnable(String s) {
        if (s == null || s.isBlank()) return false;
        if (isPath(s)) return Files.isRegularFile(Path.of(s));
        String path = System.getenv("PATH");
        if (path == null) return false;
        List<String> exts = new ArrayList<>(List.of(""));
        if (File.separatorChar == '\\' && !s.contains(".")) {
            String pathext = System.getenv("PATHEXT");
            for (String e : (pathext == null ? ".COM;.EXE;.BAT;.CMD" : pathext).split(";"))
                if (!e.isBlank()) exts.add(e.toLowerCase(Locale.ROOT));
        }
        for (String dir : path.split(File.pathSeparator)) {
            if (dir.isBlank()) continue;
            for (String e : exts) {
                try {
                    if (Files.isRegularFile(Path.of(dir.replace("\"", ""), s + e))) return true;
                } catch (RuntimeException ignored) {
                    // a malformed PATH entry
                }
            }
        }
        return false;
    }
}
