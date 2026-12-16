package com.sapcommerce.resource;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * File extensions treated as Accelerator storefront (JSP-based UI) resources.
 * <p>
 * Used by the "accelerator resource only" option: an extension is reported only when it has at least one file whose
 * file extension (lower case, see {@link ResourceInventory#fileExtension(String)}) is in {@link #EXTENSIONS}.
 * <p>
 * To change the judgment, edit {@link #EXTENSIONS} here and the table in README.md together.
 */
public final class AcceleratorFileExtensions {

    /** file extension (lower case, without dot) -&gt; what it is in an Accelerator storefront. Order is kept for reports. */
    private static final String[][] TABLE = {
            {"jsp", "JSP page (views, CMS component and page templates)"},
            {"jspf", "JSP fragment included by JSP pages"},
            {"tag", "JSP tag file (WEB-INF/tags)"},
            {"tld", "JSP tag library descriptor"},
            {"less", "LESS style source (compiled to CSS)"},
            {"css", "style sheet"},
            {"js", "JavaScript"},
    };

    /** The file extensions of {@link #TABLE}, lower case, in table order. */
    public static final Set<String> EXTENSIONS;

    static {
        Set<String> set = new LinkedHashSet<>();
        for (String[] row : TABLE) set.add(row[0]);
        EXTENSIONS = Collections.unmodifiableSet(set);
    }

    private AcceleratorFileExtensions() {
    }

    /** True when the file extension (any case, without dot) is an Accelerator resource. */
    public static boolean contains(String fileExtension) {
        return fileExtension != null && EXTENSIONS.contains(fileExtension.toLowerCase(Locale.ROOT));
    }

    /** Description of a file extension of {@link #EXTENSIONS}, or "" when it is not one. */
    public static String description(String fileExtension) {
        if (fileExtension == null) return "";
        String key = fileExtension.toLowerCase(Locale.ROOT);
        for (String[] row : TABLE) if (row[0].equals(key)) return row[1];
        return "";
    }
}
