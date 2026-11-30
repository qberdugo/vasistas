package net.noumezon.rac;

import java.awt.AWTEvent;
import java.awt.EventQueue;
import java.awt.Frame;
import java.awt.Toolkit;
import java.awt.event.AWTEventListener;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.UIManager;
import javax.swing.plaf.IconUIResource;
import net.noumezon.rac.kvm.KvmEnhancer;
import net.noumezon.rac.kvm.ModernConsole;

/**
 * Entry point of the child JVM that runs one HP viewer. The JNLP arrives on
 * standard input so its one-time credentials never appear in a command line;
 * the arguments are the vendor jar paths. The system property
 * {@value #PIN_PROPERTY}, when set, is the card's saved key.
 */
public final class ViewerMain {
    static final String PIN_PROPERTY = "rac.pin";
    private static final long MEDIA_REPORT_MILLIS = 500;

    private ViewerMain() {}

    public static void main(String[] args) {
        try {
            start(args);
        } catch (Throwable t) {
            Throwable cause = t instanceof InvocationTargetException && t.getCause() != null ? t.getCause() : t;
            System.err.println("vasistas: the viewer failed to start: " + cause);
            System.exit(1);
        }
    }

    /**
     * HP's viewers speak TLS 1.0 with suites Java now refuses; only this JVM
     * allows the one of theirs that can carry the card's key, with the key
     * checked when {@code pin} is not "". Must run before the first TLS connection.
     */
    static void setUpTls(String pin) {
        ViewerTls.restrict();
        ViewerTls.install(pin, new Log() {
            @Override
            public void line(String message) {
                Log.STDERR.line(message);
                String summary = encryptionSummary(message);
                if (summary != null) {
                    ModernConsole.encrypted(summary, message);
                }
            }
        });
    }

    /** "Encrypted (TLSv1), key checked" for a handshake report of {@link ViewerTls}; null for other lines. */
    static String encryptionSummary(String report) {
        String opening = "Encrypted connection to the card (";
        if (!report.startsWith(opening)) {
            return null;
        }
        int comma = report.indexOf(',', opening.length());
        String protocol = comma < 0 ? "TLS" : report.substring(opening.length(), comma);
        return "Encrypted (" + protocol + "), "
                + (report.contains("presented its saved key") ? "key checked" : "key not checked");
    }

    /** Started from a terminal, the viewer would open behind the browser on macOS. */
    static void bringFirstWindowForward() {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac")) {
            return;
        }
        Toolkit.getDefaultToolkit().addAWTEventListener(new AWTEventListener() {
            private boolean done;

            @Override
            public void eventDispatched(AWTEvent event) {
                if (done || event.getID() != WindowEvent.WINDOW_OPENED) {
                    return;
                }
                done = true;
                Foreground.request();
                ((WindowEvent) event).getWindow().toFront();
            }
        }, AWTEvent.WINDOW_EVENT_MASK);
    }

    /**
     * The vendor dialogs size their title bar from these look-and-feel icons
     * and fail to lay out when one is missing, as InternalFrame.icon is on macOS.
     */
    static void fillMissingFrameIcons() {
        Icon blank = new IconUIResource(new ImageIcon(new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)));
        for (String key : new String[] {"InternalFrame.icon", "InternalFrame.minimizeIcon",
                "InternalFrame.maximizeIcon", "InternalFrame.closeIcon"}) {
            if (UIManager.getIcon(key) == null) {
                UIManager.put(key, blank);
            }
        }
    }

    private static void start(String[] args) throws Exception {
        if (args.length == 0) {
            throw new IllegalArgumentException("usage: ViewerMain VENDOR_JAR... < viewer.jnlp");
        }
        byte[] input = IO.readAll(System.in, Jnlp.MAX_SIZE + ControlLink.KEY_LINE_MAX);
        String linkKey = ControlLink.key(input);
        byte[] xml = ControlLink.launchFile(input);
        Jnlp jnlp = Jnlp.parse(xml);
        Arrays.fill(xml, (byte) 0);
        Arrays.fill(input, (byte) 0);
        Viewer viewer = jnlp.viewer();
        setUpTls(System.getProperty(PIN_PROPERTY, ""));
        List<File> jars = new ArrayList<File>();
        for (String path : args) {
            jars.add(new File(path));
        }
        VendorClassLoader loader = vendorLoader(viewer, jars, ViewerMain.class.getClassLoader(),
                ModernConsole.requested(), System.err);
        Thread.currentThread().setContextClassLoader(loader);
        Appearance.install();
        AppIcon.showInDock(viewer == Viewer.VMEDIA ? AppIcon.Badge.DISC : AppIcon.Badge.CONSOLE);
        fillMissingFrameIcons();
        bringFirstWindowForward();
        if (loader.isModernConsole()) {
            ModernConsole.prepare(jnlp.argument("ip"));
            connectServerControl(System.getProperty(ControlLink.PORT_PROPERTY), linkKey, System.err);
        } else if (viewer == Viewer.KVM) {
            try {
                KvmEnhancer.install();
            } catch (Throwable t) {
                System.err.println("vasistas: keyboard layout and clipboard features are off: " + t);
            }
        }
        if (viewer == Viewer.VMEDIA) {
            reportMedia(System.getProperty(ControlLink.PORT_PROPERTY), linkKey, System.err);
        }
        Method main = Class.forName(viewer.mainClass, true, loader).getMethod("main", String[].class);
        main.invoke(null, (Object) jnlp.arguments.toArray(new String[0]));
    }

    /** Tells the launcher what this virtual media window serves, when the launcher opened it for a console. */
    static void reportMedia(String port, String key, final PrintStream err) {
        if (port == null || key == null) {
            return;
        }
        final ControlLink.Client client;
        try {
            client = ControlLink.connect(Integer.parseInt(port), key);
        } catch (IOException | NumberFormatException e) {
            err.println("vasistas: the console's virtual media status is off: " + e.getMessage());
            return;
        }
        Thread reporter = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    while (true) {
                        if (client.report(MediaActivity.sample(System.nanoTime()))) {
                            bringFramesForward();
                        }
                        Thread.sleep(MEDIA_REPORT_MILLIS);
                    }
                } catch (IOException e) {
                    err.println("vasistas: the console's virtual media status stopped: " + e.getMessage());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    client.close();
                }
            }
        }, "rac-media-report");
        reporter.setDaemon(true);
        reporter.start();
    }

    /** Brings this viewer's windows in front of the other apps', restoring the minimized ones. */
    static void bringFramesForward() {
        EventQueue.invokeLater(new Runnable() {
            @Override
            public void run() {
                Foreground.request();
                for (Frame frame : Frame.getFrames()) {
                    if (!frame.isShowing()) {
                        continue;
                    }
                    if ((frame.getExtendedState() & Frame.ICONIFIED) != 0) {
                        frame.setExtendedState(frame.getExtendedState() & ~Frame.ICONIFIED);
                    }
                    frame.toFront();
                }
            }
        });
    }

    /** Gives the console window its Server menu, through the launcher, when the launcher offered one. */
    static void connectServerControl(String port, String key, PrintStream err) {
        if (port == null || key == null) {
            return;
        }
        try {
            ModernConsole.serverControl(ControlLink.connect(Integer.parseInt(port), key));
        } catch (IOException | NumberFormatException e) {
            err.println("vasistas: the console's Server menu is off: " + e.getMessage());
        }
    }

    /**
     * The loader for HP's classes: the modern console's when it is wanted and
     * its self-check passes, else one for HP's own window, saying why on {@code err}.
     */
    static VendorClassLoader vendorLoader(Viewer viewer, List<File> jars, ClassLoader parent, boolean modern,
            PrintStream err) throws IOException {
        if (viewer == Viewer.KVM && modern) {
            VendorClassLoader candidate = new VendorClassLoader(jars, parent, true);
            String reason = ModernConsole.unavailableReason(jars, candidate);
            if (reason == null) {
                return candidate;
            }
            candidate.close();
            err.println("vasistas: the modern console is not available (" + reason
                    + "); using HP's console window.");
        }
        return new VendorClassLoader(jars, parent);
    }
}
