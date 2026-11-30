package net.noumezon.rac;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.GeneralSecurityException;
import java.security.Security;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509ExtendedTrustManager;

/**
 * TLS to the card's web server. The card speaks nothing newer than TLS 1.0
 * and no authority vouches for its certificate, so the app accepts exactly
 * one public key per card (its pin) instead of checking a certificate chain.
 */
final class CardTls {
    /** The card speaks SSLv3 and TLS 1.0; SSLv3 is broken. */
    static final String PROTOCOL = "TLSv1";
    /**
     * The card's only suites with forward secrecy, in the order the card
     * follows. No TLS_RSA_* fallback: the factory key is likely the same on
     * every card, and RSA key exchange would let it decrypt recorded traffic.
     */
    static final String[] SUITES = {"TLS_DHE_RSA_WITH_AES_256_CBC_SHA", "TLS_DHE_RSA_WITH_AES_128_CBC_SHA"};

    /** The pinned key identifies the card, so the name in its certificate does not matter. */
    static final HostnameVerifier ANY_NAME = new HostnameVerifier() {
        @Override
        public boolean verify(String host, SSLSession session) {
            return true;
        }
    };

    private static boolean tls10Allowed;

    /** The card presented another key than the one saved for it. */
    static final class KeyMismatchException extends CertificateException {
        private static final long serialVersionUID = 1L;
        final transient X509Certificate presented;

        KeyMismatchException(X509Certificate presented) {
            super("The card presented another key than the one saved for it.");
            this.presented = presented;
        }
    }

    /** What a handshake showed: the card's certificate and the protocol and suite it chose. */
    static final class Presented {
        final X509Certificate certificate;
        final String protocol;
        final String suite;

        Presented(X509Certificate certificate, String protocol, String suite) {
            this.certificate = certificate;
            this.protocol = protocol;
            this.suite = suite;
        }
    }

    private CardTls() {}

    /**
     * Turns TLS 1.0 back on for this process only, by taking it off the list
     * of protocols Java refuses. It takes effect only before the first TLS
     * connection of the process.
     */
    static synchronized void allowTls10() {
        if (tls10Allowed) {
            return;
        }
        tls10Allowed = true;
        String disabled = Security.getProperty("jdk.tls.disabledAlgorithms");
        if (disabled == null) {
            return;
        }
        StringBuilder kept = new StringBuilder();
        for (String entry : disabled.split(",")) {
            String trimmed = entry.trim();
            if (trimmed.isEmpty() || trimmed.equals("TLSv1")) {
                continue;
            }
            if (kept.length() > 0) {
                kept.append(", ");
            }
            kept.append(trimmed);
        }
        Security.setProperty("jdk.tls.disabledAlgorithms", kept.toString());
    }

    /** Sockets that complete a handshake only with a card presenting the key {@code pin}. */
    static SSLSocketFactory pinned(String pin) throws IOException {
        return factory(new Trust(pin));
    }

    /** A trust check that accepts only the key {@code pin}, for TLS set up by other code; refusals go to {@code log}. */
    static X509ExtendedTrustManager trust(String pin, Log log) {
        Trust trust = new Trust(pin);
        trust.log = log;
        return trust;
    }

    /** Reads the card's certificate with a handshake, then closes the connection without sending anything. */
    static Presented peek(String host, int port, int timeoutMillis) throws IOException {
        Trust trust = new Trust(null);
        SSLSocket socket = (SSLSocket) factory(trust).createSocket();
        try {
            socket.connect(new InetSocketAddress(host, port), timeoutMillis);
            socket.setSoTimeout(timeoutMillis);
            socket.startHandshake();
            SSLSession session = socket.getSession();
            return new Presented(trust.presented, session.getProtocol(), session.getCipherSuite());
        } finally {
            socket.close();
        }
    }

    /** The key mismatch behind a failed connection, or null when it failed for another reason. */
    static KeyMismatchException mismatch(Throwable failure) {
        for (Throwable t = failure; t != null; t = t.getCause()) {
            if (t instanceof KeyMismatchException) {
                return (KeyMismatchException) t;
            }
        }
        return null;
    }

    /** {@link #SUITES} that Java supports, in their order. */
    static String[] suites(String[] supported) {
        List<String> available = Arrays.asList(supported);
        List<String> kept = new ArrayList<String>();
        for (String suite : SUITES) {
            if (available.contains(suite)) {
                kept.add(suite);
            }
        }
        return kept.toArray(new String[0]);
    }

    private static SSLSocketFactory factory(TrustManager trust) throws IOException {
        allowTls10();
        try {
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, new TrustManager[] {trust}, null);
            return new Configured(context.getSocketFactory());
        } catch (GeneralSecurityException e) {
            throw new IOException("Java cannot set up TLS: " + e.getMessage(), e);
        }
    }

    private static Socket configure(Socket socket) throws IOException {
        SSLSocket ssl = (SSLSocket) socket;
        String[] suites = suites(ssl.getSupportedCipherSuites());
        if (suites.length == 0 || !Arrays.asList(ssl.getSupportedProtocols()).contains(PROTOCOL)) {
            ssl.close();
            throw new IOException("This Java offers neither " + String.join(" nor ", SUITES) + " over " + PROTOCOL
                    + ", the only protected way to reach the card.");
        }
        ssl.setEnabledProtocols(new String[] {PROTOCOL});
        ssl.setEnabledCipherSuites(suites);
        return ssl;
    }

    /** Accepts the key {@code pin}, or with no pin any key, and remembers the certificate presented. */
    private static final class Trust extends X509ExtendedTrustManager {
        private final String pin;
        volatile X509Certificate presented;
        Log log;

        Trust(String pin) {
            this.pin = pin;
        }

        private void check(X509Certificate[] chain) throws CertificateException {
            if (chain == null || chain.length == 0) {
                throw new CertificateException("The card presented no certificate.");
            }
            presented = chain[0];
            if (pin != null && !pin.equals(Certificates.pin(chain[0]))) {
                if (log != null) {
                    log.line("Refused a connection: the card presented the key " + Certificates.pin(chain[0])
                            + " instead of its saved key " + pin + ". Nothing was sent to it.");
                }
                throw new KeyMismatchException(chain[0]);
            }
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            check(chain);
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket)
                throws CertificateException {
            check(chain);
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
                throws CertificateException {
            check(chain);
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            throw new CertificateException("Not a server.");
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket)
                throws CertificateException {
            throw new CertificateException("Not a server.");
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
                throws CertificateException {
            throw new CertificateException("Not a server.");
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    }

    private static final class Configured extends SSLSocketFactory {
        private final SSLSocketFactory base;

        Configured(SSLSocketFactory base) {
            this.base = base;
        }

        @Override
        public String[] getDefaultCipherSuites() {
            return suites(base.getSupportedCipherSuites());
        }

        @Override
        public String[] getSupportedCipherSuites() {
            return suites(base.getSupportedCipherSuites());
        }

        @Override
        public Socket createSocket() throws IOException {
            return configure(base.createSocket());
        }

        @Override
        public Socket createSocket(Socket socket, String host, int port, boolean autoClose) throws IOException {
            return configure(base.createSocket(socket, host, port, autoClose));
        }

        @Override
        public Socket createSocket(String host, int port) throws IOException {
            return configure(base.createSocket(host, port));
        }

        @Override
        public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
            return configure(base.createSocket(host, port, localHost, localPort));
        }

        @Override
        public Socket createSocket(InetAddress host, int port) throws IOException {
            return configure(base.createSocket(host, port));
        }

        @Override
        public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort)
                throws IOException {
            return configure(base.createSocket(address, port, localAddress, localPort));
        }
    }
}
