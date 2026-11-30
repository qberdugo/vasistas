package net.noumezon.rac;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/**
 * What the card's web pages read and change, as typed requests over a
 * signed-in session. Each request copies the page that makes it: the same
 * names, order and encoding, so the card sees what a browser would send.
 */
final class CardApi {
    static final int POWER_OFF = 0;
    static final int POWER_ON = 1;
    static final int POWER_CYCLE = 2;
    static final int POWER_RESET = 3;

    static final int ROLE_NONE = 0;
    static final int ROLE_USER = 1;
    static final int ROLE_OPERATOR = 499;
    static final int ROLE_ADMINISTRATOR = 511;

    static final int IPMI_USER = 2;
    static final int IPMI_OPERATOR = 3;
    static final int IPMI_ADMINISTRATOR = 4;
    static final int IPMI_NONE = 15;

    static final int ACTION_NONE = 0;
    static final int ACTION_POWER_OFF = 2;
    static final int ACTION_REBOOT = 4;
    static final int ACTION_POWER_CYCLE = 8;

    /** User ids the card has; id 1 is IPMI's anonymous user, which has no name. */
    static final int FIRST_USER = 1;
    static final int LAST_USER = 16;
    static final int MAX_USER_NAME = 16;
    static final int MAX_PASSWORD = 20;

    /** index.html sets these for the signed-in user, as {@code CAN_CFG = true;}. */
    private static final Pattern GRANTED = Pattern.compile("(?m)^\\s*CAN_([A-Z_]+)\\s*=\\s*true\\s*;");
    /** The sessions page carries the id of the session that loads it. */
    private static final Pattern OWN_SESSION = Pattern.compile("mySessionId\\s*=\\s*(\\d+)\\s*;");
    /** The user page's isValidForUserName; spaces pass here and fail its separate rule. */
    private static final Pattern USER_NAME = Pattern.compile(
            "[a-zA-Z0-9 =\\-_+~`!#$%^&*(){}\\[\\]|\\\\;:\"'<>,.?@]*");

    final WebSession session;

    CardApi(WebSession session) {
        this.session = session;
    }

    /** What the signed-in user may do, as the card tells its own pages. */
    static final class Rights {
        private final Set<String> granted;

        Rights(Set<String> granted) {
            this.granted = Collections.unmodifiableSet(new LinkedHashSet<String>(granted));
        }

        boolean configure() {
            return granted.contains("CFG");
        }

        boolean manageUsers() {
            return granted.contains("CFG_USER");
        }

        boolean clearLogs() {
            return granted.contains("CLEAR_LOGS");
        }

        boolean controlServer() {
            return granted.contains("EXE_CMDS");
        }

        boolean console() {
            return granted.contains("VKVM");
        }

        boolean media() {
            return granted.contains("VMEDIA");
        }

        boolean testAlerts() {
            return granted.contains("TEST_ALERT");
        }

        @Override
        public String toString() {
            return granted.toString();
        }
    }

    Rights rights() throws IOException {
        WebSession.Response page = session.get("index.html");
        if (page.status != 200) {
            throw new IOException("The card answered HTTP " + page.status + " for its main page.");
        }
        return parseRights(page.text());
    }

    static Rights parseRights(String page) {
        Set<String> granted = new LinkedHashSet<String>();
        Matcher found = GRANTED.matcher(page);
        while (found.find()) {
            granted.add(found.group(1));
        }
        return new Rights(granted);
    }

    /** The card's id for this session, so the app never offers to end it. Null when the page does not say. */
    String ownSessionId() throws IOException {
        WebSession.Response page = session.get("sessions.html");
        if (page.status != 200) {
            return null;
        }
        Matcher found = OWN_SESSION.matcher(page.text());
        return found.find() ? found.group(1) : null;
    }

    Map<String, String> values(String... names) throws IOException {
        return session.data(names);
    }

    /** Writes a page's fields in one request, as its Apply button does. */
    void write(LinkedHashMap<String, String> values) throws IOException {
        session.set(values);
    }

    /** Whether the server is on; null when the card does not know. */
    Boolean power() throws IOException {
        String state = session.data("pwState").get("pwState");
        return "1".equals(state) ? Boolean.TRUE : "0".equals(state) ? Boolean.FALSE : null;
    }

    /** The power page's request: off, on, power cycle or reset. */
    void setPower(int state) throws IOException {
        if (state < POWER_OFF || state > POWER_RESET) {
            throw new IllegalArgumentException("No power state " + state);
        }
        session.command("pwState:" + state, "The card refused the power command",
                "Power control needs the card's server control right.");
    }

    static String powerActionName(int state) {
        switch (state) {
            case POWER_OFF: return "Power Off";
            case POWER_ON: return "Power On";
            case POWER_CYCLE: return "Power Cycle";
            case POWER_RESET: return "Reset";
            default: throw new IllegalArgumentException("No power state " + state);
        }
    }

    /** A fan, temperature or other sensor, as the thermal pages list them. */
    static final class Sensor {
        final String name;
        final String status;
        final String reading;
        final String units;
        final String minWarning;
        final String maxWarning;
        final String minFailure;
        final String maxFailure;

        Sensor(String name, String status, String reading, String units, String minWarning, String maxWarning,
                String minFailure, String maxFailure) {
            this.name = name;
            this.status = status;
            this.reading = reading;
            this.units = units;
            this.minWarning = minWarning;
            this.maxWarning = maxWarning;
            this.minFailure = minFailure;
            this.maxFailure = maxFailure;
        }

        boolean normal() {
            return status.equalsIgnoreCase("Normal") || status.equalsIgnoreCase("OK");
        }

        String readingText() {
            return reading.isEmpty() ? "" : number(reading) + unitsText();
        }

        /** The thresholds the card reports, in words; "" when it reports none. */
        String limitsText() {
            List<String> parts = new ArrayList<String>();
            limit(parts, "warning below", minWarning);
            limit(parts, "warning above", maxWarning);
            limit(parts, "failure below", minFailure);
            limit(parts, "failure above", maxFailure);
            return String.join(", ", parts);
        }

        private void limit(List<String> parts, String label, String value) {
            if (!value.isEmpty() && !value.equalsIgnoreCase("N/A") && !(label.endsWith("below") && isZero(value))) {
                parts.add(label + " " + number(value) + unitsText());
            }
        }

        private String unitsText() {
            if (units.equalsIgnoreCase("C")) {
                return " \u00b0C";
            }
            return units.isEmpty() ? "" : " " + units;
        }

        private static boolean isZero(String value) {
            try {
                return Double.parseDouble(value) == 0;
            } catch (NumberFormatException e) {
                return false;
            }
        }

        /** 56.0 reads as 56. */
        private static String number(String value) {
            return value.endsWith(".0") ? value.substring(0, value.length() - 2) : value;
        }
    }

    /** One of the thermal pages' lists: fans, temperatures, voltages, powerSupplies or batteries. */
    List<Sensor> sensors(String list) throws IOException {
        return parseSensors(session.query(list));
    }

    static List<Sensor> parseSensors(Document answer) {
        List<Sensor> sensors = new ArrayList<Sensor>();
        for (Element e : Xml.elements(answer, "sensor")) {
            String name = Xml.text(e, "name");
            if (name.isEmpty()) {
                continue;
            }
            sensors.add(new Sensor(name, Xml.text(e, "sensorStatus"), Xml.text(e, "reading"), Xml.text(e, "units"),
                    Xml.text(e, "minWarning"), Xml.text(e, "maxWarning"), Xml.text(e, "minFailure"),
                    Xml.text(e, "maxFailure")));
        }
        return sensors;
    }

    /** One entry of the System Event Log. */
    static final class LogEntry {
        final String severity;
        final String time;
        final String description;

        LogEntry(String severity, String time, String description) {
            this.severity = severity;
            this.time = time;
            this.description = description;
        }
    }

    /** A page of the System Event Log, newest first, as the log page shows it. */
    static final class LogPage {
        /** The card's count of entries, or -1 when it does not say. */
        final int total;
        final List<LogEntry> entries;
        /** Whether older entries follow this page. */
        final boolean older;

        LogPage(int total, List<LogEntry> entries, boolean older) {
            this.total = total;
            this.entries = entries;
            this.older = older;
        }
    }

    /** Entries {@code first} (from 1) onwards: the page asks for one more than it shows, to know whether more follow. */
    LogPage eventLog(int first, int count) throws IOException {
        return parseEventLog(session.query("eventLogEntries[" + first + ";" + (count + 1) + "]"), count);
    }

    static LogPage parseEventLog(Document answer, int count) {
        int total;
        try {
            total = Integer.parseInt(String.valueOf(Xml.text(answer, "TotalSELNum")).trim());
        } catch (NumberFormatException e) {
            total = -1;
        }
        List<Element> items = Xml.elements(answer, "eventLogEntry");
        List<LogEntry> entries = new ArrayList<LogEntry>();
        for (int i = 0; i < items.size() && i < count; i++) {
            Element item = items.get(i);
            String severity = Xml.text(item, "severity");
            String time = Xml.text(item, "dateTime");
            String description = Xml.text(item, "description");
            if (severity.isEmpty() && time.isEmpty() && description.isEmpty()) {
                continue;
            }
            entries.add(new LogEntry(severity, time.equals("<System Boot>") ? "[System Boot]" : time, description));
        }
        return new LogPage(total, entries, items.size() > count);
    }

    void clearEventLog() throws IOException {
        session.command("clearSEL:1", "The card refused to clear its event log",
                "Clearing logs needs the card's log right.");
    }

    /** A signed-in session on the card: web, console or virtual media. */
    static final class ActiveSession {
        final String id;
        final String user;
        final String address;
        final String type;
        final boolean killable;

        ActiveSession(String id, String user, String address, String type, boolean killable) {
            this.id = id;
            this.user = user;
            this.address = address;
            this.type = type;
            this.killable = killable;
        }

        /** The sessions page's names for the card's session types. */
        String typeName() {
            if (type.equals("webgui")) {
                return "Web";
            }
            if (type.equals("CLP")) {
                return "SM-CLP";
            }
            if (type.equals("racadm")) {
                return "RACADM";
            }
            if (type.equals("vKVM")) {
                return "Remote console";
            }
            if (type.equals("vMedia")) {
                return "Virtual media";
            }
            return type;
        }
    }

    /** The card's sessions, oldest first as the sessions page lists them. */
    List<ActiveSession> sessions() throws IOException {
        return parseSessions(session.query("activeSessions"));
    }

    static List<ActiveSession> parseSessions(Document answer) {
        List<ActiveSession> sessions = new ArrayList<ActiveSession>();
        for (Element e : Xml.elements(answer, "session")) {
            sessions.add(0, new ActiveSession(Xml.text(e, "sessionId"), Xml.text(e, "userName"),
                    Xml.text(e, "ipAddress"), Xml.text(e, "sessionType"), "1".equals(Xml.text(e, "isKillable"))));
        }
        return sessions;
    }

    void endSession(String id) throws IOException {
        if (!id.matches("\\d+")) {
            throw new IllegalArgumentException("Not a session id: " + id);
        }
        session.command("killSession(" + id + ")", "The card did not end session " + id, null);
    }

    /** One of the card's user slots. An empty name means the slot is free. */
    static final class User {
        final int id;
        final String name;
        final boolean enabled;
        final int role;
        final int ipmiLan;
        final int ipmiSerial;
        final boolean serialOverLan;

        User(int id, String name, boolean enabled, int role, int ipmiLan, int ipmiSerial, boolean serialOverLan) {
            this.id = id;
            this.name = name;
            this.enabled = enabled;
            this.role = role;
            this.ipmiLan = ipmiLan;
            this.ipmiSerial = ipmiSerial;
            this.serialOverLan = serialOverLan;
        }

        boolean free() {
            return name.isEmpty();
        }
    }

    static String roleName(int role) {
        switch (role) {
            case ROLE_ADMINISTRATOR: return "Administrator";
            case ROLE_OPERATOR: return "Operator";
            case ROLE_USER: return "User";
            case ROLE_NONE: return "None";
            default: return "Custom (" + role + ")";
        }
    }

    static String ipmiRoleName(int role) {
        switch (role) {
            case IPMI_ADMINISTRATOR: return "Administrator";
            case IPMI_OPERATOR: return "Operator";
            case IPMI_USER: return "User";
            case IPMI_NONE: return "None";
            default: return "Unknown (" + role + ")";
        }
    }

    List<User> users() throws IOException {
        return parseUsers(session.query("user"));
    }

    static List<User> parseUsers(Document answer) {
        List<User> users = new ArrayList<User>();
        for (Element e : Xml.elements(answer, "user")) {
            int id = number(Xml.text(e, "id"), -1);
            if (id < FIRST_USER || id > LAST_USER) {
                continue;
            }
            users.add(new User(id, Xml.text(e, "name"), number(Xml.text(e, "enabled"), 0) > 0,
                    number(Xml.text(e, "privileges"), ROLE_NONE), number(Xml.text(e, "lanPriv"), IPMI_NONE),
                    number(Xml.text(e, "serialPriv"), IPMI_NONE), number(Xml.text(e, "solEnabled"), 0) > 0));
        }
        return users;
    }

    /**
     * The user page's checks, in its words where it has them. {@code others}
     * are the other slots, for the unique-name rule. A null password keeps the
     * current one. Returns the problems, or an empty list.
     */
    static List<String> checkUser(User user, char[] password, char[] confirmation, List<User> others) {
        List<String> problems = new ArrayList<String>();
        String name = user.name;
        if (user.id != FIRST_USER) {
            if (name.isEmpty() && user.enabled) {
                problems.add("User name cannot be blank.");
            }
            if (name.length() > MAX_USER_NAME) {
                problems.add("The user name can have at most " + MAX_USER_NAME + " characters.");
            }
            if (!USER_NAME.matcher(name).matches() || name.equals("!")) {
                problems.add("The user name has a character the card does not accept.");
            }
            if (!name.isEmpty() && (name.charAt(0) == '+' || name.charAt(0) == '-')) {
                problems.add("\"+\" and \"-\" can't be the first character of the user name.");
            }
            if (name.indexOf(' ') >= 0) {
                problems.add("The user name cannot have spaces.");
            }
            for (User other : others) {
                if (other.id != user.id && other.id != FIRST_USER && !name.isEmpty() && other.name.equals(name)) {
                    problems.add("A user with this name already exists. Choose another name.");
                    break;
                }
            }
        }
        if (password != null) {
            if (password.length == 0) {
                problems.add("Password cannot be blank.");
            }
            if (password.length > MAX_PASSWORD) {
                problems.add("The password can have at most " + MAX_PASSWORD + " characters.");
            }
            for (char c : password) {
                if (c < 33 || c > 126) {
                    problems.add("The password may only use printable ASCII characters, without spaces.");
                    break;
                }
            }
            if (confirmation == null || !Arrays.equals(password, confirmation)) {
                problems.add("The new password and its confirmation do not match.");
            }
        }
        return problems;
    }

    /** Saves one user slot as the user page does. A null password keeps the current one. */
    void saveUser(User user, char[] password) throws IOException {
        session.command(userCommand(user, password), "The card did not save user " + user.id,
                "Changing users needs the card's user configuration right.");
    }

    static String userCommand(User user, char[] password) {
        return "user(" + user.id + "," + (user.enabled ? 1 : 0) + "," + userText(user.name) + "," + user.role + ","
                + userText(password == null ? "" : new String(password)) + "," + user.ipmiLan + ","
                + user.ipmiSerial + "," + (user.serialOverLan ? 1 : 0) + "," + (password == null ? 0 : 1) + ")";
    }

    /** The user page's escapeUserName, then encodeURIComponent. */
    static String userText(String text) {
        String doubled = text.replace("\\", "\\\\");
        StringBuilder escaped = new StringBuilder();
        for (int i = 0; i < doubled.length(); i++) {
            char c = doubled.charAt(i);
            if ("@(),:?=&".indexOf(c) >= 0) {
                escaped.append("@0").append(Integer.toHexString(c));
            } else {
                escaped.append(c);
            }
        }
        return WebSession.uriComponent(escaped.toString());
    }

    /** A Platform Event Filter: what the card does, and whether it alerts, when the event happens. */
    static final class EventFilter {
        final int number;
        final String name;
        final int action;
        final boolean alert;

        EventFilter(int number, String name, int action, boolean alert) {
            this.number = number;
            this.name = name;
            this.action = action;
            this.alert = alert;
        }
    }

    static final class EventFilters {
        final boolean alertsEnabled;
        final List<EventFilter> filters;

        EventFilters(boolean alertsEnabled, List<EventFilter> filters) {
            this.alertsEnabled = alertsEnabled;
            this.filters = filters;
        }
    }

    static String actionName(int action) {
        switch (action) {
            case ACTION_NONE: return "None";
            case ACTION_REBOOT: return "Reboot";
            case ACTION_POWER_CYCLE: return "Power Cycle";
            case ACTION_POWER_OFF: return "Power Off";
            default: return "Unknown (" + action + ")";
        }
    }

    EventFilters eventFilters() throws IOException {
        return parseEventFilters(session.query("getPEF"));
    }

    static EventFilters parseEventFilters(Document answer) {
        List<EventFilter> filters = new ArrayList<EventFilter>();
        for (Element e : Xml.elements(answer, "pefElement")) {
            filters.add(new EventFilter(number(Xml.text(e, "PEFNumber"), -1), Xml.text(e, "PEFName"),
                    number(Xml.text(e, "PEFAction"), ACTION_NONE), "1".equals(Xml.text(e, "PEFAlert"))));
        }
        return new EventFilters(ViewerSettings.checked(Xml.text(answer, "PEFglobal")), filters);
    }

    /** One changed row of the event filter page. */
    void setEventFilter(int number, int action, boolean alert) throws IOException {
        session.command("setPEF(" + number + "," + action + "," + (alert ? 1 : 0) + ")",
                "The card did not change event filter " + number, "Changing alerts needs the card's configuration right.");
    }

    /** The event filter page's last request, which it always sends. */
    void setEventAlerts(boolean enabled) throws IOException {
        session.command("setAllPEFalerts:" + (enabled ? 1 : 0), "The card did not change its event alerts",
                "Changing alerts needs the card's configuration right.");
    }

    /** The trap page's test, to a saved destination: 1 to 4 for IPv4, 5 to 8 for IPv6. True when the card sent it. */
    boolean sendTestTrap(int destination) throws IOException {
        if (destination < 1 || destination > 8) {
            throw new IllegalArgumentException("No trap destination " + destination);
        }
        Document answer = session.command("sendSNMPtrap(" + destination + ")", "The card did not send the test trap",
                "Sending test alerts needs the card's test alert right.");
        return "1".equals(String.valueOf(Xml.text(answer, "testStatus")).trim());
    }

    /**
     * The email page's test, sent through the card's saved SMTP server. The
     * page writes " test " with spaces, which the browser sends as %20.
     */
    boolean sendTestEmail(String address, String subject) throws IOException {
        Document answer = session.command("sendmail(" + WebSession.setValue(address) + "," + WebSession.setValue(subject)
                + ",%20test%20)", "The card did not send the test email",
                "Sending test alerts needs the card's test alert right.");
        return "1".equals(String.valueOf(Xml.text(answer, "testStatus")).trim());
    }

    /** The IPMI page's settings. The key (IPMI's K_g, in hexadecimal) is a secret. */
    static final class Ipmi {
        final boolean lan;
        final int privilegeLimit;
        final String key;

        Ipmi(boolean lan, int privilegeLimit, String key) {
            this.lan = lan;
            this.privilegeLimit = privilegeLimit;
            this.key = key;
        }
    }

    /** Why the app asks before IPMI over LAN is turned on, from a scan of this card's IPMI service. */
    static final String IPMI_LAN_RISKS = "IPMI over LAN on this card accepts cipher suite 0, which lets anyone on"
            + " your network who knows a user name act as that user, administrator included, without the password."
            + " It also allows IPMI 1.5 sign-ins with no password check, MD2, MD5 or the password in plain text,"
            + " and its RAKP handshake hands a hash of a user's password to anyone who names that user, to crack"
            + " offline. Leave it off unless you need ipmitool or Serial over LAN, and then only on a network you"
            + " trust.";

    Ipmi ipmi() throws IOException {
        Map<String, String> values = values("ipmiLAN", "ipmiMinPriv", "ipmiKey");
        String key = values.get("ipmiKey");
        return new Ipmi(ViewerSettings.checked(values.get("ipmiLAN")),
                number(String.valueOf(values.get("ipmiMinPriv")), IPMI_ADMINISTRATOR), key == null ? "" : key.trim());
    }

    /** The IPMI page's isValidEncryptKey: up to 40 hexadecimal digits, an even number of them. Null when valid. */
    static String checkIpmiKey(String key) {
        return key.length() <= 40 && key.length() % 2 == 0 && key.matches("[0-9a-fA-F]*") ? null
                : "The encryption key takes up to 40 hexadecimal digits, an even number of them, without spaces.";
    }

    /** The IPMI page's Apply Changes. */
    void setIpmi(Ipmi ipmi) throws IOException {
        if (ipmi.privilegeLimit < IPMI_USER || ipmi.privilegeLimit > IPMI_ADMINISTRATOR) {
            throw new IllegalArgumentException("No IPMI privilege limit " + ipmi.privilegeLimit);
        }
        String problem = checkIpmiKey(ipmi.key);
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
        LinkedHashMap<String, String> values = new LinkedHashMap<String, String>();
        values.put("ipmiLAN", ipmi.lan ? "1" : "0");
        values.put("ipmiMinPriv", String.valueOf(ipmi.privilegeLimit));
        values.put("ipmiKey", ipmi.key);
        write(values);
    }

    /** The utilities page's Reboot: the card restarts; the server keeps running. */
    void restartCard() throws IOException {
        session.command("reboot:1", "The card refused to restart", null);
    }

    /** The utilities page's Factory Default. */
    void resetCardToFactorySettings() throws IOException {
        session.command("resetToDefault:1", "The card refused to reset to its factory settings", null);
    }

    private static int number(String text, int fallback) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
