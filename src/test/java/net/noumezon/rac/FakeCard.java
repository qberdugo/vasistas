package net.noumezon.rac;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.Charset;
import java.security.KeyPair;
import java.security.Principal;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.X509ExtendedKeyManager;

/**
 * Answers like the card: an XML login, a session cookie, and redirects to
 * the login page without it. Over HTTPS it speaks only TLS 1.0, makes a new
 * key for a signing request, and presents it after a certificate upload.
 */
final class FakeCard implements HttpHandler {
    static final String USER = "admin";
    static final String PASSWORD = "pa:ss,w(o)rd";
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final Pattern FIELD_NAME = Pattern.compile("; name=\"([^\"]+)\"");

    final List<String> requests = Collections.synchronizedList(new ArrayList<String>());
    final List<String> sessions = Collections.synchronizedList(new ArrayList<String>());
    /** Page bodies by path, such as "/index.html"; other pages answer a stub. */
    final Map<String, String> pages = Collections.synchronizedMap(new LinkedHashMap<String, String>());
    final List<String> uploadFields = Collections.synchronizedList(new ArrayList<String>());
    volatile int forcedResult;
    volatile boolean signedOut;
    /** The key and certificate presented over HTTPS. */
    volatile KeyPair key;
    volatile X509Certificate certificate;
    /** The key made for the last signing request, waiting for its certificate. */
    volatile KeyPair pending;
    volatile X509Certificate uploaded;
    volatile boolean reuseKey;
    /** What data?get answers and data?set changes; starts with the real card's values. */
    final Map<String, String> settings = Collections.synchronizedMap(new LinkedHashMap<String, String>());
    /** The data?set requests with values, in order. */
    final List<String> writes = Collections.synchronizedList(new ArrayList<String>());
    volatile boolean refuseSettings;
    /** XML that data?get answers for a list such as "fans" or "eventLogEntries" (whatever its range). */
    final Map<String, String> lists = Collections.synchronizedMap(new LinkedHashMap<String, String>());
    /** The testStatus a test trap or email answers: 1 sent, 2 failed. */
    volatile String testStatus = "1";

    {
        String[] initial = {"pwState", "1", "kvmEnabled", "1", "kvmMaxSessions", "1", "kvmPort", "2068",
            "kvmEncEnabled", "0", "vmEncEnabled", "0", "vmFloppyEmul", "0", "kvmActSes", "0", "vmActSes", "0"};
        for (int i = 0; i < initial.length; i += 2) {
            settings.put(initial[i], initial[i + 1]);
        }
    }
    /** The card's answer to the next upload, such as "errorCsrValidationFailed"; null to check the key. */
    volatile String refusedUpload;
    volatile String csrSubject;
    private HttpServer server;
    private boolean https;

    static FakeCard start() throws IOException {
        FakeCard card = new FakeCard();
        card.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        card.server.createContext("/", card);
        card.server.start();
        return card;
    }

    /** Over HTTPS, offering only {@code suites} when given, like the card's 15. */
    static FakeCard startHttps(final String... suites) throws Exception {
        CardTls.allowTls10();
        final FakeCard card = new FakeCard();
        card.https = true;
        card.key = TestPki.rsa(1024);
        card.certificate = TestPki.selfSigned(card.key, "HP ProLiant MicroServer Remote Access Card");
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(new KeyManager[] {card.new Keys()}, null, null);
        HttpsServer server = HttpsServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(context) {
            @Override
            public void configure(HttpsParameters params) {
                SSLParameters parameters = getSSLContext().getDefaultSSLParameters();
                parameters.setProtocols(new String[] {"TLSv1"});
                if (suites.length > 0) {
                    parameters.setCipherSuites(suites);
                }
                params.setSSLParameters(parameters);
            }
        });
        card.server = server;
        card.server.createContext("/", card);
        card.server.start();
        return card;
    }

    int port() {
        return server.getAddress().getPort();
    }

    Card card() {
        return Card.parse((https ? "https://127.0.0.1:" : "127.0.0.1:") + port());
    }

    /** Plain HTTP, or HTTPS with the key the card presents now saved as first-use. */
    Endpoint endpoint() throws IOException {
        return https ? Endpoint.pinned(card(), entry(KnownCards.FIRST_USE)) : Endpoint.plain(card());
    }

    KnownCards.Entry entry(String status) {
        return KnownCards.Entry.of("127.0.0.1", port(), certificate, status);
    }

    void stop() {
        server.stop(0);
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String target = exchange.getRequestURI().getRawPath()
                + (exchange.getRequestURI().getRawQuery() != null ? "?" + exchange.getRequestURI().getRawQuery() : "");
        requests.add(exchange.getRequestMethod() + " " + target);
        byte[] body = IO.readAll(exchange.getRequestBody());
        String cookie = exchange.getRequestHeaders().getFirst("Cookie");
        boolean signedIn = cookie != null && sessions.contains(cookie);
        try {
            if (target.equals("/login.html")) {
                reply(exchange, 200, "<html>login</html>");
            } else if (target.equals("/data/login")) {
                Map<String, String> form = form(new String(body, UTF8));
                int result = forcedResult != 0 ? forcedResult
                        : USER.equals(form.get("user")) && "pa\\:ss\\,w\\(o\\)rd".equals(form.get("password")) ? 0 : 1;
                if (result == 0) {
                    sessions.add("_appwebSessionId_=s" + sessions.size());
                    exchange.getResponseHeaders().add("Set-Cookie", sessions.get(sessions.size() - 1) + "; path=/");
                }
                reply(exchange, 200, "<?xml version=\"1.0\"?><root><status>ok</status><authResult>" + result
                        + "</authResult><forwardUrl>index.html</forwardUrl></root>");
            } else if (!signedIn) {
                exchange.getResponseHeaders().add("Location", "http://127.0.0.1/../login.html");
                reply(exchange, 302, "");
            } else if (target.startsWith("/bindata?set=serverCSR(")) {
                csrSubject = URLDecoder.decode(target.substring("/bindata?set=serverCSR(".length()), "UTF-8");
                pending = reuseKey ? key : TestPki.rsa(1024);
                byte[] csr = TestPki.csr(pending, TestPki.name("127.0.0.1", "Vasistas", "FR"));
                reply(exchange, 200, Certificates.toPem("CERTIFICATE REQUEST", csr));
            } else if (target.equals("/upload/upload.esp")) {
                reply(exchange, 200, upload(new String(body, UTF8)));
            } else if (target.startsWith("/viewer.jnlp(") || target.startsWith("/data?type=jnlp&get=vmStart(")) {
                reply(exchange, 200, "<jnlp>" + target + "</jnlp>");
            } else if (target.equals("/data?set=")) {
                if (uploaded != null) {
                    key = pending;
                    certificate = uploaded;
                    sessions.clear();
                }
                reply(exchange, 200, "<?xml version=\"1.0\"?><root><status>ok</status><statusMessage>"
                        + "</statusMessage></root>");
            } else if (target.startsWith("/data?set=")) {
                String expression = target.substring("/data?set=".length());
                writes.add(expression);
                boolean call = expression.matches("[A-Za-z]+\\(.*");
                if (!refuseSettings && !call) {
                    for (String pair : expression.split(",")) {
                        int colon = pair.indexOf(':');
                        settings.put(pair.substring(0, colon), URLDecoder.decode(pair.substring(colon + 1), "UTF-8"));
                    }
                }
                reply(exchange, 200, "<?xml version=\"1.0\"?><root><status>" + (refuseSettings ? "error" : "ok")
                        + "</status>" + (call ? "<testStatus>" + testStatus + "</testStatus>" : "") + "</root>");
            } else if (target.startsWith("/data?get=")) {
                StringBuilder xml = new StringBuilder("<?xml version=\"1.0\"?><root>");
                for (String name : target.substring("/data?get=".length()).split(",")) {
                    String list = lists.get(name.replaceAll("\\[.*", ""));
                    if (list != null) {
                        xml.append(list);
                    } else if (settings.containsKey(name)) {
                        xml.append('<').append(name).append('>').append(settings.get(name)).append("</").append(name)
                                .append('>');
                    }
                }
                reply(exchange, 200, xml.append("<status>ok</status></root>").toString());
            } else if (target.equals("/data/logout")) {
                signedOut = true;
                sessions.remove(cookie);
                reply(exchange, 200, "<?xml version=\"1.0\"?><root><status>ok</status></root>");
            } else if (pages.containsKey(target)) {
                reply(exchange, 200, pages.get(target));
            } else {
                reply(exchange, target.endsWith(".html") || target.endsWith(".js") ? 404 : 200, "<html>page</html>");
            }
        } catch (Exception e) {
            reply(exchange, 500, "<html>" + e + "</html>");
        }
    }

    private String upload(String form) throws IOException {
        Matcher names = FIELD_NAME.matcher(form);
        while (names.find()) {
            uploadFields.add(names.group(1));
        }
        String message;
        if (refusedUpload != null) {
            message = refusedUpload;
        } else if (pending == null) {
            message = "errorExistingCsrCantDetermine";
        } else {
            X509Certificate certificate = Certificates.parse(Certificates.fromPem(form.getBytes(UTF8), "CERTIFICATE"));
            if (Arrays.equals(certificate.getPublicKey().getEncoded(), pending.getPublic().getEncoded())) {
                uploaded = certificate;
                message = "";
            } else {
                message = "errorCsrValidationFailed";
            }
        }
        return "<?xml version=\"1.0\"?><root><status>ok</status><statusMessage>" + message
                + "</statusMessage></root>";
    }

    private static Map<String, String> form(String body) throws IOException {
        Map<String, String> form = new LinkedHashMap<String, String>();
        for (String pair : body.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0) {
                form.put(pair.substring(0, eq), URLDecoder.decode(pair.substring(eq + 1), "UTF-8"));
            }
        }
        return form;
    }

    private static void reply(HttpExchange exchange, int status, String text) throws IOException {
        byte[] bytes = text.getBytes(UTF8);
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        OutputStream out = exchange.getResponseBody();
        out.write(bytes);
        out.close();
    }

    /** Presents whatever key the card has at the time of each handshake. */
    private final class Keys extends X509ExtendedKeyManager {
        private String alias(String type) {
            return "RSA".equals(type) ? "card" : null;
        }

        @Override
        public String chooseServerAlias(String type, Principal[] issuers, Socket socket) {
            return alias(type);
        }

        @Override
        public String chooseEngineServerAlias(String type, Principal[] issuers, SSLEngine engine) {
            return alias(type);
        }

        @Override
        public String[] getServerAliases(String type, Principal[] issuers) {
            return "RSA".equals(type) ? new String[] {"card"} : null;
        }

        @Override
        public X509Certificate[] getCertificateChain(String alias) {
            return new X509Certificate[] {certificate};
        }

        @Override
        public PrivateKey getPrivateKey(String alias) {
            return key.getPrivate();
        }

        @Override
        public String[] getClientAliases(String type, Principal[] issuers) {
            return null;
        }

        @Override
        public String chooseClientAlias(String[] types, Principal[] issuers, Socket socket) {
            return null;
        }
    }
}
