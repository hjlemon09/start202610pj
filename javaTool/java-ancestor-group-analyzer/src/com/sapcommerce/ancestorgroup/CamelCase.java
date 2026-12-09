package com.sapcommerce.ancestorgroup;

import java.util.ArrayList;
import java.util.List;

/**
 * Splits a Java type name into camel-case words.
 * <ul>
 * <li>A new word starts at an upper-case letter that follows a lower-case letter or a digit:
 * {@code AaaBbbController -> Aaa, Bbb, Controller}.</li>
 * <li>A run of capitals is one word (an acronym); its last capital starts the next word when a lower-case letter follows:
 * {@code BeforeAAAController -> Before, AAA, Controller}, {@code MyDAO -> My, DAO}.</li>
 * <li>Digits stay with the word before them: {@code Base64Encoder -> Base64, Encoder}.</li>
 * <li>Any other character ({@code _ - $ .}) separates words and is dropped.</li>
 * <li>Compound words given by the caller (e.g. {@code LogIn}) are kept as one word:
 * {@code UserLogIn -> User, LogIn} instead of {@code User, Log, In}.</li>
 * </ul>
 * Words keep their case; they are compared exactly.
 */
public final class CamelCase {
    private CamelCase() {
    }

    public static List<String> split(String name) {
        return split(name, List.of());
    }

    /** Splits {@code name}, then joins adjacent words that together spell one of {@code compoundWords}. */
    public static List<String> split(String name, List<String> compoundWords) {
        List<String> words = basicSplit(name);
        for (String compound : compoundWords) {
            List<String> parts = basicSplit(compound);
            if (parts.size() < 2) continue;
            for (int i = 0; i + parts.size() <= words.size(); i++) {
                if (words.subList(i, i + parts.size()).equals(parts)) {
                    List<String> range = words.subList(i, i + parts.size());
                    range.clear();
                    words.add(i, String.join("", parts));
                }
            }
        }
        return words;
    }

    /** The last word of {@code name}, or the empty string when the name has no letter or digit. */
    public static String lastWord(String name, List<String> compoundWords) {
        List<String> words = split(name, compoundWords);
        return words.isEmpty() ? "" : words.get(words.size() - 1);
    }

    private static List<String> basicSplit(String name) {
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
