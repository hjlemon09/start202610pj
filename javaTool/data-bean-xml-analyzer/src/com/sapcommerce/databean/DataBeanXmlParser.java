package com.sapcommerce.databean;

import org.xml.sax.Attributes;
import org.xml.sax.Locator;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.XMLReader;
import org.xml.sax.ext.DefaultHandler2;

import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads one SAP Commerce data bean definition file ({@code *-beans.xml}, beans.xsd): the {@code <bean>} and
 * {@code <enum>} elements under the {@code <beans>} root. The build generates a Java class (DTO) for each of them; the
 * same class may be defined in several extensions, whose definitions are merged.
 * <p>
 * A file is a data bean file when its root is {@code <beans>} without a namespace and without a DOCTYPE. Spring bean
 * files have the Spring namespace or (old style) a Spring DTD, and are reported as NOT_DATA_BEAN_XML. External DTDs and
 * entities are never loaded.
 */
public final class DataBeanXmlParser {
    static final String DATA_BEAN_XML = "DATA_BEAN_XML", NOT_DATA_BEAN_XML = "NOT_DATA_BEAN_XML",
            NOT_FOUND = "NOT_FOUND", READ_ERROR = "READ_ERROR", PARSE_ERROR = "PARSE_ERROR";
    static final int MAX_DESCRIPTION = 200;

    /**
     * One definition. {@code kind}: bean, event ({@code <bean type="event">}) or enum. {@code className}: the
     * {@code class} attribute as written (may have type parameters). {@code members}: property names of a bean, value
     * names of an enum.
     */
    public record Definition(String kind, String className, String extendsClass, String template, String isAbstract,
            String deprecated, int line, List<String> members, String description) {
        /** The class without type parameters. */
        public String rawClass() {
            int lt = className.indexOf('<');
            return (lt < 0 ? className : className.substring(0, lt)).trim();
        }

        public String simpleName() {
            String raw = rawClass();
            return raw.substring(raw.lastIndexOf('.') + 1);
        }
    }

    public record Parsed(String status, String message, List<Definition> definitions) {
        public boolean read() {
            return status.equals(DATA_BEAN_XML) || status.equals(NOT_DATA_BEAN_XML);
        }
    }

    private DataBeanXmlParser() {
    }

    static Parsed parse(Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            return parse(in);
        } catch (NoSuchFileException e) {
            return new Parsed(NOT_FOUND, "no such file", List.of());
        } catch (IOException | RuntimeException e) {
            return new Parsed(READ_ERROR, String.valueOf(e.getMessage()), List.of());
        }
    }

    static Parsed parse(InputStream in) throws IOException {
        Handler handler = new Handler();
        try {
            SAXParserFactory factory = SAXParserFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            XMLReader reader = factory.newSAXParser().getXMLReader();
            reader.setContentHandler(handler);
            reader.setErrorHandler(handler);
            reader.setProperty("http://xml.org/sax/properties/lexical-handler", handler);
            reader.setEntityResolver((publicId, systemId) -> new org.xml.sax.InputSource(new java.io.StringReader("")));
            reader.parse(new org.xml.sax.InputSource(in));
        } catch (Stop stop) {
            return new Parsed(NOT_DATA_BEAN_XML, stop.getMessage(), List.of());
        } catch (SAXParseException e) {
            return new Parsed(PARSE_ERROR, "line " + e.getLineNumber() + ": " + e.getMessage(), List.copyOf(handler.out));
        } catch (SAXException | ParserConfigurationException e) {
            return new Parsed(PARSE_ERROR, String.valueOf(e.getMessage()), List.copyOf(handler.out));
        }
        return new Parsed(DATA_BEAN_XML, "", List.copyOf(handler.out));
    }

    /** Ends the parse early: the root shows that this is not a data bean file. */
    private static final class Stop extends SAXException {
        Stop(String message) {
            super(message);
        }
    }

    private static final class Handler extends DefaultHandler2 {
        final List<Definition> out = new ArrayList<>();
        private Locator locator;
        private boolean doctype;
        private int depth;
        // The open <bean>/<enum> (depth 2).
        private String kind, className, extendsClass, template, isAbstract, deprecated;
        private int line;
        private List<String> members;
        private StringBuilder description, value;
        private boolean inDescription;

        @Override
        public void setDocumentLocator(Locator locator) {
            this.locator = locator;
        }

        @Override
        public void startDTD(String name, String publicId, String systemId) {
            doctype = true;
        }

        @Override
        public void startElement(String uri, String localName, String qName, Attributes a) throws SAXException {
            depth++;
            if (depth == 1) {
                if (!localName.equals("beans")) throw new Stop("root element is <" + qName + ">");
                if (!uri.isEmpty()) throw new Stop("root <beans> has namespace " + uri + " (Spring bean file)");
                if (doctype) throw new Stop("root <beans> with a DOCTYPE (old style Spring bean file)");
                return;
            }
            if (depth == 2 && (localName.equals("bean") || localName.equals("enum"))) {
                kind = localName.equals("enum") ? "enum" : "event".equals(a.getValue("type")) ? "event" : "bean";
                className = attr(a, "class");
                extendsClass = attr(a, "extends");
                template = attr(a, "template");
                isAbstract = attr(a, "abstract");
                deprecated = attr(a, "deprecated");
                line = locator == null ? 0 : locator.getLineNumber();
                members = new ArrayList<>();
                description = null;
                return;
            }
            if (depth == 3 && kind != null) {
                if (localName.equals("property") && !kind.equals("enum")) members.add(attr(a, "name"));
                else if (localName.equals("value") && kind.equals("enum")) value = new StringBuilder();
                else if (localName.equals("description")) {
                    if (description == null) description = new StringBuilder();
                    inDescription = true;
                }
            }
        }

        @Override
        public void characters(char[] ch, int start, int length) {
            if (depth == 3 && value != null) value.append(ch, start, length);
            else if (depth == 3 && inDescription && description.length() < MAX_DESCRIPTION * 2)
                description.append(ch, start, length);
        }

        @Override
        public void endElement(String uri, String localName, String qName) {
            if (depth == 3 && value != null) {
                String v = value.toString().trim();
                if (!v.isEmpty()) members.add(v);
                value = null;
            }
            if (depth == 3) inDescription = false;
            if (depth == 2 && kind != null) {
                String text = description == null ? "" : description.toString().trim().replaceAll("\\s+", " ");
                if (text.length() > MAX_DESCRIPTION) text = text.substring(0, MAX_DESCRIPTION);
                out.add(new Definition(kind, className, extendsClass, template, isAbstract, deprecated, line,
                        List.copyOf(members), text));
                kind = null;
            }
            depth--;
        }

        @Override
        public void warning(SAXParseException e) {
        }

        private static String attr(Attributes a, String name) {
            String v = a.getValue(name);
            return v == null ? "" : v.trim();
        }
    }
}
