package com.tools.antbuild;

import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.Locator;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.parsers.SAXParserFactory;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads Ant build files with SAX so that every element keeps its line number. */
final class AntXmlReader {
    private static final Pattern FIRST_ELEMENT = Pattern.compile("<(?![?!/])(?:[\\w.-]+:)?([\\w.-]+)");

    private AntXmlReader() {
    }

    /** Cheap check on the first 8 KB: is the first element {@code <project>}? Avoids parsing every XML file. */
    static boolean looksLikeProject(Path file) throws IOException {
        byte[] head;
        try (InputStream in = Files.newInputStream(file)) {
            head = in.readNBytes(8192);
        }
        String s = new String(head, StandardCharsets.ISO_8859_1)
                .replaceAll("(?s)<!--.*?-->", "")
                .replaceAll("(?s)<!--.*$", "")
                .replaceAll("(?s)<!\\[CDATA\\[.*?]]>", "");
        Matcher m = FIRST_ELEMENT.matcher(s);
        return m.find() && m.group(1).equals("project");
    }

    /** Returns the {@code <project>} element, or null when the file is not an Ant build file (e.g. a Maven POM). */
    static XmlNode read(Path file) throws Exception {
        SAXParserFactory f = SAXParserFactory.newInstance();
        f.setNamespaceAware(false);
        f.setValidating(false);
        try {
            f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        } catch (Exception ignored) {
            // not supported by this parser: the entity resolver below still blocks network access
        }
        XMLReader reader = f.newSAXParser().getXMLReader();
        Handler h = new Handler();
        reader.setContentHandler(h);
        reader.setErrorHandler(h);
        reader.setEntityResolver(h);
        try (InputStream in = Files.newInputStream(file)) {
            InputSource src = new InputSource(in);
            src.setSystemId(file.toUri().toString()); // resolves relative SYSTEM entities (&include;) next to the file
            reader.parse(src);
        } catch (NotAnt e) {
            return null;
        }
        return h.root;
    }

    private static final class NotAnt extends SAXException {
        NotAnt() {
            super("not an Ant build file");
        }
    }

    private static final class Handler extends DefaultHandler {
        private final Deque<XmlNode> stack = new ArrayDeque<>();
        private Locator locator;
        XmlNode root;

        @Override
        public void setDocumentLocator(Locator locator) {
            this.locator = locator;
        }

        @Override
        public void startElement(String uri, String localName, String qName, Attributes atts) throws SAXException {
            Map<String, String> a = new LinkedHashMap<>();
            for (int i = 0; i < atts.getLength(); i++) a.put(atts.getQName(i), atts.getValue(i));
            if (root == null) {
                String local = qName.contains(":") ? qName.substring(qName.indexOf(':') + 1) : qName;
                if (!local.equals("project")) throw new NotAnt();
                for (Map.Entry<String, String> e : a.entrySet())
                    if (e.getKey().startsWith("xmlns") && e.getValue().contains("maven.apache.org")) throw new NotAnt();
            }
            XmlNode n = new XmlNode(qName, a, locator == null ? 0 : locator.getLineNumber(), stack.peek());
            if (stack.isEmpty()) root = n;
            else stack.peek().children.add(n);
            stack.push(n);
        }

        @Override
        public void endElement(String uri, String localName, String qName) {
            stack.pop();
        }

        @Override
        public void characters(char[] ch, int start, int length) {
            if (!stack.isEmpty()) stack.peek().text.append(ch, start, length);
        }

        /** Local files only: an http(s) DTD or entity is replaced with nothing. */
        @Override
        public InputSource resolveEntity(String publicId, String systemId) {
            if (systemId != null && !systemId.startsWith("file:")) return new InputSource(new StringReader(""));
            return null;
        }

        @Override
        public void error(SAXParseException e) throws SAXException {
            throw e;
        }

        @Override
        public void fatalError(SAXParseException e) throws SAXException {
            throw e;
        }

        @Override
        public void warning(SAXParseException e) {
        }
    }
}
