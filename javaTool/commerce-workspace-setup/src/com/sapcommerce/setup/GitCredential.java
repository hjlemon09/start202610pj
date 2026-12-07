package com.sapcommerce.setup;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * User name and password for git over HTTPS (e.g. AWS CodeCommit "HTTPS Git credentials"), read from the team's CSV.
 * The values never appear in {@link #toString()}, command lines, logs or reports: they are handed to git only through
 * the environment of the git process (see {@link WorkspaceSetup}).
 */
public final class GitCredential {
    /** Where to read the credential: the CSV, its two columns and, when it has several rows, the user to pick. */
    public record Source(Path csv, String userColumn, String passwordColumn, String user) {
        public Source {
            userColumn = userColumn == null || userColumn.isBlank() ? "User Name" : userColumn.trim();
            passwordColumn = passwordColumn == null || passwordColumn.isBlank() ? "Password" : passwordColumn.trim();
            user = user == null ? "" : user.trim();
        }
    }

    private final String user;
    private final String password;

    private GitCredential(String user, String password) {
        this.user = user;
        this.password = password;
    }

    String user() {
        return user;
    }

    String password() {
        return password;
    }

    @Override
    public String toString() {
        return "GitCredential[***]";
    }

    /**
     * Reads the CSV (UTF-8 with or without BOM, otherwise the system encoding, e.g. saved by Excel). Column names are
     * matched ignoring case and surrounding spaces. With {@code user} empty the CSV must have exactly one data row.
     */
    public static GitCredential read(Source s) {
        if (!Files.isRegularFile(s.csv())) throw new IllegalArgumentException("git credential CSV not found: " + s.csv());
        List<List<String>> rows;
        try {
            rows = parse(decode(Files.readAllBytes(s.csv())));
        } catch (IOException e) {
            throw new IllegalArgumentException("cannot read git credential CSV: " + s.csv() + ": " + e.getMessage());
        }
        if (rows.isEmpty()) throw new IllegalArgumentException("git credential CSV is empty: " + s.csv());
        List<String> header = rows.get(0);
        int u = column(header, s.userColumn(), s), p = column(header, s.passwordColumn(), s);
        List<List<String>> data = new ArrayList<>();
        for (List<String> r : rows.subList(1, rows.size()))
            if (!(r.size() == 1 && r.get(0).isBlank())) data.add(r);
        List<List<String>> hits = new ArrayList<>();
        for (List<String> r : data)
            if (s.user().isEmpty() || value(r, u).equals(s.user())) hits.add(r);
        if (hits.isEmpty())
            throw new IllegalArgumentException(s.user().isEmpty() ? "git credential CSV has no data row: " + s.csv()
                    : "user '" + s.user() + "' not found in column '" + s.userColumn() + "' of " + s.csv());
        if (hits.size() > 1)
            throw new IllegalArgumentException("git credential CSV has " + hits.size() + " rows" + (s.user().isEmpty()
                    ? "; set the user to use (GIT_CREDENTIAL_USER)" : " for user '" + s.user() + "'") + ": " + s.csv());
        String user = value(hits.get(0), u), password = value(hits.get(0), p);
        if (user.isEmpty() || password.isEmpty())
            throw new IllegalArgumentException("user name or password is empty in " + s.csv());
        return new GitCredential(user, password);
    }

    private static int column(List<String> header, String name, Source s) {
        for (int i = 0; i < header.size(); i++)
            if (header.get(i).trim().toLowerCase(Locale.ROOT).equals(name.toLowerCase(Locale.ROOT))) return i;
        throw new IllegalArgumentException("column '" + name + "' not in " + s.csv() + " (columns: " + header + ")");
    }

    private static String value(List<String> row, int i) {
        return i < row.size() ? row.get(i).trim() : "";
    }

    static String decode(byte[] bytes) {
        int skip = bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF ? 3 : 0;
        ByteBuffer b = ByteBuffer.wrap(bytes, skip, bytes.length - skip);
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(b).toString();
        } catch (CharacterCodingException e) {
            String nativeEncoding = System.getProperty("native.encoding");
            Charset cs = nativeEncoding != null && Charset.isSupported(nativeEncoding) ? Charset.forName(nativeEncoding)
                    : Charset.defaultCharset();
            return new String(bytes, cs);
        }
    }

    /** RFC 4180 records: quoted fields may contain commas, doubled quotes and line breaks. */
    static List<List<String>> parse(String text) {
        List<List<String>> rows = new ArrayList<>();
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false, any = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            any = true;
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else quoted = false;
                } else field.append(c);
            } else if (c == '"') quoted = true;
            else if (c == ',') {
                fields.add(field.toString());
                field.setLength(0);
            } else if (c == '\n') {
                fields.add(field.toString());
                field.setLength(0);
                rows.add(fields);
                fields = new ArrayList<>();
                any = false;
            } else if (c != '\r') field.append(c);
        }
        if (any) {
            fields.add(field.toString());
            rows.add(fields);
        }
        return rows;
    }
}
