package com.sapcommerce.javaname;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits a Java type name into camel-case words.
 * <ul>
 * <li>A new word starts at an upper-case letter that follows a lower-case letter or a digit:
 * {@code DefaultProductFacade -> Default, Product, Facade}, {@code Oauth2Config -> Oauth2, Config}.</li>
 * <li>A run of capitals is one word (an acronym); its last capital starts the next word when a lower-case letter follows:
 * {@code HTTPRequestHandler -> HTTP, Request, Handler}, {@code IOUtils -> IO, Utils}, {@code MyDAO -> My, DAO}.</li>
 * <li>Digits stay with the word before them: {@code Base64Encoder -> Base64, Encoder}.</li>
 * <li>Any other character ({@code _ - $ .}) separates words and is dropped: {@code package-info -> package, info}.</li>
 * </ul>
 * Words keep their case; they are compared exactly.
 */
public final class CamelCase {
    private CamelCase() {
    }

    public static List<String> split(String name) {
        List<String> words = new ArrayList<>();
        StringBuilder w = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (!Character.isLetterOrDigit(c)) {
                flush(words, w);
                continue;
            }
            if (w.length() > 0 && Character.isUpperCase(c)) {
                char prev = w.charAt(w.length() - 1);
                boolean nextLower = i + 1 < name.length() && Character.isLowerCase(name.charAt(i + 1));
                if (Character.isLowerCase(prev) || Character.isDigit(prev) || (Character.isUpperCase(prev) && nextLower))
                    flush(words, w);
            }
            w.append(c);
        }
        flush(words, w);
        return words;
    }

    private static void flush(List<String> words, StringBuilder w) {
        if (w.length() > 0) words.add(w.toString());
        w.setLength(0);
    }
}
