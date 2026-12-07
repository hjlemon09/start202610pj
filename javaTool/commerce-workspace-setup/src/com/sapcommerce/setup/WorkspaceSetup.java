package com.sapcommerce.setup;

import java.io.IOException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Sets up a SAP Commerce working folder:
 * <ol>
 * <li>the platform zip's {@code hybris/bin} is extracted to {@code <root>/bin};</li>
 * <li>the {@code hybris/bin/modules} folder of each module zip is merged into {@code <root>/bin/modules};</li>
 * <li>the branch of the repository is checked out in {@code <root>} (git init, fetch, checkout, since the folder is no
 * longer empty);</li>
 * <li>{@code config/local-local.properties} is renamed to {@code local.properties} and lines are added to it, and
 * {@code basic-oauth.xml} of an extension is replaced ({@link LocalConfig}).</li>
 * </ol>
 * Zips are extracted with 7-Zip into a staging folder inside the root, then moved (renamed) into place.
 */
public final class WorkspaceSetup {
    public static final String DONE = "DONE", FAILED = "FAILED", SKIPPED = "SKIPPED", DRY_RUN = "DRY_RUN";
    static final String STAGING = ".workspace-setup-staging";

    /**
     * @param root              folder to set up (created when missing)
     * @param platformZip       platform zip and its bin folder ({@code <zip>/hybris/bin})
     * @param moduleZips        module zips and their bin folders; their {@code modules} folders are merged
     * @param gitUrl            repository; empty: no git step
     * @param gitBranch         branch to check out
     * @param gitDepth          0: whole history, otherwise {@code git fetch --depth}
     * @param sevenZip          7z.exe (or 7z on the PATH)
     * @param git               git executable
     * @param allowExistingRoot false: the root must be missing or empty
     * @param dryRun            only check the settings and print the commands
     * @param outRoot           reports folder
     * @param extractedRoot     what to do when the root already has bin/platform and bin/modules but no bin/custom
     *                          (zips extracted, git step not done): null asks on the console
     * @param credential        CSV with the user name and password for git over HTTPS; null: git's own credential
     *                          settings (e.g. Git Credential Manager)
     * @param localConfig       steps after the git step (local.properties, basic-oauth.xml); null: none
     */
    public record Options(Path root, ZipSource platformZip, List<ZipSource> moduleZips, String gitUrl, String gitBranch,
            int gitDepth, String sevenZip, String git, boolean allowExistingRoot, boolean dryRun, Path outRoot,
            Choice extractedRoot, GitCredential.Source credential, LocalConfig localConfig) {
        public Options {
            root = root.toAbsolutePath().normalize();
            moduleZips = List.copyOf(moduleZips);
            gitUrl = gitUrl == null ? "" : gitUrl.trim().replaceAll("/+$", ""); // ".../v1/repos/abcd/" -> ".../v1/repos/abcd"
            gitBranch = gitBranch == null ? "" : gitBranch.trim();
        }

        public Options(Path root, ZipSource platformZip, List<ZipSource> moduleZips, String gitUrl, String gitBranch,
                int gitDepth, String sevenZip, String git, boolean allowExistingRoot, boolean dryRun, Path outRoot,
                Choice extractedRoot, GitCredential.Source credential) {
            this(root, platformZip, moduleZips, gitUrl, gitBranch, gitDepth, sevenZip, git, allowExistingRoot, dryRun,
                    outRoot, extractedRoot, credential, null);
        }

        public Options(Path root, ZipSource platformZip, List<ZipSource> moduleZips, String gitUrl, String gitBranch,
                int gitDepth, String sevenZip, String git, boolean allowExistingRoot, boolean dryRun, Path outRoot,
                Choice extractedRoot) {
            this(root, platformZip, moduleZips, gitUrl, gitBranch, gitDepth, sevenZip, git, allowExistingRoot, dryRun,
                    outRoot, extractedRoot, null);
        }

        public Options(Path root, ZipSource platformZip, List<ZipSource> moduleZips, String gitUrl, String gitBranch,
                int gitDepth, String sevenZip, String git, boolean allowExistingRoot, boolean dryRun, Path outRoot) {
            this(root, platformZip, moduleZips, gitUrl, gitBranch, gitDepth, sevenZip, git, allowExistingRoot, dryRun,
                    outRoot, null, null);
        }
    }

    /**
     * Steps run after the git step:
     * <ol>
     * <li>{@code <root>/config/local-local.properties} is renamed to {@code local.properties};</li>
     * <li>a line break and {@code propertiesLines} are added at the end of it (empty list: nothing added);</li>
     * <li>{@code <root>/bin/custom/<oauthExtension>/web/webroot/WEB-INF/config/basic-oauth.xml} is replaced with
     * {@code basicOauthXml} (both empty/null: skipped).</li>
     * </ol>
     */
    public record LocalConfig(List<String> propertiesLines, String oauthExtension, Path basicOauthXml) {
        public static final List<String> DEFAULT_LINES = List.of(
                "initialpassword.admin=nimda",
                "cache.clear.enabled=false",
                "paid.api.access.username=username",
                "paid.api.access.password=password",
                "default.password.encoding=argon2",
                "system.setup.create.data.fail.on.error=false",
                "authserver.authorizationCode.absolute.redirect.uri.check=false");

        public LocalConfig {
            propertiesLines = propertiesLines == null ? List.of() : List.copyOf(propertiesLines);
            oauthExtension = oauthExtension == null ? "" : oauthExtension.trim().replace('\\', '/').replaceAll("^/+|/+$", "");
            basicOauthXml = basicOauthXml == null ? null : basicOauthXml.toAbsolutePath().normalize();
        }

        /** {@code <root>/bin/custom/<oauthExtension>/web/webroot/WEB-INF/config/basic-oauth.xml} */
        public Path oauthTarget(Path root) {
            return root.resolve("bin/custom").resolve(oauthExtension).resolve("web/webroot/WEB-INF/config/basic-oauth.xml");
        }
    }

    static final String LOCAL_LOCAL = "config/local-local.properties", LOCAL = "config/local.properties";

    /** Environment variables that carry the credential to the git process (read by the helper script). */
    static final String USER_ENV = "WORKSPACE_SETUP_GIT_USERNAME", PASSWORD_ENV = "WORKSPACE_SETUP_GIT_PASSWORD";
    /** git credential helper: answers "get" from the environment, ignores "store" and "erase" (nothing is saved). */
    static final String HELPER_SCRIPT = "#!/bin/sh\n"
            + "test \"$1\" = get || exit 0\n"
            + "printf 'username=%s\\npassword=%s\\n' \"$" + USER_ENV + "\" \"$" + PASSWORD_ENV + "\"\n";

    /** Answer for a root whose zips are extracted but which has no bin/custom (git step not done). */
    public enum Choice {
        /** 1: delete everything in the root and start over. */
        RESTART,
        /** 2: keep the extracted files and run only the git step. */
        RESUME_GIT,
        /** 3: stop without changing anything. */
        EXIT;

        /** "1"/"2"/"3" or the name (case-insensitive); null for anything else. */
        public static Choice parse(String s) {
            if (s == null) return null;
            String v = s.trim().toUpperCase(java.util.Locale.ROOT);
            return switch (v) {
                case "1", "RESTART" -> RESTART;
                case "2", "RESUME_GIT" -> RESUME_GIT;
                case "3", "EXIT" -> EXIT;
                default -> null;
            };
        }
    }

    /** Asks the user a question and returns the line typed, or null when there is no input (end of stream). */
    public interface Prompt {
        String ask(String question);
    }

    /** Reads answers from System.in (works in a command prompt and in the Eclipse console). */
    public static final Prompt CONSOLE = new Prompt() {
        private final java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(System.in));

        @Override
        public String ask(String question) {
            System.err.print(question);
            System.err.flush();
            try {
                return in.readLine();
            } catch (IOException e) {
                return null;
            }
        }
    };

    /** One step of the run. {@code command}: the command line run (credentials in URLs masked). */
    public record Step(String name, String status, String command, int exitCode, long millis, String detail) {
    }

    /** A file of a module zip that replaced a file already in bin/modules. */
    public record Overwrite(String module, String relativePath) {
    }

    /** {@code choice}: the answer for an extracted root without bin/custom, or null when the root was not like that. */
    public record Result(Options options, Path reportDir, List<Step> steps, List<Overwrite> overwrites, long movedFiles,
            long elapsedMillis, Choice choice) {
        public boolean ok() {
            return steps.stream().noneMatch(s -> s.status().equals(FAILED));
        }

        /** The user chose to quit (3). */
        public boolean cancelled() {
            return choice == Choice.EXIT;
        }
    }

    /** A step failed; the run stops. */
    static final class StepFailed extends Exception {
        StepFailed(String message) {
            super(message);
        }
    }

    private final Options o;
    private final Consumer<String> log;
    private final List<Step> steps = new ArrayList<>();
    private final List<Overwrite> overwrites = new ArrayList<>();
    private long moved;
    private final GitCredential credential;

    private WorkspaceSetup(Options o, Consumer<String> log, GitCredential credential) {
        this.o = o;
        this.log = log;
        this.credential = credential;
    }

    public static Result run(Options o, Consumer<String> log) throws IOException {
        return run(o, log, CONSOLE);
    }

    /**
     * Runs the setup. When the root already has bin/platform and bin/modules but no bin/custom, the user is asked
     * (through {@code prompt}, unless {@link Options#extractedRoot()} answers it) whether to start over, continue with
     * the git step, or quit.
     */
    public static Result run(Options o, Consumer<String> log, Prompt prompt) throws IOException {
        validateSettings(o);
        o = withTools(o, log);
        GitCredential credential = o.credential() == null ? null : GitCredential.read(o.credential()); // checked up front
        long start = System.currentTimeMillis();
        WorkspaceSetup s = new WorkspaceSetup(o, log, credential);
        Choice choice = null;
        if (extractedWithoutCustom(o.root())) {
            choice = o.extractedRoot() != null ? o.extractedRoot() : ask(o.root(), prompt, log);
            if (choice == Choice.RESUME_GIT && o.gitUrl().isEmpty())
                throw new IllegalArgumentException("cannot continue with the git step: no repository given");
        }
        if (choice == null) validateRoot(o);
        try {
            if (choice == null) {
                s.tools();
                s.all();
            } else s.resume(choice);
        } catch (StepFailed e) {
            log.accept("[ERROR] " + e.getMessage());
        }
        Path reportDir = ReportWriter.createDirectory(o.outRoot());
        Result r = new Result(o, reportDir, List.copyOf(s.steps), List.copyOf(s.overwrites), s.moved,
                System.currentTimeMillis() - start, choice);
        ReportWriter.write(reportDir, r);
        return r;
    }

    /** The options with 7-Zip and git (git only with a repository) resolved to executables that can be found. */
    static Options withTools(Options o, Consumer<String> log) {
        String sevenZip = Tools.resolve(o.sevenZip(), Tools.sevenZipCandidates(), "SEVEN_ZIP", log);
        String git = o.gitUrl().isEmpty() ? o.git() : Tools.resolve(o.git(), Tools.gitCandidates(), "GIT", log);
        return new Options(o.root(), o.platformZip(), o.moduleZips(), o.gitUrl(), o.gitBranch(), o.gitDepth(), sevenZip, git,
                o.allowExistingRoot(), o.dryRun(), o.outRoot(), o.extractedRoot(), o.credential(), o.localConfig());
    }

    /** bin/platform and bin/modules exist, bin/custom does not: the zips were extracted but the git step was not done. */
    static boolean extractedWithoutCustom(Path root) {
        return Files.isDirectory(root.resolve("bin/platform")) && Files.isDirectory(root.resolve("bin/modules"))
                && !Files.exists(root.resolve("bin/custom"));
    }

    private static Choice ask(Path root, Prompt prompt, Consumer<String> log) {
        log.accept("[WARN] The root already has bin/platform and bin/modules, but no bin/custom:");
        log.accept("[WARN]   " + root);
        log.accept("[WARN] The zips seem to be extracted already, and the git step was not done (or failed).");
        log.accept("  1) Delete everything in the root and start over");
        log.accept("  2) Keep the extracted files and continue with the git step (clone)");
        log.accept("  3) Quit");
        for (int i = 0; i < 5; i++) {
            String line = prompt.ask("Choose 1, 2 or 3: ");
            if (line == null) {
                log.accept("[info] no input: quit");
                return Choice.EXIT;
            }
            Choice c = Choice.parse(line);
            if (c != null) return c;
            log.accept("[WARN] not 1, 2 or 3: " + line);
        }
        log.accept("[info] no valid answer: quit");
        return Choice.EXIT;
    }

    /** Runs the answer for an extracted root without bin/custom. */
    private void resume(Choice choice) throws StepFailed, IOException {
        switch (choice) {
            case EXIT -> steps.add(new Step("existing root", SKIPPED, "", 0, 0, "3: quit, nothing changed"));
            case RESTART -> {
                tools();
                String command = "delete everything in " + o.root();
                if (o.dryRun()) {
                    steps.add(new Step("existing root", DRY_RUN, command, 0, 0, "1: start over"));
                    log.accept("[dry-run] " + command);
                } else {
                    long start = System.currentTimeMillis();
                    log.accept("[info] 1: " + command);
                    int n = 0;
                    try (Stream<Path> s = Files.list(o.root())) {
                        for (Path p : s.toList()) {
                            delete(p);
                            n++;
                        }
                    } catch (IOException e) {
                        fail("existing root", command, "delete failed: " + e);
                    }
                    steps.add(new Step("existing root", DONE, command, 0, System.currentTimeMillis() - start,
                            "1: start over, " + n + " entries deleted"));
                }
                all();
            }
            case RESUME_GIT -> {
                steps.add(new Step("existing root", DONE, "", 0, 0, "2: extracted files kept, git step only"));
                tools();
                Path staging = o.root().resolve(STAGING), dotGit = o.root().resolve(".git");
                for (Path p : List.of(staging, dotGit)) { // left by the failed run: a half-made repository is set up again
                    if (!Files.exists(p)) continue;
                    String command = "delete " + p;
                    if (o.dryRun()) {
                        steps.add(new Step("clean up", DRY_RUN, command, 0, 0, ""));
                        log.accept("[dry-run] " + command);
                        continue;
                    }
                    log.accept("[info] " + command);
                    try {
                        delete(p);
                    } catch (IOException e) {
                        fail("clean up", command, "delete failed: " + e);
                    }
                    steps.add(new Step("clean up", DONE, command, 0, 0, ""));
                }
                gitSteps();
            }
        }
    }

    /** Setting errors found before anything is changed (except the root's contents, see validateRoot). */
    static void validateSettings(Options o) {
        if (o.platformZip() == null) throw new IllegalArgumentException("platform zip is required");
        List<ZipSource> zips = new ArrayList<>(List.of(o.platformZip()));
        zips.addAll(o.moduleZips());
        for (ZipSource z : zips)
            if (!Files.isRegularFile(z.zip())) throw new IllegalArgumentException("zip not found: " + z.zip());
        if (o.gitUrl().isEmpty() != o.gitBranch().isEmpty())
            throw new IllegalArgumentException("repository URL and branch must be given together");
        if (o.gitDepth() < 0) throw new IllegalArgumentException("git depth must be 0 or more: " + o.gitDepth());
        if (o.credential() != null && o.gitUrl().isEmpty())
            throw new IllegalArgumentException("git credential CSV given without a repository URL");
        if (Files.exists(o.root()) && !Files.isDirectory(o.root()))
            throw new IllegalArgumentException("root is not a folder: " + o.root());
        LocalConfig c = o.localConfig();
        if (c != null) {
            if (c.oauthExtension().isEmpty() != (c.basicOauthXml() == null))
                throw new IllegalArgumentException("basic-oauth.xml: extension path and replacement file must be given together");
            if (c.basicOauthXml() != null) {
                if (!Files.isRegularFile(c.basicOauthXml()))
                    throw new IllegalArgumentException("replacement basic-oauth.xml not found: " + c.basicOauthXml());
                Path custom = o.root().resolve("bin/custom");
                if (java.util.Arrays.asList(c.oauthExtension().split("/")).contains("..")
                        || !c.oauthTarget(o.root()).normalize().startsWith(custom))
                    throw new IllegalArgumentException("extension path must be a folder under bin/custom: " + c.oauthExtension());
            }
        }
    }

    /** The root must be missing or empty (unless allowed), and not a git repository yet. */
    static void validateRoot(Options o) {
        if (!o.allowExistingRoot() && Files.isDirectory(o.root())) {
            try (Stream<Path> s = Files.list(o.root())) {
                if (s.findAny().isPresent())
                    throw new IllegalArgumentException("root is not empty (set ALLOW_EXISTING_ROOT to use it anyway): " + o.root());
            } catch (IOException e) {
                throw new IllegalArgumentException("cannot read root: " + o.root() + ": " + e.getMessage());
            }
        }
        if (!o.gitUrl().isEmpty() && Files.exists(o.root().resolve(".git")))
            throw new IllegalArgumentException("root is already a git repository: " + o.root().resolve(".git"));
    }

    private void all() throws StepFailed, IOException {
        Path staging = o.root().resolve(STAGING);
        if (!o.dryRun()) {
            Files.createDirectories(o.root());
            if (Files.exists(staging)) delete(staging); // left by an earlier failed run
        }
        // (1) platform bin -> <root>/bin
        Path platformOut = staging.resolve("platform");
        extract("extract platform", o.platformZip(), platformOut);
        moveInto("move platform bin", platformOut.resolve(o.platformZip().inner()), o.root().resolve("bin"), "platform");
        // (2) modules of each module zip -> <root>/bin/modules
        for (int i = 0; i < o.moduleZips().size(); i++) {
            ZipSource z = o.moduleZips().get(i);
            String inner = z.inner() + "/modules";
            Path out = staging.resolve("module" + (i + 1));
            extract("extract modules " + (i + 1), new ZipSource(z.zip(), inner), out);
            moveInto("merge modules " + (i + 1), out.resolve(inner), o.root().resolve("bin/modules"),
                    z.zip().getFileName().toString());
        }
        if (!o.dryRun()) delete(staging);
        gitSteps();
    }

    /** (3) repository -> root, then the local configuration steps. */
    private void gitSteps() throws StepFailed {
        if (o.gitUrl().isEmpty()) {
            steps.add(new Step("git", SKIPPED, "", 0, 0, "no repository given"));
            if (o.localConfig() != null)
                steps.add(new Step("local config", SKIPPED, "", 0, 0, "no repository given (config comes from the repository)"));
            return;
        }
        String root = o.root().toString();
        exec("git init", List.of(o.git(), "-C", root, "init", "-q"));
        exec("git remote", List.of(o.git(), "-C", root, "remote", "add", "origin", o.gitUrl()));
        List<String> fetch = new ArrayList<>(List.of("fetch"));
        if (o.gitDepth() > 0) fetch.add("--depth=" + o.gitDepth());
        fetch.addAll(List.of("origin", "+refs/heads/" + o.gitBranch() + ":refs/remotes/origin/" + o.gitBranch()));
        remoteGit("git fetch", List.of("-C", root), fetch, false);
        exec("git checkout", List.of(o.git(), "-C", root, "checkout", "-B", o.gitBranch(), "--track", "origin/" + o.gitBranch()));
        if (o.localConfig() != null) localConfigSteps(o.localConfig());
    }

    /** (4) local-local.properties -> local.properties, (5) lines added to it, (6) basic-oauth.xml replaced. */
    private void localConfigSteps(LocalConfig c) throws StepFailed {
        Path from = o.root().resolve(LOCAL_LOCAL), to = o.root().resolve(LOCAL);
        String rename = "rename " + from + " -> " + to.getFileName();
        String append = "add " + c.propertiesLines().size() + " lines to " + to;
        Path oauth = c.basicOauthXml() == null ? null : c.oauthTarget(o.root());
        String replace = oauth == null ? "" : "replace " + oauth + " with " + c.basicOauthXml();
        if (o.dryRun()) {
            dryRun("rename local-local.properties", rename);
            if (c.propertiesLines().isEmpty()) steps.add(new Step("add to local.properties", SKIPPED, "", 0, 0, "no lines given"));
            else dryRun("add to local.properties", append);
            if (oauth == null) steps.add(new Step("replace basic-oauth.xml", SKIPPED, "", 0, 0, "not configured"));
            else dryRun("replace basic-oauth.xml", replace);
            return;
        }

        // (4) The checked-out local-local.properties becomes local.properties (one already there is replaced).
        if (!Files.isRegularFile(from)) fail("rename local-local.properties", rename, "not found in the repository: " + from);
        boolean existed = Files.exists(to);
        log.accept("[info] rename local-local.properties: " + rename);
        try {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            fail("rename local-local.properties", rename, "rename failed: " + e);
        }
        if (existed) overwrites.add(new Overwrite(LOCAL_LOCAL, LOCAL));
        steps.add(new Step("rename local-local.properties", DONE, rename, 0, 0,
                existed ? "local.properties already there: replaced" : ""));

        // (5) A line break, then the lines, in the file's own line break style.
        if (c.propertiesLines().isEmpty()) {
            steps.add(new Step("add to local.properties", SKIPPED, "", 0, 0, "no lines given"));
        } else {
            log.accept("[info] add to local.properties: " + append);
            try {
                byte[] old = Files.readAllBytes(to);
                String nl = new String(old, java.nio.charset.StandardCharsets.ISO_8859_1).contains("\r\n") || old.length == 0
                        ? "\r\n" : "\n";
                StringBuilder sb = new StringBuilder(nl);
                for (String line : c.propertiesLines()) sb.append(line).append(nl);
                Files.write(to, sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8),
                        java.nio.file.StandardOpenOption.APPEND);
            } catch (IOException e) {
                fail("add to local.properties", append, "write failed: " + e);
            }
            steps.add(new Step("add to local.properties", DONE, append, 0, 0, String.join(" / ", c.propertiesLines())));
        }

        // (6) basic-oauth.xml of the extension.
        if (oauth == null) {
            steps.add(new Step("replace basic-oauth.xml", SKIPPED, "", 0, 0, "not configured"));
            return;
        }
        if (!Files.isDirectory(oauth.getParent()))
            fail("replace basic-oauth.xml", replace, "folder not found (check the extension path): " + oauth.getParent());
        boolean was = Files.exists(oauth);
        log.accept("[info] replace basic-oauth.xml: " + replace);
        try {
            Files.copy(c.basicOauthXml(), oauth, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            fail("replace basic-oauth.xml", replace, "copy failed: " + e);
        }
        if (was) overwrites.add(new Overwrite(c.basicOauthXml().toString(), o.root().relativize(oauth).toString().replace('\\', '/')));
        steps.add(new Step("replace basic-oauth.xml", DONE, replace, 0, 0, was ? "" : "basic-oauth.xml was not there: added"));
    }

    private void dryRun(String name, String command) {
        steps.add(new Step(name, DRY_RUN, command, 0, 0, ""));
        log.accept("[dry-run] " + command);
    }

    /**
     * Checks at the start, before anything is extracted, that the repository can be read (sign-in asked here when git
     * asks for it) and that the branch exists. Also runs in a dry run.
     */
    private void checkRepository() throws StepFailed {
        remoteGit("check repository", List.of(),
                List.of("ls-remote", "--exit-code", "--heads", o.gitUrl(), "refs/heads/" + o.gitBranch()), true);
    }

    /**
     * Runs a git command that talks to the repository. With a credential CSV, only this git process gets the user name
     * and password, through its environment; the helper script replaces every configured helper (Git Credential
     * Manager etc.), stores nothing and is deleted afterwards.
     */
    private void remoteGit(String name, List<String> before, List<String> args, boolean evenInDryRun) throws StepFailed {
        List<String> command = new ArrayList<>(List.of(o.git()));
        command.addAll(before);
        Path helper = null;
        java.util.Map<String, String> env = java.util.Map.of();
        if (credential != null) {
            try {
                helper = Files.createTempFile("workspace-setup-credential-", ".sh");
                Files.writeString(helper, HELPER_SCRIPT, java.nio.charset.StandardCharsets.US_ASCII);
            } catch (IOException e) {
                fail(name, "", "cannot write the credential helper: " + e);
            }
            command.addAll(helperArgs(helper));
            env = java.util.Map.of(USER_ENV, credential.user(), PASSWORD_ENV, credential.password(),
                    "GIT_TERMINAL_PROMPT", "0", "GCM_INTERACTIVE", "never");
        }
        command.addAll(args);
        try {
            exec(name, command, evenInDryRun, env);
        } finally {
            if (helper != null) {
                try {
                    Files.deleteIfExists(helper);
                } catch (IOException e) {
                    log.accept("[warn] cannot delete " + helper + ": " + e.getMessage());
                }
            }
        }
    }

    /** git options that clear the configured credential helpers and use only the helper script. */
    static List<String> helperArgs(Path helper) {
        return List.of("-c", "credential.helper=", "-c", "credential.helper=!sh '" + helper.toString().replace('\\', '/') + "'");
    }

    /** Checks before anything is changed: 7-Zip and git can be started, the repository and its branch can be read. */
    private void tools() throws StepFailed {
        exec("check 7-Zip", List.of(o.sevenZip(), "i"), true);
        if (o.gitUrl().isEmpty()) return;
        exec("check git", List.of(o.git(), "--version"), true);
        checkRepository();
    }

    private void extract(String name, ZipSource z, Path out) throws StepFailed {
        String inner = z.inner().replace('/', java.io.File.separatorChar);
        exec(name, List.of(o.sevenZip(), "x", z.zip().toString(), "-o" + out, inner, "-y", "-bso0", "-bsp1"));
        if (!o.dryRun() && !Files.isDirectory(out.resolve(z.inner())))
            fail(name, "", "folder " + z.inner() + " not found in " + z.zip());
    }

    /**
     * Moves {@code from} to {@code to}: one rename when {@code to} does not exist yet, otherwise every file is moved
     * into the existing folder (files already there are replaced and listed in overwritten-files.csv).
     */
    private void moveInto(String name, Path from, Path to, String source) throws StepFailed {
        String command = "move " + from + " -> " + to;
        if (o.dryRun()) {
            steps.add(new Step(name, DRY_RUN, command, 0, 0, ""));
            log.accept("[dry-run] " + command);
            return;
        }
        long start = System.currentTimeMillis();
        log.accept("[info] " + name + ": " + command);
        long[] files = {0}, replaced = {0};
        try {
            Files.createDirectories(to.getParent());
            if (!Files.exists(to)) {
                Files.move(from, to);
                try (Stream<Path> s = Files.walk(to)) {
                    files[0] = s.filter(Files::isRegularFile).count();
                }
            } else {
                Files.walkFileTree(from, new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                        Files.createDirectories(to.resolve(from.relativize(dir).toString()));
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                        Path target = to.resolve(from.relativize(file).toString());
                        if (Files.exists(target)) {
                            overwrites.add(new Overwrite(source, o.root().relativize(target).toString().replace('\\', '/')));
                            replaced[0]++;
                        }
                        Files.move(file, target, StandardCopyOption.REPLACE_EXISTING);
                        files[0]++;
                        return FileVisitResult.CONTINUE;
                    }
                });
            }
        } catch (IOException e) {
            fail(name, command, "move failed: " + e);
        }
        moved += files[0];
        steps.add(new Step(name, DONE, command, 0, System.currentTimeMillis() - start,
                files[0] + " files" + (replaced[0] > 0 ? ", " + replaced[0] + " replaced" : "")));
    }

    private void exec(String name, List<String> command) throws StepFailed {
        exec(name, command, false);
    }

    /** Runs a command with the console attached (7-Zip progress, git credential prompts). */
    private void exec(String name, List<String> command, boolean evenInDryRun) throws StepFailed {
        exec(name, command, evenInDryRun, java.util.Map.of());
    }

    /** {@code env}: added to the process environment only (never shown or saved). */
    private void exec(String name, List<String> command, boolean evenInDryRun, java.util.Map<String, String> env)
            throws StepFailed {
        String shown = String.join(" ", command.stream().map(WorkspaceSetup::quote).map(WorkspaceSetup::maskUrl).toList());
        if (o.dryRun() && !evenInDryRun) {
            steps.add(new Step(name, DRY_RUN, shown, 0, 0, ""));
            log.accept("[dry-run] " + shown);
            return;
        }
        log.accept("[info] " + name + ": " + shown);
        long start = System.currentTimeMillis();
        int code;
        try {
            ProcessBuilder pb = new ProcessBuilder(command).redirectInput(ProcessBuilder.Redirect.INHERIT)
                    .redirectOutput(evenInDryRun ? ProcessBuilder.Redirect.DISCARD : ProcessBuilder.Redirect.INHERIT) // tool checks: quiet
                    .redirectError(ProcessBuilder.Redirect.INHERIT);
            pb.environment().putAll(env);
            Process p = pb.start();
            code = p.waitFor();
        } catch (IOException e) {
            fail(name, shown, "cannot start " + command.get(0) + ": " + e.getMessage());
            return;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail(name, shown, "interrupted");
            return;
        }
        // 7-Zip: 1 is a warning (e.g. a locked file skipped) and still counts as a failure here.
        if (code != 0) {
            String detail = "exit code " + code;
            if (name.equals("check repository"))
                detail = code == 2 ? "branch '" + o.gitBranch() + "' not found in the repository"
                        : "cannot read the repository (VPN connected? URL, sign-in or network; see the git message above), exit code "
                        + code;
            steps.add(new Step(name, FAILED, shown, code, System.currentTimeMillis() - start, detail));
            throw new StepFailed(name + " failed: " + detail + ": " + shown);
        }
        steps.add(new Step(name, DONE, shown, 0, System.currentTimeMillis() - start, ""));
    }

    private void fail(String name, String command, String detail) throws StepFailed {
        steps.add(new Step(name, FAILED, command, -1, 0, detail));
        throw new StepFailed(name + ": " + detail);
    }

    private static String quote(String s) {
        return s.isEmpty() || s.contains(" ") ? "\"" + s + "\"" : s;
    }

    /** {@code https://user:token@host/x.git} -> {@code https://***@host/x.git}, so no credential is printed or saved. */
    public static String maskUrl(String s) {
        return s.replaceAll("(?<=://)[^/@\\s\"]+@", "***@");
    }

    static void delete(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (Stream<Path> s = Files.walk(dir)) {
            for (Path p : s.sorted(Comparator.reverseOrder()).toList()) {
                try {
                    Files.delete(p);
                } catch (java.nio.file.AccessDeniedException e) { // read-only file (attribute kept from the zip)
                    Files.setAttribute(p, "dos:readonly", false);
                    Files.delete(p);
                } catch (DirectoryNotEmptyException e) {
                    throw new IOException("cannot delete " + p, e);
                }
            }
        }
    }
}
