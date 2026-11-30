package net.noumezon.rac;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.noumezon.rac.kvm.ServerControl;

/**
 * A viewer's line to the launcher that started it, for what needs the
 * launcher's sign-in to the card. The console window asks for the server's
 * power, the virtual media window and what that window serves; a virtual
 * media window opened from the console reports what it serves. The launcher
 * listens on the loopback address only, hands the viewer a random key on the
 * first line of its standard input, ahead of the launch file, and serves only
 * the first connection that presents the key. Requests are a fixed set of
 * words, each answered on one line.
 */
final class ControlLink {
    static final String PORT_PROPERTY = "rac.link.port";
    /** Starts the first line of a viewer's standard input when it has a link; the key follows. */
    static final String KEY_LINE = "vasistas-link ";
    /** Room for the key line ahead of a launch file. */
    static final int KEY_LINE_MAX = 128;
    private static final int KEY_BYTES = 32;
    private static final int MAX_LINE = 512;
    /** With at most this many images and a release, each name within {@link #NAME_ON_LINE}, a report fits a line. */
    static final int MAX_IMAGES = 3;
    static final int NAME_ON_LINE = 75;
    /** Connections that may fail to present the key before the launcher stops listening. */
    private static final int MAX_STRANGERS = 3;
    private static final int KEY_TIMEOUT_MILLIS = 10000;
    private static final Charset UTF8 = Charset.forName("UTF-8");

    private ControlLink() {}

    /** Answers one request with one line. */
    interface Handler {
        String reply(String request);
    }

    /** What the launcher does with the reports of a virtual media window opened from the console. */
    interface MediaReports {
        /** Takes what the window serves; true when the console asked to bring the window forward. */
        boolean report(ServerControl.Media media);
    }

    /** Listens for the console viewer that will get {@link Listener#key}; {@code controls} does what it asks. */
    static Listener listen(final ServerControl controls, Log log) throws IOException {
        return listen(new Handler() {
            @Override
            public String reply(String request) {
                return ControlLink.reply(controls, request);
            }
        }, "the console's Server menu", log);
    }

    /** Listens for the virtual media viewer that will get {@link Listener#key}; it may only report. */
    static Listener listenForMedia(final MediaReports reports, Log log) throws IOException {
        return listen(new Handler() {
            @Override
            public String reply(String request) {
                return mediaReply(reports, request);
            }
        }, "the console's virtual media status", log);
    }

    private static Listener listen(Handler handler, String purpose, Log log) throws IOException {
        Listener listener = new Listener(handler, purpose, log);
        listener.thread.start();
        return listener;
    }

    /** The launcher's end. */
    static final class Listener implements Closeable {
        final int port;
        final String key;
        private final ServerSocket server;
        private final Handler handler;
        private final String purpose;
        private final Log log;
        private final Thread thread;
        private volatile Socket viewer;
        private volatile boolean closed;

        private Listener(Handler handler, String purpose, Log log) throws IOException {
            this.handler = handler;
            this.purpose = purpose;
            this.log = log;
            server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
            port = server.getLocalPort();
            key = newKey();
            thread = new Thread(new Runnable() {
                @Override
                public void run() {
                    serve();
                }
            }, "rac-control-link");
            thread.setDaemon(true);
        }

        InetAddress address() {
            return server.getInetAddress();
        }

        private void serve() {
            int strangers = 0;
            try {
                while (!closed) {
                    Socket socket = server.accept();
                    BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), UTF8));
                    if (presentsKey(socket, in)) {
                        server.close();
                        viewer = socket;
                        answer(in, new OutputStreamWriter(socket.getOutputStream(), UTF8));
                        return;
                    }
                    ControlLink.close(socket);
                    if (++strangers >= MAX_STRANGERS) {
                        log.line("Something on this computer tried to reach " + purpose + " without its key; it"
                                + " stays off.");
                        return;
                    }
                }
            } catch (IOException e) {
                if (!closed) {
                    log.line(Character.toUpperCase(purpose.charAt(0)) + purpose.substring(1) + " stopped: "
                            + e.getMessage());
                }
            } finally {
                ControlLink.close(server);
                ControlLink.close(viewer);
            }
        }

        private boolean presentsKey(Socket socket, BufferedReader in) {
            try {
                socket.setSoTimeout(KEY_TIMEOUT_MILLIS);
                String line = readLine(in);
                socket.setSoTimeout(0);
                return line != null && MessageDigest.isEqual(line.getBytes(UTF8), ("key " + key).getBytes(UTF8));
            } catch (IOException e) {
                return false;
            }
        }

        private void answer(BufferedReader in, Writer out) throws IOException {
            out.write("ok\n");
            out.flush();
            for (String request; (request = readLine(in)) != null; ) {
                out.write(handler.reply(request) + "\n");
                out.flush();
            }
        }

        @Override
        public void close() {
            closed = true;
            ControlLink.close(server);
            ControlLink.close(viewer);
        }
    }

    /** The launcher's answer to one request: "ok…", "cancelled" or "error" and why. */
    static String reply(ServerControl controls, String request) {
        try {
            if (request.equals("state")) {
                ServerControl.State state = controls.state();
                return "ok " + (state.on == null ? "unknown" : state.on ? "on" : "off")
                        + (state.powerAllowed ? " power" : "") + (state.mediaAllowed ? " media" : "");
            }
            if (request.startsWith("power ")) {
                ServerControl.Power power = power(request.substring("power ".length()));
                if (power != null) {
                    return controls.setPower(power) ? "ok" : "cancelled";
                }
            }
            if (request.equals("media")) {
                controls.openMedia();
                return "ok";
            }
            if (request.equals("media-status")) {
                ServerControl.Media media = controls.mediaStatus();
                return "ok " + (!media.windowOpen ? "closed" : media.reporting ? "open" : "silent") + words(media);
            }
            return "error The app that opened this console does not know that request.";
        } catch (IOException e) {
            return "error " + oneLine(e.getMessage());
        } catch (RuntimeException e) {
            return "error " + oneLine(e.toString());
        }
    }

    /** The launcher's answer to a virtual media window: "ok", "ok raise" to come forward, or "error" and why. */
    static String mediaReply(MediaReports reports, String request) {
        try {
            if (request.equals("report") || request.startsWith("report ")) {
                return reports.report(parseMedia(true, true, request.substring("report".length()))) ? "ok raise"
                        : "ok";
            }
            return "error The app that opened this window does not know that request.";
        } catch (IOException e) {
            return "error " + oneLine(e.getMessage());
        } catch (RuntimeException e) {
            return "error " + oneLine(e.toString());
        }
    }

    /**
     * What a media window serves, as words: " drive,bytes read,bytes per second,name"
     * for each image, then " release,count,drive,bytes read,name" for the last
     * one the card released; names are URL-encoded and short enough.
     */
    static String words(ServerControl.Media media) {
        StringBuilder text = new StringBuilder();
        for (ServerControl.MappedImage image : media.images.subList(0, Math.min(media.images.size(), MAX_IMAGES))) {
            text.append(' ').append(image.drive.name().toLowerCase(Locale.ROOT)).append(',').append(image.bytesRead)
                    .append(',').append(image.bytesPerSecond).append(',').append(lineName(image.name));
        }
        if (media.released != null) {
            ServerControl.MappedImage image = media.released;
            text.append(" release,").append(media.releases).append(',')
                    .append(image.drive.name().toLowerCase(Locale.ROOT)).append(',').append(image.bytesRead)
                    .append(',').append(lineName(image.name));
        }
        return text.toString();
    }

    static ServerControl.Media parseMedia(boolean windowOpen, boolean reporting, String text) throws IOException {
        List<ServerControl.MappedImage> images = new ArrayList<ServerControl.MappedImage>();
        ServerControl.MappedImage released = null;
        int releases = 0;
        for (String word : text.trim().split(" ")) {
            if (word.isEmpty()) {
                continue;
            }
            String[] fields = word.split(",", -1);
            try {
                if (fields.length == 5 && fields[0].equals("release") && released == null) {
                    releases = Integer.parseInt(fields[1]);
                    released = image(fields[2], fields[3], "0", fields[4]);
                    if (releases <= 0) {
                        throw new IllegalArgumentException("no release");
                    }
                } else if (fields.length == 4 && images.size() < MAX_IMAGES && released == null) {
                    images.add(image(fields[0], fields[1], fields[2], fields[3]));
                } else {
                    throw new IllegalArgumentException("not an image");
                }
            } catch (IllegalArgumentException e) {
                throw new IOException("unexpected media report");
            }
        }
        return new ServerControl.Media(windowOpen, reporting, images, released, releases);
    }

    private static ServerControl.MappedImage image(String drive, String bytesRead, String bytesPerSecond, String name) {
        long bytes = Long.parseLong(bytesRead);
        long rate = Long.parseLong(bytesPerSecond);
        if (bytes < 0 || rate < 0 || !drive.equals(drive.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("negative or misspelt");
        }
        return new ServerControl.MappedImage(ServerControl.Drive.valueOf(drive.toUpperCase(Locale.ROOT)),
                URLDecoder.decode(name, StandardCharsets.UTF_8), bytes, rate);
    }

    /** {@code name} URL-encoded, shortened until that takes at most {@value #NAME_ON_LINE} characters. */
    static String lineName(String name) {
        String encoded = URLEncoder.encode(name, StandardCharsets.UTF_8);
        int keep = name.length();
        while (encoded.length() > NAME_ON_LINE && keep > 1) {
            keep--;
            if (keep > 1 && Character.isHighSurrogate(name.charAt(keep - 1))) {
                keep--;
            }
            encoded = URLEncoder.encode(name.substring(0, keep) + "\u2026", StandardCharsets.UTF_8);
        }
        return encoded;
    }

    private static ServerControl.Power power(String word) {
        for (ServerControl.Power power : ServerControl.Power.values()) {
            if (power.name().toLowerCase(Locale.ROOT).equals(word)) {
                return power;
            }
        }
        return null;
    }

    /** Connects the viewer to the launcher listening on {@code port}, which must take {@code key}. */
    static Client connect(int port, String key) throws IOException {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 5000);
            socket.setSoTimeout(KEY_TIMEOUT_MILLIS);
            Client client = new Client(socket);
            client.send("key " + key);
            if (!"ok".equals(readLine(client.in))) {
                throw new IOException("the app that opened this window did not take its key");
            }
            socket.setSoTimeout(0);
            return client;
        } catch (IOException e) {
            close(socket);
            throw e;
        }
    }

    /** The viewer's end: each call waits for the launcher's answer. */
    static final class Client implements ServerControl, Closeable {
        private final Socket socket;
        private final BufferedReader in;
        private final Writer out;

        private Client(Socket socket) throws IOException {
            this.socket = socket;
            in = new BufferedReader(new InputStreamReader(socket.getInputStream(), UTF8));
            out = new OutputStreamWriter(socket.getOutputStream(), UTF8);
        }

        private void send(String line) throws IOException {
            out.write(line + "\n");
            out.flush();
        }

        private synchronized String ask(String request) throws IOException {
            send(request);
            String reply = readLine(in);
            if (reply == null) {
                throw new IOException("the app that opened this window no longer answers");
            }
            if (reply.startsWith("error ")) {
                throw new IOException(reply.substring("error ".length()));
            }
            return reply;
        }

        @Override
        public State state() throws IOException {
            List<String> words = Arrays.asList(ask("state").split(" "));
            if (words.size() < 2 || !words.get(0).equals("ok")) {
                throw new IOException("unexpected answer: " + words);
            }
            String on = words.get(1);
            List<String> granted = words.subList(2, words.size());
            return new State(on.equals("on") ? Boolean.TRUE : on.equals("off") ? Boolean.FALSE : null,
                    granted.contains("power"), granted.contains("media"));
        }

        @Override
        public boolean setPower(Power power) throws IOException {
            String reply = ask("power " + power.name().toLowerCase(Locale.ROOT));
            if (reply.equals("ok") || reply.equals("cancelled")) {
                return reply.equals("ok");
            }
            throw new IOException("unexpected answer: " + reply);
        }

        @Override
        public void openMedia() throws IOException {
            String reply = ask("media");
            if (!reply.equals("ok")) {
                throw new IOException("unexpected answer: " + reply);
            }
        }

        @Override
        public Media mediaStatus() throws IOException {
            String reply = ask("media-status");
            String[] words = reply.split(" ", 3);
            if (words.length < 2 || !words[0].equals("ok") || !words[1].matches("open|silent|closed")) {
                throw new IOException("unexpected answer: " + reply);
            }
            return parseMedia(!words[1].equals("closed"), words[1].equals("open"), words.length > 2 ? words[2] : "");
        }

        /** From the virtual media window: what it serves; true when the console asked to see the window. */
        boolean report(Media media) throws IOException {
            String reply = ask("report" + words(media));
            if (reply.equals("ok") || reply.equals("ok raise")) {
                return reply.equals("ok raise");
            }
            throw new IOException("unexpected answer: " + reply);
        }

        @Override
        public void close() {
            ControlLink.close(socket);
        }
    }

    /** A line of at most {@value #MAX_LINE} characters, without its end; null at the end of the stream. */
    static String readLine(Reader in) throws IOException {
        StringBuilder line = new StringBuilder();
        for (int c; (c = in.read()) >= 0; ) {
            if (c == '\n') {
                return line.toString();
            }
            if (line.length() >= MAX_LINE) {
                throw new IOException("a line longer than " + MAX_LINE + " characters");
            }
            line.append((char) c);
        }
        return line.length() == 0 ? null : line.toString();
    }

    static String newKey() {
        byte[] bytes = new byte[KEY_BYTES];
        new SecureRandom().nextBytes(bytes);
        StringBuilder hex = new StringBuilder();
        for (byte b : bytes) {
            hex.append(String.format("%02x", b & 0xFF));
        }
        return hex.toString();
    }

    /** The line that hands the viewer {@code key}, ahead of its launch file. */
    static byte[] keyLine(String key) {
        return (KEY_LINE + key + "\n").getBytes(UTF8);
    }

    /** The key on the first line of a viewer's standard input, or null when it has none. */
    static String key(byte[] input) {
        byte[] prefix = KEY_LINE.getBytes(UTF8);
        int end = prefix.length + KEY_BYTES * 2;
        if (input.length <= end || input[end] != '\n'
                || !Arrays.equals(prefix, Arrays.copyOf(input, prefix.length))) {
            return null;
        }
        String key = new String(input, prefix.length, KEY_BYTES * 2, UTF8);
        return key.matches("[0-9a-f]+") ? key : null;
    }

    /** The launch file in a viewer's standard input: all of it, or what follows the key line. */
    static byte[] launchFile(byte[] input) {
        return key(input) == null ? input
                : Arrays.copyOfRange(input, KEY_LINE.length() + KEY_BYTES * 2 + 1, input.length);
    }

    private static String oneLine(String text) {
        return text == null ? "no reason given" : text.replaceAll("[\\r\\n]+", " ");
    }

    private static void close(Closeable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (IOException e) {
            // Nothing left to do.
        }
    }
}
