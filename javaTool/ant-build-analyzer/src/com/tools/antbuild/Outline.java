package com.tools.antbuild;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Renders Ant XML as indented pseudo code. Every line starts with the source line number; {@code >>} marks a line
 * with a keyword hit.
 */
final class Outline {
    private static final String TEXT_PAD = " ".repeat(7);

    private final AntModel model;
    private final Set<XmlNode> marks;
    private final List<String> keywords;

    /** @param keywords lower-case keywords; text lines that contain one are marked */
    Outline(AntModel model, Set<XmlNode> marks, List<String> keywords) {
        this.model = model;
        this.marks = marks;
        this.keywords = keywords;
    }

    String file(AntFile f) {
        StringBuilder o = new StringBuilder();
        o.append("# file    : ").append(f.rel).append('\n');
        o.append("# path    : ").append(f.path).append('\n');
        o.append("# project : ").append(f.project())
                .append(f.root.attr("default") != null ? "   default target: " + f.root.attr("default") : "")
                .append(f.root.attr("basedir") != null ? "   basedir: " + f.root.attr("basedir") : "").append('\n');
        o.append("# Each line: <source line> <>> when a keyword matched> <pseudo code>\n\n");
        boolean lastBlock = false;
        for (XmlNode c : f.root.children) {
            boolean block = !c.children.isEmpty() || AntModel.BODY_KINDS.contains(c.local());
            if (block || lastBlock) o.append('\n');
            node(c, 0, o);
            lastBlock = block;
        }
        return o.toString();
    }

    String def(XmlNode n) {
        StringBuilder o = new StringBuilder();
        node(n, 0, o);
        return o.toString();
    }

    void node(XmlNode n, int d, StringBuilder o) {
        String l = n.local();
        if ((l.equals("target") || l.equals("extension-point")) && n.isTopLevel()) {
            line(o, n, d, (l.equals("target") ? "TARGET " : "EXTENSION-POINT ") + n.attr("name")
                    + opt(" depends: ", n.attr("depends")) + opt(" if: ", n.attr("if"))
                    + opt(" unless: ", n.attr("unless")) + opt(" extensionOf: ", n.attr("extensionOf"))
                    + opt("   # ", n.attr("description")));
            children(n, d + 1, o);
            return;
        }
        switch (l) {
            case "macrodef" -> {
                line(o, n, d, "MACRO " + n.attr("name") + "(" + macroParams(n) + ")" + opt("   # ", description(n)),
                        declarationMarked(n));
                for (XmlNode c : n.children) {
                    String cl = c.local();
                    if (cl.equals("attribute") || cl.equals("element") || cl.equals("text") || cl.equals("description"))
                        continue;
                    if (cl.equals("sequential")) children(c, d + 1, o);
                    else node(c, d + 1, o);
                }
            }
            case "presetdef" -> {
                line(o, n, d, "PRESETDEF " + n.attr("name") + " =");
                children(n, d + 1, o);
            }
            case "scriptdef" -> {
                line(o, n, d, "SCRIPTDEF " + n.attr("name") + "(" + macroParams(n) + ")"
                        + opt(" language=", n.attr("language")) + opt(" src=", n.attr("src")), declarationMarked(n));
                for (XmlNode c : n.children)
                    if (!Set.of("attribute", "element").contains(c.local())) node(c, d + 1, o);
                textLines(n, d + 1, o);
            }
            case "taskdef", "typedef" -> {
                line(o, n, d, l.toUpperCase(Locale.ROOT) + " " + AntModel.first(n.attr("name"), "")
                        + opt(" -> java class ", n.attr("classname"))
                        + (n.attr("name") == null ? attrsInline(n, Set.of()) : rest(n, Set.of("name", "classname"))));
                children(n, d + 1, o);
            }
            case "import", "include" -> line(o, n, d, l.toUpperCase(Locale.ROOT) + " " + attrsInline(n, Set.of()));
            case "if" -> ifBlock(n, d, o);
            case "condition" -> {
                line(o, n, d, "SET " + n.attr("property") + " = " + AntModel.first(n.attr("value"), "true")
                        + " WHEN " + String.join(", ", n.children.stream().map(Outline::cond).toList())
                        + opt(" ELSE ", n.attr("else")));
            }
            case "property", "var" -> {
                String name = n.attr("name");
                if (name == null) line(o, n, d, "LOAD PROPERTIES " + attrsInline(n, Set.of()));
                else {
                    String v = n.attr("value") != null ? " = \"" + n.attr("value") + "\""
                            : n.attr("location") != null ? " = (location) " + n.attr("location")
                            : n.attr("refid") != null ? " = (refid) " + n.attr("refid") : "";
                    line(o, n, d, l.toUpperCase(Locale.ROOT) + " " + name + v
                            + rest(n, Set.of("name", "value", "location", "refid")));
                }
                children(n, d + 1, o);
            }
            case "antcall", "antcallback", "antfetch", "runtarget" -> {
                List<String> params = new ArrayList<>();
                for (XmlNode c : n.children)
                    if (c.local().equals("param"))
                        params.add(c.attr("name") + "=" + AntModel.first(c.attr("value"), c.attr("location"), ""));
                line(o, n, d, "CALL TARGET " + n.attr("target") + (params.isEmpty() ? "" : "(" + String.join(", ", params) + ")")
                        + rest(n, Set.of("target")) + (l.equals("antcall") ? "" : "   # " + l));
                for (XmlNode c : n.children) if (!c.local().equals("param")) node(c, d + 1, o);
            }
            case "for", "foreach", "foreachext" -> {
                line(o, n, d, "FOR EACH (" + n.name + ") " + attrsInline(n, Set.of()));
                children(n, d + 1, o);
            }
            case "callback" -> {
                line(o, n, d, "CALL CALLBACK " + AntModel.first(n.attr("extname"), "<ext>") + "_" + n.attr("target")
                        + rest(n, Set.of("extname", "target")) + "   # macro (or target) <extname>_" + n.attr("target")
                        + " in each extension's buildcallbacks.xml");
                children(n, d + 1, o);
            }
            case "echo" ->line(o, n, d, "ECHO " + oneLine(AntModel.first(n.attr("message"), n.text())));
            default -> generic(n, d, o);
        }
    }

    private void generic(XmlNode n, int d, StringBuilder o) {
        String type = model.callType(n);
        String prefix = type == null ? "" : switch (type) {
            case "macro" -> "CALL MACRO ";
            case "presetdef" -> "CALL PRESETDEF ";
            case "scriptdef" -> "CALL SCRIPT ";
            default -> "TASK ";
        };
        String head = prefix + n.name + (n.attrs.isEmpty() ? "" : " " + attrsInline(n, Set.of()));
        if ("task".equals(type)) {
            List<AntModel.Def> ts = model.tasksByName.getOrDefault(n.name, model.tasksByName.get(n.local()));
            String cls = ts == null ? null : ts.get(0).node.attr("classname");
            head += opt("   # java class ", cls);
        }
        String t = n.text().strip();
        boolean inline = !t.isEmpty() && !t.contains("\n") && t.length() <= 120;
        line(o, n, d, head + (inline ? " : \"" + t + "\"" : ""));
        if (!inline) textLines(n, d + 1, o);
        children(n, d + 1, o);
    }

    private void ifBlock(XmlNode n, int d, StringBuilder o) {
        XmlNode c = condChild(n);
        line(o, n, d, "IF " + cond(c));
        for (XmlNode ch : n.children) {
            if (ch == c) continue;
            switch (ch.local()) {
                case "then" -> children(ch, d + 1, o);
                case "elseif" -> {
                    XmlNode ec = condChild(ch);
                    line(o, ch, d, "ELSE IF " + cond(ec));
                    for (XmlNode x : ch.children) {
                        if (x == ec) continue;
                        if (x.local().equals("then")) children(x, d + 1, o);
                        else node(x, d + 1, o);
                    }
                }
                case "else" -> {
                    line(o, ch, d, "ELSE");
                    children(ch, d + 1, o);
                }
                default -> node(ch, d + 1, o);
            }
        }
    }

    private void children(XmlNode n, int d, StringBuilder o) {
        for (XmlNode c : n.children) node(c, d, o);
    }

    /** A macro header also shows its parameter declarations: mark it when one of them matched. */
    private boolean declarationMarked(XmlNode macro) {
        for (XmlNode c : macro.children)
            if (Set.of("attribute", "element", "text", "description").contains(c.local()) && marks.contains(c)) return true;
        return false;
    }

    private void line(StringBuilder o, XmlNode n, int d, String text) {
        line(o, n, d, text, false);
    }

    private void line(StringBuilder o, XmlNode n, int d, String text, boolean marked) {
        o.append(String.format("%6d %s ", n.line, marked || marks.contains(n) ? ">>" : "  "))
                .append("  ".repeat(d)).append(text.replaceAll("\\R", " ")).append('\n');
    }

    /** Text content (scripts, long messages) line by line, common indentation removed. */
    private void textLines(XmlNode n, int d, StringBuilder o) {
        List<String> lines = new ArrayList<>(List.of(n.text().split("\\R", -1)));
        while (!lines.isEmpty() && lines.get(0).isBlank()) lines.remove(0);
        while (!lines.isEmpty() && lines.get(lines.size() - 1).isBlank()) lines.remove(lines.size() - 1);
        if (lines.isEmpty()) return;
        int indent = Integer.MAX_VALUE;
        for (String s : lines)
            if (!s.isBlank()) indent = Math.min(indent, s.length() - s.stripLeading().length());
        for (String s : lines) {
            String t = s.isBlank() ? "" : s.substring(Math.min(indent, s.length()));
            boolean hit = keywords.stream().anyMatch(k -> t.toLowerCase(Locale.ROOT).contains(k));
            o.append(TEXT_PAD).append(hit ? ">>" : "  ").append(' ').append("  ".repeat(d)).append("| ").append(t)
                    .append('\n');
        }
    }

    // ------------------------------------------------------------------ static helpers

    static String macroParams(XmlNode macro) {
        List<String> ps = new ArrayList<>();
        for (XmlNode c : macro.children) {
            switch (c.local()) {
                case "attribute" -> ps.add(c.attr("name") + (c.attr("default") != null ? "=\"" + c.attr("default") + "\"" : ""));
                case "element" -> ps.add("<" + c.attr("name") + ">" + ("true".equals(c.attr("optional")) ? "?" : ""));
                case "text" -> ps.add("text:" + c.attr("name"));
                default -> {
                }
            }
        }
        return String.join(", ", ps);
    }

    private static String description(XmlNode n) {
        if (n.attr("description") != null) return n.attr("description");
        for (XmlNode c : n.children) if (c.local().equals("description")) return oneLine(c.text());
        return null;
    }

    /** The condition element of an ant-contrib {@code <if>} or {@code <elseif>}. */
    static XmlNode condChild(XmlNode ifNode) {
        for (XmlNode c : ifNode.children)
            if (!Set.of("then", "else", "elseif").contains(c.local())) return c;
        return null;
    }

    /** Compact condition: {@code and(isset(property=a), not(equals(arg1=${x}, arg2=true)))}. */
    static String cond(XmlNode c) {
        if (c == null) return "(no condition)";
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, String> e : c.attrs.entrySet()) parts.add(e.getKey() + "=" + oneLine(e.getValue()));
        for (XmlNode ch : c.children) parts.add(cond(ch));
        String t = c.text().strip();
        if (!t.isEmpty() && c.children.isEmpty()) parts.add("\"" + oneLine(t) + "\"");
        return c.name + "(" + String.join(", ", parts) + ")";
    }

    static String attrsInline(XmlNode n, Set<String> skip) {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, String> e : n.attrs.entrySet())
            if (!skip.contains(e.getKey())) parts.add(e.getKey() + "=\"" + oneLine(e.getValue()) + "\"");
        return String.join(" ", parts);
    }

    private static String rest(XmlNode n, Set<String> skip) {
        String r = attrsInline(n, skip);
        return r.isEmpty() ? "" : "  [" + r + "]";
    }

    static String oneLine(String s) {
        return s == null ? "" : s.replaceAll("\\s+", " ").strip();
    }

    private static String opt(String label, String value) {
        return value == null || value.isBlank() ? "" : label + value;
    }
}
