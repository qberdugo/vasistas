package net.noumezon.rac;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.SocketException;
import java.nio.channels.SocketChannel;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.security.NoSuchProviderException;
import java.security.Provider;
import java.security.SecureRandom;
import java.security.Security;
import java.util.Arrays;
import java.util.List;
import javax.net.ssl.HandshakeCompletedEvent;
import javax.net.ssl.HandshakeCompletedListener;
import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLContextSpi;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLServerSocketFactory;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSessionContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;

/**
 * TLS in the viewer's JVM. HP's viewers set up TLS with a trust check that
 * accepts any certificate and ask for 14 suites, anonymous and broken ones
 * first. The contexts handed out here, without changing HP's code, hold
 * every connection to TLS 1.0 with {@link #SUITE}, the only one of HP's
 * suites that both encrypts properly and carries the card's key; replace
 * HP's check with the card's saved key when there is one; and say what each
 * connection got.
 */
final class ViewerTls {
    static final String PROVIDER = "MicroServerRacTls";
    static final String PROTOCOL = "TLSv1";
    static final String SUITE = "SSL_RSA_WITH_3DES_EDE_CBC_SHA";
    private static final String SUITE_ALIAS = "TLS_RSA_WITH_3DES_EDE_CBC_SHA";
    /** Entries of Java's list of refused algorithms that {@link #SUITE} over {@link #PROTOCOL} needs. */
    private static final List<String> NEEDED = Arrays.asList("TLSv1", "3DES_EDE_CBC", "TLS_RSA_*");
    private static final String[] CONTEXT_PROTOCOLS = {"SSL", "TLS", "SSLv3", "TLSv1", "TLSv1.1", "TLSv1.2"};

    private ViewerTls() {}

    /**
     * Takes TLS 1.0, 3DES and RSA key exchange off this JVM's refused list,
     * and nothing else: SSLv3, anonymous, unencrypted, RC4 and DES suites
     * stay refused. Must run before the first TLS connection.
     */
    static void restrict() {
        String refused = Security.getProperty("jdk.tls.disabledAlgorithms");
        Security.setProperty("jdk.tls.disabledAlgorithms", without(refused == null ? "" : refused, NEEDED));
        System.setProperty("jdk.tls.client.protocols", PROTOCOL);
    }

    /** {@code list}, a comma-separated security property, without {@code entries}. */
    static String without(String list, List<String> entries) {
        StringBuilder kept = new StringBuilder();
        for (String entry : list.split(",")) {
            String trimmed = entry.trim();
            if (!trimmed.isEmpty() && !entries.contains(trimmed)) {
                kept.append(kept.length() == 0 ? "" : ", ").append(trimmed);
            }
        }
        return kept.toString();
    }

    /** {@link #SUITE} as this Java names it, or null when it no longer offers it. */
    static String suite(String[] supported) {
        for (String name : supported) {
            if (name.equals(SUITE) || name.equals(SUITE_ALIAS)) {
                return name;
            }
        }
        return null;
    }

    /** Installs the contexts: with a {@code pin}, they accept only that key; with "", HP's own check. */
    static void install(String pin, Log log) {
        Security.insertProviderAt(new ContextProvider(pin, log), 1);
    }

    /** What a finished handshake got, as said to the person. */
    static String describe(String protocol, String suite, boolean pinned) {
        return "Encrypted connection to the card (" + protocol + ", " + suite + "); "
                + (pinned ? "it presented its saved key, so this is the real card."
                        : "its key is not checked, since none is saved for this card.");
    }

    private static final class ContextProvider extends Provider {
        private static final long serialVersionUID = 1L;

        @SuppressWarnings("deprecation")
        ContextProvider(final String pin, final Log log) {
            super(PROVIDER, 1.0, "TLS for the Remote Access Card's viewers");
            for (final String protocol : CONTEXT_PROTOCOLS) {
                putService(new Service(this, "SSLContext", protocol, Context.class.getName(), null, null) {
                    @Override
                    public Object newInstance(Object parameter) throws NoSuchAlgorithmException {
                        return new Context(protocol, pin, log);
                    }
                });
            }
        }
    }

    private static final class Context extends SSLContextSpi {
        private final SSLContext delegate;
        private final String pin;
        private final Log log;

        Context(String protocol, String pin, Log log) throws NoSuchAlgorithmException {
            try {
                this.delegate = SSLContext.getInstance(protocol, "SunJSSE");
            } catch (NoSuchProviderException e) {
                throw new NoSuchAlgorithmException(e);
            }
            this.pin = pin;
            this.log = log;
        }

        @Override
        protected void engineInit(KeyManager[] keys, TrustManager[] trust, SecureRandom random)
                throws KeyManagementException {
            delegate.init(keys, pin.isEmpty() ? trust : new TrustManager[] {CardTls.trust(pin, log)}, random);
        }

        @Override
        protected SSLSocketFactory engineGetSocketFactory() {
            return new Restricting(delegate.getSocketFactory(), !pin.isEmpty(), log);
        }

        @Override
        protected SSLServerSocketFactory engineGetServerSocketFactory() {
            return delegate.getServerSocketFactory();
        }

        @Override
        protected SSLEngine engineCreateSSLEngine() {
            return delegate.createSSLEngine();
        }

        @Override
        protected SSLEngine engineCreateSSLEngine(String host, int port) {
            return delegate.createSSLEngine(host, port);
        }

        @Override
        protected SSLSessionContext engineGetServerSessionContext() {
            return delegate.getServerSessionContext();
        }

        @Override
        protected SSLSessionContext engineGetClientSessionContext() {
            return delegate.getClientSessionContext();
        }

        @Override
        protected SSLParameters engineGetDefaultSSLParameters() {
            return delegate.getDefaultSSLParameters();
        }

        @Override
        protected SSLParameters engineGetSupportedSSLParameters() {
            return delegate.getSupportedSSLParameters();
        }
    }

    private static final class Restricting extends SSLSocketFactory {
        private final SSLSocketFactory base;
        private final boolean pinned;
        private final Log log;

        Restricting(SSLSocketFactory base, boolean pinned, Log log) {
            this.base = base;
            this.pinned = pinned;
            this.log = log;
        }

        private Socket restrict(Socket socket) throws IOException {
            SSLSocket ssl = (SSLSocket) socket;
            String suite = suite(ssl.getSupportedCipherSuites());
            if (suite == null) {
                ssl.close();
                throw new SocketException("This Java no longer offers " + SUITE
                        + ", the only protected suite HP's viewers know.");
            }
            ssl.addHandshakeCompletedListener(new HandshakeCompletedListener() {
                @Override
                public void handshakeCompleted(HandshakeCompletedEvent event) {
                    log.line(describe(event.getSession().getProtocol(), event.getCipherSuite(), pinned));
                }
            });
            return new Restricted(ssl, suite);
        }

        private String[] suites() {
            String suite = suite(base.getSupportedCipherSuites());
            return suite == null ? new String[0] : new String[] {suite};
        }

        @Override
        public String[] getDefaultCipherSuites() {
            return suites();
        }

        @Override
        public String[] getSupportedCipherSuites() {
            return suites();
        }

        @Override
        public Socket createSocket() throws IOException {
            return restrict(base.createSocket());
        }

        @Override
        public Socket createSocket(Socket socket, String host, int port, boolean autoClose) throws IOException {
            return restrict(base.createSocket(socket, host, port, autoClose));
        }

        @Override
        public Socket createSocket(String host, int port) throws IOException {
            return restrict(base.createSocket(host, port));
        }

        @Override
        public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
            return restrict(base.createSocket(host, port, localHost, localPort));
        }

        @Override
        public Socket createSocket(InetAddress host, int port) throws IOException {
            return restrict(base.createSocket(host, port));
        }

        @Override
        public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort)
                throws IOException {
            return restrict(base.createSocket(address, port, localAddress, localPort));
        }
    }

    /**
     * Java's socket, held to {@link #PROTOCOL} and one suite whatever HP's
     * code asks: HP's list names suites newer Java no longer knows.
     */
    private static final class Restricted extends SSLSocket {
        private final SSLSocket socket;
        private final String suite;

        Restricted(SSLSocket socket, String suite) {
            this.socket = socket;
            this.suite = suite;
            enforce();
        }

        private void enforce() {
            socket.setEnabledProtocols(new String[] {PROTOCOL});
            socket.setEnabledCipherSuites(new String[] {suite});
        }

        @Override
        public void setEnabledCipherSuites(String[] suites) {
            enforce();
        }

        @Override
        public void setEnabledProtocols(String[] protocols) {
            enforce();
        }

        @Override
        public void setSSLParameters(SSLParameters parameters) {
            socket.setSSLParameters(parameters);
            enforce();
        }

        @Override
        public SSLParameters getSSLParameters() {
            return socket.getSSLParameters();
        }

        @Override
        public String[] getSupportedCipherSuites() {
            return new String[] {suite};
        }

        @Override
        public String[] getEnabledCipherSuites() {
            return socket.getEnabledCipherSuites();
        }

        @Override
        public String[] getSupportedProtocols() {
            return new String[] {PROTOCOL};
        }

        @Override
        public String[] getEnabledProtocols() {
            return socket.getEnabledProtocols();
        }

        @Override
        public SSLSession getSession() {
            return socket.getSession();
        }

        @Override
        public SSLSession getHandshakeSession() {
            return socket.getHandshakeSession();
        }

        @Override
        public void addHandshakeCompletedListener(HandshakeCompletedListener listener) {
            socket.addHandshakeCompletedListener(listener);
        }

        @Override
        public void removeHandshakeCompletedListener(HandshakeCompletedListener listener) {
            socket.removeHandshakeCompletedListener(listener);
        }

        @Override
        public void startHandshake() throws IOException {
            socket.startHandshake();
        }

        @Override
        public void setUseClientMode(boolean mode) {
            socket.setUseClientMode(mode);
        }

        @Override
        public boolean getUseClientMode() {
            return socket.getUseClientMode();
        }

        @Override
        public void setNeedClientAuth(boolean need) {
            socket.setNeedClientAuth(need);
        }

        @Override
        public boolean getNeedClientAuth() {
            return socket.getNeedClientAuth();
        }

        @Override
        public void setWantClientAuth(boolean want) {
            socket.setWantClientAuth(want);
        }

        @Override
        public boolean getWantClientAuth() {
            return socket.getWantClientAuth();
        }

        @Override
        public void setEnableSessionCreation(boolean flag) {
            socket.setEnableSessionCreation(flag);
        }

        @Override
        public boolean getEnableSessionCreation() {
            return socket.getEnableSessionCreation();
        }

        @Override
        public void connect(SocketAddress endpoint) throws IOException {
            socket.connect(endpoint);
        }

        @Override
        public void connect(SocketAddress endpoint, int timeout) throws IOException {
            socket.connect(endpoint, timeout);
        }

        @Override
        public void bind(SocketAddress local) throws IOException {
            socket.bind(local);
        }

        @Override
        public InetAddress getInetAddress() {
            return socket.getInetAddress();
        }

        @Override
        public InetAddress getLocalAddress() {
            return socket.getLocalAddress();
        }

        @Override
        public int getPort() {
            return socket.getPort();
        }

        @Override
        public int getLocalPort() {
            return socket.getLocalPort();
        }

        @Override
        public SocketAddress getRemoteSocketAddress() {
            return socket.getRemoteSocketAddress();
        }

        @Override
        public SocketAddress getLocalSocketAddress() {
            return socket.getLocalSocketAddress();
        }

        @Override
        public SocketChannel getChannel() {
            return socket.getChannel();
        }

        @Override
        public InputStream getInputStream() throws IOException {
            return socket.getInputStream();
        }

        @Override
        public OutputStream getOutputStream() throws IOException {
            return socket.getOutputStream();
        }

        @Override
        public void setTcpNoDelay(boolean on) throws SocketException {
            socket.setTcpNoDelay(on);
        }

        @Override
        public boolean getTcpNoDelay() throws SocketException {
            return socket.getTcpNoDelay();
        }

        @Override
        public void setSoLinger(boolean on, int linger) throws SocketException {
            socket.setSoLinger(on, linger);
        }

        @Override
        public int getSoLinger() throws SocketException {
            return socket.getSoLinger();
        }

        @Override
        public void sendUrgentData(int data) throws IOException {
            socket.sendUrgentData(data);
        }

        @Override
        public void setOOBInline(boolean on) throws SocketException {
            socket.setOOBInline(on);
        }

        @Override
        public boolean getOOBInline() throws SocketException {
            return socket.getOOBInline();
        }

        @Override
        public void setSoTimeout(int timeout) throws SocketException {
            socket.setSoTimeout(timeout);
        }

        @Override
        public int getSoTimeout() throws SocketException {
            return socket.getSoTimeout();
        }

        @Override
        public void setSendBufferSize(int size) throws SocketException {
            socket.setSendBufferSize(size);
        }

        @Override
        public int getSendBufferSize() throws SocketException {
            return socket.getSendBufferSize();
        }

        @Override
        public void setReceiveBufferSize(int size) throws SocketException {
            socket.setReceiveBufferSize(size);
        }

        @Override
        public int getReceiveBufferSize() throws SocketException {
            return socket.getReceiveBufferSize();
        }

        @Override
        public void setKeepAlive(boolean on) throws SocketException {
            socket.setKeepAlive(on);
        }

        @Override
        public boolean getKeepAlive() throws SocketException {
            return socket.getKeepAlive();
        }

        @Override
        public void setTrafficClass(int traffic) throws SocketException {
            socket.setTrafficClass(traffic);
        }

        @Override
        public int getTrafficClass() throws SocketException {
            return socket.getTrafficClass();
        }

        @Override
        public void setReuseAddress(boolean on) throws SocketException {
            socket.setReuseAddress(on);
        }

        @Override
        public boolean getReuseAddress() throws SocketException {
            return socket.getReuseAddress();
        }

        @Override
        public void setPerformancePreferences(int connectionTime, int latency, int bandwidth) {
            socket.setPerformancePreferences(connectionTime, latency, bandwidth);
        }

        @Override
        public synchronized void close() throws IOException {
            socket.close();
        }

        @Override
        public void shutdownInput() throws IOException {
            socket.shutdownInput();
        }

        @Override
        public void shutdownOutput() throws IOException {
            socket.shutdownOutput();
        }

        @Override
        public boolean isConnected() {
            return socket.isConnected();
        }

        @Override
        public boolean isBound() {
            return socket.isBound();
        }

        @Override
        public boolean isClosed() {
            return socket.isClosed();
        }

        @Override
        public boolean isInputShutdown() {
            return socket.isInputShutdown();
        }

        @Override
        public boolean isOutputShutdown() {
            return socket.isOutputShutdown();
        }

        @Override
        public String toString() {
            return socket.toString();
        }
    }
}
