package com.sapcommerce.javafile;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads one Java source file: package, imports, every type declaration (class / interface / enum / record /
 * annotation, also member and local types) and every annotation, with what the annotation is put on.
 * <p>
 * A small lexer drops comments and keeps string, char and text-block literals as single tokens, so {@code @} in a
 * comment (Javadoc {@code @param}) or in a string is never taken as an annotation. The structure is followed with a
 * stack of brackets; this is not a compiler, so the target of an annotation in unusual code can be {@code OTHER}.
 */
public final class JavaSourceScanner {
    /** Modifiers that can stand between annotations and a declaration (they keep the "start of a declaration" state). */
    static final Set<String> MODIFIERS = Set.of("public", "protected", "private", "static", "final", "abstract", "native",
            "synchronized", "transient", "volatile", "strictfp", "default", "sealed", "non");

    /** Annotation targets written to the CSV. */
    static final String PACKAGE = "PACKAGE", MODULE = "MODULE", TYPE = "TYPE", FIELD = "FIELD", METHOD = "METHOD",
            CONSTRUCTOR = "CONSTRUCTOR", PARAMETER = "PARAMETER", RECORD_COMPONENT = "RECORD_COMPONENT",
            ENUM_CONSTANT = "ENUM_CONSTANT", LOCAL = "LOCAL", TYPE_USE = "TYPE_USE",
            ANNOTATION_ARGUMENT = "ANNOTATION_ARGUMENT", OTHER = "OTHER";

    /** One token. {@code literal}: string, char, text block or number (text is a placeholder). */
    record Tok(String text, boolean literal, int line, int start, int end) {
    }

    /**
     * One type declaration. {@code kind}: class, interface, enum, record or annotation. {@code topLevel}: not inside
     * another type; {@code local}: declared inside a method body or initializer.
     */
    public record TypeDecl(String name, String kind, String fqn, String modifiers, boolean topLevel, boolean local,
            int line) {
    }

    /**
     * One annotation as written. {@code member}: name of what it is put on (type, method, field, parameter, enum
     * constant, package); {@code enclosingType}: the annotated type itself for TYPE, else the type it is written in.
     * {@code arguments}: text between the parentheses, white space collapsed.
     */
    public record Annotation(String written, int line, String target, String member, String enclosingType,
            String arguments) {
    }

    /**
     * One import declaration as written: {@code name} is {@code a.b.C}, {@code a.b.*}, {@code a.b.C.member} or
     * {@code a.b.C.*} (white space and comments removed).
     */
    public record ImportDecl(String name, boolean isStatic, int line) {
        public boolean onDemand() {
            return name.endsWith(".*");
        }
    }

    /**
     * {@code imports}: simple name to qualified name of single-type imports; {@code wildcardImports}: {@code a.b} of
     * {@code a.b.*}; {@code importDeclarations}: every import (static ones too) in source order.
     */
    public record Parsed(String packageName, Map<String, String> imports, List<String> wildcardImports,
            List<TypeDecl> types, List<Annotation> annotations, List<ImportDecl> importDeclarations) {
    }

    private enum Kind { TYPE_BODY, BLOCK, PARENS, PARAMS, RECORD_HEADER, ANNOTATION_ARGS }

    private static final class Frame {
        final Kind kind;
        final TypeDecl type;
        /** Nothing but annotations and modifiers since the last declaration ended (only TYPE_BODY, PARAMS, RECORD_HEADER). */
        boolean declStart = true;
        /** Enum body before the first ';'. */
        boolean enumConstants;
        /** '=' seen in the current member (parentheses after it are calls, not parameters). */
        boolean assigned;

        Frame(Kind kind, TypeDecl type) {
            this.kind = kind;
            this.type = type;
        }
    }

    static final int MAX_ARGUMENT_LENGTH = 300;

    private final String src;
    private final List<Tok> t;
    private final Deque<Frame> stack = new ArrayDeque<>();
    private final Map<String, String> imports = new LinkedHashMap<>();
    private final List<String> wildcards = new ArrayList<>();
    private final List<ImportDecl> importDecls = new ArrayList<>();
    private final List<TypeDecl> types = new ArrayList<>();
    private final List<Annotation> annotations = new ArrayList<>();
    private String pkg = "";
    /** Type whose name was read but whose body '{' has not come yet. */
    private TypeDecl pending;
    private boolean pendingHeaderSeen;
    private int pos;

    private JavaSourceScanner(String source) {
        this.src = source;
        this.t = tokens(source);
    }

    public static Parsed parse(String source) {
        return new JavaSourceScanner(source).scan();
    }

    private Parsed scan() {
        while (pos < t.size()) {
            Tok tok = t.get(pos);
            String s = tok.text();
            Frame top = stack.peek();
            if (tok.literal()) {
                mid(top);
                pos++;
                continue;
            }
            if (s.equals("@")) {
                if (get(pos + 1).equals("interface")) pos++; // annotation type declaration: 'interface' comes next
                else if (ident(pos + 1)) annotation();
                else pos++;
                continue;
            }
            if (top == null && pending == null && s.equals("package")) {
                pos++;
                pkg = qualifiedUntilSemicolon();
                continue;
            }
            if (top == null && pending == null && s.equals("import")) {
                pos++;
                importDeclaration();
                continue;
            }
            if (typeStart(pos)) {
                declareType();
                continue;
            }
            switch (s) {
                case "{" -> {
                    if (pending != null) {
                        Frame f = new Frame(Kind.TYPE_BODY, pending);
                        f.enumConstants = pending.kind().equals("enum");
                        stack.push(f);
                        pending = null;
                    } else {
                        mid(top);
                        stack.push(new Frame(Kind.BLOCK, null));
                    }
                }
                case "}" -> {
                    pop(true);
                    Frame parent = stack.peek();
                    if (parent != null && parent.kind == Kind.TYPE_BODY) {
                        parent.declStart = true;
                        parent.assigned = false;
                    }
                }
                case "(" -> {
                    Kind k;
                    if (pending != null && pending.kind().equals("record") && !pendingHeaderSeen) {
                        k = Kind.RECORD_HEADER;
                        pendingHeaderSeen = true;
                    } else if (pending == null && top != null && top.kind == Kind.TYPE_BODY && !top.enumConstants
                            && !top.assigned && ident(pos - 1)) {
                        k = Kind.PARAMS;
                    } else {
                        k = Kind.PARENS;
                    }
                    mid(top);
                    stack.push(new Frame(k, null));
                }
                case ")" -> pop(false);
                case ";" -> {
                    if (top != null && top.kind == Kind.TYPE_BODY) {
                        top.declStart = true;
                        top.enumConstants = false;
                        top.assigned = false;
                    }
                }
                case "," -> {
                    if (top != null && (top.kind == Kind.PARAMS || top.kind == Kind.RECORD_HEADER)) top.declStart = true;
                }
                case "=" -> {
                    if (top != null) top.assigned = true;
                    mid(top);
                }
                default -> {
                    if (!MODIFIERS.contains(s)) mid(top);
                }
            }
            pos++;
        }
        return new Parsed(pkg, imports, List.copyOf(wildcards), List.copyOf(types), List.copyOf(annotations),
                List.copyOf(importDecls));
    }

    /** At '@' followed by a name. Records the annotation and, if it has arguments, enters them (nested annotations). */
    private void annotation() {
        int line = t.get(pos).line();
        pos++;
        StringBuilder written = new StringBuilder(t.get(pos).text());
        pos++;
        while (get(pos).equals(".") && ident(pos + 1)) {
            written.append('.').append(t.get(pos + 1).text());
            pos += 2;
        }
        String arguments = "";
        int after = pos;
        if (get(pos).equals("(")) {
            int close = matching(pos);
            int end = close < t.size() ? t.get(close).start() : src.length();
            arguments = collapse(src.substring(t.get(pos).end(), end));
            after = close + 1;
        }
        String[] target = target(after);
        annotations.add(new Annotation(written.toString(), line, target[0], target[1], target[2], arguments));
        if (get(pos).equals("(")) {
            stack.push(new Frame(Kind.ANNOTATION_ARGS, null));
            pos++;
        }
    }

    /** {target, member, enclosing type} of the annotation whose tokens end before {@code after}. */
    private String[] target(int after) {
        String enclosing = pending != null ? pending.fqn() : nearestTypeFqn();
        if (inside(Kind.ANNOTATION_ARGS)) return new String[] {ANNOTATION_ARGUMENT, "", enclosing};
        if (inside(Kind.BLOCK)) return new String[] {LOCAL, "", enclosing};
        Frame top = stack.peek();
        if (top != null && (top.kind == Kind.PARAMS || top.kind == Kind.RECORD_HEADER)) {
            if (!top.declStart) return new String[] {TYPE_USE, "", enclosing};
            return new String[] {top.kind == Kind.PARAMS ? PARAMETER : RECORD_COMPONENT, parameterName(after), enclosing};
        }
        if (pending != null) return new String[] {TYPE_USE, "", enclosing}; // in extends / implements / type parameters
        if (top != null && top.kind == Kind.PARENS) return new String[] {OTHER, "", enclosing};
        int j = skipAnnotationsAndModifiers(after);
        if (top == null) {
            String s = get(j);
            if (s.equals("package")) return new String[] {PACKAGE, qualifiedAt(j + 1), ""};
            if (s.equals("module") || s.equals("open")) return new String[] {MODULE, qualifiedAt(s.equals("open") ? j + 2 : j + 1), ""};
            String name = typeNameAt(j);
            if (name != null) return new String[] {TYPE, name, pkg.isEmpty() ? name : pkg + "." + name};
            return new String[] {OTHER, "", ""};
        }
        // directly in a type body
        if (top.enumConstants) return new String[] {ENUM_CONSTANT, ident(j) ? get(j) : "", enclosing};
        if (!top.declStart) return new String[] {TYPE_USE, "", enclosing};
        String name = typeNameAt(j);
        if (name != null) return new String[] {TYPE, name, enclosing + "." + name};
        if (get(j).equals("<")) j = skipAngles(j);
        if (ident(j) && get(j + 1).equals("(")) return new String[] {CONSTRUCTOR, get(j), enclosing};
        int angle = 0;
        for (int k = j; k < t.size(); k++) {
            String s = get(k);
            if (s.equals("@") && ident(k + 1)) {
                k = skipAnnotation(k) - 1;
            } else if (s.equals("<")) {
                angle++;
            } else if (s.equals(">")) {
                angle = Math.max(0, angle - 1);
            } else if (angle == 0) {
                if (s.equals("(")) return new String[] {METHOD, identBefore(k), enclosing};
                if (s.equals("=") || s.equals(";") || s.equals(",")) return new String[] {FIELD, identBefore(k), enclosing};
                if (s.equals("{") || s.equals("}")) break;
            }
        }
        return new String[] {OTHER, "", enclosing};
    }

    /** Name of the parameter / record component that starts at {@code from} (after its annotations). */
    private String parameterName(int from) {
        int depth = 0;
        for (int k = skipAnnotationsAndModifiers(from); k < t.size(); k++) {
            String s = get(k);
            if (s.equals("@") && ident(k + 1)) k = skipAnnotation(k) - 1;
            else if (s.equals("<") || s.equals("(") || s.equals("[")) depth++;
            else if (s.equals(">") || s.equals("]")) depth = Math.max(0, depth - 1);
            else if (s.equals(")")) {
                if (depth == 0) return identBefore(k);
                depth--;
            } else if (s.equals(",") && depth == 0) return identBefore(k);
        }
        return "";
    }

    /** Name of the type declared at {@code j} (class / interface / enum / record / @interface), or null. */
    private String typeNameAt(int j) {
        if (get(j).equals("@") && get(j + 1).equals("interface") && ident(j + 2)) return get(j + 2);
        return typeStart(j) ? get(j + 1) : null;
    }

    private void declareType() {
        String keyword = t.get(pos).text();
        boolean annotationType = keyword.equals("interface") && pos > 0 && t.get(pos - 1).text().equals("@");
        String name = t.get(pos + 1).text();
        String outer = nearestTypeFqn();
        String fqn = !outer.isEmpty() ? outer + "." + name : pkg.isEmpty() ? name : pkg + "." + name;
        TypeDecl d = new TypeDecl(name, annotationType ? "annotation" : keyword, fqn,
                modifiersBefore(annotationType ? pos - 2 : pos - 1), stack.isEmpty(), inside(Kind.BLOCK),
                t.get(pos).line());
        types.add(d);
        mid(stack.peek());
        pending = d;
        pendingHeaderSeen = false;
        pos += 2;
    }

    private String modifiersBefore(int p) {
        List<String> mods = new ArrayList<>();
        for (int k = p; k >= 0 && MODIFIERS.contains(get(k)); k--) mods.add(0, get(k));
        if (p >= 2 && get(p).equals("sealed") && get(p - 1).equals("-") && get(p - 2).equals("non")) { // non-sealed
            mods.clear();
            mods.add("non-sealed");
            for (int k = p - 3; k >= 0 && MODIFIERS.contains(get(k)); k--) mods.add(0, get(k));
        }
        return String.join(" ", mods);
    }

    private void importDeclaration() {
        int line = t.get(pos - 1).line();
        if (get(pos).equals("static")) {
            pos++;
            String member = qualifiedUntilSemicolon(); // static imports are not types: recorded only
            if (!member.isEmpty()) importDecls.add(new ImportDecl(member, true, line));
            return;
        }
        String name = qualifiedUntilSemicolon();
        if (!name.isEmpty()) importDecls.add(new ImportDecl(name, false, line));
        if (name.endsWith(".*")) wildcards.add(name.substring(0, name.length() - 2));
        else if (!name.isEmpty()) imports.put(name.substring(name.lastIndexOf('.') + 1), name);
    }

    private String qualifiedUntilSemicolon() {
        StringBuilder s = new StringBuilder();
        while (pos < t.size() && !get(pos).equals(";")) {
            String tok = get(pos);
            if (ident(pos) || tok.equals(".") || tok.equals("*")) s.append(tok);
            pos++;
        }
        pos++;
        return s.toString();
    }

    private String qualifiedAt(int k) {
        StringBuilder s = new StringBuilder();
        while (k < t.size() && (ident(k) || get(k).equals("."))) s.append(get(k++));
        return s.toString();
    }

    private boolean typeStart(int p) {
        if (p >= t.size() || t.get(p).literal() || !ident(p + 1)) return false;
        if (p > 0 && get(p - 1).equals(".")) return false; // Foo.class
        String tok = get(p);
        if (tok.equals("class") || tok.equals("interface") || tok.equals("enum")) return true;
        return tok.equals("record") && (get(p + 2).equals("(") || get(p + 2).equals("<"));
    }

    private int skipAnnotationsAndModifiers(int j) {
        while (j < t.size()) {
            if (get(j).equals("@") && ident(j + 1) && !get(j + 1).equals("interface")) j = skipAnnotation(j);
            else if (MODIFIERS.contains(get(j)) || (get(j).equals("-") && get(j - 1).equals("non"))) j++;
            else break;
        }
        return j;
    }

    /** Index after the annotation that starts with '@' at {@code j}. */
    private int skipAnnotation(int j) {
        j += 2;
        while (get(j).equals(".") && ident(j + 1)) j += 2;
        if (get(j).equals("(")) j = matching(j) + 1;
        return j;
    }

    private int skipAngles(int j) {
        int depth = 0;
        for (; j < t.size(); j++) {
            String s = get(j);
            if (s.equals("<")) depth++;
            else if (s.equals(">") && --depth == 0) return j + 1;
            else if (s.equals("(") || s.equals("{") || s.equals(";")) return j;
        }
        return j;
    }

    /** Index of the ')' matching the '(' at {@code open}, or the token count if there is none. */
    private int matching(int open) {
        int depth = 0;
        for (int k = open; k < t.size(); k++) {
            String s = get(k);
            if (s.equals("(")) depth++;
            else if (s.equals(")") && --depth == 0) return k;
        }
        return t.size();
    }

    private String identBefore(int k) {
        for (int i = k - 1; i >= 0; i--) {
            String s = get(i);
            if (s.equals("]") || s.equals("[")) continue; // int a[] = ...
            return ident(i) ? s : "";
        }
        return "";
    }

    private void pop(boolean brace) {
        boolean found = false;
        for (Frame f : stack)
            if ((f.kind == Kind.TYPE_BODY || f.kind == Kind.BLOCK) == brace) {
                found = true;
                break;
            }
        if (!found) return; // unbalanced source: ignore the extra closing bracket
        while (!stack.isEmpty()) {
            Frame f = stack.pop();
            if ((f.kind == Kind.TYPE_BODY || f.kind == Kind.BLOCK) == brace) return;
        }
    }

    private boolean inside(Kind kind) {
        for (Frame f : stack) if (f.kind == kind) return true;
        return false;
    }

    private String nearestTypeFqn() {
        for (Frame f : stack) if (f.kind == Kind.TYPE_BODY) return f.type.fqn();
        return "";
    }

    private static void mid(Frame f) {
        if (f != null) f.declStart = false;
    }

    private String get(int p) {
        return p >= 0 && p < t.size() ? t.get(p).text() : "";
    }

    private boolean ident(int p) {
        return p >= 0 && p < t.size() && !t.get(p).literal() && Character.isJavaIdentifierStart(t.get(p).text().charAt(0));
    }

    static String collapse(String s) {
        String c = s.replaceAll("\\s+", " ").trim();
        return c.length() <= MAX_ARGUMENT_LENGTH ? c : c.substring(0, MAX_ARGUMENT_LENGTH) + "...";
    }

    /** Identifiers, single-character symbols and literals (one token each); comments and white space dropped. */
    static List<Tok> tokens(String s) {
        List<Tok> out = new ArrayList<>();
        int n = s.length(), i = 0, line = 1;
        while (i < n) {
            char c = s.charAt(i);
            if (c == '\n') {
                line++;
                i++;
            } else if (Character.isWhitespace(c) || c == '﻿') {
                i++;
            } else if (c == '/' && i + 1 < n && s.charAt(i + 1) == '/') {
                while (i < n && s.charAt(i) != '\n') i++;
            } else if (c == '/' && i + 1 < n && s.charAt(i + 1) == '*') {
                int end = s.indexOf("*/", i + 2);
                int stop = end < 0 ? n : end + 2;
                line += newlines(s, i, stop);
                i = stop;
            } else if (s.startsWith("\"\"\"", i)) { // text block
                int start = i;
                i += 3;
                while (i < n && !s.startsWith("\"\"\"", i)) i += s.charAt(i) == '\\' ? 2 : 1;
                i = Math.min(n, i + 3);
                out.add(new Tok("\"\"", true, line, start, i));
                line += newlines(s, start, i);
            } else if (c == '"' || c == '\'') {
                int start = i;
                i++;
                while (i < n && s.charAt(i) != c && s.charAt(i) != '\n') i += s.charAt(i) == '\\' ? 2 : 1;
                i = Math.min(n, i + 1);
                out.add(new Tok(c == '"' ? "\"\"" : "''", true, line, start, i));
                line += newlines(s, start, i);
            } else if (Character.isJavaIdentifierStart(c)) {
                int start = i;
                while (i < n && Character.isJavaIdentifierPart(s.charAt(i))) i++;
                out.add(new Tok(s.substring(start, i), false, line, start, i));
            } else if (Character.isDigit(c)) {
                int start = i;
                while (i < n && (Character.isLetterOrDigit(s.charAt(i)) || s.charAt(i) == '_' || s.charAt(i) == '.')) i++;
                out.add(new Tok("0", true, line, start, i));
            } else {
                out.add(new Tok(String.valueOf(c), false, line, i, i + 1));
                i++;
            }
        }
        return out;
    }

    private static int newlines(String s, int from, int to) {
        int count = 0;
        for (int k = from; k < Math.min(to, s.length()); k++) if (s.charAt(k) == '\n') count++;
        return count;
    }
}
