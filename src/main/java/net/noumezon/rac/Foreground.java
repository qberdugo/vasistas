package net.noumezon.rac;

import java.awt.Desktop;
import java.util.Locale;

/** Started from a terminal or another app, a window would open behind the active app on macOS. */
public final class Foreground {
    private Foreground() {}

    public static void request() {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac")) {
            return;
        }
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_REQUEST_FOREGROUND)) {
            Desktop.getDesktop().requestForeground(true);
        }
    }
}
