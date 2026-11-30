package net.noumezon.rac;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

final class WebSessionTest {
    private WebSessionTest() {}

    static void testEncodesLikeThePages() {
        Check.equal("caf%C3%A9%20!~*'()", WebSession.uriComponent("caf\u00e9 !~*'()"));
        Check.equal("p%5C%3Aw%5C%2C%5C(d%5C)%5C%3D%5C%26%5C%3F%5C%5C", WebSession.setValue("p:w,(d)=&?\\"));
    }

    static void testStoresCookies() {
        Map<String, String> cookies = new LinkedHashMap<String, String>();
        WebSession.storeCookie("_appwebSessionId_=abc123; path=/", cookies);
        WebSession.storeCookie("lang=en", cookies);
        Check.equal("{_appwebSessionId_=abc123, lang=en}", cookies.toString());
        WebSession.storeCookie("lang=; expires=Thu, 01 Jan 1970 00:00:00 GMT", cookies);
        Check.equal("{_appwebSessionId_=abc123}", cookies.toString());
    }

    static void testSignsInReadsAndSignsOut() throws Exception {
        FakeCard card = FakeCard.start();
        card.pages.put("/index.html", "<html>index</html>");
        try {
            WebSession session = WebSession.login(card.endpoint(), FakeCard.USER, FakeCard.PASSWORD.toCharArray());
            Check.equal("index.html", session.forwardUrl);
            Check.equal(Collections.singletonList("_appwebSessionId_"), session.cookieNames());
            Map<String, String> values = session.data("pwState", "missing");
            Check.equal("1", values.get("pwState"));
            Check.isTrue(values.containsKey("missing") && values.get("missing") == null, "missing value");
            Check.equal(200, session.get("index.html").status);
            session.close();
            Check.isTrue(card.signedOut, "signed out");
            Check.isTrue(card.requests.contains("POST /data?get=pwState,missing,"), "data request " + card.requests);
        } finally {
            card.stop();
        }
    }

    static void testSignsInOverPinnedHttps() throws Exception {
        FakeCard card = FakeCard.startHttps();
        try {
            Endpoint endpoint = card.endpoint();
            Check.isTrue(endpoint.encrypted(), "encrypted");
            Check.isTrue(endpoint.url("login.html").toString().startsWith("https://127.0.0.1:"), "HTTPS URL");
            WebSession session = WebSession.login(endpoint, FakeCard.USER, FakeCard.PASSWORD.toCharArray());
            Check.equal("1", session.data("pwState").get("pwState"));
            session.close();
            Check.isTrue(card.signedOut, "signed out");
        } finally {
            card.stop();
        }
    }

    static void testWrongPasswordIsReportedWithoutIt() throws Exception {
        final FakeCard card = FakeCard.start();
        try {
            WebSession.LoginException e = Check.fails(WebSession.LoginException.class, new Check.Action() {
                @Override
                public void run() throws Exception {
                    WebSession.login(card.endpoint(), FakeCard.USER, "guess-me".toCharArray());
                }
            });
            Check.equal(1, e.code);
            Check.isTrue(!e.getMessage().contains("guess-me"), "no password in " + e.getMessage());
        } finally {
            card.stop();
        }
    }

    static void testSessionLimitHasAnExplanation() throws Exception {
        final FakeCard card = FakeCard.start();
        card.forcedResult = 5;
        try {
            WebSession.LoginException e = Check.fails(WebSession.LoginException.class, new Check.Action() {
                @Override
                public void run() throws Exception {
                    WebSession.login(card.endpoint(), FakeCard.USER, FakeCard.PASSWORD.toCharArray());
                }
            });
            Check.isTrue(e.getMessage().contains("sessions"), e.getMessage());
        } finally {
            card.stop();
        }
    }

    static void testNoticesAnEndedSession() throws Exception {
        final FakeCard card = FakeCard.start();
        try {
            final WebSession session = WebSession.login(card.endpoint(), FakeCard.USER,
                    FakeCard.PASSWORD.toCharArray());
            card.sessions.clear();
            Check.fails(WebSession.ExpiredException.class, new Check.Action() {
                @Override
                public void run() throws Exception {
                    session.get("index.html");
                }
            });
            Check.fails(WebSession.ExpiredException.class, new Check.Action() {
                @Override
                public void run() throws Exception {
                    session.data("pwState");
                }
            });
        } finally {
            card.stop();
        }
    }
}
