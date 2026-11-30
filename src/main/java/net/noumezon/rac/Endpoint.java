package net.noumezon.rac;

import java.io.IOException;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.security.cert.X509Certificate;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocketFactory;

/**
 * How the app reaches one card's web server: over HTTPS that accepts only the
 * key saved for the card, or over plain HTTP for a card with no saved key and
 * no HTTPS port. Once a card's key is saved, the app never uses HTTP for it.
 */
final class Endpoint {
    /** Tried in order when the user gave no HTTPS port: the usual one, then the one these cards use. */
    static final int[] HTTPS_PORTS = {443, 25669};
    /** What a verified key proves, and what it cannot, for messages. */
    static final String VERIFIED_MEANS = "Verified means the app is talking to the real card. It cannot stop someone"
            + " on your network from slipping a request in ahead of the app's: the card accepts insecure TLS"
            + " renegotiation (CVE-2009-3555), which only HP's firmware could fix.";
    private static final int PEEK_TIMEOUT_MILLIS = 5000;

    /** The card presented another key than the saved one. Nothing was sent to it. */
    static final class UntrustedException extends IOException {
        private static final long serialVersionUID = 1L;

        UntrustedException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    final Card card;
    /** The key the card must present, or null for plain HTTP. */
    final KnownCards.Entry key;
    final int httpsPort;
    private final SSLSocketFactory sockets;

    private Endpoint(Card card, KnownCards.Entry key, int httpsPort, SSLSocketFactory sockets) {
        this.card = card;
        this.key = key;
        this.httpsPort = httpsPort;
        this.sockets = sockets;
    }

    static Endpoint plain(Card card) {
        return new Endpoint(card, null, -1, null);
    }

    static Endpoint pinned(Card card, KnownCards.Entry key) throws IOException {
        return new Endpoint(card, key, card.httpsPort > 0 ? card.httpsPort : key.port, CardTls.pinned(key.pin));
    }

    /**
     * Plain HTTP when the user wrote http://. Otherwise the endpoint with the
     * card's saved key; without one, the key the card presents now, saved as
     * first-use; or plain HTTP when it has no HTTPS port open and the user did
     * not ask for HTTPS.
     */
    static Endpoint resolve(Card card, KnownCards known, Log log) throws IOException {
        return resolve(card, known, log, HTTPS_PORTS);
    }

    /** As {@link #resolve(Card, KnownCards, Log)}, trying {@code candidates} when the user gave no HTTPS port. */
    static Endpoint resolve(Card card, KnownCards known, Log log, int[] candidates) throws IOException {
        KnownCards.Entry saved = known.get(card.host);
        if (card.plainHttp) {
            log.line("Using plain HTTP, as the http:// address asks: the password and the viewer's one-time login"
                    + " cross the network unencrypted" + (saved == null ? "." : ", and the card's saved key is not checked."));
            return plain(card);
        }
        if (saved != null) {
            return pinned(card, saved);
        }
        int[] ports = card.httpsPort > 0 ? new int[] {card.httpsPort} : candidates;
        IOException last = null;
        for (int port : ports) {
            CardTls.Presented presented;
            try {
                presented = CardTls.peek(card.host, port, PEEK_TIMEOUT_MILLIS);
            } catch (IOException e) {
                last = e;
                continue;
            }
            KnownCards.Entry entry = KnownCards.Entry.of(card.host, port, presented.certificate, KnownCards.FIRST_USE);
            known.put(entry);
            log.line("First HTTPS connection to " + card.host + " (port " + port + ", " + presented.protocol + " "
                    + presented.suite + "). Its key is saved in " + known.file + ", and the app now requires it:\n"
                    + Certificates.describe(presented.certificate) + "\n"
                    + "'vasistas secure' gives the card a key of its own.");
            return pinned(card, entry);
        }
        if (card.httpsPort > 0) {
            throw new IOException("The card does not answer HTTPS on port " + card.httpsPort
                    + (last == null ? "." : ": " + last.getMessage()), last);
        }
        log.line("The card answers no HTTPS on port " + join(ports)
                + ", so this connection uses plain HTTP: the password and the traffic are not encrypted.");
        return plain(card);
    }

    boolean encrypted() {
        return key != null;
    }

    /** How this connection is protected, for messages. */
    String security() {
        if (key == null) {
            return "plain HTTP, not encrypted";
        }
        return key.verified()
                ? "HTTPS, verified: this is the real card, with the key this app gave it"
                : "HTTPS with the key the card presented the first time, not verified";
    }

    URL url(String path) {
        return key == null ? card.url(path) : card.httpsUrl(httpsPort, path);
    }

    HttpURLConnection open(String path) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) url(path).openConnection();
        if (connection instanceof HttpsURLConnection) {
            HttpsURLConnection https = (HttpsURLConnection) connection;
            https.setSSLSocketFactory(sockets);
            https.setHostnameVerifier(CardTls.ANY_NAME);
        }
        return connection;
    }

    /** A failed request explained: another key, or an HTTPS port that stopped answering. */
    IOException explain(IOException failure) {
        CardTls.KeyMismatchException mismatch = CardTls.mismatch(failure);
        if (mismatch != null) {
            return new UntrustedException(untrusted(mismatch.presented), failure);
        }
        if (key != null && (failure instanceof ConnectException || failure instanceof SocketTimeoutException)) {
            return new IOException("The card does not answer HTTPS on port " + httpsPort + " (" + failure.getMessage()
                    + "). The app does not fall back to plain HTTP for a card whose key it saved; "
                    + "'vasistas forget --host " + card.host + "' removes that key.", failure);
        }
        return failure;
    }

    private String untrusted(X509Certificate presented) {
        return "The card at " + card.host + " presented another key than the one saved for it on " + key.date
                + " (" + key.status + "), so the app sent it nothing.\n"
                + "  Saved key:     " + key.pin + "\n"
                + "  Presented key: " + Certificates.pin(presented) + "\n"
                + Certificates.describe(presented) + "\n"
                + "Someone may be intercepting the connection, or the card has a new key, for example after a reset"
                + " to its factory settings. If you know why it changed, 'vasistas forget --host " + card.host
                + "' removes the saved key and the next connection saves the new one.";
    }

    private static String join(int[] ports) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < ports.length; i++) {
            text.append(i == 0 ? "" : i == ports.length - 1 ? " or " : ", ").append(ports[i]);
        }
        return text.toString();
    }
}
