package net.noumezon.rac;

import java.net.InetAddress;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.UnknownHostException;

/**
 * The card's web address as given by the user: a host name or IP address,
 * optionally with a port, an https:// address naming its HTTPS port, or an
 * http:// address asking for plain HTTP.
 */
final class Card {
    final String host;
    /** The HTTP port, or -1 for 80. */
    final int port;
    /** The HTTPS port the user gave, or -1 when the app should find it. */
    final int httpsPort;
    /** The user wrote http://, so the app neither uses nor checks HTTPS. */
    final boolean plainHttp;

    private Card(String host, int port, int httpsPort, boolean plainHttp) {
        this.host = host;
        this.port = port;
        this.httpsPort = httpsPort;
        this.plainHttp = plainHttp;
    }

    static Card parse(String spec) {
        String s = spec == null ? "" : spec.trim();
        boolean https = false;
        boolean http = false;
        if (s.startsWith("http://")) {
            s = s.substring("http://".length());
            http = true;
        } else if (s.startsWith("https://")) {
            s = s.substring("https://".length());
            https = true;
        }
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        if (s.isEmpty() || !s.matches("[A-Za-z0-9.:\\[\\]_-]+")) {
            throw new IllegalArgumentException("Invalid card address: " + spec);
        }
        URI uri;
        try {
            uri = new URI("http://" + s + "/");
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("Invalid card address: " + spec);
        }
        String host = uri.getHost();
        if (host == null) {
            throw new IllegalArgumentException("Invalid card address: " + spec);
        }
        if (https) {
            return new Card(unbracket(host), -1, uri.getPort() < 0 ? 443 : uri.getPort(), false);
        }
        return new Card(unbracket(host), uri.getPort(), -1, http);
    }

    String authority() {
        return port < 0 ? bracketed() : bracketed() + ":" + port;
    }

    URL url(String path) {
        try {
            return URI.create("http://" + authority() + "/" + path).toURL();
        } catch (MalformedURLException e) {
            throw new IllegalArgumentException(e);
        }
    }

    URL httpsUrl(int httpsPort, String path) {
        try {
            return URI.create("https://" + bracketed() + ":" + httpsPort + "/" + path).toURL();
        } catch (MalformedURLException e) {
            throw new IllegalArgumentException(e);
        }
    }

    private String bracketed() {
        return host.indexOf(':') >= 0 ? "[" + host + "]" : host;
    }

    /** Whether {@code other} (a host name or address from a JNLP) designates this card. */
    boolean sameHost(String other) {
        if (other == null || other.trim().isEmpty()) {
            return false;
        }
        String o = unbracket(other.trim());
        if (o.equalsIgnoreCase(host)) {
            return true;
        }
        try {
            return InetAddress.getByName(o).equals(InetAddress.getByName(host));
        } catch (UnknownHostException e) {
            return false;
        }
    }

    String cacheKey() {
        return authority().replaceAll("[^A-Za-z0-9.-]", "_");
    }

    @Override
    public String toString() {
        return authority();
    }

    private static String unbracket(String host) {
        return host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
    }
}
