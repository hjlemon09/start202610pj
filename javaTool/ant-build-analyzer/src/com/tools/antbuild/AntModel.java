package com.tools.antbuild;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Definitions (targets, macros, task definitions), calls between them, property definitions and keyword hits of all
 * scanned Ant files. Names are global over every scanned file, as after {@code <import>}.
 */
final class AntModel {
    /** Definitions whose body runs: calls inside them belong to them. */
    static final Set<String> BODY_KINDS = Set.of("target", "extension-point", "macrodef", "presetdef", "scriptdef");
    static final Set<String> TASK_DEF_KINDS = Set.of("macrodef", "presetdef", "scriptdef", "taskdef", "typedef");
    /** Elements that run a target named by their {@code target} attribute ("callback": SAP Commerce buildcallbacks). */
    static final Set<String> TARGET_CALLS = Set.of("antcall", "antcallback", "antfetch", "runtarget", "foreach", "ant",
            "subant", "callback");
    static final Set<String> LOOPS = Set.of("for", "foreach", "foreachext");
    private static final Set<String> PROPERTY_TASKS = Set.of("condition", "available", "uptodate", "basename", "dirname",
            "pathconvert", "loadfile", "loadresource", "length", "checksum", "whichresource", "makeurl", "propertyregex",
            "resourcecount", "propertycopy", "format");
    private static final List<String> RESULT_ATTRS = List.of("outputproperty", "resultproperty", "errorproperty",
            "addproperty");

    static final class Def {
        final String kind;
        final String name;
        final AntFile file;
        final XmlNode node;
        final List<Call> calls = new ArrayList<>();
        final List<Call> callers = new ArrayList<>();

        Def(String kind, String name, AntFile file, XmlNode node) {
            this.kind = kind;
            this.name = name;
            this.file = file;
            this.node = node;
        }

        int line() {
            return node.line;
        }
    }

    static final class Call {
        final Def from;
        final XmlNode node;
        final String type;
        final String toName;
        final String condition;
        final List<Def> targets = new ArrayList<>();
        boolean dynamic;

        Call(Def from, XmlNode node, String type, String toName, String condition) {
            this.from = from;
            this.node = node;
            this.type = type;
            this.toName = toName;
            this.condition = condition;
        }

        String resolved() {
            return dynamic ? "dynamic" : targets.isEmpty() ? "no" : "yes";
        }
    }

    record Prop(String name, String kind, String value, XmlNode node, Def in, String condition) {
    }

    record Hit(String keyword, XmlNode node, String matchedIn, String value, Def def, String condition) {
    }

    record Chains(List<List<Def>> list, boolean truncated) {
    }

    final List<AntFile> files;
    final List<Def> defs = new ArrayList<>();
    final Map<XmlNode, Def> defByNode = new IdentityHashMap<>();
    final Map<AntFile, Def> topByFile = new IdentityHashMap<>();
    final Map<String, List<Def>> targetsByName = new HashMap<>();
    final Map<String, List<Def>> tasksByName = new HashMap<>();
    final List<Call> calls = new ArrayList<>();
    final List<Prop> props = new ArrayList<>();
    private final Map<String, Integer> nameCount = new HashMap<>();

    AntModel(List<AntFile> files) {
        this.files = files;
        for (AntFile f : files) {
            topByFile.put(f, new Def("file", "(top level)", f, f.root));
            for (XmlNode c : f.root.children) {
                String l = c.local();
                if ((l.equals("target") || l.equals("extension-point")) && c.attr("name") != null)
                    addDef(l, c.attr("name"), f, c);
            }
            f.root.walk(n -> {
                String l = n.local();
                if (n == f.root || !TASK_DEF_KINDS.contains(l)) return;
                if (n.attr("name") != null) addDef(l, n.attr("name"), f, n);
                else if (l.equals("taskdef") || l.equals("typedef"))
                    addDef(l + "-resource", first(n.attr("resource"), n.attr("file"), n.attr("antlib"), "(unnamed)"), f, n);
            });
        }
        for (Def d : defs) {
            if (d.kind.equals("target") || d.kind.equals("extension-point"))
                targetsByName.computeIfAbsent(d.name, k -> new ArrayList<>()).add(d);
            else if (TASK_DEF_KINDS.contains(d.kind)) tasksByName.computeIfAbsent(d.name, k -> new ArrayList<>()).add(d);
            nameCount.merge(group(d.kind) + ":" + d.name, 1, Integer::sum);
        }
        for (AntFile f : files) f.root.walk(n -> {
            if (n != f.root) collectCalls(n);
        });
        for (Def d : defs) {
            String eo = d.kind.equals("target") ? d.node.attr("extensionOf") : null;
            if (eo == null) continue;
            for (String s : split(eo))
                for (Def ep : targetsByName.getOrDefault(s, List.of())) {
                    if (!ep.kind.equals("extension-point")) continue;
                    Call c = new Call(ep, d.node, "extension-of", d.name, "");
                    c.targets.add(d);
                    add(c);
                }
        }
        for (Call c : calls) {
            resolve(c);
            for (Def t : c.targets) t.callers.add(c);
        }
        for (AntFile f : files) f.root.walk(this::collectProps);
    }

    // ------------------------------------------------------------------ definitions

    private void addDef(String kind, String name, AntFile f, XmlNode n) {
        Def d = new Def(kind, name, f, n);
        defs.add(d);
        defByNode.put(n, d);
    }

    private static String group(String kind) {
        return kind.equals("target") || kind.equals("extension-point") ? "target" : kind.equals("file") ? "file" : "task";
    }

    /** Nearest enclosing definition; with {@code bodiesOnly} only targets and macros, else also task definitions. */
    Def enclosing(XmlNode n, boolean bodiesOnly) {
        for (XmlNode p = n; p != null; p = p.parent) {
            Def d = defByNode.get(p);
            if (d != null && (!bodiesOnly || BODY_KINDS.contains(d.kind))) return d;
        }
        return topByFile.get(n.file);
    }

    /** Short label for chains: {@code name}, {@code name()} for a macro, file name added when the name is not unique. */
    String label(Def d) {
        if (d.kind.equals("file")) return "(top level of " + d.file.rel + ")";
        String base = switch (d.kind) {
            case "macrodef", "presetdef", "scriptdef" -> d.name + "()";
            case "taskdef", "typedef" -> d.name + " (task)";
            default -> d.name;
        };
        return nameCount.getOrDefault(group(d.kind) + ":" + d.name, 1) > 1 ? base + " [" + d.file.rel + "]" : base;
    }

    static String kindWord(Def d) {
        return switch (d.kind) {
            case "target" -> "TARGET";
            case "extension-point" -> "EXTENSION-POINT";
            case "macrodef" -> "MACRO";
            case "presetdef" -> "PRESETDEF";
            case "scriptdef" -> "SCRIPTDEF";
            case "taskdef", "typedef" -> "TASKDEF";
            case "file" -> "FILE";
            default -> d.kind.toUpperCase(Locale.ROOT);
        };
    }

    // ------------------------------------------------------------------ calls

    /** Kind of call an element makes as an invocation of a macro or a custom task, or null. */
    String callType(XmlNode n) {
        if (defByNode.containsKey(n)) return null;
        if (n.parent != null && Set.of("macrodef", "scriptdef").contains(n.parent.local())
                && Set.of("attribute", "element", "text").contains(n.local())) return null;
        List<Def> ts = tasksByName.get(n.name);
        if (ts == null) ts = tasksByName.get(n.local());
        if (ts == null) return null;
        return switch (ts.get(0).kind) {
            case "macrodef" -> "macro";
            case "presetdef" -> "presetdef";
            case "scriptdef" -> "scriptdef";
            default -> "task";
        };
    }

    private void collectCalls(XmlNode n) {
        Def self = defByNode.get(n);
        if (self != null && (self.kind.equals("target") || self.kind.equals("extension-point"))) {
            String dep = n.attr("depends");
            if (dep != null) for (String s : split(dep)) add(new Call(self, n, "depends", s, ""));
            return;
        }
        if (self != null) return; // a macro or task definition is not a call
        String l = n.local();
        Def from = enclosing(n, true);
        String cond = conditionOf(n, from.node);
        if (TARGET_CALLS.contains(l) && n.attr("target") != null) {
            add(new Call(from, n, l, n.attr("target"), cond));
        } else if ((l.equals("ant") || l.equals("subant"))
                && n.children.stream().noneMatch(c -> c.local().equals("target"))) {
            add(new Call(from, n, l, "(default target of " + first(n.attr("antfile"), n.attr("dir"), "build.xml") + ")", cond));
        } else if (l.equals("target") && n.parent != null && Set.of("ant", "subant").contains(n.parent.local())
                && n.attr("name") != null) {
            add(new Call(from, n, n.parent.local(), n.attr("name"), conditionOf(n.parent, from.node)));
        } else {
            String type = callType(n);
            if (type != null) add(new Call(from, n, type, n.name, cond));
        }
    }

    private void add(Call c) {
        calls.add(c);
        c.from.calls.add(c);
    }

    private void resolve(Call c) {
        if (c.type.equals("extension-of")) return;
        if (c.toName.contains("${") || c.toName.contains("@{")) {
            c.dynamic = true;
            return;
        }
        switch (c.type) {
            case "macro", "presetdef", "scriptdef", "task" -> {
                List<Def> ts = tasksByName.get(c.toName);
                if (ts == null) ts = tasksByName.get(c.node.local());
                if (ts != null) c.targets.addAll(preferSameFile(ts, c.from.file));
            }
            case "callback" -> {
                // SAP Commerce: <callback extname="e" target="t"/> runs "e_t" from e's buildcallbacks.xml, which is
                // usually a macrodef (sometimes a target). A literal extname picks that one; otherwise every "*_t".
                String ext = c.node.attr("extname");
                boolean literal = ext != null && !ext.contains("${") && !ext.contains("@{");
                List<Def> all = new ArrayList<>(), exact = new ArrayList<>();
                for (Def d : defs) {
                    if (!d.kind.equals("target") && !BODY_KINDS.contains(d.kind)) continue;
                    if (!d.name.endsWith("_" + c.toName)) continue;
                    all.add(d);
                    if (literal && d.name.equals(ext + "_" + c.toName)) exact.add(d);
                }
                c.targets.addAll(exact.isEmpty() ? all : exact);
            }
            default -> {
                List<Def> ts = targetsByName.get(c.toName);
                int dot = c.toName.indexOf('.');
                if (ts == null && dot > 0) { // project-qualified name after <import>: "projectname.target"
                    String project = c.toName.substring(0, dot);
                    List<Def> rest = targetsByName.getOrDefault(c.toName.substring(dot + 1), List.of());
                    ts = rest.stream().filter(d -> d.file.project().equals(project)).toList();
                }
                if (ts != null) c.targets.addAll(preferSameFile(ts, c.from.file));
            }
        }
    }

    private static List<Def> preferSameFile(List<Def> list, AntFile file) {
        List<Def> same = list.stream().filter(d -> d.file == file).toList();
        return same.isEmpty() ? list : same;
    }

    /**
     * The conditions and loops around an element, outermost first, up to {@code stop} (exclusive; null: up to the
     * project, including the target's own if/unless).
     */
    String conditionOf(XmlNode n, XmlNode stop) {
        List<String> parts = new ArrayList<>();
        addIfAttrs(n, parts);
        XmlNode child = n;
        for (XmlNode p = n.parent; p != null && p != stop; child = p, p = p.parent) {
            String l = p.local();
            if (l.equals("if")) {
                XmlNode c = Outline.condChild(p);
                if (child != c) parts.add((child.local().equals("then") ? "IF " : "NOT ") + Outline.cond(c));
            } else if (l.equals("elseif")) {
                XmlNode c = Outline.condChild(p);
                if (child != c) parts.add("IF " + Outline.cond(c));
            } else if (LOOPS.contains(l)) {
                List<String> a = new ArrayList<>();
                for (Map.Entry<String, String> e : p.attrs.entrySet()) a.add(e.getKey() + "=" + e.getValue());
                parts.add("FOR EACH(" + String.join(", ", a) + ")");
            } else if ((l.equals("target") || l.equals("extension-point")) && p.isTopLevel()) {
                if (p.attr("unless") != null) parts.add("TARGET unless " + p.attr("unless"));
                if (p.attr("if") != null) parts.add("TARGET if " + p.attr("if"));
            }
            addIfAttrs(p, parts);
        }
        Collections.reverse(parts);
        return String.join(" > ", parts);
    }

    /** Ant 1.9.1+ attributes {@code if:set="x"}, {@code unless:true="y"} on any task. */
    private static void addIfAttrs(XmlNode n, List<String> parts) {
        for (Map.Entry<String, String> e : n.attrs.entrySet())
            if (e.getKey().startsWith("if:") || e.getKey().startsWith("unless:"))
                parts.add(n.name + " " + e.getKey() + "=" + e.getValue());
    }

    // ------------------------------------------------------------------ properties

    private void collectProps(XmlNode n) {
        String l = n.local();
        if (n.parent == null) return;
        Def in = enclosing(n, true);
        String cond = conditionOf(n, null);
        if (l.equals("property") || l.equals("var")) {
            String name = n.attr("name");
            if (name != null) {
                String v = n.attr("value") != null ? n.attr("value")
                        : n.attr("location") != null ? "(location) " + n.attr("location")
                        : n.attr("refid") != null ? "(refid) " + n.attr("refid")
                        : Outline.attrsInline(n, Set.of("name"));
                props.add(new Prop(name, l, v, n, in, cond));
            } else {
                props.add(new Prop("", l + " (load)", Outline.attrsInline(n, Set.of()), n, in, cond));
            }
        } else if (l.equals("param") && n.parent.local().equals("antcall") && n.attr("name") != null) {
            props.add(new Prop(n.attr("name"), "antcall param", first(n.attr("value"), n.attr("location"), ""), n, in, cond));
        } else if (PROPERTY_TASKS.contains(l) && n.attr("property") != null) {
            String v = l.equals("condition")
                    ? "WHEN " + String.join(", ", n.children.stream().map(Outline::cond).toList())
                    + (n.attr("value") != null ? " (value=" + n.attr("value") + ")" : "")
                    + (n.attr("else") != null ? " ELSE " + n.attr("else") : "")
                    : Outline.attrsInline(n, Set.of("property"));
            props.add(new Prop(n.attr("property"), l, v, n, in, cond));
        }
        for (String a : RESULT_ATTRS)
            if (n.attr(a) != null) props.add(new Prop(n.attr(a), l + " @" + a, "", n, in, cond));
    }

    // ------------------------------------------------------------------ search and chains

    List<Hit> search(String keyword) {
        String k = keyword.toLowerCase(Locale.ROOT);
        List<Hit> hits = new ArrayList<>();
        for (AntFile f : files) f.root.walk(n -> {
            Def def = enclosing(n, false);
            String cond = null;
            List<String[]> found = new ArrayList<>();
            if (n.name.toLowerCase(Locale.ROOT).contains(k)) found.add(new String[]{"element", n.name});
            for (Map.Entry<String, String> e : n.attrs.entrySet()) {
                if (e.getKey().toLowerCase(Locale.ROOT).contains(k)) found.add(new String[]{"attribute name", e.getKey()});
                if (e.getValue().toLowerCase(Locale.ROOT).contains(k))
                    found.add(new String[]{"attribute " + e.getKey(), e.getValue()});
            }
            String text = n.text();
            if (text.toLowerCase(Locale.ROOT).contains(k))
                for (String line : text.split("\\R"))
                    if (line.toLowerCase(Locale.ROOT).contains(k)) found.add(new String[]{"text", line.strip()});
            for (String[] m : found) {
                if (cond == null) cond = conditionOf(n, null);
                hits.add(new Hit(keyword, n, m[0], m[1], def, cond));
            }
        });
        return hits;
    }

    /** Call chains that reach {@code d}, each from its outermost caller to {@code d}. */
    Chains chains(Def d, int max, int maxDepth) {
        List<List<Def>> out = new ArrayList<>();
        boolean[] truncated = {false};
        up(d, new ArrayDeque<>(), out, max, maxDepth, truncated);
        return new Chains(out, truncated[0]);
    }

    private void up(Def d, Deque<Def> path, List<List<Def>> out, int max, int maxDepth, boolean[] truncated) {
        if (out.size() >= max) {
            truncated[0] = true;
            return;
        }
        path.push(d);
        Set<Def> callers = new LinkedHashSet<>();
        for (Call c : d.callers) if (!path.contains(c.from)) callers.add(c.from);
        if (callers.isEmpty() || path.size() >= maxDepth) {
            out.add(new ArrayList<>(path));
            if (!callers.isEmpty()) truncated[0] = true;
        } else {
            for (Def c : callers) up(c, path, out, max, maxDepth, truncated);
        }
        path.pop();
    }

    String chainText(List<Def> chain) {
        return String.join(" > ", chain.stream().map(this::label).toList());
    }

    // ------------------------------------------------------------------ helpers

    static List<String> split(String list) {
        List<String> out = new ArrayList<>();
        for (String s : list.split(",")) if (!s.isBlank()) out.add(s.strip());
        return out;
    }

    static String first(String... values) {
        for (String v : values) if (v != null) return v;
        return null;
    }
}
