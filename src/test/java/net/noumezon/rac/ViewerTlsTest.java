package net.noumezon.rac;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.security.KeyPair;
import java.security.KeyStore;
import java.security.Security;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * The viewer JVM's security rules, checked in fresh JVMs since the JDK reads
 * them once: a server set up like the card, a client that sets up TLS the
 * way HP's viewers do, and HP's jars loaded under Java's default jar rules.
 */
final class ViewerTlsTest {
    private static final String OTHER_PIN = "sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
    private static final String RSA_3DES = "SSL_RSA_WITH_3DES_EDE_CBC_SHA";

    private ViewerTlsTest() {}

    static void testViewerAcceptsOnlyTheSavedKey() throws Exception {
        Server server = Server.start(RSA_3DES, "TLSv1", "issued");
        try {
            String pinned = viewer(server.port, server.pin);
            Check.isTrue(pinned.contains("Encrypted connection to the card (TLSv1, " + RSA_3DES
                    + "); it presented its saved key, so this is the real card.")
                    && pinned.contains("connected " + RSA_3DES), pinned);
            String other = viewer(server.port, OTHER_PIN);
            Check.isTrue(other.contains("Refused a connection") && other.contains("failed")
                    && !other.contains("connected"), other);
        } finally {
            server.stop();
        }
    }

    static void testViewerAcceptsTheFactoryCertificateWithJavasCertificateRules() throws Exception {
        Server server = Server.start(RSA_3DES, "TLSv1", "factory");
        try {
            String unpinned = viewer(server.port, "");
            Check.isTrue(unpinned.contains("connected " + RSA_3DES)
                    && unpinned.contains("its key is not checked, since none is saved for this card."), unpinned);
            String pinned = viewer(server.port, server.pin);
            Check.isTrue(pinned.contains("connected " + RSA_3DES), pinned);
        } finally {
            server.stop();
        }
    }

    static void testViewerRefusesAnonymousSuitesWithOrWithoutAKey() throws Exception {
        Server anonymous = Server.start("SSL_DH_anon_WITH_3DES_EDE_CBC_SHA", "TLSv1", "issued");
        try {
            for (String pin : new String[] {anonymous.pin, ""}) {
                String output = viewer(anonymous.port, pin);
                Check.isTrue(output.contains("failed") && !output.contains("connected"), output);
            }
        } finally {
            anonymous.stop();
        }
    }

    static void testViewerRefusesEverySuiteButRsa3des() throws Exception {
        for (String suite : new String[] {"SSL_RSA_WITH_NULL_SHA", "SSL_RSA_WITH_RC4_128_SHA", "SSL_RSA_WITH_DES_CBC_SHA",
                "SSL_DH_anon_WITH_RC4_128_MD5", "SSL_DHE_RSA_WITH_3DES_EDE_CBC_SHA", "TLS_RSA_WITH_AES_128_CBC_SHA"}) {
            Server server = Server.start(suite, "TLSv1", "issued");
            try {
                String output = viewer(server.port, "");
                Check.isTrue(output.contains("failed") && !output.contains("connected"), suite + ": " + output);
            } finally {
                server.stop();
            }
        }
    }

    static void testViewerSpeaksOnlyTls10() throws Exception {
        for (String protocol : new String[] {"SSLv3", "TLSv1.2"}) {
            Server server = Server.start(RSA_3DES, protocol, "issued");
            try {
                String output = viewer(server.port, server.pin);
                Check.isTrue(output.contains("failed") && !output.contains("connected"), protocol + ": " + output);
            } finally {
                server.stop();
            }
        }
    }

    static void testTakesOnlyWhatTheSuiteNeedsOffJavasRefusedList() {
        Check.equal("SSLv3, TLSv1.1, RC4, DES, DH keySize < 1024, anon, NULL, include jdk.disabled.namedCurves",
                ViewerTls.without("SSLv3, TLSv1, TLSv1.1, RC4, DES, DH keySize < 1024, 3DES_EDE_CBC, anon, NULL,"
                        + " TLS_RSA_*, include jdk.disabled.namedCurves", Arrays.asList("TLSv1", "3DES_EDE_CBC",
                        "TLS_RSA_*")));
        Check.equal("TLS_RSA_WITH_3DES_EDE_CBC_SHA",
                ViewerTls.suite(new String[] {"SSL_DHE_RSA_WITH_3DES_EDE_CBC_SHA", "TLS_RSA_WITH_3DES_EDE_CBC_SHA"}));
        Check.equal(null, ViewerTls.suite(new String[] {"SSL_DHE_RSA_WITH_3DES_EDE_CBC_SHA"}));
    }

    static void testDescribesEachConnection() {
        Check.equal("Encrypted connection to the card (TLSv1, SSL_RSA_WITH_3DES_EDE_CBC_SHA); its key is not checked,"
                + " since none is saved for this card.", ViewerTls.describe("TLSv1", RSA_3DES, false));
        Check.equal("Encrypted connection to the card (TLSv1, SSL_RSA_WITH_3DES_EDE_CBC_SHA); it presented its saved"
                + " key, so this is the real card.", ViewerTls.describe("TLSv1", RSA_3DES, true));
    }

    static void testHpJarsLoadUnderJavasJarRules() throws Exception {
        String kvm = System.getenv("RAC_TEST_VENDOR_KVM");
        String vm = System.getenv("RAC_TEST_VENDOR_VM");
        if (kvm == null && vm == null) {
            Check.skip("set RAC_TEST_VENDOR_KVM or RAC_TEST_VENDOR_VM to copies of the card's jars");
        }
        if (kvm != null) {
            String output = output(java(HpJars.class, "KVM", kvm, "com/avocent/a/a/images/clientframe.gif",
                    "com/avocent/kvm/client/Res.properties"));
            Check.isTrue(output.startsWith("loaded com.avocent.kvm.client.Main") && output.contains("read 2"), output);
        }
        if (vm != null) {
            String output = output(java(HpJars.class, "VMEDIA", vm, "com/avocent/vm/Res.properties"));
            Check.isTrue(output.startsWith("loaded com.avocent.vm.VirtualMedia") && output.contains("read 1"), output);
        }
    }

    /** Runs {@link HpViewer} against the server and returns what it printed. */
    private static String viewer(int port, String pin) throws Exception {
        return output(java(HpViewer.class, String.valueOf(port), pin));
    }

    private static String output(Process process) throws Exception {
        StringBuilder out = new StringBuilder();
        BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), "UTF-8"));
        for (String line; (line = reader.readLine()) != null; ) {
            out.append(line).append('\n');
        }
        process.waitFor();
        return out.toString();
    }

    private static Process java(Class<?> main, String... args) throws IOException {
        List<String> command = new ArrayList<String>(Arrays.asList(
                new File(System.getProperty("java.home"), "bin/java").getPath(),
                "-Djava.io.tmpdir=" + System.getProperty("java.io.tmpdir"), "-Djava.awt.headless=true",
                "-cp", System.getProperty("java.class.path"), main.getName()));
        command.addAll(Arrays.asList(args));
        return new ProcessBuilder(command).redirectErrorStream(true).start();
    }

    private static final class Server {
        final Process process;
        final int port;
        final String pin;

        private Server(Process process, int port, String pin) {
            this.process = process;
            this.port = port;
            this.pin = pin;
        }

        static Server start(String suite, String protocol, String certificate) throws IOException {
            Process process = java(CardServer.class, suite, protocol, certificate);
            String line = new BufferedReader(new InputStreamReader(process.getInputStream(), "UTF-8")).readLine();
            if (line == null || !line.startsWith("listening ")) {
                process.destroy();
                throw new IOException("the test server did not start: " + line);
            }
            String[] parts = line.split(" ");
            return new Server(process, Integer.parseInt(parts[1]), parts[2]);
        }

        void stop() throws InterruptedException {
            process.destroy();
            process.waitFor();
        }
    }

    /**
     * A TLS server like the card, allowing everything Java can still do.
     * Arguments: the one suite, the one protocol, and "factory" for a
     * certificate like the card's factory one or "issued" for a current one.
     */
    public static final class CardServer {
        private CardServer() {}

        public static void main(String[] args) throws Exception {
            Security.setProperty("jdk.tls.disabledAlgorithms", "");
            KeyPair key = TestPki.rsa(1024);
            X509Certificate certificate = args[2].equals("factory") ? TestPki.factory(key)
                    : TestPki.selfSigned(key, "card");
            char[] password = "test".toCharArray();
            KeyStore store = KeyStore.getInstance("PKCS12");
            store.load(null, null);
            store.setKeyEntry("card", key.getPrivate(), password, new Certificate[] {certificate});
            KeyManagerFactory keys = KeyManagerFactory.getInstance("SunX509");
            keys.init(store, password);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(keys.getKeyManagers(), null, null);
            SSLServerSocket server = (SSLServerSocket) context.getServerSocketFactory()
                    .createServerSocket(0, 5, InetAddress.getLoopbackAddress());
            server.setEnabledProtocols(new String[] {args[1]});
            server.setEnabledCipherSuites(new String[] {args[0]});
            System.out.println("listening " + server.getLocalPort() + " " + Certificates.pin(certificate));
            System.out.flush();
            while (true) {
                SSLSocket socket = (SSLSocket) server.accept();
                try {
                    socket.startHandshake();
                    socket.getOutputStream().write('!');
                } catch (IOException e) {
                    // The client gave up; it reports why.
                } finally {
                    socket.close();
                }
            }
        }
    }

    /** Sets up TLS the way HP's viewers do, under the viewer JVM's rules. Arguments: port, pin or "". */
    public static final class HpViewer {
        /** Both viewers' list, in their order. */
        private static final String[] HP_SUITES = {
            "SSL_DH_anon_WITH_RC4_128_MD5", "SSL_DH_anon_WITH_3DES_EDE_CBC_SHA", "SSL_DH_anon_WITH_DES_CBC_SHA",
            "SSL_DH_anon_EXPORT_WITH_RC4_40_MD5", "SSL_DHE_DSS_WITH_3DES_EDE_CBC_SHA", "SSL_DHE_DSS_WITH_DES_CBC_SHA",
            "SSL_DHE_DSS_EXPORT_WITH_DES40_CBC_SHA", "SSL_RSA_WITH_RC4_128_MD5", "SSL_RSA_WITH_RC4_128_SHA",
            "SSL_RSA_WITH_DES_CBC_SHA", "SSL_RSA_WITH_3DES_EDE_CBC_SHA", "SSL_RSA_WITH_NULL_MD5", "SSL_RSA_WITH_NULL_SHA",
            "SSL_RSA_EXPORT_WITH_RC4_40_MD5", "SSL_NO_LONGER_KNOWN_WITH_RC2_CBC_MD5"};

        private HpViewer() {}

        public static void main(String[] args) throws Exception {
            ViewerMain.setUpTls(args[1]);
            SSLContext context = SSLContext.getInstance("SSL");
            context.init(null, new TrustManager[] {new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] chain, String authType) {}

                @Override
                public void checkServerTrusted(X509Certificate[] chain, String authType) {}

                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            }}, null);
            SSLSocket socket = (SSLSocket) context.getSocketFactory()
                    .createSocket(InetAddress.getLoopbackAddress(), Integer.parseInt(args[0]));
            try {
                socket.setEnabledProtocols(new String[] {"SSLv3", "TLSv1"});
                socket.setEnabledCipherSuites(HP_SUITES);
                socket.startHandshake();
                int reply = socket.getInputStream().read();
                System.out.println(reply == '!' ? "connected " + socket.getSession().getCipherSuite() : "no reply");
            } catch (IOException e) {
                System.out.println("failed " + e);
            } finally {
                socket.close();
            }
        }
    }

    /**
     * Loads a viewer's main class and reads resources from its signed jar,
     * with nothing relaxed but TLS. Arguments: viewer, jar, resource names.
     */
    public static final class HpJars {
        private HpJars() {}

        public static void main(String[] args) throws Exception {
            ViewerMain.setUpTls("");
            Viewer viewer = Viewer.valueOf(args[0]);
            VendorClassLoader loader = new VendorClassLoader(Collections.singletonList(new File(args[1])),
                    ViewerMain.class.getClassLoader());
            Class<?> main = Class.forName(viewer.mainClass, false, loader);
            System.out.println("loaded " + main.getName());
            int read = 0;
            for (String name : Arrays.asList(args).subList(2, args.length)) {
                InputStream in = loader.getResourceAsStream(name);
                if (in != null && IO.readAll(in).length > 0) {
                    read++;
                }
                if (in != null) {
                    in.close();
                }
            }
            System.out.println("read " + read);
        }
    }
}
