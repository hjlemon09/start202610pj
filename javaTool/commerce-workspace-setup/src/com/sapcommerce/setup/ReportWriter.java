package com.sapcommerce.setup;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Writes one timestamped report folder per run (UTF-8 BOM, CRLF, every value quoted). */
public final class ReportWriter {
    public static final List<String> FILES = List.of("steps.csv", "overwritten-files.csv", "summary.csv");

    private ReportWriter() {
    }

    static Path createDirectory(Path outRoot) throws IOException {
        Files.createDirectories(outRoot);
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        return Files.createTempDirectory(outRoot, timestamp + "_").toAbsolutePath().normalize();
    }

    static void write(Path dir, WorkspaceSetup.Result r) throws IOException {
        try (BufferedWriter out = Csv.writer(dir.resolve("steps.csv"))) {
            Csv.row(out, "no", "step", "status", "exit_code", "elapsed_seconds", "detail", "command");
            int i = 0;
            for (WorkspaceSetup.Step s : r.steps())
                Csv.row(out, ++i, s.name(), s.status(), s.exitCode(), s.millis() / 1000, s.detail(), s.command());
        }
        try (BufferedWriter out = Csv.writer(dir.resolve("overwritten-files.csv"))) {
            Csv.row(out, "source", "relative_path"); // module zip, local-local.properties or the basic-oauth.xml given
            for (WorkspaceSetup.Overwrite w : r.overwrites()) Csv.row(out, w.module(), w.relativePath());
        }
        WorkspaceSetup.Options o = r.options();
        try (BufferedWriter out = Csv.writer(dir.resolve("summary.csv"))) {
            Csv.row(out, "metric", "value");
            Csv.row(out, "root", o.root());
            Csv.row(out, "platform_zip", o.platformZip().zip());
            Csv.row(out, "platform_zip_folder", o.platformZip().inner());
            for (ZipSource z : o.moduleZips()) Csv.row(out, "module_zip", z.zip() + " :: " + z.inner());
            Csv.row(out, "git_url", WorkspaceSetup.maskUrl(o.gitUrl()));
            Csv.row(out, "git_branch", o.gitBranch());
            Csv.row(out, "git_depth", o.gitDepth());
            Csv.row(out, "git_credential_csv", o.credential() == null ? "" : o.credential().csv());
            WorkspaceSetup.LocalConfig c = o.localConfig();
            Csv.row(out, "local_properties_lines", c == null ? "" : String.join(" / ", c.propertiesLines()));
            Csv.row(out, "oauth_extension", c == null ? "" : c.oauthExtension());
            Csv.row(out, "basic_oauth_xml", c == null || c.basicOauthXml() == null ? "" : c.basicOauthXml());
            Csv.row(out, "dry_run", o.dryRun());
            Csv.row(out, "start_from", r.choice() == null ? "" : r.choice().number + " " + r.choice());
            Csv.row(out, "moved_files", r.movedFiles());
            Csv.row(out, "overwritten_files", r.overwrites().size());
            Csv.row(out, "elapsed_seconds", r.elapsedMillis() / 1000);
            Csv.row(out, "complete", r.ok());
        }
    }
}
