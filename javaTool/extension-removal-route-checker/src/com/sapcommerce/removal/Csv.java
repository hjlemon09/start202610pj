package com.sapcommerce.removal;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * CSV in the repository convention: UTF-8 with BOM, CRLF, every field quoted.
 * The reader streams rows, so large reports such as resource-files.csv are not loaded at once.
 */
final class Csv {
    private Csv() {
    }

    /** Every row keyed by header name. Fails when a required column is missing. For small files. */
    static List<Map<String, String>> read(Path path, String... required) throws IOException {
        List<Map<String, String>> rows = new ArrayList<>();
        try (Reader reader = new Reader(path, required)) {
            Map<String, String> row;
            while ((row = reader.next()) != null) rows.add(row);
        }
        return rows;
    }

    /** Streaming reader. {@link #next()} returns null at the end. Blank lines are skipped. */
    static final class Reader implements Closeable {
        private final BufferedReader in;
        private final List<String> header;
        private final Path path;

        Reader(Path path, String... required) throws IOException {
            this(path, Files.newBufferedReader(path, StandardCharsets.UTF_8), required);
        }

        /** Reads already decoded text (e.g. a user file that may not be UTF-8). {@code path} is for messages. */
        Reader(Path path, BufferedReader text, String... required) throws IOException {
            this.path = path;
            this.in = text;
            in.mark(1);
            if (in.read() != '﻿') in.reset();
            List<String> h = record();
            if (h == null) {
                in.close();
                throw new IOException("Empty CSV: " + path);
            }
            header = h;
            for (String column : required) {
                if (!header.contains(column)) {
                    in.close();
                    throw new IOException("Column '" + column + "' missing in " + path);
                }
            }
        }

        List<String> header() {
            return header;
        }

        Map<String, String> next() throws IOException {
            List<String> r;
            do {
                r = record();
                if (r == null) return null;
            } while (r.size() == 1 && r.get(0).isEmpty());
            Map<String, String> values = new LinkedHashMap<>();
            for (int j = 0; j < header.size(); j++) values.put(header.get(j), j < r.size() ? r.get(j) : "");
            return values;
        }

        /** One record (fields may contain quoted line breaks), or null at the end of the file. */
        private List<String> record() throws IOException {
            int c = in.read();
            if (c < 0) return null;
            List<String> row = new ArrayList<>();
            StringBuilder field = new StringBuilder();
            boolean quoted = false;
            for (; c >= 0; c = in.read()) {
                if (quoted) {
                    if (c != '"') {
                        field.append((char) c);
                    } else {
                        in.mark(1);
                        int d = in.read();
                        if (d == '"') field.append('"');
                        else {
                            quoted = false;
                            if (d >= 0) in.reset();
                        }
                    }
                } else if (c == '"') {
                    quoted = true;
                } else if (c == ',') {
                    row.add(field.toString());
                    field.setLength(0);
                } else if (c == '\n') {
                    break;
                } else if (c != '\r') {
                    field.append((char) c);
                }
            }
            row.add(field.toString());
            return row;
        }

        @Override
        public void close() throws IOException {
            in.close();
        }

        @Override
        public String toString() {
            return path.toString();
        }
    }

    static BufferedWriter writer(Path path) throws IOException {
        BufferedWriter writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8);
        writer.write('﻿');
        return writer;
    }

    static void row(BufferedWriter out, Object... values) throws IOException {
        for (int i = 0; i < values.length; i++) {
            if (i != 0) out.write(',');
            out.write('"');
            out.write(String.valueOf(values[i] == null ? "" : values[i]).replace("\"", "\"\""));
            out.write('"');
        }
        out.write("\r\n");
    }
}
