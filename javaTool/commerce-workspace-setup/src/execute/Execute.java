package execute;

import com.sapcommerce.setup.GitCredential;
import com.sapcommerce.setup.WorkspaceSetup;
import com.sapcommerce.setup.ZipSource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Run class of commerce-workspace-setup.
 * <p>
 * Without program arguments (e.g. Run As &gt; Java Application in Eclipse) the settings of the EDIT HERE block are used.
 * With any argument they are all ignored:
 * <pre>Execute --root &lt;dir&gt; --platform-zip &lt;zip&gt;/hybris/bin [--module-zip &lt;zip&gt;/hybris/bin ...]
 *         [--git-url &lt;url&gt; --branch &lt;name&gt;] [--depth &lt;n&gt;] [--7zip &lt;7z.exe&gt;] [--git &lt;git&gt;]
 *         [--allow-existing-root] [--dry-run] [--start-from 1|2|3|4]
 *         [--git-credential-csv &lt;csv&gt; [--git-user-column &lt;name&gt;] [--git-password-column &lt;name&gt;]
 *          [--git-credential-user &lt;user&gt;]]
 *         [--local-property &lt;key=value&gt; ... | --no-local-properties]
 *         [--oauth-extension &lt;path under bin/custom&gt; --basic-oauth-xml &lt;file&gt;]
 *         [--out &lt;reports dir&gt;]</pre>
 * Without {@code --local-property} the default lines (LocalConfig.DEFAULT_LINES) are added to local.properties.
 * Relative paths are relative to the working directory (in Eclipse: this project's folder).
 */
public final class Execute {
    // ===================== EDIT HERE: settings used when no program arguments are given =====================
    static final String ROOT_DIR = "C:/work/base";                    // 0. 압축을 풀 폴더(root). 없으면 만듦.
                                                                      //   결과: <root>/bin, <root>/bin/modules, git 소스
    static final String PLATFORM_ZIP =                                // 1. 본체 zip과 그 안의 bin 폴더(<zip 경로>/hybris/bin)
            "C:/download/CXCOMM201100P_0-70005693.ZIP/hybris/bin";
    static final String[] MODULE_ZIPS = {                             // 2. 확장 모듈 zip과 그 안의 bin 폴더. 여러 개 가능.
            // "C:/download/CXCOMINTPK_xxx.ZIP/hybris/bin",           //   각 zip의 <bin>/modules 를 <root>/bin/modules 에 병합
    };
    static final String GIT_URL = "https://github.com/xxx/yyy.git";   // 3. 리포지토리 주소. "" 이면 git 단계 생략
    static final String GIT_BRANCH = "develop";                       //    가져올 브랜치
    static final int GIT_DEPTH = 0;                                   // 0: 이력 전체. 1 이상: 최근 N개 커밋만(빠름)
    static final String GIT_CREDENTIAL_CSV = "";                      // (선택) 팀의 크레덴셜 CSV(아이디·비밀번호). "" 이면 git 기본 인증
                                                                      //   (Git Credential Manager 등). 예: "C:/secure/codecommit-credentials.csv"
    static final String GIT_CREDENTIAL_USER_COLUMN = "User Name";     //    CSV의 아이디 열 이름(대소문자 무시)
    static final String GIT_CREDENTIAL_PASSWORD_COLUMN = "Password";  //    CSV의 비밀번호 열 이름(대소문자 무시)
    static final String GIT_CREDENTIAL_USER = "";                     //    CSV에 행이 여러 개일 때 쓸 아이디. "" 이면 행이 하나여야 함
    // 4. git 클론 뒤: <root>/config/local-local.properties 를 local.properties 로 이름 변경(git 단계가 있을 때 항상)
    // 5. 그 local.properties 끝에 줄바꿈과 아래 줄들을 추가. {} 이면 추가하지 않음
    static final String[] LOCAL_PROPERTIES_LINES = {
            "initialpassword.admin=nimda",
            "cache.clear.enabled=false",
            "paid.api.access.username=username",
            "paid.api.access.password=password",
            "default.password.encoding=argon2",
            "system.setup.create.data.fail.on.error=false",
            "authserver.authorizationCode.absolute.redirect.uri.check=false",
    };
    // 6. <root>/bin/custom/<OAUTH_EXTENSION>/web/webroot/WEB-INF/config/basic-oauth.xml 을 BASIC_OAUTH_XML 로 대체.
    //    둘 다 "" 이면 생략
    static final String OAUTH_EXTENSION = "";                         //    bin/custom 아래 확장 경로. 예: "myproject/myprojectoauth2"
    static final String BASIC_OAUTH_XML = "";                         //    대체할 파일. 예: "C:/work/files/basic-oauth.xml"
    static final String SEVEN_ZIP = "C:/Program Files/7-Zip/7z.exe";  // 7-Zip 실행 파일
    static final String GIT = "git";                                  // git 실행 파일
    static final boolean ALLOW_EXISTING_ROOT = false;                 // 1(처음부터)인데 root가 비어 있지 않을 때. false: 확인 후 root 안을 모두 지움, true: 지우지 않고 그 위에 풂
    static final boolean DRY_RUN = false;                             // true: 설정 확인과 실행할 명령 출력만
    static final String START_FROM = "";                              // 시작 위치. "": root가 비어 있지 않으면 콘솔에서 물어봄(비어 있으면 1)
                                                                      //   "1": 처음부터(압축 해제 → git → 리네임·파일 대체)
                                                                      //   "2": git 작업부터(압축 해제한 파일은 그대로)
                                                                      //   "3": 리네임 및 파일 대체부터, "4": 종료
    static final String OUT_DIR = "reports";                          // 결과 상위 폴더. 실행마다 yyyyMMdd_HHmmss_고유값 폴더를 만듦
    // ===================== end of EDIT HERE =====================

    private Execute() {
    }

    public static void main(String[] args) {
        try {
            System.exit(run(args));
        } catch (IllegalArgumentException e) {
            System.err.println("[ERROR] " + e.getMessage());
            usage();
            System.exit(2);
        } catch (Exception e) {
            System.err.println("[ERROR] " + e.getMessage());
            System.exit(1);
        }
    }

    static int run(String[] args) throws Exception {
        WorkspaceSetup.Options options;
        if (args.length == 0) {
            List<ZipSource> modules = new ArrayList<>();
            for (String m : MODULE_ZIPS) modules.add(ZipSource.parse(m));
            options = new WorkspaceSetup.Options(Path.of(ROOT_DIR), ZipSource.parse(PLATFORM_ZIP), modules, GIT_URL, GIT_BRANCH,
                    GIT_DEPTH, SEVEN_ZIP, GIT, ALLOW_EXISTING_ROOT, DRY_RUN, Path.of(OUT_DIR), choice(START_FROM),
                    credential(GIT_CREDENTIAL_CSV, GIT_CREDENTIAL_USER_COLUMN, GIT_CREDENTIAL_PASSWORD_COLUMN, GIT_CREDENTIAL_USER),
                    localConfig(List.of(LOCAL_PROPERTIES_LINES), OAUTH_EXTENSION, BASIC_OAUTH_XML));
            System.err.println("[info] no program arguments: using the EDIT HERE settings of execute/Execute.java");
        } else {
            Path root = null, out = Path.of("reports");
            ZipSource platform = null;
            List<ZipSource> modules = new ArrayList<>();
            String url = "", branch = "", sevenZip = "C:/Program Files/7-Zip/7z.exe", git = "git";
            int depth = 0;
            boolean existing = false, dry = false;
            WorkspaceSetup.Choice action = null;
            String credCsv = "", credUserColumn = "", credPasswordColumn = "", credUser = "";
            List<String> lines = new ArrayList<>(WorkspaceSetup.LocalConfig.DEFAULT_LINES);
            boolean linesGiven = false;
            String oauthExtension = "", oauthXml = "";
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--root" -> root = Path.of(value(args, ++i, "--root"));
                    case "--platform-zip" -> platform = ZipSource.parse(value(args, ++i, "--platform-zip"));
                    case "--module-zip" -> modules.add(ZipSource.parse(value(args, ++i, "--module-zip")));
                    case "--git-url" -> url = value(args, ++i, "--git-url");
                    case "--branch" -> branch = value(args, ++i, "--branch");
                    case "--depth" -> {
                        String v = value(args, ++i, "--depth");
                        try {
                            depth = Integer.parseInt(v);
                        } catch (NumberFormatException e) {
                            throw new IllegalArgumentException("--depth needs a number: " + v);
                        }
                    }
                    case "--7zip" -> sevenZip = value(args, ++i, "--7zip");
                    case "--git" -> git = value(args, ++i, "--git");
                    case "--allow-existing-root" -> existing = true;
                    case "--dry-run" -> dry = true;
                    case "--start-from" -> action = choice(value(args, ++i, "--start-from"));
                    case "--git-credential-csv" -> credCsv = value(args, ++i, "--git-credential-csv");
                    case "--git-user-column" -> credUserColumn = value(args, ++i, "--git-user-column");
                    case "--git-password-column" -> credPasswordColumn = value(args, ++i, "--git-password-column");
                    case "--git-credential-user" -> credUser = value(args, ++i, "--git-credential-user");
                    case "--local-property" -> { // replaces the default lines; repeat for several
                        if (!linesGiven) lines.clear();
                        linesGiven = true;
                        lines.add(value(args, ++i, "--local-property"));
                    }
                    case "--no-local-properties" -> {
                        lines.clear();
                        linesGiven = true;
                    }
                    case "--oauth-extension" -> oauthExtension = value(args, ++i, "--oauth-extension");
                    case "--basic-oauth-xml" -> oauthXml = value(args, ++i, "--basic-oauth-xml");
                    case "--out" -> out = Path.of(value(args, ++i, "--out"));
                    case "-h", "--help" -> {
                        usage();
                        return 0;
                    }
                    default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
                }
            }
            if (root == null || platform == null) throw new IllegalArgumentException("--root and --platform-zip are required");
            options = new WorkspaceSetup.Options(root, platform, modules, url, branch, depth, sevenZip, git, existing, dry, out,
                    action, credential(credCsv, credUserColumn, credPasswordColumn, credUser),
                    localConfig(lines, oauthExtension, oauthXml));
        }
        System.err.println("[info]   root=" + options.root() + ", platform-zip=" + options.platformZip() + ", module-zips="
                + options.moduleZips() + ", git=" + WorkspaceSetup.maskUrl(options.gitUrl()) + " " + options.gitBranch()
                + (options.credential() == null ? "" : ", git-credential-csv=" + options.credential().csv())
                + ", local.properties lines=" + options.localConfig().propertiesLines().size()
                + (options.localConfig().basicOauthXml() == null ? "" : ", basic-oauth.xml=" + options.localConfig().basicOauthXml()
                        + " -> bin/custom/" + options.localConfig().oauthExtension())
                + (options.dryRun() ? ", DRY RUN" : ""));

        WorkspaceSetup.Result r = WorkspaceSetup.run(options, System.err::println);
        for (WorkspaceSetup.Step s : r.steps())
            System.out.println("[" + s.status() + "] " + s.name() + (s.detail().isEmpty() ? "" : " : " + s.detail()));
        if (!r.overwrites().isEmpty())
            System.out.println("files replaced (modules merge, local.properties, basic-oauth.xml): " + r.overwrites().size() + " (overwritten-files.csv)");
        System.out.println("report: " + r.reportDir());
        if (r.cancelled()) {
            System.out.println("quit: nothing changed");
            return 3;
        }
        if (!r.ok()) {
            System.out.println("[WARN] Setup stopped at a failed step; see steps.csv. Run again after fixing the cause and"
                    + " choose where to start: 2 (git step) when the zips were extracted, 3 (rename and file replacement)"
                    + " when the git step was done.");
            return 1;
        }
        System.out.println(options.dryRun() ? "dry run: nothing changed" : "ready: " + options.root());
        return 0;
    }

    /** "" csv: none (git's own credential settings). */
    private static GitCredential.Source credential(String csv, String userColumn, String passwordColumn, String user) {
        return csv == null || csv.isBlank() ? null : new GitCredential.Source(Path.of(csv.trim()), userColumn, passwordColumn, user);
    }

    /** Blank lines dropped; "" xml: no basic-oauth.xml step. */
    private static WorkspaceSetup.LocalConfig localConfig(List<String> lines, String oauthExtension, String basicOauthXml) {
        List<String> kept = lines.stream().map(String::strip).filter(s -> !s.isEmpty()).toList();
        return new WorkspaceSetup.LocalConfig(kept, oauthExtension,
                basicOauthXml == null || basicOauthXml.isBlank() ? null : Path.of(basicOauthXml.trim()));
    }

    /** "" or null: ask on the console (when the root is not empty); otherwise 1 to 4 (or FULL, GIT, CONFIG, EXIT). */
    private static WorkspaceSetup.Choice choice(String s) {
        if (s == null || s.isBlank()) return null;
        WorkspaceSetup.Choice c = WorkspaceSetup.Choice.parse(s);
        if (c == null) throw new IllegalArgumentException("start must be 1, 2, 3 or 4: " + s);
        return c;
    }

    private static String value(String[] args, int i, String option) {
        if (i >= args.length || args[i].startsWith("--")) throw new IllegalArgumentException(option + " needs a value");
        return args[i];
    }

    private static void usage() {
        System.err.println("usage: run.cmd   (no arguments: EDIT HERE settings of execute/Execute.java)");
        System.err.println("       run.cmd --root <dir> --platform-zip <zip>/hybris/bin [--module-zip <zip>/hybris/bin]..."
                + " [--git-url <url> --branch <name>] [--depth <n>] [--7zip <7z.exe>] [--git <git>]"
                + " [--allow-existing-root] [--dry-run] [--start-from 1|2|3|4]"
                + " [--git-credential-csv <csv> [--git-user-column <name>] [--git-password-column <name>]"
                + " [--git-credential-user <user>]] [--local-property <key=value>]... [--no-local-properties]"
                + " [--oauth-extension <path under bin/custom> --basic-oauth-xml <file>] [--out <reports dir>]");
    }
}
