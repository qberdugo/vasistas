package net.noumezon.rac.kvm;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.InputMap;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.text.DefaultEditorKit;

/** Shows the text read from the remote screen, already copied to the clipboard, for picking out parts. */
final class ScreenTextWindow {
    private static ScreenTextWindow current;

    private final Window owner;
    /** The modern console's copy of the screen; null to read HP's video panel in {@link #owner}. */
    private final RemoteScreen screen;
    private final JDialog dialog;
    private final JTextArea text = new JTextArea(25, 90);
    private final JLabel status = new JLabel(" ");
    private boolean reading;

    ScreenTextWindow(Window owner, RemoteScreen screen) {
        this.owner = owner;
        this.screen = screen;
        dialog = new JDialog(owner, "Remote screen text");
        text.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        bindShortcuts(text.getInputMap());

        JButton again = new JButton("Read again");
        again.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                read();
            }
        });
        JButton copyAll = new JButton("Copy all");
        copyAll.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                copy(text.getText());
                status.setText("Copied all the text.");
            }
        });
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(again);
        buttons.add(copyAll);
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 4));
        bottom.add(status, BorderLayout.CENTER);
        bottom.add(buttons, BorderLayout.EAST);
        dialog.getContentPane().add(new JScrollPane(text), BorderLayout.CENTER);
        dialog.getContentPane().add(bottom, BorderLayout.SOUTH);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
    }

    /** Reads the screen of the viewer window containing {@code component}. Call on the event thread. */
    static void show(Component component) {
        show(component, null);
    }

    /** Reads {@code screen}, or with null the screen of HP's window containing {@code component}. */
    static void show(Component component, RemoteScreen screen) {
        Window owner = component instanceof Window ? (Window) component : SwingUtilities.getWindowAncestor(component);
        if (current == null || current.owner != owner || current.screen != screen) {
            current = new ScreenTextWindow(owner, screen);
        }
        current.dialog.setVisible(true);
        current.dialog.toFront();
        current.read();
    }

    private void read() {
        if (reading) {
            return;
        }
        final BufferedImage image = screen != null ? screen.snapshot() : VendorKvm.screenImage(owner);
        if (image == null) {
            status.setText("There is no remote screen image yet.");
            return;
        }
        reading = true;
        status.setText("Reading the screen\u2026");
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                return ScreenText.recognize(image);
            }

            @Override
            protected void done() {
                reading = false;
                try {
                    String result = get();
                    if (!result.trim().isEmpty()) {
                        copy(result);
                    }
                    display(result);
                } catch (ExecutionException e) {
                    status.setText("Could not read the screen: " + e.getCause().getMessage());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }

    /** Shows text read from the screen, which is on the clipboard unless empty. Call on the event thread. */
    void display(String result) {
        text.setText(result);
        text.setCaretPosition(0);
        if (result.trim().isEmpty()) {
            status.setText("No text found on the screen.");
        } else {
            status.setText("Copied to the clipboard. Check it: recognition can mistake similar"
                    + " characters. Select a part and press " + (Settings.MAC ? "\u2318" : "Ctrl+") + "C to copy only that.");
        }
    }

    private static void copy(String s) {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(s), null);
    }

    /** The viewer may use a look and feel without the platform's copy shortcuts. */
    private static void bindShortcuts(InputMap map) {
        int mask = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        map.put(KeyStroke.getKeyStroke(KeyEvent.VK_C, mask), DefaultEditorKit.copyAction);
        map.put(KeyStroke.getKeyStroke(KeyEvent.VK_X, mask), DefaultEditorKit.cutAction);
        map.put(KeyStroke.getKeyStroke(KeyEvent.VK_V, mask), DefaultEditorKit.pasteAction);
        map.put(KeyStroke.getKeyStroke(KeyEvent.VK_A, mask), DefaultEditorKit.selectAllAction);
    }
}
