package net.noumezon.rac;

final class CardTest {
    private CardTest() {}

    static void testParse() {
        Check.equal("192.0.2.10", Card.parse("192.0.2.10").host);
        Check.equal(-1, Card.parse("192.0.2.10").port);
        Check.equal(8080, Card.parse("http://rac.example:8080/").port);
        Check.equal("rac.example", Card.parse("http://rac.example:8080/").host);
        Check.equal("::1", Card.parse("[::1]:81").host);
        Check.equal("[::1]:81", Card.parse("[::1]:81").authority());
        Check.equal("http://192.0.2.10/software/avctKVM.jar", Card.parse("192.0.2.10").url("software/avctKVM.jar").toString());
        Check.equal(-1, Card.parse("192.0.2.10").httpsPort);
        Check.isTrue(Card.parse("http://192.0.2.10/").plainHttp, "http:// asks for plain HTTP");
        Check.isTrue(!Card.parse("192.0.2.10").plainHttp && !Card.parse("https://192.0.2.10").plainHttp,
                "plain HTTP only when asked");
    }

    static void testHttpsAddressNamesTheHttpsPort() {
        Card card = Card.parse("https://192.0.2.10:25669/");
        Check.equal("192.0.2.10", card.host);
        Check.equal(25669, card.httpsPort);
        Check.equal(-1, card.port);
        Check.equal(443, Card.parse("https://192.0.2.10").httpsPort);
        Check.equal("https://192.0.2.10:25669/data/login", card.httpsUrl(25669, "data/login").toString());
        Check.equal("https://[::1]:443/x", Card.parse("[::1]").httpsUrl(443, "x").toString());
    }

    static void testRejectsJunk() {
        for (final String bad : new String[] {"", " ", "user@host", "host/path", "ftp://host", "a b"}) {
            Check.fails(IllegalArgumentException.class, new Check.Action() {
                @Override
                public void run() {
                    Card.parse(bad);
                }
            });
        }
    }

    static void testSameHost() {
        Card card = Card.parse("192.0.2.10");
        Check.isTrue(card.sameHost("192.0.2.10"), "same address");
        Check.isTrue(!card.sameHost("192.0.2.11"), "other address");
        Check.isTrue(!card.sameHost(null), "no address");
        Check.isTrue(Card.parse("[::1]").sameHost("[0:0:0:0:0:0:0:1]"), "IPv6 forms");
    }
}
