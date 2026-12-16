package com.tools.filelistdiff;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** CSV in the repository convention: UTF-8 with BOM, CRLF, every field quoted. */
final class Csv {
    private Csv() {
    }

    /** Callback for one data row, keyed by header name. */
    interface RowHandler {
        void row(Map<String, String> values) throws IOException;
    }

    /** Small files: every row keyed by header name. Fails when a required column is missing. */
    static List<Map<String, String>> read(Path path, String... required) throws IOException {
        List<Map<String, String>> out = new ArrayList<>();
        stream(path, out::add, required);
        return out;
    }

    /**
     * Reads the file row by row (large inputs can have hundreds of thousands of rows). Quoted fields may contain
     * commas, doubled quotes and line breaks. Fails when a required column is missing.
     */
    static void stream(Path path, RowHandler handler, String... required) throws IOException {
        try (BufferedReader in = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            in.mark(1);
            if (in.read() != '﻿') in.reset();
            List<String> header = record(in);
            if (header == null) throw new IOException("Empty CSV: " + path);
            for (String column : required)
                if (!header.contains(column)) throw new IOException("Column '" + column + "' missing in " + path);
            for (List<String> row; (row = record(in)) != null; ) {
                if (row.size() == 1 && row.get(0).isEmpty()) continue;
                Map<String, String> values = new LinkedHashMap<>();
                for (int j = 0; j < header.size(); j++) values.put(header.get(j), j < row.size() ? row.get(j) : "");
                handler.row(values);
            }
        }
    }

    /** Column names of the first record (empty for an empty file). */
    static List<String> header(Path path) throws IOException {
        try (BufferedReader in = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            in.mark(1);
            if (in.read() != '﻿') in.reset();
            List<String> header = record(in);
            return header == null ? List.of() : header;
        }
    }

    /** One record, or null at the end of the input. */
    private static List<String> record(BufferedReader in) throws IOException {
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false, any = false;
        for (int c; (c = in.read()) != -1; ) {
            any = true;
            if (quoted) {
                if (c == '"') {
                    in.mark(1);
                    if (in.read() == '"') field.append('"');
                    else {
                        in.reset();
                        quoted = false;
                    }
                } else field.append((char) c);
            } else if (c == '"') quoted = true;
            else if (c == ',') {
                fields.add(field.toString());
                field.setLength(0);
            } else if (c == '\n') {
                fields.add(field.toString());
                return fields;
            } else if (c != '\r') field.append((char) c);
        }
        if (!any) return null;
        fields.add(field.toString());
        return fields;
    }

    static BufferedWriter writer(Path path) throws IOException {
        BufferedWriter out = Files.newBufferedWriter(path, StandardCharsets.UTF_8);
        out.write('﻿');
        return out;
    }

    static void row(BufferedWriter out, Object... values) throws IOException {
        row(out, java.util.Arrays.asList(values));
    }

    static void row(BufferedWriter out, List<?> values) throws IOException {
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) out.write(',');
            Object v = values.get(i);
            out.write('"');
            out.write(v == null ? "" : v.toString().replace("\"", "\"\""));
            out.write('"');
        }
        out.write("\r\n");
    }
}
