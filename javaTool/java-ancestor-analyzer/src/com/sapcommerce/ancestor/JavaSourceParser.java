package com.sapcommerce.ancestor;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Reads only the declarations of a Java source file: package, imports, and the type declarations (top-level and member
 * types, recursively) with their {@code extends} / {@code implements} type names.
 * <p>
 * Comments, string/char literals and text blocks are skipped by a small lexer; method bodies, initializers, field
 * initializers and annotation arguments are skipped as balanced brackets. Local and anonymous classes are not read.
 * Generic arguments and type annotations are removed from type names ({@code Foo<Bar>} -> {@code Foo}).
 */
public final class JavaSourceParser {
    private static final Set<String> TYPE_LIST_END = Set.of("implements", "permits", "extends", "{", ";");

    /** Parsed file. {@code imports}: single-type imports; {@code wildcardImports}: {@code a.b} of {@code import a.b.*;}. */
    public record SourceFile(String packageName, List<String> imports, List<String> wildcardImports, List<TypeDecl> types) {
    }

    /** One class / interface / enum / record / annotation declaration. */
    public static final class TypeDecl {
        final String name, kind;
        final TypeDecl outer;
        final List<String> extendsNames = new ArrayList<>();
        final List<String> implementsNames = new ArrayList<>();
        final List<TypeDecl> members = new ArrayList<>();
        String fqn = "";
        Object owner; // the analyzed file this declaration comes from (set by the analyzer)

        TypeDecl(String name, String kind, TypeDecl outer) {
            this.name = name;
            this.kind = kind;
            this.outer = outer;
        }

        public String name() { return name; }
        /** class, interface, enum, record or annotation. */
        public String kind() { return kind; }
        public TypeDecl outer() { return outer; }
        public List<String> extendsNames() { return extendsNames; }
        public List<String> implementsNames() { return implementsNames; }
        public List<TypeDecl> members() { return members; }
        public String fqn() { return fqn; }
        public boolean isInterface() { return kind.equals("interface") || kind.equals("annotation"); }
    }

    private final List<String> t;
    private int pos;

    private JavaSourceParser(List<String> tokens) {
        this.t = tokens;
    }

    public static SourceFile parse(String source) {
        return new JavaSourceParser(tokens(source)).file();
    }

    private SourceFile file() {
        String pkg = "";
        List<String> imports = new ArrayList<>(), wildcards = new ArrayList<>();
        List<TypeDecl> types = new ArrayList<>();
        while (pos < t.size()) {
            String tok = t.get(pos);
            if (tok.equals("package")) {
                pos++;
                pkg = qualifiedUntilSemicolon();
            } else if (tok.equals("import")) {
                pos++;
                if (at("static")) {
                    skipPast(";");
                    continue;
                }
                String name = qualifiedUntilSemicolon();
                if (name.endsWith(".*")) wildcards.add(name.substring(0, name.length() - 2));
                else if (!name.isEmpty()) imports.add(name);
            } else if (typeStart(pos)) {
                types.add(type(null, pkg));
            } else if (tok.equals("(")) {
                skipBalanced("(", ")");
            } else if (tok.equals("{")) {
                skipBalanced("{", "}");
            } else {
                pos++;
            }
        }
        return new SourceFile(pkg, List.copyOf(imports), List.copyOf(wildcards), List.copyOf(types));
    }

    /** Type declaration starting at {@code pos} (the class/interface/enum/record keyword). */
    private TypeDecl type(TypeDecl outer, String pkg) {
        String keyword = t.get(pos);
        String kind = keyword.equals("interface") && pos > 0 && t.get(pos - 1).equals("@") ? "annotation" : keyword;
        TypeDecl d = new TypeDecl(get(pos + 1), kind, outer);
        d.fqn = outer != null ? outer.fqn + "." + d.name : pkg.isEmpty() ? d.name : pkg + "." + d.name;
        pos += 2;
        if (at("<")) skipBalanced("<", ">");
        if (at("(")) skipBalanced("(", ")"); // record components
        while (pos < t.size() && !at("{") && !at(";")) {
            if (at("extends")) {
                pos++;
                d.extendsNames.addAll(typeList());
            } else if (at("implements")) {
                pos++;
                d.implementsNames.addAll(typeList());
            } else if (at("permits")) {
                pos++;
                typeList();
            } else if (at("(")) {
                skipBalanced("(", ")");
            } else {
                pos++;
            }
        }
        if (!at("{")) {
            pos++;
            return d;
        }
        pos++;
        while (pos < t.size() && !at("}")) {
            if (typeStart(pos)) d.members.add(type(d, pkg));
            else if (at("{")) skipBalanced("{", "}");
            else if (at("(")) skipBalanced("(", ")");
            else pos++;
        }
        pos++;
        return d;
    }

    /** Comma separated type names up to implements / permits / { (generic arguments and annotations dropped). */
    private List<String> typeList() {
        List<String> names = new ArrayList<>();
        StringBuilder name = new StringBuilder();
        while (pos < t.size() && !TYPE_LIST_END.contains(t.get(pos))) {
            String tok = t.get(pos);
            if (tok.equals("@")) { // type annotation: @Name or @a.b.Name, optionally (args)
                pos++;
                if (pos < t.size() && identifier(t.get(pos))) pos++;
                while (at(".") && identifier(get(pos + 1))) pos += 2;
                if (at("(")) skipBalanced("(", ")");
            } else if (tok.equals("<")) {
                skipBalanced("<", ">");
            } else if (tok.equals(",")) {
                if (name.length() > 0) names.add(name.toString());
                name.setLength(0);
                pos++;
            } else {
                if (identifier(tok) || tok.equals(".")) name.append(tok);
                pos++;
            }
        }
        if (name.length() > 0) names.add(name.toString());
        return names;
    }

    private boolean typeStart(int p) {
        String tok = t.get(p);
        boolean afterDot = p > 0 && t.get(p - 1).equals(".");
        if (afterDot || !identifier(get(p + 1))) return false;
        if (tok.equals("class") || tok.equals("interface") || tok.equals("enum")) return true;
        return tok.equals("record") && (get(p + 2).equals("(") || get(p + 2).equals("<"));
    }

    private String qualifiedUntilSemicolon() {
        StringBuilder s = new StringBuilder();
        while (pos < t.size() && !at(";")) {
            String tok = t.get(pos);
            if (tok.equals("@")) { // package annotations are before 'package'; tolerate anyway
                pos++;
                continue;
            }
            if (identifier(tok) || tok.equals(".") || tok.equals("*")) s.append(tok);
            pos++;
        }
        pos++;
        return s.toString();
    }

    private void skipBalanced(String open, String close) {
        int depth = 0;
        while (pos < t.size()) {
            String tok = t.get(pos++);
            if (tok.equals(open)) depth++;
            else if (tok.equals(close) && --depth == 0) return;
            else if (open.equals("<") && (tok.equals("{") || tok.equals(";") || tok.equals("("))) { // not generics after all
                pos--;
                return;
            }
        }
    }

    private void skipPast(String tok) {
        while (pos < t.size() && !t.get(pos++).equals(tok)) {
            // skip
        }
    }

    private boolean at(String tok) {
        return pos < t.size() && t.get(pos).equals(tok);
    }

    private String get(int p) {
        return p < t.size() ? t.get(p) : "";
    }

    static boolean identifier(String tok) {
        return !tok.isEmpty() && Character.isJavaIdentifierStart(tok.charAt(0));
    }

    /** Identifiers, single-character symbols, and placeholders for literals; comments and white space dropped. */
    static List<String> tokens(String s) {
        List<String> out = new ArrayList<>();
        int n = s.length(), i = 0;
        while (i < n) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c) || c == '﻿') {
                i++;
            } else if (c == '/' && i + 1 < n && s.charAt(i + 1) == '/') {
                while (i < n && s.charAt(i) != '\n') i++;
            } else if (c == '/' && i + 1 < n && s.charAt(i + 1) == '*') {
                int end = s.indexOf("*/", i + 2);
                i = end < 0 ? n : end + 2;
            } else if (s.startsWith("\"\"\"", i)) { // text block
                i += 3;
                while (i < n && !s.startsWith("\"\"\"", i)) i += s.charAt(i) == '\\' ? 2 : 1;
                i += 3;
                out.add("\"\"");
            } else if (c == '"' || c == '\'') {
                i++;
                while (i < n && s.charAt(i) != c && s.charAt(i) != '\n') i += s.charAt(i) == '\\' ? 2 : 1;
                i++;
                out.add(c == '"' ? "\"\"" : "''");
            } else if (Character.isJavaIdentifierStart(c)) {
                int start = i;
                while (i < n && Character.isJavaIdentifierPart(s.charAt(i))) i++;
                out.add(s.substring(start, i));
            } else if (Character.isDigit(c)) {
                while (i < n && (Character.isLetterOrDigit(s.charAt(i)) || s.charAt(i) == '_' || s.charAt(i) == '.')) i++;
                out.add("0");
            } else {
                out.add(String.valueOf(c));
                i++;
            }
        }
        return out;
    }
}
