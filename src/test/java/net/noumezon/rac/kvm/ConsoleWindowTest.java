package net.noumezon.rac.kvm;

import java.awt.AWTError;
import java.awt.Component;
import java.awt.Container;
import java.awt.Frame;
import java.awt.HeadlessException;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javax.swing.AbstractAction;
import javax.swing.AbstractButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JToolBar;
import javax.swing.SwingUtilities;
import net.noumezon.rac.Check;

final class ConsoleWindowTest {
    private static String built;

    private ConsoleWindowTest() {}

    static void testTheWindowIsBuiltHiddenUntilTheEngineShowsIt() throws Exception {
        String out = built();
        Check.isTrue(out.contains("title: card.example \u2014 Console\n"), out);
        Check.isTrue(out.contains("menus: Console View Keyboard Server Session\n"), out);
        Check.isTrue(out.contains("visible: false\n"), out);
        Check.isTrue(out.contains("labels: Connecting\u2026|CD/DVD: ubuntu-26.04.1-live-ser\u2026.iso \u00B7 4.2 MB/s"
                + "|1024 \u00D7 768\n"), out);
        Check.isTrue(!out.contains("Exception") && !out.contains("Error"), out);
    }

    static void testTheStatusBarShowsWhatTheMediaWindowServes() throws Exception {
        String out = built();
        Check.isTrue(out.contains("media panel: (CD/DVD: ubuntu-26.04.1-live-server-amd64.iso, 1.2 GB read, reading"
                + " 4.2 MB/s), (Floppy/USB: empty), -, Show Virtual Media Window\n"), out);
        Check.isTrue(out.contains("media light: " + Integer.toHexString(MediaIndicator.READING.getRGB())
                + ", flickering\n"), out);
    }

    static void testTheMediaIndicatorSaysWhatItKnows() {
        ServerControl.MappedImage iso = new ServerControl.MappedImage(ServerControl.Drive.CD, "ubuntu.iso", 2500, 0);
        ServerControl.MappedImage floppy = new ServerControl.MappedImage(ServerControl.Drive.FLOPPY, "boot.img", 0,
                1500);
        ServerControl.Media both = new ServerControl.Media(true, true, Arrays.asList(iso, floppy));
        Check.equal("CD/DVD: ubuntu.iso +1 \u00B7 1.5 kB/s", MediaIndicator.text(both, null));
        Check.equal("CD/DVD: ubuntu.iso", MediaIndicator.text(new ServerControl.Media(true, true,
                Collections.singletonList(iso)), null));
        ServerControl.Media none = new ServerControl.Media(true, true,
                Collections.<ServerControl.MappedImage>emptyList());
        Check.equal("Nothing mapped", MediaIndicator.text(none, null));
        ServerControl.Media silent = new ServerControl.Media(true, false, Arrays.asList(iso));
        Check.equal("Virtual media: no status", MediaIndicator.text(silent, null));
        Check.equal("Virtual media", MediaIndicator.text(ServerControl.Media.CLOSED, null));
        Check.equal("Virtual media: no answer", MediaIndicator.text(both, "refused"));

        Check.equal("CD/DVD: ubuntu.iso, 2.5 kB read", MediaIndicator.driveLine(both, null, ServerControl.Drive.CD));
        Check.equal("Floppy/USB: boot.img, 0 B read, reading 1.5 kB/s",
                MediaIndicator.driveLine(both, null, ServerControl.Drive.FLOPPY));
        Check.equal("Floppy/USB: empty", MediaIndicator.driveLine(none, null, ServerControl.Drive.FLOPPY));
        Check.equal("CD/DVD: empty", MediaIndicator.driveLine(ServerControl.Media.CLOSED, null,
                ServerControl.Drive.CD));
        Check.equal("CD/DVD: not known", MediaIndicator.driveLine(silent, null, ServerControl.Drive.CD));
        Check.equal("CD/DVD: not known", MediaIndicator.driveLine(both, "refused", ServerControl.Drive.CD));
    }

    static void testEachReleaseIsAnnouncedOnce() {
        MediaIndicator indicator = new MediaIndicator(() -> { });
        List<ServerControl.MappedImage> none = Collections.emptyList();
        ServerControl.MappedImage iso = new ServerControl.MappedImage(ServerControl.Drive.CD, "ubuntu.iso", 2048, 0);
        ServerControl.MappedImage boot = new ServerControl.MappedImage(ServerControl.Drive.FLOPPY, "boot.img", 512, 0);
        ServerControl.Media first = new ServerControl.Media(true, true, none, iso, 1);
        Check.equal(iso, indicator.setStatus(first, null));
        Check.equal(null, indicator.setStatus(first, null));
        Check.equal(null, indicator.setStatus(null, "connection refused"));
        Check.equal(null, indicator.setStatus(first, null));
        Check.equal(boot, indicator.setStatus(new ServerControl.Media(true, true, none, boot, 2), null));
        Check.equal(null, indicator.setStatus(ServerControl.Media.CLOSED, null));
        Check.equal(iso, indicator.setStatus(first, null));
        Check.equal("The card released ubuntu.iso from the CD/DVD drive; the server may have ejected it.",
                MediaIndicator.releasedText(iso));
        Check.equal("CD/DVD: empty; the card released ubuntu.iso",
                MediaIndicator.driveLine(first, null, ServerControl.Drive.CD));
        Check.equal("Floppy/USB: empty", MediaIndicator.driveLine(first, null, ServerControl.Drive.FLOPPY));
    }

    static void testSizesReadLikeTheFinders() {
        long[] bytes = {0, 999, 1000, 12345, 99949, 99960, 150000, 999999, 4200000, 1234567890L, Long.MAX_VALUE};
        String[] shown = {"0 B", "999 B", "1.0 kB", "12.3 kB", "99.9 kB", "100 kB", "150 kB", "1.0 MB", "4.2 MB",
            "1.2 GB", "9223 PB"};
        for (int i = 0; i < bytes.length; i++) {
            Check.equal(shown[i], MediaIndicator.size(bytes[i]));
        }
        Check.equal("ubuntu-26.04.1-live-ser\u2026.iso", MediaIndicator.shorten("ubuntu-26.04.1-live-server-amd64.iso",
                28));
        Check.equal("short.iso", MediaIndicator.shorten("short.iso", 28));
        Check.equal("abcdefghij\u2026", MediaIndicator.shorten("abcdefghijklmnopqrstu.verylongext", 11));
    }

    static void testTheWindowStartsAsTheUserLeftIt() throws Exception {
        String out = built();
        Check.isTrue(out.contains("toolbar: Send Keys \u25BE, Paste, Copy Text, Screenshot \u25BE,"
                + " Fit, 100%*, 200%, Smooth, Full Screen, Refresh\n"), out);
        Check.isTrue(out.contains("toolbar shown: false\n"), out);
        boolean macOsFullScreen = out.contains("native full screen: true\n");
        Check.isTrue(macOsFullScreen || out.contains("native full screen: false\n"), out);
        Check.isTrue(out.contains("view: Fit to Window, Actual Size*, Double Size, Smooth Scaling, -, Show Toolbar"
                + (macOsFullScreen ? "" : ", Full Screen") + "\n"), out);
    }

    static void testTheServerMenuGoesThroughTheLauncher() throws Exception {
        String out = built();
        Check.isTrue(out.contains("server: (The server is on), -, (Power On\u2026), Power Off\u2026,"
                + " Power Cycle\u2026, Reset\u2026, -, Open Virtual Media\u2026\n"), out);
        Check.isTrue(out.contains("server calls: [media, media, power OFF, state]\n"), out);
    }

    static void testTheServerMenuOffersWhatTheCardsPageOffers() {
        ServerControl.State on = new ServerControl.State(Boolean.TRUE, true, false);
        ServerControl.State off = new ServerControl.State(Boolean.FALSE, true, false);
        for (ServerControl.Power power : ServerControl.Power.values()) {
            boolean turnOn = power == ServerControl.Power.ON;
            Check.isTrue(on.offers(power) != turnOn, "on: " + power);
            Check.isTrue(off.offers(power) == turnOn, "off: " + power);
            Check.isTrue(!new ServerControl.State(null, true, true).offers(power), "unknown: " + power);
            Check.isTrue(!new ServerControl.State(Boolean.TRUE, false, true).offers(power), "no right: " + power);
        }
        Check.equal("The server is off", ConsoleWindow.serverStateText(off, null));
        Check.equal("The server is on; this card user has no power control",
                ConsoleWindow.serverStateText(new ServerControl.State(Boolean.TRUE, false, true), null));
        Check.equal("The card does not say whether the server is on",
                ConsoleWindow.serverStateText(new ServerControl.State(null, true, true), null));
        Check.equal("No answer about the server: connection refused",
                ConsoleWindow.serverStateText(null, "connection refused"));
    }

    /** A launcher whose server is on, that grants everything, and writes down what it is asked. */
    static final class FakeServer implements ServerControl {
        final List<String> calls = Collections.synchronizedList(new ArrayList<String>());

        @Override
        public State state() {
            calls.add("state");
            return new State(Boolean.TRUE, true, true);
        }

        @Override
        public boolean setPower(Power power) {
            calls.add("power " + power);
            return true;
        }

        @Override
        public void openMedia() {
            calls.add("media");
        }

        /** The server is reading an ISO; not written down, since the console asks twice a second. */
        @Override
        public Media mediaStatus() {
            return new Media(true, true, Collections.singletonList(new MappedImage(Drive.CD,
                    "ubuntu-26.04.1-live-server-amd64.iso", 1234567890L, 4200000L)));
        }
    }

    static void testCtrlAltDelIsLabelledAsAskingFirst() throws Exception {
        String out = built();
        Check.isTrue(out.contains("send first: Ctrl+Alt+Del\u2026\n"), out);
    }

    static void testItsMenusChangeTheViewAndEndTheSession() throws Exception {
        String out = built();
        Check.isTrue(out.contains("after: zoom 2.0, smooth true\n"), out);
        Check.isTrue(out.contains("toolbar: Send Keys \u25BE, Paste, Copy Text, Screenshot \u25BE,"
                + " Fit, 100%, 200%*, Smooth*, Full Screen, Refresh\n"), out);
        Check.isTrue(out.contains("calls: [session options, close]\n"), out);
    }

    static void testScreenshotsAreNamedLikeTheMacsOwn() {
        Date when = new GregorianCalendar(2026, Calendar.NOVEMBER, 29, 3, 15, 22).getTime();
        Check.equal("Console 192.0.2.10 2026-11-29 at 03.15.22.png",
                ConsoleWindow.screenshotName("192.0.2.10", when));
        Check.equal("Console rac-lab-1 2026-11-29 at 03.15.22.png", ConsoleWindow.screenshotName("rac/lab:1", when));
        Check.equal("Console 2026-11-29 at 03.15.22.png", ConsoleWindow.screenshotName("", when));
    }

    static void testSavedBoundsReadBackOnlyWhenUsable() {
        Rectangle bounds = new Rectangle(-1200, 40, 1100, 860);
        Check.equal("-1200,40,1100,860", ConsoleWindow.formatBounds(bounds));
        Check.equal(bounds, ConsoleWindow.parseBounds(ConsoleWindow.formatBounds(bounds)));
        Check.equal(new Rectangle(1, 2, 300, 200), ConsoleWindow.parseBounds(" 1, 2, 300, 200 "));
        for (String bad : new String[] {null, "", "1,2,300", "1,2,300,200,5", "a,b,c,d", "0,0,99,500", "0,0,500,99"}) {
            Check.equal(null, ConsoleWindow.parseBounds(bad));
        }
    }

    /**
     * Builds a console window around a fake engine and saved settings, prints
     * what it shows, uses its menus as a user would, and never shows it.
     */
    public static final class Build {
        private Build() {}

        public static void main(String[] args) throws Exception {
            try {
                Toolkit.getDefaultToolkit().getScreenSize();
            } catch (HeadlessException | AWTError e) {
                System.out.println("no display: " + e);
                System.exit(0);
            }
            final FakeEngine engine = new FakeEngine();
            engine.actions.add(new AbstractAction("Session Options\u2026") {
                @Override
                public void actionPerformed(ActionEvent e) {
                    engine.calls.add("session options");
                }
            });
            final MemoryPreferences preferences = new MemoryPreferences();
            preferences.putDouble("zoom", 1);
            preferences.putBoolean("toolbar", false);
            final FakeServer server = new FakeServer();
            SwingUtilities.invokeAndWait(() -> {
                System.out.println("native full screen: "
                        + (NativeWindowing.nativeFullScreen(new JFrame(), on -> { }) != null));
                new ConsoleWindow(engine, "card.example", preferences, server);
            });
            engine.firstFrame(1024, 768);
            waitUntil(() -> item(consoleFrame(), "Server", "Power Off\u2026").isEnabled());
            waitUntil(() -> mediaIndicator(consoleFrame()).getText().contains("ubuntu"));
            SwingUtilities.invokeAndWait(() -> {
                JFrame frame = consoleFrame();
                describe(frame);
                click(frame, "Server", "Power Off\u2026");
                click(frame, "Server", "Open Virtual Media\u2026");
                JPopupMenu panel = mediaIndicator(frame).panel();
                ((JMenuItem) panel.getComponent(panel.getComponentCount() - 1)).doClick(0);
                click(frame, "View", "Double Size");
                click(frame, "View", "Smooth Scaling");
                click(frame, "Session", "Session Options\u2026");
                click(frame, "Console", "Close Console");
                System.out.println("after: zoom " + preferences.getDouble("zoom", -1) + ", smooth "
                        + preferences.getBoolean("smooth", false));
                System.out.println("toolbar: " + buttons(toolbar(frame)));
                System.out.println("calls: " + engine.calls);
            });
            waitUntil(() -> server.calls.size() >= 4);
            List<String> asked = new ArrayList<String>(server.calls);
            Collections.sort(asked);
            System.out.println("server calls: " + asked);
            System.exit(0);
        }

        /** Checks {@code condition} on the event thread until it holds, for at most ten seconds. */
        private static void waitUntil(BooleanSupplier condition) throws Exception {
            final boolean[] met = new boolean[1];
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (!met[0]) {
                if (System.nanoTime() > deadline) {
                    throw new AssertionError("timed out");
                }
                Thread.sleep(20);
                SwingUtilities.invokeAndWait(() -> met[0] = condition.getAsBoolean());
            }
        }

        private static JFrame consoleFrame() {
            for (Frame frame : Frame.getFrames()) {
                if (frame instanceof JFrame && ((JFrame) frame).getJMenuBar() != null) {
                    return (JFrame) frame;
                }
            }
            throw new AssertionError("no console window");
        }

        private static void describe(JFrame frame) {
            System.out.println("title: " + frame.getTitle());
            JMenuBar bar = frame.getJMenuBar();
            StringBuilder menus = new StringBuilder("menus:");
            for (int i = 0; i < bar.getMenuCount(); i++) {
                menus.append(' ').append(bar.getMenu(i).getText());
            }
            System.out.println(menus);
            System.out.println("visible: " + frame.isVisible());
            List<String> labels = new ArrayList<String>();
            collectLabels(frame.getContentPane(), labels);
            System.out.println("labels: " + String.join("|", labels));
            JToolBar toolbar = toolbar(frame);
            System.out.println("toolbar: " + buttons(toolbar));
            System.out.println("toolbar shown: " + toolbar.isVisible());
            List<String> items = new ArrayList<String>();
            for (Component c : menu(frame, "View").getMenuComponents()) {
                items.add(c instanceof JPopupMenu.Separator ? "-" : marked((AbstractButton) c));
            }
            System.out.println("view: " + String.join(", ", items));
            for (Component c : menu(frame, "Keyboard").getMenuComponents()) {
                if (c instanceof JMenu && "Send".equals(((JMenu) c).getText())) {
                    System.out.println("send first: " + ((JMenu) c).getItem(0).getText());
                }
            }
            List<String> server = new ArrayList<String>();
            for (Component c : menu(frame, "Server").getMenuComponents()) {
                JMenuItem item = c instanceof JMenuItem ? (JMenuItem) c : null;
                server.add(item == null ? "-" : item.isEnabled() ? item.getText() : "(" + item.getText() + ")");
            }
            System.out.println("server: " + String.join(", ", server));
            MediaIndicator indicator = mediaIndicator(frame);
            List<String> panel = new ArrayList<String>();
            for (Component c : indicator.panel().getComponents()) {
                JMenuItem item = c instanceof JMenuItem ? (JMenuItem) c : null;
                panel.add(item == null ? "-" : item.isEnabled() ? item.getText() : "(" + item.getText() + ")");
            }
            System.out.println("media panel: " + String.join(", ", panel));
            System.out.println("media light: " + Integer.toHexString(indicator.lightColor().getRGB())
                    + (indicator.flickering() ? ", flickering" : ""));
        }

        private static MediaIndicator findMediaIndicator(Container container) {
            for (Component c : container.getComponents()) {
                if (c instanceof MediaIndicator) {
                    return (MediaIndicator) c;
                }
                if (c instanceof Container) {
                    MediaIndicator found = findMediaIndicator((Container) c);
                    if (found != null) {
                        return found;
                    }
                }
            }
            return null;
        }

        private static MediaIndicator mediaIndicator(JFrame frame) {
            MediaIndicator found = findMediaIndicator(frame.getContentPane());
            if (found == null) {
                throw new AssertionError("no media indicator");
            }
            return found;
        }

        private static void click(JFrame frame, String menuName, String itemName) {
            item(frame, menuName, itemName).doClick(0);
        }

        private static JMenuItem item(JFrame frame, String menuName, String itemName) {
            for (Component c : menu(frame, menuName).getMenuComponents()) {
                if (c instanceof JMenuItem && itemName.equals(((JMenuItem) c).getText())) {
                    return (JMenuItem) c;
                }
            }
            throw new AssertionError("no " + itemName + " in " + menuName);
        }

        private static JMenu menu(JFrame frame, String name) {
            JMenuBar bar = frame.getJMenuBar();
            for (int i = 0; i < bar.getMenuCount(); i++) {
                if (name.equals(bar.getMenu(i).getText())) {
                    return bar.getMenu(i);
                }
            }
            throw new AssertionError("no " + name + " menu");
        }

        private static JToolBar toolbar(JFrame frame) {
            for (Component c : frame.getContentPane().getComponents()) {
                if (c instanceof JToolBar) {
                    return (JToolBar) c;
                }
            }
            throw new AssertionError("no toolbar");
        }

        /** Each button's text, starred when it is on. */
        private static String buttons(JToolBar toolbar) {
            List<String> texts = new ArrayList<String>();
            for (Component c : toolbar.getComponents()) {
                if (c instanceof AbstractButton) {
                    texts.add(marked((AbstractButton) c));
                }
            }
            return String.join(", ", texts);
        }

        private static String marked(AbstractButton button) {
            return button.getText() + (button.isSelected() ? "*" : "");
        }

        private static void collectLabels(Container container, List<String> labels) {
            for (Component c : container.getComponents()) {
                if (c instanceof JLabel) {
                    String text = ((JLabel) c).getText();
                    if (!text.trim().isEmpty()) {
                        labels.add(text);
                    }
                } else if (c instanceof Container) {
                    collectLabels((Container) c, labels);
                }
            }
        }
    }

    /** Built once, in a child JVM, since the tests run headless. */
    private static String built() throws Exception {
        if (built == null) {
            built = child(Build.class);
        }
        return built;
    }

    private static String child(Class<?> main) throws Exception {
        List<String> command = new ArrayList<String>(Arrays.asList(
                new File(System.getProperty("java.home"), "bin/java").getPath(), "-Dapple.awt.UIElement=true",
                "-Djava.io.tmpdir=" + System.getProperty("java.io.tmpdir"),
                "-cp", System.getProperty("java.class.path"), main.getName()));
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        StringBuilder out = new StringBuilder();
        BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), "UTF-8"));
        for (String line; (line = reader.readLine()) != null; ) {
            out.append(line).append('\n');
        }
        if (!process.waitFor(60, TimeUnit.SECONDS)) {
            process.destroy();
        }
        if (out.indexOf("no display") >= 0) {
            Check.skip("AWT cannot start here: " + out);
        }
        return out.toString();
    }
}
