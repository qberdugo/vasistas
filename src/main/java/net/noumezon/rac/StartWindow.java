package net.noumezon.rac;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.prefs.Preferences;
import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

/**
 * The window of the app started without a command, as a double-clicked app
 * is: which card, and which of its viewers to open.
 */
final class StartWindow {
    static final String OPEN_CONSOLE = "Open Console";
    static final String OPEN_MEDIA = "Open Virtual Media";
    static final String QUIT = "Quit";
    /** Lines of the last attempt the window shows. */
    static final int LINES_SHOWN = 12;
    static final String TITLE = "Vasistas";

    private static final String INTRO = "<html><b>Open a MicroServer Remote Access Card</b><br>"
            + "<span style='font-size:smaller'>The remote console or the virtual media window of an HP ProLiant"
            + " MicroServer Gen7.<br>The app signs in, opens the window, and signs out when it closes.</span></html>";
    private static final String PREFERENCES = "net/noumezon/rac/app";
    private static final String HOST = "host";
    private static final String MODERN = "modern console";

    private StartWindow() {}

    /** The command to run, or null to quit. {@code problem}: what went wrong last time, or null. */
    static String[] ask(final String problem) {
        final String[][] result = new String[1][];
        Runnable show = new Runnable() {
            @Override
            public void run() {
                result[0] = show(problem);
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

    /** The command for a choice in the window: {@code choice} is one of its buttons. */
    static String[] command(String choice, String host, boolean modernConsole) {
        if (OPEN_CONSOLE.equals(choice)) {
            return new String[] {Viewer.KVM.command, "--host", host, "--console", modernConsole ? "modern" : "classic"};
        }
        if (OPEN_MEDIA.equals(choice)) {
            return new String[] {Viewer.VMEDIA.command, "--host", host};
        }
        return null;
    }

    private static String[] show(String problem) {
        Preferences preferences = Preferences.userRoot().node(PREFERENCES);
        Form form = new Form(preferences.get(HOST, ""), preferences.getBoolean(MODERN, false), problem);
        while (true) {
            JOptionPane pane = form.pane();
            JDialog dialog = pane.createDialog(null, TITLE);
            AppIcon.showInDock(AppIcon.Badge.CONSOLE);
            Foreground.request();
            dialog.setVisible(true);
            dialog.dispose();
            Object choice = pane.getValue();
            String address = form.host.getText().trim();
            if (!OPEN_CONSOLE.equals(choice) && !OPEN_MEDIA.equals(choice)) {
                return null;
            }
            if (address.isEmpty()) {
                form.askForAddress();
                continue;
            }
            preferences.put(HOST, address);
            preferences.putBoolean(MODERN, form.modern.isSelected());
            return command((String) choice, address, form.modern.isSelected());
        }
    }

    /** What the window shows; {@link #pane} puts it in a pane with the window's buttons, not yet shown. */
    static final class Form {
        final JTextField host;
        final JCheckBox modern;
        private final JLabel intro = new JLabel(INTRO);
        private final JPanel panel = new JPanel(new BorderLayout(0, 10));

        Form(String address, boolean modernConsole, String problem) {
            host = new JTextField(address, 22);
            host.setToolTipText("The card's IP address or name, as in your browser; https://HOST:PORT and"
                    + " http://HOST work too");
            modern = new JCheckBox("Use this app's console window (preview)", modernConsole);
            modern.setToolTipText("A window this app draws around HP's console session, with a Server menu for"
                    + " power and virtual media; otherwise HP's own window");
            JPanel fields = new JPanel(new GridBagLayout());
            GridBagConstraints c = new GridBagConstraints();
            c.insets = new Insets(4, 0, 4, 8);
            c.anchor = GridBagConstraints.LINE_END;
            fields.add(new JLabel("Card address"), c);
            c.gridx = 1;
            c.anchor = GridBagConstraints.LINE_START;
            c.insets = new Insets(4, 0, 4, 0);
            fields.add(host, c);
            c.gridy = 1;
            fields.add(modern, c);

            intro.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));
            panel.add(intro, BorderLayout.NORTH);
            panel.add(fields, BorderLayout.CENTER);
            if (problem != null) {
                JTextArea text = new JTextArea(problem, Math.min(LINES_SHOWN, problem.split("\n", -1).length), 48);
                text.setEditable(false);
                text.setLineWrap(true);
                text.setWrapStyleWord(true);
                text.setForeground(new Color(0xB00020));
                JScrollPane scroller = new JScrollPane(text);
                scroller.setBorder(BorderFactory.createTitledBorder("Last time"));
                panel.add(scroller, BorderLayout.SOUTH);
            }
        }

        JOptionPane pane() {
            JOptionPane pane = new JOptionPane(panel, JOptionPane.PLAIN_MESSAGE, JOptionPane.DEFAULT_OPTION, null,
                    new Object[] {OPEN_CONSOLE, OPEN_MEDIA, QUIT}, OPEN_CONSOLE) {
                private static final long serialVersionUID = 1L;

                @Override
                public void selectInitialValue() {
                    host.requestFocusInWindow();
                }
            };
            return pane;
        }

        void askForAddress() {
            intro.setText("<html><b>Type the card's address first</b><br><span style='font-size:smaller'>"
                    + "For example 192.0.2.10, as in the address bar of the card's web page.</span></html>");
        }
    }

    /**
     * Keeps the last lines written to standard error, and still writes them
     * there, so the window can show a double-clicked app's messages.
     */
    static final class Transcript extends OutputStream {
        private static final int KEPT = 200;
        private static final int LONGEST = 2000;

        private final OutputStream through;
        private final ByteArrayOutputStream line = new ByteArrayOutputStream();
        private final LinkedList<String> lines = new LinkedList<String>();

        Transcript(OutputStream through) {
            this.through = through;
        }

        /** Makes standard error go through a new transcript. */
        static Transcript install() {
            Transcript transcript = new Transcript(System.err);
            System.setErr(new PrintStream(transcript, true, StandardCharsets.UTF_8));
            return transcript;
        }

        @Override
        public synchronized void write(int b) {
            try {
                through.write(b);
            } catch (IOException e) {
                // The transcript keeps the line anyway.
            }
            if (b == '\n') {
                lines.add(new String(line.toByteArray(), StandardCharsets.UTF_8));
                line.reset();
                if (lines.size() > KEPT) {
                    lines.removeFirst();
                }
            } else if (line.size() < LONGEST) {
                line.write(b);
            }
        }

        @Override
        public synchronized void flush() throws IOException {
            through.flush();
        }

        synchronized void clear() {
            lines.clear();
            line.reset();
        }

        /** The last {@code count} lines, oldest first. */
        synchronized List<String> last(int count) {
            List<String> all = new ArrayList<String>(lines);
            return all.subList(Math.max(0, all.size() - count), all.size());
        }
    }
}
