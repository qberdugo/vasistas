package net.noumezon.rac.kvm;

import java.awt.AWTEvent;
import java.awt.KeyboardFocusManager;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.AWTEventListener;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowEvent;
import javax.swing.ButtonGroup;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.KeyStroke;

/**
 * Adds keyboard layout translation, paste and screen-text copy to HP's KVM
 * viewer, with a Keyboard menu in its window. Install before the viewer starts.
 */
public final class KvmEnhancer {
    private static final String MENU_ADDED = "vasistas.keyboard-menu";
    private static final String CTRL_ALT_DEL_WARNING = "At a Linux text console, Ctrl+Alt+Del restarts the server."
            + " On a Windows login screen it opens the sign-in prompt.";

    private KvmEnhancer() {}

    public static void install() {
        final Settings settings = new Settings();
        final KvmKeyboard keyboard = new KvmKeyboard(settings);
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(keyboard);
        Toolkit.getDefaultToolkit().addAWTEventListener(new AWTEventListener() {
            @Override
            public void eventDispatched(AWTEvent event) {
                switch (event.getID()) {
                    case WindowEvent.WINDOW_OPENED:
                    case WindowEvent.WINDOW_ACTIVATED:
                        if (event.getSource() instanceof JFrame) {
                            addMenu((JFrame) event.getSource(), keyboard, settings);
                        }
                        break;
                    case WindowEvent.WINDOW_DEACTIVATED:
                        keyboard.releaseAll();
                        break;
                    default:
                        break;
                }
            }
        }, AWTEvent.WINDOW_EVENT_MASK);
        System.err.println("vasistas: typing for a " + settings.layout.name
                + " remote keyboard; change it in the console's Keyboard menu.");
    }

    private static void addMenu(JFrame frame, KvmKeyboard keyboard, Settings settings) {
        JMenuBar bar = frame.getJMenuBar();
        if (bar == null || bar.getClientProperty(MENU_ADDED) != null || VendorKvm.videoView(frame) == null) {
            return;
        }
        bar.putClientProperty(MENU_ADDED, Boolean.TRUE);
        bar.add(menu(frame, keyboard, settings, true));
        bar.revalidate();
        bar.repaint();
    }

    /** The Keyboard menu; {@code translateOption} offers turning translation off, for HP's own key mapping. */
    static JMenu menu(final Window frame, final KvmKeyboard keyboard, Settings settings, boolean translateOption) {
        JMenu menu = new JMenu("Keyboard");

        JMenu layouts = new JMenu("Remote keyboard layout");
        ButtonGroup group = new ButtonGroup();
        for (final RemoteLayout layout : RemoteLayout.all()) {
            JRadioButtonMenuItem item = new JRadioButtonMenuItem(layout.name, layout == settings.layout);
            item.addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    keyboard.setLayout(layout);
                }
            });
            group.add(item);
            layouts.add(item);
        }
        menu.add(layouts);

        if (translateOption) {
            final JCheckBoxMenuItem translate = new JCheckBoxMenuItem("Translate to the remote layout",
                    settings.translate);
            translate.setToolTipText("Type the characters printed on your keys. Off: the viewer's own key mapping.");
            translate.addActionListener(new ActionListener() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    keyboard.setTranslate(translate.isSelected());
                }
            });
            menu.add(translate);
        }

        final JCheckBoxMenuItem optionAsAlt = new JCheckBoxMenuItem(
                Settings.MAC ? "Use \u2325 Option as Alt" : "Use Alt as Alt", settings.optionAsAlt);
        optionAsAlt.setToolTipText(Settings.MAC
                ? "Option combinations go to the remote as Alt instead of typing special characters."
                : "Alt combinations go to the remote as Alt. AltGr always types characters.");
        optionAsAlt.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                keyboard.setOptionAsAlt(optionAsAlt.isSelected());
            }
        });
        menu.add(optionAsAlt);
        menu.addSeparator();

        JMenuItem paste = new JMenuItem("Paste as typing");
        paste.setAccelerator(shortcut(KeyEvent.VK_V));
        paste.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                keyboard.paste(frame);
            }
        });
        menu.add(paste);

        JMenuItem copy = new JMenuItem("Copy screen text\u2026");
        copy.setAccelerator(shortcut(KeyEvent.VK_C));
        copy.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                keyboard.copyScreenText(frame);
            }
        });
        menu.add(copy);
        menu.addSeparator();

        JMenu send = new JMenu("Send");
        addSendItems(send, frame, keyboard);
        menu.add(send);
        return menu;
    }

    /** Ctrl+Alt+Del, Ctrl+Alt+F1 to F6, and F1 to F12, into a menu or a popup. */
    static void addSendItems(JComponent menu, Window frame, KvmKeyboard keyboard) {
        menu.add(sendItem("Ctrl+Alt+Del", CTRL_ALT_DEL_WARNING, frame, keyboard,
                Hid.LEFT_CTRL, Hid.LEFT_ALT, Hid.DELETE));
        menu.add(new JPopupMenu.Separator());
        for (int i = 1; i <= 6; i++) {
            menu.add(sendItem("Ctrl+Alt+F" + i, null, frame, keyboard, Hid.LEFT_CTRL, Hid.LEFT_ALT, Hid.F1 + i - 1));
        }
        menu.add(new JPopupMenu.Separator());
        for (int i = 1; i <= 12; i++) {
            menu.add(sendItem("F" + i, null, frame, keyboard, Hid.F1 + i - 1));
        }
    }

    /** With a {@code warning}, the item asks before sending, and Cancel is the default. */
    private static JMenuItem sendItem(final String keys, final String warning, final Window frame,
            final KvmKeyboard keyboard, final int... usages) {
        JMenuItem item = new JMenuItem(warning == null ? keys : keys + "\u2026");
        item.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (warning != null) {
                    Object[] choices = {"Send " + keys, "Cancel"};
                    if (JOptionPane.showOptionDialog(frame, warning, "Send " + keys + "?", JOptionPane.DEFAULT_OPTION,
                            JOptionPane.WARNING_MESSAGE, null, choices, choices[1]) != 0) {
                        return;
                    }
                }
                keyboard.send(frame, usages);
            }
        });
        return item;
    }

    static KeyStroke shortcut(int keyCode) {
        return Settings.MAC
                ? KeyStroke.getKeyStroke(keyCode, InputEvent.META_DOWN_MASK)
                : KeyStroke.getKeyStroke(keyCode, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK);
    }
}
