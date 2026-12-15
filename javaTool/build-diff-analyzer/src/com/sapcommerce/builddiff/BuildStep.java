package com.sapcommerce.builddiff;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Runs a build command (a .bat file) in the after folder before the folders are compared. The bat gets the after
 * folder as {@code %1} and in {@code BUILD_ROOT} and {@code EXECUTE_HYBRIS_ROOT} (read by otherTool/execute_template.bat),
 * the before folder in {@code BUILD_BEFORE_ROOT}, and runs with the after folder as its current folder. Its output goes to the console and to build-output.log; the console input stays
 * attached, so a question of ant can be answered.
 */
public final class BuildStep {
    public static final String LOG = "build-output.log";
    private static final String FAILED_MARK = "BUILD FAILED";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * How the bat ended. {@code failedInOutput}: "BUILD FAILED" (ant) was printed; {@code error}: it could not be run.
     */
    public record Outcome(Path bat, Path log, int exitCode, boolean failedInOutput, String startedAt, String endedAt,
            long millis, String error) {
        public boolean ok() {
            return error.isEmpty() && exitCode == 0 && !failedInOutput;
        }

        public String status() {
            return ok() ? "DONE" : "FAILED";
        }

        public String detail() {
            if (!error.isEmpty()) return error;
            if (exitCode != 0) return "exit code " + exitCode + (failedInOutput ? ", BUILD FAILED in the output" : "");
            return failedInOutput ? "BUILD FAILED in the output (exit code 0)" : "";
        }
    }

    private BuildStep() {
    }

    /**
     * The bat file of a typed or configured path: surrounding quotes and spaces removed ("Copy as path" of Explorer adds
     * quotes). Throws IllegalArgumentException when it is not an existing .bat or .cmd file.
     */
    public static Path bat(String typed) {
        String s = typed == null ? "" : typed.trim();
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) s = s.substring(1, s.length() - 1).trim();
        if (s.isEmpty()) throw new IllegalArgumentException("build file path is empty");
        Path p = Path.of(s).toAbsolutePath().normalize();
        String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
        if (!name.endsWith(".bat") && !name.endsWith(".cmd"))
            throw new IllegalArgumentException("not a .bat or .cmd file: " + p);
        if (!Files.isRegularFile(p)) throw new IllegalArgumentException("file not found: " + p);
        return p;
    }

    /** {@code cmd /s /c ""<bat>" "<after>""}: /s keeps the inner quotes, so paths with spaces and parentheses work. */
    static List<String> command(Path bat, Path after) {
        return List.of("cmd.exe", "/d", "/s", "/c", "\"\"" + bat + "\" \"" + after + "\"\"");
    }

    static Outcome run(Path bat, Path after, Path before, Path log, Consumer<String> progress) {
        String startedAt = LocalDateTime.now().format(TIME);
        long start = System.currentTimeMillis();
        progress.accept("[info] build: " + bat + " (in " + after + ")");
        progress.accept("[info] build output is also written to " + log);
        boolean[] failed = {false};
        int code;
        String error = "";
        try (OutputStream file = Files.newOutputStream(log)) {
            ProcessBuilder pb = new ProcessBuilder(command(bat, after)).directory(after.toFile())
                    .redirectErrorStream(true).redirectInput(ProcessBuilder.Redirect.INHERIT);
            pb.environment().put("BUILD_ROOT", after.toString());
            pb.environment().put("EXECUTE_HYBRIS_ROOT", after.toString()); // otherTool/execute_template.bat
            pb.environment().put("EXECUTE_NO_PAUSE", "1"); // the template would otherwise wait for a key at the end
            pb.environment().put("BUILD_BEFORE_ROOT", before.toString());
            Process p = pb.start();
            copy(p.getInputStream(), System.out, file, failed);
            code = p.waitFor();
        } catch (IOException e) {
            code = -1;
            error = "cannot run " + bat + ": " + e.getMessage();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            code = -1;
            error = "interrupted";
        }
        Outcome o = new Outcome(bat, log, code, failed[0], startedAt, LocalDateTime.now().format(TIME),
                System.currentTimeMillis() - start, error);
        progress.accept("[info] build " + o.status() + (o.detail().isEmpty() ? "" : ": " + o.detail()) + " ("
                + o.millis() / 1000 + " s)");
        return o;
    }

    /** Copies the output to the console and the log as bytes (the console's encoding), looking for "BUILD FAILED". */
    private static void copy(InputStream in, PrintStream console, OutputStream file, boolean[] failed) throws IOException {
        byte[] buf = new byte[8192];
        String tail = "";
        for (int n; (n = in.read(buf)) > 0; ) {
            console.write(buf, 0, n);
            console.flush();
            file.write(buf, 0, n);
            String text = tail + new String(buf, 0, n, StandardCharsets.ISO_8859_1); // the mark is ASCII in any encoding
            if (text.contains(FAILED_MARK)) failed[0] = true;
            tail = text.substring(Math.max(0, text.length() - FAILED_MARK.length()));
        }
    }
}
