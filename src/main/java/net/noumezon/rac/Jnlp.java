package net.noumezon.rac;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * A viewer launch file (JNLP) from the card. Parsed without DTDs or external
 * entities, and only the parts this client uses are kept. Its arguments carry
 * one-time credentials: never log them.
 */
final class Jnlp {
    static final int MAX_SIZE = 64 * 1024;
    private static final List<String> CREDENTIAL_KEYS = Arrays.asList("user", "passwd", "password");

    final String codebase;
    final String mainClass;
    final List<String> arguments;
    final List<String> jars;

    Jnlp(String codebase, String mainClass, List<String> arguments, List<String> jars) {
        this.codebase = codebase;
        this.mainClass = mainClass;
        this.arguments = Collections.unmodifiableList(new ArrayList<String>(arguments));
        this.jars = Collections.unmodifiableList(new ArrayList<String>(jars));
    }

    static boolean looksLikeJnlp(byte[] data, int length) {
        String head = new String(data, 0, Math.min(length, 2048), Charset.forName("ISO-8859-1"));
        return head.contains("<jnlp");
    }

    static Jnlp parse(byte[] data) throws IOException {
        if (data.length > MAX_SIZE) {
            throw new IOException("JNLP file is larger than " + MAX_SIZE + " bytes");
        }
        int start = 0;
        if (data.length >= 3 && (data[0] & 0xFF) == 0xEF && (data[1] & 0xFF) == 0xBB && (data[2] & 0xFF) == 0xBF) {
            start = 3;
        }
        while (start < data.length && Character.isWhitespace((char) data[start])) {
            start++;
        }
        Document document;
        try {
            document = Xml.parse(data, start, data.length - start);
        } catch (IOException e) {
            throw new IOException("Not a valid JNLP file: " + e.getMessage());
        }
        Element root = document.getDocumentElement();
        if (!"jnlp".equals(root.getTagName())) {
            throw new IOException("Not a JNLP file");
        }
        String mainClass = null;
        List<String> arguments = new ArrayList<String>();
        Element application = firstChild(root, "application-desc");
        if (application != null) {
            mainClass = attribute(application, "main-class");
            for (Element argument : children(application, "argument")) {
                arguments.add(argument.getTextContent());
            }
        }
        List<String> jars = new ArrayList<String>();
        for (Element resources : children(root, "resources")) {
            for (Element jar : children(resources, "jar")) {
                String href = attribute(jar, "href");
                if (href != null) {
                    jars.add(href);
                }
            }
        }
        return new Jnlp(attribute(root, "codebase"), mainClass, arguments, jars);
    }

    Viewer viewer() throws IOException {
        Viewer viewer = Viewer.forMainClass(mainClass);
        if (viewer == null) {
            throw new IOException("Refusing to run unknown JNLP main class " + mainClass);
        }
        return viewer;
    }

    /** Checks that the JNLP runs {@code viewer} from this card and connects to it. */
    void checkSource(Card card, Viewer viewer) throws IOException {
        boolean usesViewerJar = false;
        for (String href : jars) {
            URI uri = resolve(href);
            if (uri.isAbsolute()) {
                String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
                if (!scheme.equals("http") && !scheme.equals("https")) {
                    throw new IOException("Unexpected jar location " + href);
                }
                if (!card.sameHost(uri.getHost())) {
                    throw new IOException("The JNLP loads " + href + ", which is not on " + card.host);
                }
            }
            String path = uri.getPath() == null ? "" : uri.getPath();
            if (path.substring(path.lastIndexOf('/') + 1).equals(viewer.jar)) {
                usesViewerJar = true;
            }
        }
        if (!usesViewerJar) {
            throw new IOException("The JNLP does not use " + viewer.jar);
        }
        String ip = argument("ip");
        if (!card.sameHost(ip)) {
            throw new IOException("The JNLP connects to " + ip + ", not to " + card.host);
        }
    }

    String argument(String key) {
        for (String argument : arguments) {
            if (argument.startsWith(key + "=")) {
                return argument.substring(key.length() + 1);
            }
        }
        return null;
    }

    List<String> secrets() {
        List<String> secrets = new ArrayList<String>();
        for (String key : CREDENTIAL_KEYS) {
            String value = argument(key);
            if (value != null && !value.isEmpty()) {
                secrets.add(value);
            }
        }
        return secrets;
    }

    /** The same launch without the one-time login, so the viewer asks for one. */
    Jnlp withoutCredentials() {
        List<String> kept = new ArrayList<String>();
        for (String argument : arguments) {
            int eq = argument.indexOf('=');
            if (eq < 0 || !CREDENTIAL_KEYS.contains(argument.substring(0, eq))) {
                kept.add(argument);
            }
        }
        return new Jnlp(codebase, mainClass, kept, jars);
    }

    String toXml() {
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<jnlp");
        if (codebase != null) {
            xml.append(" codebase=\"").append(escape(codebase)).append('"');
        }
        xml.append(">\n  <resources>\n");
        for (String jar : jars) {
            xml.append("    <jar href=\"").append(escape(jar)).append("\"/>\n");
        }
        xml.append("  </resources>\n  <application-desc main-class=\"").append(escape(mainClass)).append("\">\n");
        for (String argument : arguments) {
            xml.append("    <argument>").append(escape(argument)).append("</argument>\n");
        }
        return xml.append("  </application-desc>\n</jnlp>\n").toString();
    }

    private URI resolve(String href) throws IOException {
        try {
            URI uri = new URI(href.trim());
            if (!uri.isAbsolute() && codebase != null) {
                uri = new URI(codebase.trim()).resolve(uri);
            }
            return uri;
        } catch (URISyntaxException e) {
            throw new IOException("Invalid jar location " + href);
        }
    }

    private static String escape(String s) {
        StringBuilder out = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&': out.append("&amp;"); break;
                case '<': out.append("&lt;"); break;
                case '>': out.append("&gt;"); break;
                case '"': out.append("&quot;"); break;
                case '\'': out.append("&apos;"); break;
                case '\t': out.append("&#9;"); break;
                case '\n': out.append("&#10;"); break;
                case '\r': out.append("&#13;"); break;
                default: out.append(c);
            }
        }
        return out.toString();
    }

    private static String attribute(Element element, String name) {
        return element.hasAttribute(name) ? element.getAttribute(name) : null;
    }

    private static Element firstChild(Element parent, String tag) {
        List<Element> found = children(parent, tag);
        return found.isEmpty() ? null : found.get(0);
    }

    private static List<Element> children(Element parent, String tag) {
        List<Element> found = new ArrayList<Element>();
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n.getNodeType() == Node.ELEMENT_NODE && tag.equals(((Element) n).getTagName())) {
                found.add((Element) n);
            }
        }
        return found;
    }
}
