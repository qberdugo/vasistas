package net.noumezon.rac;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.w3c.dom.Document;

/**
 * A signed-in session with the card's web interface, through an endpoint that
 * is pinned HTTPS when the card has HTTPS. The session cookie and the password
 * never reach a log or a message.
 */
final class WebSession implements Closeable {
    static final int MAX_BODY = 1024 * 1024;
    static final String LOGOUT_PATH = "data/logout";
    static final String FORM = "application/x-www-form-urlencoded";
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final int CONNECT_TIMEOUT_MILLIS = 10000;
    private static final int READ_TIMEOUT_MILLIS = 30000;

    /** The card refused the login. The message is written for the user. */
    static final class LoginException extends IOException {
        private static final long serialVersionUID = 1L;
        final int code;

        LoginException(int code, String message) {
            super(message);
            this.code = code;
        }
    }

    /** The card ended the session: it timed out, or someone signed it out. */
    static final class ExpiredException extends IOException {
        private static final long serialVersionUID = 1L;

        ExpiredException() {
            super("The card ended the web session.");
        }
    }

    static final class Response {
        final int status;
        final String location;
        final String contentType;
        final byte[] body;

        Response(int status, String location, String contentType, byte[] body) {
            this.status = status;
            this.location = location;
            this.contentType = contentType;
            this.body = body;
        }

        String text() {
            return new String(body, UTF8);
        }
    }

    final Endpoint endpoint;
    final Card card;
    /** The page the card sends a browser to after the login, as it answered. */
    final String forwardUrl;
    private final Map<String, String> cookies;
    private boolean closed;

    private WebSession(Endpoint endpoint, Map<String, String> cookies, String forwardUrl) {
        this.endpoint = endpoint;
        this.card = endpoint.card;
        this.cookies = cookies;
        this.forwardUrl = forwardUrl;
    }

    /** Signs in as the card's login page does. */
    static WebSession login(Endpoint endpoint, String user, char[] password) throws IOException {
        Map<String, String> cookies = new LinkedHashMap<String, String>();
        request(endpoint, "GET", "login.html", null, null, cookies);
        String body = "user=" + uriComponent(user.isEmpty() ? "!" : user)
                + "&password=" + setValue(password.length == 0 ? "!" : new String(password));
        Response response = request(endpoint, "POST", "data/login", body.getBytes(UTF8), FORM, cookies);
        if (response.status != HttpURLConnection.HTTP_OK) {
            throw new IOException("The card answered HTTP " + response.status + " to the login.");
        }
        Document answer = parse(response);
        if (!"ok".equals(Xml.text(answer, "status"))) {
            String reason = Xml.text(answer, "errorMessage");
            throw new LoginException(-1, "The card refused the login"
                    + (reason == null || reason.trim().isEmpty() ? "." : ": " + reason.trim()));
        }
        int code;
        try {
            code = Integer.parseInt(String.valueOf(Xml.text(answer, "authResult")).trim());
        } catch (NumberFormatException e) {
            throw new IOException("The card's login answer has no result code.");
        }
        if (code != 0) {
            throw new LoginException(code, loginMessage(code));
        }
        return new WebSession(endpoint, cookies, Xml.text(answer, "forwardUrl"));
    }

    static String loginMessage(int code) {
        switch (code) {
            case 1: return "The user name or password is wrong.";
            case 2: return "Enter the user name.";
            case 3: return "Enter the password.";
            case 4: return "This user may not sign in to the card.";
            case 5: return "The card has as many sessions open as it allows. Sign out of it in your browser,"
                    + " or wait a few minutes for an old session to time out.";
            case -31: return "The card is updating its firmware. Try again when it has finished.";
            default: return "The card refused the login (code " + code + ").";
        }
    }

    /** Names of the cookies the card set, for diagnostics. Their values stay private. */
    synchronized List<String> cookieNames() {
        return new ArrayList<String>(cookies.keySet());
    }

    synchronized Collection<String> cookieValues() {
        return new ArrayList<String>(cookies.values());
    }

    /** Fetches a page or file of the web interface. */
    synchronized Response get(String path) throws IOException {
        return checked(request(endpoint, "GET", path, null, null, cookies));
    }

    /** Posts as the web pages' scripts do (they send every request as a form POST). */
    synchronized Response post(String path, String body) throws IOException {
        return checked(request(endpoint, "POST", path, (body == null ? "" : body).getBytes(UTF8), FORM, cookies));
    }

    /** Posts {@code body} as it is, such as a file upload form. */
    synchronized Response post(String path, byte[] body, String contentType) throws IOException {
        return checked(request(endpoint, "POST", path, body, contentType, cookies));
    }

    /** Reads named values, as the pages do with {@code data?get=a,b,}. Missing names map to null. */
    Map<String, String> data(String... names) throws IOException {
        StringBuilder path = new StringBuilder("data?get=");
        for (String name : names) {
            path.append(name).append(',');
        }
        Response response = post(path.toString(), "");
        Document answer = parse(response);
        if (!"ok".equals(Xml.text(answer, "status"))) {
            throw new IOException("The card did not answer the request for " + String.join(", ", names) + ".");
        }
        Map<String, String> values = new LinkedHashMap<String, String>();
        for (String name : names) {
            String value = Xml.text(answer, name);
            values.put(name, value == null ? null : value.trim());
        }
        return values;
    }

    /** Reads a list or a computed value, as the pages do with {@code data?get=activeSessions}. */
    Document query(String what) throws IOException {
        Document answer = parse(post("data?get=" + what, ""));
        if (!"ok".equals(Xml.text(answer, "status"))) {
            throw new IOException("The card did not answer the request for " + what + ".");
        }
        return answer;
    }

    /** Writes values, as the pages do with {@code data?set=a:1,b:2}. */
    void set(Map<String, String> values) throws IOException {
        StringBuilder expression = new StringBuilder();
        String separator = "";
        for (Map.Entry<String, String> value : values.entrySet()) {
            expression.append(separator).append(value.getKey()).append(':').append(setValue(value.getValue()));
            separator = ",";
        }
        command(expression.toString(), "The card refused to change " + String.join(", ", values.keySet()),
                "Changing settings needs the card's configuration right.");
    }

    /**
     * Sends one of the pages' commands, such as {@code data?set=killSession(8)}.
     * The expression may hold a password, so no message repeats it.
     */
    Document command(String expression, String refusal, String hint) throws IOException {
        Document answer = parse(post("data?set=" + expression, ""));
        if (!"ok".equals(Xml.text(answer, "status"))) {
            String message = Xml.text(answer, "message");
            throw new IOException(refusal + (message == null || message.trim().isEmpty() ? "" : ": " + message.trim())
                    + "." + (hint == null ? "" : " " + hint));
        }
        return answer;
    }

    /** Signs out, so the session does not count against the card's limit until it times out. */
    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            request(endpoint, "GET", LOGOUT_PATH, null, null, cookies);
        } catch (IOException e) {
            // The card times the session out by itself.
        } finally {
            cookies.clear();
        }
    }

    synchronized boolean isClosed() {
        return closed;
    }

    private Response checked(Response response) throws IOException {
        if (response.status == HttpURLConnection.HTTP_UNAUTHORIZED
                || (response.status / 100 == 3 && response.location != null
                        && response.location.contains("login.html"))) {
            throw new ExpiredException();
        }
        return response;
    }

    private static Document parse(Response response) throws IOException {
        try {
            return Xml.parse(response.body);
        } catch (IOException e) {
            throw new IOException("The card's answer is not the XML it should be: " + e.getMessage());
        }
    }

    private static Response request(Endpoint endpoint, String method, String path, byte[] body, String contentType,
            Map<String, String> cookies) throws IOException {
        try {
            return send(endpoint, method, path, body, contentType, cookies);
        } catch (IOException e) {
            throw endpoint.explain(e);
        }
    }

    private static Response send(Endpoint endpoint, String method, String path, byte[] body, String contentType,
            Map<String, String> cookies) throws IOException {
        HttpURLConnection connection = endpoint.open(path);
        connection.setInstanceFollowRedirects(false);
        connection.setUseCaches(false);
        connection.setConnectTimeout(CONNECT_TIMEOUT_MILLIS);
        connection.setReadTimeout(READ_TIMEOUT_MILLIS);
        connection.setRequestMethod(method);
        connection.setRequestProperty("Accept-Language", "en");
        if (!cookies.isEmpty()) {
            StringBuilder header = new StringBuilder();
            for (Map.Entry<String, String> cookie : cookies.entrySet()) {
                if (header.length() > 0) {
                    header.append("; ");
                }
                header.append(cookie.getKey()).append('=').append(cookie.getValue());
            }
            connection.setRequestProperty("Cookie", header.toString());
        }
        try {
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", contentType);
                connection.setFixedLengthStreamingMode(body.length);
                OutputStream out = connection.getOutputStream();
                try {
                    out.write(body);
                } finally {
                    out.close();
                }
            }
            int status = connection.getResponseCode();
            for (Map.Entry<String, List<String>> header : connection.getHeaderFields().entrySet()) {
                if (header.getKey() != null && header.getKey().equalsIgnoreCase("Set-Cookie")) {
                    for (String value : header.getValue()) {
                        storeCookie(value, cookies);
                    }
                }
            }
            InputStream in = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            byte[] data = new byte[0];
            if (in != null) {
                try {
                    data = IO.readAll(in, MAX_BODY);
                } finally {
                    in.close();
                }
            }
            return new Response(status, connection.getHeaderField("Location"), connection.getContentType(), data);
        } finally {
            connection.disconnect();
        }
    }

    static void storeCookie(String setCookie, Map<String, String> cookies) {
        String pair = setCookie.split(";", 2)[0].trim();
        int eq = pair.indexOf('=');
        if (eq <= 0) {
            return;
        }
        String name = pair.substring(0, eq).trim();
        String value = pair.substring(eq + 1).trim();
        if (value.isEmpty() || value.equalsIgnoreCase("deleted")) {
            cookies.remove(name);
        } else {
            cookies.put(name, value);
        }
    }

    /** JavaScript's encodeURIComponent. */
    static String uriComponent(String text) {
        StringBuilder out = new StringBuilder();
        for (byte b : text.getBytes(UTF8)) {
            int c = b & 0xFF;
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || "-_.!~*'()".indexOf(c) >= 0) {
                out.append((char) c);
            } else {
                out.append('%').append(Character.toUpperCase(Character.forDigit(c >> 4, 16)))
                        .append(Character.toUpperCase(Character.forDigit(c & 0xF, 16)));
            }
        }
        return out.toString();
    }

    /** The pages' encodeSetValue: the card's request tokenizer splits on these characters unless escaped. */
    static String setValue(String text) {
        StringBuilder escaped = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ("\\:,()=&?".indexOf(c) >= 0) {
                escaped.append('\\');
            }
            escaped.append(c);
        }
        return uriComponent(escaped.toString());
    }
}
