package net.noumezon.rac.kvm;

import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import javax.swing.Icon;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.Timer;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;

/**
 * The status bar's view of the virtual media window opened from this
 * console: the image it serves, a light that flickers while the server reads
 * it, and the read speed. A click lists the card's drives and what each one
 * holds, above the item that opens HP's media window or brings it forward;
 * mapping stays in HP's window.
 */
final class MediaIndicator extends JLabel {
    static final Color OFF = new Color(0x8E8E93);
    static final Color MAPPED = new Color(0x34C759);
    static final Color READING = new Color(0xFF9F0A);
    private static final int FLICKER_MILLIS = 90;
    private static final long REOPEN_NANOS = 250000000L;
    private static final int NAME_SHOWN = 28;
    private static final String MOUNTING = "Mapped means the card offers the image to the server; whether the"
            + " server's system mounted it, only the server can say.";

    private final Runnable openWindow;
    private final Light light = new Light();
    private final Timer flicker;
    private final JPopupMenu panel = new JPopupMenu();
    private final Map<ServerControl.Drive, JMenuItem> drives =
            new EnumMap<ServerControl.Drive, JMenuItem>(ServerControl.Drive.class);
    private final JMenuItem windowItem = new JMenuItem();
    private ServerControl.Media media = ServerControl.Media.CLOSED;
    private String problem;
    private boolean openAllowed;
    /** The releases already announced, of the media window open now. */
    private int announced;
    private long panelClosedNanos = System.nanoTime() - REOPEN_NANOS;

    /** {@code openWindow} asks the launcher to open the media window, or to bring it forward. */
    MediaIndicator(Runnable openWindow) {
        super(" ");
        this.openWindow = openWindow;
        setIcon(light);
        setIconTextGap(6);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        flicker = new Timer(FLICKER_MILLIS, new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                light.lit = !light.lit;
                repaint();
            }
        });
        for (ServerControl.Drive drive : ServerControl.Drive.values()) {
            JMenuItem item = new JMenuItem();
            item.setEnabled(false);
            item.setToolTipText(MOUNTING);
            drives.put(drive, item);
            panel.add(item);
        }
        panel.addSeparator();
        windowItem.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                openWindow.run();
            }
        });
        panel.add(windowItem);
        panel.addPopupMenuListener(new PopupMenuListener() {
            @Override
            public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
            }

            @Override
            public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {
                panelClosedNanos = System.nanoTime();
            }

            @Override
            public void popupMenuCanceled(PopupMenuEvent e) {
            }
        });
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                // The press that closed the panel reaches the label too: it closes, and does not reopen.
                if (!panel.isVisible() && System.nanoTime() - panelClosedNanos > REOPEN_NANOS) {
                    Dimension size = panel().getPreferredSize();
                    panel.show(MediaIndicator.this, 0, -size.height);
                }
            }
        });
        setStatus(ServerControl.Media.CLOSED, null);
    }

    /**
     * What the launcher said, or why it did not answer ({@code media} is then
     * ignored). Returns the image the card released since the last call, or null.
     */
    ServerControl.MappedImage setStatus(ServerControl.Media media, String problem) {
        this.media = problem == null && media != null ? media : ServerControl.Media.CLOSED;
        this.problem = problem;
        ServerControl.MappedImage released = null;
        if (problem == null && !this.media.windowOpen) {
            announced = 0;
        } else if (this.media.releases > announced) {
            released = this.media.released;
            announced = this.media.releases;
        }
        boolean reading = problem == null && totalRate(this.media) > 0;
        light.color = problem != null || this.media.images.isEmpty() ? OFF : reading ? READING : MAPPED;
        if (reading && !flicker.isRunning()) {
            flicker.start();
        } else if (!reading && flicker.isRunning()) {
            flicker.stop();
        }
        light.lit = light.lit || !reading;
        setText(text(this.media, problem));
        setToolTipText(problem == null ? "Virtual media \u2014 click for the card's drives"
                : "No virtual media status: " + problem);
        repaint();
        if (panel.isVisible()) {
            panel();
            if (!panel.getSize().equals(panel.getPreferredSize())) {
                panel.pack();
            }
        }
        return released;
    }

    /** The notice for an image the card released. */
    static String releasedText(ServerControl.MappedImage image) {
        return "The card released " + image.name + " from the " + image.drive.title
                + " drive; the server may have ejected it.";
    }

    /** Whether this card user may open the media window, as the card said. */
    void setOpenAllowed(boolean allowed) {
        openAllowed = allowed;
        panel();
    }

    boolean windowOpen() {
        return media.windowOpen;
    }

    /** The light's colour for what it shows, whichever way the flicker goes. */
    Color lightColor() {
        return light.color;
    }

    boolean flickering() {
        return flicker.isRunning();
    }

    /** The panel a click shows, brought up to date. */
    JPopupMenu panel() {
        for (Map.Entry<ServerControl.Drive, JMenuItem> drive : drives.entrySet()) {
            drive.getValue().setText(driveLine(media, problem, drive.getKey()));
        }
        windowItem.setText(media.windowOpen ? "Show Virtual Media Window" : "Open Virtual Media\u2026");
        windowItem.setEnabled(media.windowOpen || openAllowed);
        return panel;
    }

    /** The status bar's text: the first image, how many more, and the read speed while the server reads. */
    static String text(ServerControl.Media media, String problem) {
        if (problem != null) {
            return "Virtual media: no answer";
        }
        if (!media.windowOpen) {
            return "Virtual media";
        }
        if (!media.reporting) {
            return "Virtual media: no status";
        }
        if (media.images.isEmpty()) {
            return "Nothing mapped";
        }
        ServerControl.MappedImage first = media.images.get(0);
        StringBuilder text = new StringBuilder(first.drive.title).append(": ").append(shorten(first.name, NAME_SHOWN));
        if (media.images.size() > 1) {
            text.append(" +").append(media.images.size() - 1);
        }
        long rate = totalRate(media);
        if (rate > 0) {
            text.append(" \u00B7 ").append(size(rate)).append("/s");
        }
        return text.toString();
    }

    /** One of the panel's lines: what {@code drive} holds and how much the server read from it. */
    static String driveLine(ServerControl.Media media, String problem, ServerControl.Drive drive) {
        if (problem != null || (media.windowOpen && !media.reporting)) {
            return drive.title + ": not known";
        }
        ServerControl.MappedImage image = media.in(drive);
        if (image == null) {
            return drive.title + ": empty" + (media.released != null && media.released.drive == drive
                    ? "; the card released " + media.released.name : "");
        }
        return drive.title + ": " + image.name + ", " + size(image.bytesRead) + " read"
                + (image.bytesPerSecond > 0 ? ", reading " + size(image.bytesPerSecond) + "/s" : "");
    }

    /** In decimal units, as macOS counts file sizes: "980 B", "12.3 kB", "4.2 MB", "1.2 GB". */
    static String size(long bytes) {
        if (bytes < 1000) {
            return bytes + " B";
        }
        String[] units = {"kB", "MB", "GB", "TB", "PB"};
        double value = bytes / 1000.0;
        int unit = 0;
        while (unit < units.length - 1 && Math.round(value) >= 1000) {
            value /= 1000;
            unit++;
        }
        return String.format(Locale.ROOT, value < 99.95 ? "%.1f %s" : "%.0f %s", value, units[unit]);
    }

    /** At most {@code max} characters, keeping the start and the extension. */
    static String shorten(String name, int max) {
        if (name.length() <= max) {
            return name;
        }
        int dot = name.lastIndexOf('.');
        String tail = dot > 0 && name.length() - dot <= 5 ? name.substring(dot) : "";
        return name.substring(0, max - tail.length() - 1) + "\u2026" + tail;
    }

    private static long totalRate(ServerControl.Media media) {
        long rate = 0;
        for (ServerControl.MappedImage image : media.images) {
            rate += image.bytesPerSecond;
        }
        return rate;
    }

    /** A round light: grey with nothing mapped, green when mapped, flickering amber while the server reads. */
    private static final class Light implements Icon {
        Color color = OFF;
        boolean lit = true;

        @Override
        public int getIconWidth() {
            return 10;
        }

        @Override
        public int getIconHeight() {
            return 10;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(lit ? color : MAPPED);
            g2.fillOval(x + 1, y + 1, 8, 8);
            g2.setColor(new Color(0, 0, 0, 60));
            g2.drawOval(x + 1, y + 1, 8, 8);
            g2.dispose();
        }
    }
}
