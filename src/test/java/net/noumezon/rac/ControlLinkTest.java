package net.noumezon.rac;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import net.noumezon.rac.kvm.ServerControl;

final class ControlLinkTest {
    private static final Charset UTF8 = Charset.forName("UTF-8");

    private ControlLinkTest() {}

    /** A launcher's controls that write down what they are asked. */
    private static final class Recorder implements ServerControl {
        final List<String> calls = Collections.synchronizedList(new ArrayList<String>());
        volatile State state = new State(Boolean.TRUE, true, false);
        volatile boolean confirm = true;
        volatile IOException failure;

        @Override
        public State state() throws IOException {
            calls.add("state");
            fail();
            return state;
        }

        @Override
        public boolean setPower(Power power) throws IOException {
            calls.add("power " + power);
            fail();
            return confirm;
        }

        @Override
        public void openMedia() throws IOException {
            calls.add("media");
            fail();
        }

        volatile Media media = Media.CLOSED;

        @Override
        public Media mediaStatus() throws IOException {
            calls.add("media status");
            fail();
            return media;
        }

        private void fail() throws IOException {
            if (failure != null) {
                throw failure;
            }
        }
    }

    static void testTheViewerAsksTheLauncherWithItsKey() throws Exception {
        Recorder controls = new Recorder();
        ControlLink.Listener listener = ControlLink.listen(controls, Log.STDERR);
        try {
            Check.isTrue(listener.address().isLoopbackAddress(), "listens on " + listener.address());
            final ControlLink.Client client = ControlLink.connect(listener.port, listener.key);
            Check.equal(new ServerControl.State(Boolean.TRUE, true, false), client.state());
            controls.state = new ServerControl.State(null, false, true);
            Check.equal(new ServerControl.State(null, false, true), client.state());
            Check.isTrue(client.setPower(ServerControl.Power.CYCLE), "sent");
            controls.confirm = false;
            Check.isTrue(!client.setPower(ServerControl.Power.OFF), "cancelled");
            client.openMedia();
            controls.failure = new IOException("Virtual media needs the card's\nvirtual media right.");
            IOException refused = Check.fails(IOException.class, () -> client.openMedia());
            Check.equal("Virtual media needs the card's virtual media right.", refused.getMessage());
            Check.equal(Arrays.asList("state", "state", "power CYCLE", "power OFF", "media", "media"), controls.calls);
            client.close();
        } finally {
            listener.close();
        }
    }

    static void testOnlyTheKeyOpensTheLinkAndOnlyOnce() throws Exception {
        Recorder controls = new Recorder();
        final ControlLink.Listener listener = ControlLink.listen(controls, line -> { });
        try {
            Check.fails(IOException.class, () -> ControlLink.connect(listener.port, ControlLink.newKey()));
            ControlLink.Client client = ControlLink.connect(listener.port, listener.key);
            client.state();
            Check.fails(IOException.class, () -> ControlLink.connect(listener.port, listener.key));
            client.close();
        } finally {
            listener.close();
        }
        Check.equal(Collections.singletonList("state"), controls.calls);
    }

    static void testTheLinkClosesAfterRepeatedWrongKeys() throws Exception {
        final List<String> lines = Collections.synchronizedList(new ArrayList<String>());
        final ControlLink.Listener listener = ControlLink.listen(new Recorder(), lines::add);
        try {
            for (int i = 0; i < 3; i++) {
                Check.fails(IOException.class, () -> ControlLink.connect(listener.port, ControlLink.newKey()));
            }
            Check.fails(IOException.class, () -> ControlLink.connect(listener.port, listener.key));
            Check.isTrue(lines.toString().contains("without its key"), lines.toString());
        } finally {
            listener.close();
        }
    }

    static void testTheLauncherAnswersOnlyItsFixedRequests() {
        Recorder controls = new Recorder();
        String unknown = "error The app that opened this console does not know that request.";
        Check.equal(unknown, ControlLink.reply(controls, "power explode"));
        Check.equal(unknown, ControlLink.reply(controls, "data?set=pwState:0"));
        Check.equal(unknown, ControlLink.reply(controls, "POWER OFF"));
        Check.equal("ok on power", ControlLink.reply(controls, "state"));
        Check.equal("ok", ControlLink.reply(controls, "power reset"));
        Check.equal(Arrays.asList("state", "power RESET"), controls.calls);
    }

    static void testTheConsoleLearnsWhatTheMediaWindowServes() throws Exception {
        Recorder controls = new Recorder();
        ControlLink.Listener listener = ControlLink.listen(controls, Log.STDERR);
        try {
            ControlLink.Client client = ControlLink.connect(listener.port, listener.key);
            Check.equal(ServerControl.Media.CLOSED, client.mediaStatus());
            ServerControl.MappedImage boot = new ServerControl.MappedImage(ServerControl.Drive.FLOPPY,
                    "disquette \u00E9t\u00E9.img", 0, 0);
            ServerControl.Media serving = new ServerControl.Media(true, true, Arrays.asList(
                    new ServerControl.MappedImage(ServerControl.Drive.CD, "ubuntu 26.04, live+server.iso", 1234567890L,
                            4200000L), boot));
            controls.media = serving;
            Check.equal(serving, client.mediaStatus());
            ServerControl.Media released = new ServerControl.Media(true, true, serving.images.subList(0, 1),
                    new ServerControl.MappedImage(ServerControl.Drive.FLOPPY, "boot, 1.img", 512, 0), 2);
            controls.media = released;
            Check.equal(released, client.mediaStatus());
            ServerControl.Media silent = new ServerControl.Media(true, false, serving.images, boot, 1);
            controls.media = silent;
            Check.equal(silent, client.mediaStatus());
            Check.equal(Collections.emptyList(), client.mediaStatus().images);
            client.close();
        } finally {
            listener.close();
        }
        Check.equal(Collections.nCopies(5, "media status"), controls.calls);
    }

    static void testTheMediaWindowMayOnlyReport() throws Exception {
        final List<ServerControl.Media> reports = Collections.synchronizedList(new ArrayList<ServerControl.Media>());
        final boolean[] raise = {true};
        ControlLink.Listener listener = ControlLink.listenForMedia(media -> {
            reports.add(media);
            boolean wanted = raise[0];
            raise[0] = false;
            return wanted;
        }, Log.STDERR);
        try {
            final ControlLink.Client client = ControlLink.connect(listener.port, listener.key);
            ServerControl.Media serving = new ServerControl.Media(true, true, Collections.singletonList(
                    new ServerControl.MappedImage(ServerControl.Drive.CD, "ubuntu.iso", 2048, 4096)));
            ServerControl.Media released = new ServerControl.Media(true, true,
                    Collections.<ServerControl.MappedImage>emptyList(), serving.images.get(0), 1);
            Check.isTrue(client.report(serving), "the console asked to see the window");
            Check.isTrue(!client.report(released), "only once");
            Check.equal(Arrays.asList(serving, new ServerControl.Media(true, true,
                    Collections.<ServerControl.MappedImage>emptyList(), new ServerControl.MappedImage(
                            ServerControl.Drive.CD, "ubuntu.iso", 2048, 0), 1)), reports);
            String unknown = "The app that opened this window does not know that request.";
            Check.equal(unknown, Check.fails(IOException.class, () -> client.state()).getMessage());
            Check.equal(unknown, Check.fails(IOException.class,
                    () -> client.setPower(ServerControl.Power.OFF)).getMessage());
            Check.equal(unknown, Check.fails(IOException.class, () -> client.openMedia()).getMessage());
            Check.equal(unknown, Check.fails(IOException.class, () -> client.mediaStatus()).getMessage());
            Check.equal(2, reports.size());
            client.close();
        } finally {
            listener.close();
        }
    }

    static void testMediaReportsFitOnALine() throws Exception {
        StringBuilder long_ = new StringBuilder();
        for (int i = 0; i < 40; i++) {
            long_.append("\u65E5\u672C\uD83D\uDCBF");
        }
        String name = long_.toString();
        List<ServerControl.MappedImage> images = new ArrayList<ServerControl.MappedImage>();
        for (int i = 0; i < ControlLink.MAX_IMAGES + 1; i++) {
            images.add(new ServerControl.MappedImage(ServerControl.Drive.FLOPPY, name, Long.MAX_VALUE,
                    Long.MAX_VALUE));
        }
        ServerControl.Media media = new ServerControl.Media(true, true, images, new ServerControl.MappedImage(
                ServerControl.Drive.FLOPPY, name, Long.MAX_VALUE, 0), Integer.MAX_VALUE);
        String line = "ok silent" + ControlLink.words(media);
        Check.isTrue(line.length() < 512, line.length() + " characters");
        ServerControl.Media read = ControlLink.parseMedia(true, true, line.substring("ok silent".length()));
        Check.equal(ControlLink.MAX_IMAGES, read.images.size());
        Check.equal(Integer.MAX_VALUE, read.releases);
        Check.equal(read.images.get(0).name, read.released.name);
        String shown = read.images.get(0).name;
        Check.isTrue(shown.endsWith("\u2026") && name.startsWith(shown.substring(0, shown.length() - 1)), shown);
        Check.isTrue(!Character.isHighSurrogate(shown.charAt(shown.length() - 2)), "no half of a character: " + shown);
        Check.equal("ubuntu.iso", ControlLink.lineName("ubuntu.iso"));
        for (String bad : new String[] {"cd,1,2", "cd,1,2,x,y", "CD,1,2,x", "tape,1,2,x", "cd,-1,2,x", "cd,1,x,x",
                "cd,1,2,%E", "cd,1,1,a cd,1,1,b cd,1,1,c cd,1,1,d", "release,0,cd,1,x", "release,x,cd,1,x",
                "release,1,cd,1,x release,2,cd,1,y", "release,1,cd,1,x cd,1,1,a", "release,1,cd,-1,x"}) {
            Check.fails(IOException.class, () -> ControlLink.parseMedia(true, true, bad));
        }
        Check.equal("error The app that opened this window does not know that request.",
                ControlLink.mediaReply(report -> true, "reports"));
    }

    static void testTheKeyLineGoesAheadOfTheLaunchFile() {
        String key = ControlLink.newKey();
        Check.isTrue(key.matches("[0-9a-f]{64}"), key);
        Check.isTrue(!key.equals(ControlLink.newKey()), "a new key each time");
        byte[] jnlp = "<jnlp/>".getBytes(UTF8);
        byte[] line = ControlLink.keyLine(key);
        byte[] input = Arrays.copyOf(line, line.length + jnlp.length);
        System.arraycopy(jnlp, 0, input, line.length, jnlp.length);
        Check.equal(key, ControlLink.key(input));
        Check.equal(jnlp, ControlLink.launchFile(input));
        Check.equal(null, ControlLink.key(jnlp));
        Check.isTrue(ControlLink.launchFile(jnlp) == jnlp, "a launch file alone is all of the input");
        for (String bad : new String[] {key.substring(1), key.toUpperCase(), key + "0"}) {
            byte[] other = (ControlLink.KEY_LINE + bad + "\n<jnlp/>").getBytes(UTF8);
            Check.equal(null, ControlLink.key(other));
        }
    }

    static void testLinesAreShort() throws Exception {
        Check.equal("state", ControlLink.readLine(new StringReader("state\nmedia\n")));
        Check.equal(null, ControlLink.readLine(new StringReader("")));
        StringBuilder long_ = new StringBuilder();
        for (int i = 0; i < 600; i++) {
            long_.append('x');
        }
        final String text = long_.append('\n').toString();
        Check.fails(IOException.class, () -> ControlLink.readLine(new StringReader(text)));
    }
}
