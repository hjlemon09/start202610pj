package com.tools.antbuild;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/** Forward call tree of one start target: what runs, in source order, with the conditions around each call. */
final class CallTree {
    private final AntModel model;
    private final int maxDepth;

    CallTree(AntModel model, int maxDepth) {
        this.model = model;
        this.maxDepth = maxDepth;
    }

    String render(String startTarget) {
        StringBuilder o = new StringBuilder();
        o.append("# call tree of target '").append(startTarget).append("'\n");
        o.append("# depends  : runs before the target body, at most once per Ant run\n");
        o.append("# antcall  : runs the target again, in a new project, each time\n");
        o.append("# macro    : macrodef body is expanded in place\n");
        o.append("# when:    : IF/NOT/FOR EACH around the call inside its target or macro\n");
        o.append("# [file:line] is where the called definition starts; (expanded above) means it is shown earlier\n\n");
        List<AntModel.Def> roots = model.targetsByName.getOrDefault(startTarget, List.of());
        if (roots.isEmpty()) {
            o.append("target '").append(startTarget).append("' was not found in the scanned files\n");
            return o.toString();
        }
        for (AntModel.Def r : roots) {
            tree(r, null, 0, Collections.newSetFromMap(new IdentityHashMap<>()), o);
            o.append('\n');
        }
        return o.toString();
    }

    private void tree(AntModel.Def d, AntModel.Call via, int depth, Set<AntModel.Def> expanded, StringBuilder o) {
        String ind = "  ".repeat(depth);
        StringBuilder line = new StringBuilder(ind);
        if (via != null) line.append(via.type).append(" -> ");
        line.append(AntModel.kindWord(d)).append(' ').append(d.name).append("  [").append(d.file.rel).append(':')
                .append(d.line()).append(']');
        if (d.kind.equals("target")) {
            if (d.node.attr("if") != null) line.append("  (target if ").append(d.node.attr("if")).append(')');
            if (d.node.attr("unless") != null) line.append("  (target unless ").append(d.node.attr("unless")).append(')');
        }
        if (via != null && !via.condition.isEmpty()) line.append("   when: ").append(via.condition);
        if (expanded.contains(d)) {
            o.append(line).append("   (expanded above)\n");
            return;
        }
        if (depth >= maxDepth) {
            o.append(line).append("   (max depth reached)\n");
            return;
        }
        o.append(line).append('\n');
        expanded.add(d);
        String sub = "  ".repeat(depth + 1);
        for (AntModel.Call c : d.calls) {
            String when = c.condition.isEmpty() ? "" : "   when: " + c.condition;
            if (c.targets.isEmpty()) {
                o.append(sub).append(c.type).append(" -> ").append(c.toName)
                        .append(c.dynamic ? "   (dynamic name, decided at run time)" : "   (not found in the scanned files)")
                        .append(when).append("   [line ").append(c.node.line).append("]\n");
            } else if (c.type.equals("task")) {
                AntModel.Def t = c.targets.get(0);
                o.append(sub).append("task -> ").append(c.toName).append("   (custom task")
                        .append(t.node.attr("classname") != null ? ": java class " + t.node.attr("classname") : "")
                        .append(')').append(when).append("   [line ").append(c.node.line).append("]\n");
            } else if (c.type.equals("callback") && c.targets.size() > 1) {
                o.append(sub).append("callback -> *_").append(c.toName).append("   (").append(c.targets.size())
                        .append(" targets: ");
                for (int i = 0; i < c.targets.size(); i++) {
                    if (i == 10) {
                        o.append(", ...");
                        break;
                    }
                    o.append(i == 0 ? "" : ", ").append(c.targets.get(i).name);
                }
                o.append(')').append(when).append("   [line ").append(c.node.line).append("]\n");
            } else {
                for (AntModel.Def t : c.targets) tree(t, c, depth + 1, expanded, o);
            }
        }
    }
}
