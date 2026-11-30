package net.noumezon.rac.kvm;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Frame;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;
import java.io.File;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import net.noumezon.rac.DocScreenshots;

/**
 * The console window for the README: connected to a demo screen, an Ubuntu
 * installer booting from the ISO a fake launcher serves, then a login on it
 * that Copy Text reads, with this system's text recognition. See
 * DocScreenshots.
 */
public final class DocConsoleScreenshots {
    private static final int WIDTH = 1024;
    private static final int HEIGHT = 768;
    private static final Color GREY = new Color(0xAAAAAA);
    private static final Color GREEN = new Color(0x00AA00);
    /** Boot lines; "+" marks systemd's green OK. */
    private static final String[] BOOT = {
        "+Mounted cdrom.mount - /cdrom.",
        "+Finished casper-md5check.service - casper-md5check Verify Live ISO checksums.",
        "+Started systemd-journald.service - Journal Service.",
        "+Finished systemd-udev-trigger.service - Coldplug All udev Devices.",
        "+Reached target local-fs.target - Local File Systems.",
        "+Started systemd-networkd.service - Network Configuration.",
        "+Started systemd-resolved.service - Network Name Resolution.",
        "+Reached target network.target - Network.",
        "+Reached target network-online.target - Network is Online.",
        "+Started cron.service - Regular background program processing daemon.",
        "+Started ssh.service - OpenBSD Secure Shell server.",
        " Starting snapd.seeded.service - Wait until snapd is fully seeded...",
        "+Finished snapd.seeded.service - Wait until snapd is fully seeded.",
        "+Started subiquity-server.service - Subiquity, the installer for Ubuntu Server.",
        "+Started getty@tty1.service - Getty on tty1.",
        "+Reached target getty.target - Login Prompts.",
        "+Reached target multi-user.target - Multi-User System.",
        "",
        "",
        "Ubuntu 26.04.1 LTS ubuntu-server tty1",
        "",
        "ubuntu-server login: _",
    };
    /** A login, with the system information Ubuntu shows, and a command. */
    private static final String[] LOGIN = {
        "Ubuntu 26.04.1 LTS server tty1",
        "",
        "server login: root",
        "Password:",
        "",
        " System information as of Sun Nov 29 09:41:07 UTC 2026",
        "",
        "  System load:           0.08",
        "  Usage of /:            12.4% of 38.12GB",
        "  Memory usage:          6%",
        "  Swap usage:            0%",
        "  Temperature:           36.0 C",
        "  Processes:             142",
        "  Users logged in:       0",
        "  IPv4 address for br0:  192.0.2.20",
        "  IPv6 address for br0:  2001:db8::20",
        "",
        "root@server:~# uptime",
        " 09:41:12 up 2 days,  4:12,  1 user,  load average: 0.08, 0.12, 0.10",
        "root@server:~# _",
    };

    private DocConsoleScreenshots() {}

    public static void render(final File dir) throws Exception {
        final FakeEngine engine = new FakeEngine();
        engine.status = ConsoleStatus.CONNECTING.connected();
        final MemoryPreferences preferences = new MemoryPreferences();
        preferences.putDouble("zoom", 1);
        preferences.putBoolean("toolbar", true);
        final ConsoleWindowTest.FakeServer server = new ConsoleWindowTest.FakeServer();
        SwingUtilities.invokeAndWait(() -> new ConsoleWindow(engine, "rac.example", preferences, server));
        feed(engine.screen, demoScreen());
        waitUntil(() -> mediaIndicator(consoleFrame().getContentPane()).getText().contains("ubuntu")
                && hasLabel(consoleFrame().getContentPane(), "encrypted"));
        SwingUtilities.invokeAndWait(() -> {
            try {
                JFrame frame = consoleFrame();
                frame.pack();
                Container content = frame.getContentPane();
                BufferedImage window = DocScreenshots.paint(content);
                DocScreenshots.write(DocScreenshots.window(frame.getTitle(), window), new File(dir, "console.png"));
                DocScreenshots.write(withMediaPanel(content, window), new File(dir, "media-panel.png"));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        feed(engine.screen, loginScreen());
        final String read = ScreenText.recognize(engine.screen.snapshot());
        SwingUtilities.invokeAndWait(() -> {
            try {
                DocScreenshots.write(withScreenText(consoleFrame(), engine.screen, read),
                        new File(dir, "copy-text.png"));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    /** The whole window, with Copy Text's window over its right part, as after reading {@code screen}. */
    private static BufferedImage withScreenText(JFrame frame, RemoteScreen screen, String read) {
        new ScreenTextWindow(frame, screen).display(read);
        JDialog reader = null;
        for (Window owned : frame.getOwnedWindows()) {
            if (owned instanceof JDialog && "Remote screen text".equals(((JDialog) owned).getTitle())) {
                reader = (JDialog) owned;
            }
        }
        reader.validate();
        int scale = DocScreenshots.SCALE;
        BufferedImage image = DocScreenshots.window(frame.getTitle(), DocScreenshots.paint(frame.getContentPane()));
        BufferedImage text = DocScreenshots.window(reader.getTitle(), DocScreenshots.paint(reader.getContentPane()));
        Graphics2D g = image.createGraphics();
        g.drawImage(text, image.getWidth() - text.getWidth() - 56 * scale, 168 * scale, null);
        g.dispose();
        reader.dispose();
        return image;
    }

    /** The bottom right of the window, with the media panel open above its indicator. */
    private static BufferedImage withMediaPanel(Container content, BufferedImage window) {
        int scale = DocScreenshots.SCALE;
        MediaIndicator indicator = mediaIndicator(content);
        JPopupMenu panel = indicator.panel();
        Dimension size = panel.getPreferredSize();
        panel.setSize(size);
        panel.doLayout();
        Point at = SwingUtilities.convertPoint(indicator, 0, -size.height, content);
        at.x = Math.min(at.x, content.getWidth() - size.width - 8);
        int left = Math.max(0, at.x - 40);
        int top = Math.max(0, at.y - 30);
        BufferedImage image = new BufferedImage(window.getWidth() - left * scale, window.getHeight() - top * scale,
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.drawImage(window, -left * scale, -top * scale, null);
        g.drawImage(DocScreenshots.paint(panel), (at.x - left) * scale, (at.y - top) * scale, null);
        g.dispose();
        return image;
    }

    private static BufferedImage demoScreen() {
        BufferedImage screen = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = blankConsole(screen);
        int cell = g.getFontMetrics().charWidth('M');
        int y = 14;
        for (String line : BOOT) {
            if (line.startsWith("+")) {
                g.setColor(GREY);
                g.drawString("[      ] " + line.substring(1), 0, y);
                g.setColor(GREEN);
                g.drawString("OK", cell * 3, y);
            } else {
                g.setColor(GREY);
                g.drawString(line.startsWith(" ") ? "        " + line : line, 0, y);
            }
            y += 16;
        }
        g.dispose();
        return screen;
    }

    private static BufferedImage loginScreen() {
        BufferedImage screen = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = blankConsole(screen);
        g.setColor(GREY);
        int y = 14;
        for (String line : LOGIN) {
            g.drawString(line, 0, y);
            y += 16;
        }
        g.dispose();
        return screen;
    }

    /** Black, with the console's font set. */
    private static Graphics2D blankConsole(BufferedImage screen) {
        Graphics2D g = screen.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, WIDTH, HEIGHT);
        g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 14));
        return g;
    }

    /** Makes {@code image} the remote screen, as a decoder's first full frame does. */
    private static void feed(RemoteScreen screen, BufferedImage image) throws Exception {
        int[] pixels = image.getRGB(0, 0, WIDTH, HEIGHT, null, 0, WIDTH);
        FrameSource.feed(screen);
        try {
            new FrameSource(WIDTH, HEIGHT, ColorModel.getRGBdefault(), pixels, 0, WIDTH)
                    .newPixels(0, 0, WIDTH, HEIGHT, true);
        } finally {
            FrameSource.feed(null);
        }
    }

    private static void waitUntil(BooleanSupplier condition) throws Exception {
        final boolean[] met = new boolean[1];
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!met[0]) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("timed out");
            }
            Thread.sleep(50);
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

    private static MediaIndicator mediaIndicator(Container container) {
        for (Component c : container.getComponents()) {
            if (c instanceof MediaIndicator) {
                return (MediaIndicator) c;
            }
            if (c instanceof Container) {
                MediaIndicator found = mediaIndicator((Container) c);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** Whether a label says {@code word}, in any case. */
    private static boolean hasLabel(Container container, String word) {
        for (Component c : container.getComponents()) {
            if (c instanceof JLabel && ((JLabel) c).getText().toLowerCase(Locale.ROOT).contains(word)) {
                return true;
            }
            if (c instanceof Container && hasLabel((Container) c, word)) {
                return true;
            }
        }
        return false;
    }
}
