package net.noumezon.rac;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

final class CardApiTest {
    private CardApiTest() {}

    static final String FANS = "<powerOn></powerOn><thresholdSensorList><sensor><sensorStatus>Normal</sensorStatus>"
            + "<name>SYS_FAN</name><reading>1000</reading><units>RPM</units><minWarning>500</minWarning>"
            + "<maxWarning>N/A</maxWarning><minFailure>0</minFailure><maxFailure>N/A</maxFailure></sensor>"
            + "</thresholdSensorList><discreteSensorList></discreteSensorList>";
    static final String TEMPERATURES = "<thresholdSensorList><sensor><sensorStatus>Normal</sensorStatus>"
            + "<name>CPU_THEMAL</name><reading>56.0</reading><units>C</units><minWarning>N/A</minWarning>"
            + "<maxWarning>105.0</maxWarning><minFailure>N/A</minFailure><maxFailure>110.0</maxFailure></sensor>"
            + "<sensor><sensorStatus>Warning</sensorStatus><name>AMBIENT_THERMAL</name><reading>41.0</reading>"
            + "<units>C</units><minWarning>N/A</minWarning><maxWarning>40.0</maxWarning><minFailure>N/A</minFailure>"
            + "<maxFailure>45.0</maxFailure></sensor></thresholdSensorList><discreteSensorList></discreteSensorList>";
    static final String USERS = user(1, "", 0, 0, 15, 15, 0) + user(2, "admin", 511, 1, 4, 4, 1)
            + user(3, "operator", 511, 1, 4, 4, 1) + user(4, "", 0, 0, 15, 15, 0);
    static final String SESSIONS = "<sessionList>" + session(8, "admin", "webgui") + session(6, "operator", "vKVM")
            + "</sessionList>";
    static final String FILTERS = "<pefdata><PEFglobal>1</PEFglobal>"
            + "<pefElement><PEFNumber>1</PEFNumber><PEFName>Fan Critical Assert Filter</PEFName>"
            + "<PEFAction>2</PEFAction><PEFAlert>0</PEFAlert></pefElement>"
            + "<pefElement><PEFNumber>4</PEFNumber><PEFName>Temperature Critical Assert Filter</PEFName>"
            + "<PEFAction>0</PEFAction><PEFAlert>1</PEFAlert></pefElement></pefdata>";
    static final String LOG = "<TotalSELNum>3</TotalSELNum><eventLogEntries>"
            + entry("2", "Sat Nov 28 2026 21:02:11", "Fan sensor, transition to Critical")
            + entry("1", "<System Boot>", "Event log cleared")
            + entry("1", "Fri Nov 27 2026 08:00:00", "Power unit, power off")
            + "</eventLogEntries>";
    static final String INDEX = "<script>\n\tvar CAN_LOGIN = false;\n\tvar CAN_CFG = false;\n\tvar CAN_CFG_USER = false;\n"
            + "\t CAN_LOGIN      = true; \n\t CAN_CFG        = true; \n\t CAN_VKVM       = true; \n</script>";

    static String user(int id, String name, int privileges, int enabled, int lan, int serial, int sol) {
        return "<user><name>" + name + "</name>\n<id>" + id + "</id>\n<privileges>" + privileges + "</privileges>\n"
                + "<enabled>" + enabled + "</enabled>\n<lanPriv>" + lan + "</lanPriv>\n<serialPriv>" + serial
                + "</serialPriv>\n<solEnabled>" + sol + "</solEnabled>\n</user>";
    }

    static String session(int id, String user, String type) {
        return "<session><sessionId>" + id + "</sessionId>\n<userName>" + user + "</userName>\n"
                + "<ipAddress>192.0.2.7</ipAddress>\n<sessionType>" + type + "</sessionType>\n<consoleType>" + type
                + "</consoleType>\n<isKillable>1</isKillable>\n</session>";
    }

    static String entry(String severity, String time, String description) {
        return "<eventLogEntry><severity>" + severity + "</severity><dateTime>" + time.replace("<", "&lt;")
                .replace(">", "&gt;") + "</dateTime><description>" + description + "</description>"
                + "<dateTimeOrder>1</dateTimeOrder></eventLogEntry>";
    }

    static FakeCard cardWithLists() throws Exception {
        FakeCard card = FakeCard.startHttps();
        card.lists.put("fans", FANS);
        card.lists.put("temperatures", TEMPERATURES);
        card.lists.put("user", USERS);
        card.lists.put("activeSessions", SESSIONS);
        card.lists.put("getPEF", FILTERS);
        card.lists.put("eventLogEntries", LOG);
        card.pages.put("/index.html", INDEX);
        card.pages.put("/sessions.html", "<script>\n\t\tmySessionId = 8 ;\n</script>");
        return card;
    }

    static void testReadsTheRightsIndexHtmlGrants() {
        CardApi.Rights rights = CardApi.parseRights(INDEX);
        Check.isTrue(rights.configure() && rights.console(), rights.toString());
        Check.isTrue(!rights.manageUsers() && !rights.controlServer() && !rights.media() && !rights.clearLogs()
                && !rights.testAlerts(), rights.toString());
    }

    static void testReadsEachListLikeItsPage() throws Exception {
        FakeCard card = cardWithLists();
        try {
            WebSession session = WebSession.login(card.endpoint(), FakeCard.USER, FakeCard.PASSWORD.toCharArray());
            CardApi api = new CardApi(session);
            Check.isTrue(api.rights().configure(), "rights");
            Check.equal("8", api.ownSessionId());
            Check.equal(Boolean.TRUE, api.power());

            List<CardApi.Sensor> fans = api.sensors("fans");
            Check.equal(1, fans.size());
            Check.equal("1000 RPM", fans.get(0).readingText());
            Check.equal("warning below 500 RPM", fans.get(0).limitsText());
            List<CardApi.Sensor> temperatures = api.sensors("temperatures");
            Check.equal("56 \u00b0C", temperatures.get(0).readingText());
            Check.equal("warning above 105 \u00b0C, failure above 110 \u00b0C", temperatures.get(0).limitsText());
            Check.isTrue(temperatures.get(0).normal() && !temperatures.get(1).normal(), "sensor status");

            List<CardApi.User> users = api.users();
            Check.equal(4, users.size());
            Check.isTrue(users.get(0).free() && !users.get(0).enabled, "anonymous user");
            Check.equal("admin", users.get(1).name);
            Check.equal("Administrator", CardApi.roleName(users.get(1).role));
            Check.equal("Administrator", CardApi.ipmiRoleName(users.get(1).ipmiLan));
            Check.isTrue(users.get(1).serialOverLan, "serial over LAN");

            List<CardApi.ActiveSession> sessions = api.sessions();
            Check.equal(Arrays.asList("6", "8"), Arrays.asList(sessions.get(0).id, sessions.get(1).id));
            Check.equal("Remote console", sessions.get(0).typeName());
            Check.equal("Web", sessions.get(1).typeName());

            CardApi.EventFilters filters = api.eventFilters();
            Check.isTrue(filters.alertsEnabled, "alerts enabled");
            Check.equal(2, filters.filters.size());
            Check.equal("Power Off", CardApi.actionName(filters.filters.get(0).action));
            Check.isTrue(filters.filters.get(1).alert && filters.filters.get(1).number == 4, "second filter");

            CardApi.LogPage log = api.eventLog(1, 2);
            Check.equal(3, log.total);
            Check.equal(2, log.entries.size());
            Check.isTrue(log.older, "older entries follow");
            Check.equal("[System Boot]", log.entries.get(1).time);
            Check.isTrue(card.requests.contains("POST /data?get=eventLogEntries[1;3]"), card.requests.toString());
            session.close();
        } finally {
            card.stop();
        }
    }

    static void testSendsEachCommandLikeItsPage() throws Exception {
        FakeCard card = cardWithLists();
        try {
            WebSession session = WebSession.login(card.endpoint(), FakeCard.USER, FakeCard.PASSWORD.toCharArray());
            CardApi api = new CardApi(session);
            api.setPower(CardApi.POWER_CYCLE);
            api.endSession("6");
            api.clearEventLog();
            api.setEventFilter(4, CardApi.ACTION_POWER_CYCLE, true);
            api.setEventAlerts(false);
            Check.isTrue(api.sendTestTrap(5), "trap sent");
            card.testStatus = "2";
            Check.isTrue(!api.sendTestEmail("ops@example.com", "Hi, there"), "email failed");
            api.restartCard();
            api.resetCardToFactorySettings();
            Check.equal(Arrays.asList("pwState:2", "killSession(6)", "clearSEL:1", "setPEF(4,8,1)",
                    "setAllPEFalerts:0", "sendSNMPtrap(5)", "sendmail(ops%40example.com,Hi%5C%2C%20there,%20test%20)",
                    "reboot:1", "resetToDefault:1"), card.writes);
            session.close();
        } finally {
            card.stop();
        }
    }

    static void testReadsAndWritesIpmiLikeItsPage() throws Exception {
        FakeCard card = cardWithLists();
        try {
            card.settings.put("ipmiLAN", "0");
            card.settings.put("ipmiMinPriv", "4");
            card.settings.put("ipmiKey", "");
            WebSession session = WebSession.login(card.endpoint(), FakeCard.USER, FakeCard.PASSWORD.toCharArray());
            CardApi api = new CardApi(session);
            CardApi.Ipmi ipmi = api.ipmi();
            Check.isTrue(!ipmi.lan && ipmi.privilegeLimit == CardApi.IPMI_ADMINISTRATOR && ipmi.key.isEmpty(), "read");
            api.setIpmi(new CardApi.Ipmi(false, CardApi.IPMI_OPERATOR, "0A1b"));
            Check.equal(Arrays.asList("ipmiLAN:0,ipmiMinPriv:3,ipmiKey:0A1b"), card.writes);
            session.close();
        } finally {
            card.stop();
        }
        Check.equal(null, CardApi.checkIpmiKey(""));
        Check.equal(null, CardApi.checkIpmiKey("0123456789abcdefABCDEF0123456789abcdef01"));
        for (String bad : new String[] {"abc", "zz", "ab cd", "0123456789abcdefABCDEF0123456789abcdef0123"}) {
            Check.isTrue(CardApi.checkIpmiKey(bad) != null, bad);
        }
        Check.fails(IllegalArgumentException.class, new Check.Action() {
            @Override
            public void run() throws Exception {
                new CardApi(null).setIpmi(new CardApi.Ipmi(true, CardApi.IPMI_ADMINISTRATOR, "abc"));
            }
        });
    }

    static void testRefusesBadArgumentsBeforeSending() {
        Check.fails(IllegalArgumentException.class, new Check.Action() {
            @Override
            public void run() throws Exception {
                new CardApi(null).endSession("6),reboot:1");
            }
        });
        Check.fails(IllegalArgumentException.class, new Check.Action() {
            @Override
            public void run() throws Exception {
                new CardApi(null).setPower(4);
            }
        });
    }

    static void testWritesUsersLikeTheUserPage() {
        CardApi.User user = new CardApi.User(3, "a@b(c)", true, CardApi.ROLE_ADMINISTRATOR,
                CardApi.IPMI_ADMINISTRATOR, CardApi.IPMI_NONE, false);
        Check.equal("user(3,1,a%40040b%40028c%40029,511,p%4002cw%4003ad%5C%5C,4,15,0,1)",
                CardApi.userCommand(user, "p,w:d\\".toCharArray()));
        Check.equal("user(3,1,a%40040b%40028c%40029,511,,4,15,0,0)", CardApi.userCommand(user, null));
    }

    static void testChecksUsersLikeTheUserPage() {
        List<CardApi.User> others = Collections.singletonList(
                new CardApi.User(2, "admin", true, CardApi.ROLE_ADMINISTRATOR, 4, 4, true));
        Check.equal(Collections.emptyList(), CardApi.checkUser(user(4, "bob"), "s3cret!".toCharArray(),
                "s3cret!".toCharArray(), others));
        Check.equal(1, CardApi.checkUser(user(4, ""), null, null, others).size());
        Check.equal(1, CardApi.checkUser(user(4, "+bob"), null, null, others).size());
        Check.equal(1, CardApi.checkUser(user(4, "bo b"), null, null, others).size());
        Check.equal(1, CardApi.checkUser(user(4, "admin"), null, null, others).size());
        Check.equal(1, CardApi.checkUser(user(4, "!"), null, null, others).size());
        Check.equal(1, CardApi.checkUser(user(4, "seventeen-chars-x"), null, null, others).size());
        Check.equal(1, CardApi.checkUser(user(4, "bob"), "a b".toCharArray(), "a b".toCharArray(), others).size());
        Check.equal(1, CardApi.checkUser(user(4, "bob"), "one".toCharArray(), "two".toCharArray(), others).size());
        Check.equal(1, CardApi.checkUser(user(4, "bob"), new char[0], new char[0], others).size());
        Check.equal(Collections.emptyList(), CardApi.checkUser(user(1, ""), null, null, others));
    }

    private static CardApi.User user(int id, String name) {
        return new CardApi.User(id, name, true, CardApi.ROLE_USER, CardApi.IPMI_NONE, CardApi.IPMI_NONE, false);
    }
}
