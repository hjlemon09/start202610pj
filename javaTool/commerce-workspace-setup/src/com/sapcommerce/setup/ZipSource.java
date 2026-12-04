package com.sapcommerce.setup;

import java.nio.file.Path;
import java.util.Locale;

/**
 * A zip file and a folder inside it, written as one path: {@code C:/download/CXCOMM2211.ZIP/hybris/bin} is the zip
 * {@code C:/download/CXCOMM2211.ZIP} and the folder {@code hybris/bin} in it.
 */
public record ZipSource(Path zip, String inner) {
    public static ZipSource parse(String spec) {
        if (spec == null || spec.isBlank()) throw new IllegalArgumentException("zip path is empty");
        String s = spec.trim().replace('\\', '/');
        String lower = s.toLowerCase(Locale.ROOT);
        int end = -1;
        for (int i = lower.indexOf(".zip"); i >= 0; i = lower.indexOf(".zip", i + 1))
            if (i + 4 == s.length() || s.charAt(i + 4) == '/') end = i + 4; // the last ".zip" that ends a path part
        if (end < 0) throw new IllegalArgumentException("not a zip path (<file>.zip/hybris/bin expected): " + spec);
        String inner = s.substring(end).replaceAll("^/+|/+$", "");
        if (inner.isEmpty())
            throw new IllegalArgumentException("folder in the zip missing (<file>.zip/hybris/bin expected): " + spec);
        return new ZipSource(Path.of(s.substring(0, end)), inner);
    }

    @Override
    public String toString() {
        return zip + " :: " + inner;
    }
}
