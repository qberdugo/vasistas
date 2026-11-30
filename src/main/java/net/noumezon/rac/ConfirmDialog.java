package net.noumezon.rac;

import java.awt.Component;
import javax.swing.JDialog;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

/** Asks, in a window, before a change to the card. */
final class ConfirmDialog {
    private ConfirmDialog() {}

    /** Safe to call from any thread. */
    static boolean ask(Component parent, String action, String details) {
        return ask(parent, action, details, null);
    }

    /**
     * With a {@code go} label, the buttons say what they do and Cancel is the
     * default, for changes that cannot be taken back. Safe to call from any thread.
     * The window floats above other apps' windows until answered: asked from
     * the console's window or a terminal, the launcher is in the background,
     * and macOS 14 and later refuse to bring it forward.
     */
    static boolean ask(final Component parent, final String action, final String details, final String go) {
        final boolean[] result = new boolean[1];
        Runnable show = new Runnable() {
            @Override
            public void run() {
                String html = "<html><b>" + escape(action) + "?</b><br><br>"
                        + escape(details).replace("\n", "<br>") + "</html>";
                AppIcon.showInDock(AppIcon.Badge.CONSOLE);
                Foreground.request();
                JOptionPane pane;
                if (go == null) {
                    pane = new JOptionPane(html, JOptionPane.WARNING_MESSAGE, JOptionPane.OK_CANCEL_OPTION);
                } else {
                    Object[] choices = {go, "Cancel"};
                    pane = new JOptionPane(html, JOptionPane.WARNING_MESSAGE, JOptionPane.DEFAULT_OPTION, null,
                            choices, choices[1]);
                }
                JDialog dialog = pane.createDialog(parent, "Vasistas");
                dialog.setAlwaysOnTop(true);
                pane.selectInitialValue();
                dialog.setVisible(true);
                dialog.dispose();
                Object answer = pane.getValue();
                result[0] = go == null ? Integer.valueOf(JOptionPane.OK_OPTION).equals(answer) : go.equals(answer);
            }
        };
        if (SwingUtilities.isEventDispatchThread()) {
            show.run();
        } else {
            try {
                SwingUtilities.invokeAndWait(show);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
        return result[0];
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
