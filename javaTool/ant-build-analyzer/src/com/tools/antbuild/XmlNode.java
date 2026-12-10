package com.tools.antbuild;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** One XML element with its source line (line of the end of the start tag, as SAX reports it). */
final class XmlNode {
    final String name;
    final Map<String, String> attrs;
    final List<XmlNode> children = new ArrayList<>();
    final StringBuilder text = new StringBuilder();
    final int line;
    final XmlNode parent;
    AntFile file;

    XmlNode(String name, Map<String, String> attrs, int line, XmlNode parent) {
        this.name = name;
        this.attrs = new LinkedHashMap<>(attrs);
        this.line = line;
        this.parent = parent;
    }

    String attr(String key) {
        return attrs.get(key);
    }

    /** Element name without a namespace prefix ({@code ac:if} -> {@code if}). */
    String local() {
        int i = name.indexOf(':');
        return i < 0 ? name : name.substring(i + 1);
    }

    String text() {
        return text.toString();
    }

    /** The project element has no parent; a direct child of it is a top-level element. */
    boolean isTopLevel() {
        return parent != null && parent.parent == null;
    }

    void walk(Consumer<XmlNode> visitor) {
        visitor.accept(this);
        for (XmlNode c : children) c.walk(visitor);
    }
}
