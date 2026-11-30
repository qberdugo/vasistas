package net.noumezon.rac;

import java.awt.AWTEvent;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import javax.swing.JFrame;
import javax.swing.LookAndFeel;
import javax.swing.UIManager;

/**
 * The Mac look, for this app's windows and HP's viewers alike: FlatLaf's
 * macOS theme, light or dark like the system; menus in the screen's menu
 * bar; and full screen from the green button. Java's own look stays when
 * FlatLaf is missing or fails; {@value #LOOK_VARIABLE}=system keeps Java's
 * look and leaves menus and full screen as Java has them.
 */
final class Appearance {
    static final String LOOK_VARIABLE = "RAC_LOOK";
    /** For a child JVM's command line on macOS: AWT reads them once, as it starts. */
    static final List<String> MAC_JVM_OPTIONS = Collections.unmodifiableList(Arrays.asList(
            "-Dapple.laf.useScreenMenuBar=true", "-Dapple.awt.application.appearance=system"));
    /** FlatLaf's own native code, which Java 24 and later warn about, adds nothing this app uses. */
    private static final String FLATLAF_NATIVE = "flatlaf.useNativeLibrary";

    private Appearance() {}

    static boolean isMac() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");
    }

    /** Whether to change Java's look at all. */
    static boolean enabled() {
        return !"system".equalsIgnoreCase(System.getenv(LOOK_VARIABLE));
    }

    /** Sets the look for windows opened afterwards; call before AWT starts so the menu bar moves too. */
    static void install() {
        if (!enabled()) {
            return;
        }
        if (isMac()) {
            for (String option : MAC_JVM_OPTIONS) {
                String[] property = option.substring(2).split("=", 2);
                if (System.getProperty(property[0]) == null) {
                    System.setProperty(property[0], property[1]);
                }
            }
            allowFullScreen();
        }
        if (System.getProperty(FLATLAF_NATIVE) == null) {
            System.setProperty(FLATLAF_NATIVE, "false");
        }
        String theme = "com.formdev.flatlaf." + (isMac() ? "themes.FlatMac" : "Flat") + (darkMode() ? "Dark" : "Light")
                + "Laf";
        try {
            Class<?> look = Class.forName(theme, true, Appearance.class.getClassLoader());
            UIManager.setLookAndFeel((LookAndFeel) look.getDeclaredConstructor().newInstance());
        } catch (Exception | LinkageError e) {
            // Java's own look stays.
        }
    }

    /** Whether macOS is in dark mode; elsewhere, never. */
    static boolean darkMode() {
        if (!isMac()) {
            return false;
        }
        try {
            Process process = new ProcessBuilder("/usr/bin/defaults", "read", "-g", "AppleInterfaceStyle")
                    .redirectErrorStream(true).start();
            InputStream out = process.getInputStream();
            byte[] answer = IO.readAll(out, 64);
            out.close();
            if (!process.waitFor(2, TimeUnit.SECONDS)) {
                process.destroy();
                return false;
            }
            return process.exitValue() == 0 && new String(answer, "UTF-8").trim().equalsIgnoreCase("dark");
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** Gives every frame of this JVM, HP's included, the green button's full screen. */
    private static void allowFullScreen() {
        Toolkit.getDefaultToolkit().addAWTEventListener(event -> {
            Window window = ((WindowEvent) event).getWindow();
            if (event.getID() == WindowEvent.WINDOW_OPENED && window instanceof JFrame) {
                ((JFrame) window).getRootPane().putClientProperty("apple.awt.fullscreenable", true);
            }
        }, AWTEvent.WINDOW_EVENT_MASK);
    }
}
