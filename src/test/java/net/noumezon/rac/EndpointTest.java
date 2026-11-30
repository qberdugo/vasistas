package net.noumezon.rac;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class EndpointTest {
    private EndpointTest() {}

    static void testOffersOnlyTheCardsForwardSecretSuites() {
        String[] supported = {
            "TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256", "TLS_DHE_RSA_WITH_AES_128_CBC_SHA", "TLS_RSA_WITH_AES_256_CBC_SHA",
            "TLS_RSA_WITH_AES_128_CBC_SHA", "TLS_DHE_RSA_WITH_AES_256_CBC_SHA", "SSL_RSA_WITH_3DES_EDE_CBC_SHA",
            "SSL_DH_anon_WITH_3DES_EDE_CBC_SHA", "SSL_RSA_WITH_RC4_128_SHA", "TLS_EMPTY_RENEGOTIATION_INFO_SCSV"};
        Check.equal(new String[] {"TLS_DHE_RSA_WITH_AES_256_CBC_SHA", "TLS_DHE_RSA_WITH_AES_128_CBC_SHA"},
                CardTls.suites(supported));
        Check.equal(new String[0], CardTls.suites(new String[] {"TLS_RSA_WITH_AES_256_CBC_SHA"}));
    }

    static void testPeekUsesTls10WithForwardSecrecyAndSendsNothing() throws Exception {
        FakeCard card = FakeCard.startHttps();
        try {
            CardTls.Presented presented = CardTls.peek("127.0.0.1", card.port(), 5000);
            Check.equal(Certificates.fingerprint(card.certificate), Certificates.fingerprint(presented.certificate));
            Check.equal("TLSv1", presented.protocol);
            Check.isTrue(Arrays.asList(CardTls.SUITES).contains(presented.suite), presented.suite);
            Check.isTrue(card.requests.isEmpty(), "nothing sent: " + card.requests);
        } finally {
            card.stop();
        }
    }

    static void testRefusesACardWithoutForwardSecrecy() throws Exception {
        final FakeCard card = FakeCard.startHttps("TLS_RSA_WITH_AES_256_CBC_SHA");
        try {
            Check.fails(IOException.class, new Check.Action() {
                @Override
                public void run() throws Exception {
                    CardTls.peek("127.0.0.1", card.port(), 5000);
                }
            });
        } finally {
            card.stop();
        }
    }

    static void testAnotherKeyIsRefusedBeforeAnythingIsSent() throws Exception {
        final FakeCard card = FakeCard.startHttps();
        try {
            final KnownCards.Entry other = KnownCards.Entry.of("127.0.0.1", card.port(),
                    TestPki.selfSigned(TestPki.rsa(1024), "impostor"), KnownCards.VERIFIED);
            Endpoint.UntrustedException e = Check.fails(Endpoint.UntrustedException.class, new Check.Action() {
                @Override
                public void run() throws Exception {
                    WebSession.login(Endpoint.pinned(card.card(), other), FakeCard.USER,
                            FakeCard.PASSWORD.toCharArray());
                }
            });
            Check.isTrue(e.getMessage().contains("sent it nothing") && e.getMessage().contains(other.pin),
                    e.getMessage());
            Check.isTrue(e.getMessage().contains(Certificates.pin(card.certificate)), e.getMessage());
            Check.isTrue(card.requests.isEmpty(), "nothing sent: " + card.requests);
        } finally {
            card.stop();
        }
    }

    static void testFirstUseSavesTheKeyAndRequiresIt() throws Exception {
        FakeCard card = FakeCard.startHttps();
        try {
            KnownCards known = known();
            List<String> lines = new ArrayList<String>();
            Card address = Card.parse("127.0.0.1");
            Endpoint endpoint = Endpoint.resolve(address, known, collect(lines), new int[] {closedPort(), card.port()});
            Check.isTrue(endpoint.encrypted(), "encrypted");
            Check.equal(card.port(), endpoint.httpsPort);
            KnownCards.Entry saved = known.get("127.0.0.1");
            Check.equal(Certificates.pin(card.certificate), saved.pin);
            Check.equal(KnownCards.FIRST_USE, saved.status);
            Check.isTrue(lines.get(0).startsWith("First HTTPS connection to 127.0.0.1"), lines.toString());
            Check.isTrue(endpoint.security().contains("not verified"), endpoint.security());
            WebSession.login(endpoint, FakeCard.USER, FakeCard.PASSWORD.toCharArray()).close();

            card.key = TestPki.rsa(1024);
            card.certificate = TestPki.selfSigned(card.key, "replaced");
            final Endpoint again = Endpoint.resolve(address, known, collect(lines), new int[] {card.port()});
            Check.fails(Endpoint.UntrustedException.class, new Check.Action() {
                @Override
                public void run() throws Exception {
                    WebSession.login(again, FakeCard.USER, FakeCard.PASSWORD.toCharArray());
                }
            });
            Check.equal(saved.pin, known.get("127.0.0.1").pin);
        } finally {
            card.stop();
        }
    }

    static void testCardWithoutHttpsIsReachedOverPlainHttp() throws Exception {
        FakeCard card = FakeCard.start();
        try {
            KnownCards known = known();
            List<String> lines = new ArrayList<String>();
            Endpoint endpoint = Endpoint.resolve(card.card(), known, collect(lines), new int[] {closedPort()});
            Check.isTrue(!endpoint.encrypted(), "plain");
            Check.isTrue(lines.get(0).contains("not encrypted"), lines.toString());
            Check.equal(null, known.get("127.0.0.1"));
            WebSession.login(endpoint, FakeCard.USER, FakeCard.PASSWORD.toCharArray()).close();
        } finally {
            card.stop();
        }
    }

    static void testSavedKeyNeverFallsBackToHttp() throws Exception {
        final FakeCard card = FakeCard.start();
        try {
            KnownCards known = known();
            known.put(new KnownCards.Entry("127.0.0.1", closedPort(), "sha256/AAA=", KnownCards.VERIFIED, "d", "f"));
            final Endpoint endpoint = Endpoint.resolve(card.card(), known, collect(new ArrayList<String>()),
                    new int[] {closedPort()});
            Check.isTrue(endpoint.encrypted(), "still HTTPS");
            IOException e = Check.fails(IOException.class, new Check.Action() {
                @Override
                public void run() throws Exception {
                    WebSession.login(endpoint, FakeCard.USER, FakeCard.PASSWORD.toCharArray());
                }
            });
            Check.isTrue(e.getMessage().contains("does not fall back to plain HTTP"), e.getMessage());
            Check.isTrue(card.requests.isEmpty(), "no HTTP request: " + card.requests);
        } finally {
            card.stop();
        }
    }

    static void testHttpAddressUsesPlainHttpAndLeavesTheSavedKey() throws Exception {
        FakeCard card = FakeCard.start();
        try {
            KnownCards known = known();
            known.put(new KnownCards.Entry("127.0.0.1", closedPort(), "sha256/AAA=", KnownCards.VERIFIED, "d", "f"));
            List<String> lines = new ArrayList<String>();
            Endpoint endpoint = Endpoint.resolve(Card.parse("http://127.0.0.1:" + card.port()), known, collect(lines));
            Check.isTrue(!endpoint.encrypted(), "plain");
            Check.isTrue(lines.get(0).contains("unencrypted") && lines.get(0).contains("saved key is not checked"),
                    lines.toString());
            WebSession.login(endpoint, FakeCard.USER, FakeCard.PASSWORD.toCharArray()).close();
            Check.equal("sha256/AAA=", known.get("127.0.0.1").pin);
        } finally {
            card.stop();
        }
    }

    static void testExplicitHttpsAddressDoesNotFallBack() throws Exception {
        final Card card = Card.parse("https://127.0.0.1:" + closedPort());
        final KnownCards known = known();
        Check.fails(IOException.class, new Check.Action() {
            @Override
            public void run() throws Exception {
                Endpoint.resolve(card, known, collect(new ArrayList<String>()));
            }
        });
    }

    static void testLaunchParametersFollowThePage() throws Exception {
        Check.equal("192.0.2.10@0", CardClient.addressAndFormat("192.0.2.10"));
        Check.equal("192.0.2.10@0", CardClient.addressAndFormat("192.0.2.10:80"));
        Check.equal("fe80::1@1", CardClient.addressAndFormat("[fe80::1]"));
        FakeCard card = FakeCard.startHttps();
        try {
            card.pages.put("/vkvm.html", "<script>var ipAddress       = '10.0.0.5';</script>");
            WebSession session = WebSession.login(card.endpoint(), FakeCard.USER, FakeCard.PASSWORD.toCharArray());
            String kvm = new String(new CardClient(session).launchFile(Viewer.KVM), "UTF-8");
            String vm = new String(new CardClient(session).launchFile(Viewer.VMEDIA), "UTF-8");
            session.close();
            Check.isTrue(kvm.matches("<jnlp>/viewer\\.jnlp\\(10\\.0\\.0\\.5@0@\\d+\\)</jnlp>"), kvm);
            Check.isTrue(vm.matches("<jnlp>/data\\?type=jnlp&get=vmStart\\(10\\.0\\.0\\.5@0@\\d+\\)</jnlp>"), vm);
        } finally {
            card.stop();
        }
    }

    static KnownCards known() throws IOException {
        File dir = Files.createTempDirectory("known-cards").toFile();
        return new KnownCards(new File(dir, "known-cards"));
    }

    static Log collect(final List<String> lines) {
        return new Log() {
            @Override
            public void line(String message) {
                lines.add(message);
            }
        };
    }

    /** A loopback port nothing listens on. */
    static int closedPort() throws IOException {
        ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
        int port = socket.getLocalPort();
        socket.close();
        return port;
    }
}
