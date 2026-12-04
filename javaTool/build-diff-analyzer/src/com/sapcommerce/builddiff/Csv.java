package com.sapcommerce.builddiff;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** CSV in the repository convention: UTF-8 with BOM, CRLF, every field quoted. */
final class Csv {
    private Csv() {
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
