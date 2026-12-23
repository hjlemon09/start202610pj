package com.sapcommerce.brokeconnections;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * CSV in the repository convention when writing: UTF-8 with BOM, CRLF, every field quoted.
 * Reading accepts quoted and unquoted fields, quoted line breaks and "" escapes.
 */
final class Csv {
    static final Charset MS932 = Charset.forName("MS932");

    private Csv() {
    }

    /**
     * Reader of a report of another tool of this repository (UTF-8, BOM optional). Streams the records, so large
     * reports such as dependency-routes.csv are not loaded at once.
     */
    static Reader open(Path path) throws IOException {
        return new Reader(Files.newBufferedReader(path, StandardCharsets.UTF_8), path.toString());
    }

    /**
     * Reader of a file made by a person (for example saved from Excel): UTF-8 with a BOM, UTF-8 without a BOM, or
     * else Windows Japanese (MS932). The charset found is given by {@link Reader#charset()}.
     */
    static Reader openDetected(Path path) throws IOException {
        byte[] bytes = Files.readAllBytes(path);
        Charset charset = StandardCharsets.UTF_8;
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            charset = MS932;
            text = new String(bytes, MS932);
        }
        Reader reader = new Reader(new BufferedReader(new StringReader(text)), path.toString());
        reader.charset = charset;
        return reader;
    }

    /** Record reader. {@link #next()} returns null at the end. The BOM of the first record is removed. */
    static final class Reader implements Closeable {
        private final BufferedReader in;
        private final String name;
        private Charset charset = StandardCharsets.UTF_8;

        private Reader(BufferedReader in, String name) throws IOException {
            this.in = in;
            this.name = name;
            in.mark(1);
            if (in.read() != '\uFEFF') in.reset();
        }

        Charset charset() {
            return charset;
        }

        /** The next record (fields may contain quoted line breaks), or null at the end of the file. */
        List<String> next() throws IOException {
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
            return name;
        }
    }

    /** True for a record of a blank line, or of only empty fields. */
    static boolean blank(List<String> record) {
        for (String value : record) if (!value.isEmpty()) return false;
        return true;
    }

    static BufferedWriter writer(Path path) throws IOException {
        BufferedWriter writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8);
        writer.write('\uFEFF');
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
