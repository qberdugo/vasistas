package net.noumezon.rac;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class EnrollmentTest {
    private EnrollmentTest() {}

    static void testGivesTheCardItsOwnKey() throws Exception {
        FakeCard card = FakeCard.startHttps();
        try {
            KnownCards known = EndpointTest.known();
            known.put(card.entry(KnownCards.FIRST_USE));
            WebSession session = WebSession.login(Endpoint.resolve(card.card(), known, EndpointTest.collect(
                    new ArrayList<String>())), FakeCard.USER, FakeCard.PASSWORD.toCharArray());
            List<String> asked = new ArrayList<String>();
            List<String> lines = new ArrayList<String>();
            Enrollment enrollment = new Enrollment(session, known, answering(true, asked), EndpointTest.collect(lines));
            enrollment.pollMillis = 20;
            enrollment.restartTimeoutMillis = 5000;

            KnownCards.Entry entry = enrollment.run(subject(card));

            Check.equal(Arrays.asList("Make a new key on the card", "Upload the certificate and restart the card"),
                    asked);
            Check.equal("127.0.0.1,Vasistas,Remote Access Card,Home,Home,FR,)", card.csrSubject);
            Check.equal(Arrays.asList("caller", "pageCode", "pageId", "pageName", "index", "serverSSLCertificate",
                    "CertType"), card.uploadFields);
            Check.equal(Certificates.pin(card.key.getPublic().getEncoded()), entry.pin);
            Check.equal(Certificates.fingerprint(card.certificate).replace(":", ""), entry.fingerprint);
            Check.isTrue(known.get("127.0.0.1").verified(), "saved as verified");
            Check.isTrue(session.isClosed(), "signed out");

            Endpoint after = Endpoint.resolve(card.card(), known, EndpointTest.collect(lines));
            Check.isTrue(after.security().contains("verified"), after.security());
            WebSession.login(after, FakeCard.USER, FakeCard.PASSWORD.toCharArray()).close();
        } finally {
            card.stop();
        }
    }

    static void testStopsBeforeAnyChangeWhenAsked() throws Exception {
        FakeCard card = FakeCard.startHttps();
        try {
            KnownCards known = EndpointTest.known();
            WebSession session = WebSession.login(card.endpoint(), FakeCard.USER, FakeCard.PASSWORD.toCharArray());
            Enrollment enrollment = new Enrollment(session, known, answering(false, new ArrayList<String>()),
                    EndpointTest.collect(new ArrayList<String>()));
            Check.equal(null, enrollment.run(subject(card)));
            Check.equal(null, card.pending);
            Check.equal(null, known.get("127.0.0.1"));
            for (String request : card.requests) {
                Check.isTrue(!request.contains("bindata") && !request.contains("upload"), request);
            }
            session.close();
        } finally {
            card.stop();
        }
    }

    static void testRefusesAKeyTheCardAlreadyPresents() throws Exception {
        final FakeCard card = FakeCard.startHttps();
        card.reuseKey = true;
        try {
            final WebSession session = WebSession.login(card.endpoint(), FakeCard.USER,
                    FakeCard.PASSWORD.toCharArray());
            final Enrollment enrollment = new Enrollment(session, EndpointTest.known(),
                    answering(true, new ArrayList<String>()), EndpointTest.collect(new ArrayList<String>()));
            IOException e = Check.fails(IOException.class, new Check.Action() {
                @Override
                public void run() throws Exception {
                    enrollment.run(subject(card));
                }
            });
            Check.isTrue(e.getMessage().contains("reused"), e.getMessage());
            Check.isTrue(card.uploadFields.isEmpty(), "nothing uploaded");
            session.close();
        } finally {
            card.stop();
        }
    }

    static void testReportsARefusedCertificateAndKeepsTheSavedKey() throws Exception {
        final FakeCard card = FakeCard.startHttps();
        card.refusedUpload = "errorCsrValidationFailed";
        try {
            final KnownCards known = EndpointTest.known();
            known.put(card.entry(KnownCards.FIRST_USE));
            final WebSession session = WebSession.login(card.endpoint(), FakeCard.USER,
                    FakeCard.PASSWORD.toCharArray());
            final Enrollment enrollment = new Enrollment(session, known, answering(true, new ArrayList<String>()),
                    EndpointTest.collect(new ArrayList<String>()));
            IOException e = Check.fails(IOException.class, new Check.Action() {
                @Override
                public void run() throws Exception {
                    enrollment.run(subject(card));
                }
            });
            Check.isTrue(e.getMessage().contains("does not match the key it made"), e.getMessage());
            Check.equal(KnownCards.FIRST_USE, known.get("127.0.0.1").status);
            session.close();
        } finally {
            card.stop();
        }
    }

    static void testSubjectRulesAndRequest() {
        Enrollment.Subject subject = Enrollment.Subject.defaults(Card.parse("192.0.2.10"));
        subject.country = "FR";
        subject.validate();
        Check.equal("bindata?set=serverCSR(192.0.2.10,Vasistas,Remote%20Access%20Card,Home,Home,FR,)",
                subject.request());
        for (final String bad : new String[] {"a,b", "a(b)", "", "x=y", "caf\u00e9"}) {
            final Enrollment.Subject s = Enrollment.Subject.defaults(Card.parse("192.0.2.10"));
            s.country = "FR";
            s.organization = bad;
            Check.fails(IllegalArgumentException.class, new Check.Action() {
                @Override
                public void run() {
                    s.validate();
                }
            });
        }
    }

    private static Enrollment.Subject subject(FakeCard card) {
        Enrollment.Subject subject = Enrollment.Subject.defaults(card.card());
        subject.country = "FR";
        return subject;
    }

    private static Enrollment.Questions answering(final boolean yes, final List<String> asked) {
        return new Enrollment.Questions() {
            @Override
            public boolean confirm(String action, String details) {
                asked.add(action);
                return yes;
            }
        };
    }
}
