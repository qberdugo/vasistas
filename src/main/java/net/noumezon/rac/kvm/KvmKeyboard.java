package net.noumezon.rac.kvm;

import java.awt.Component;
import java.awt.KeyEventDispatcher;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.event.KeyEvent;
import java.util.Set;
import java.util.TreeSet;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

/**
 * Takes over the keys typed into the console: translates them for the remote
 * layout, and handles the paste and copy shortcuts. The console is HP's video
 * panel, or the modern console's view of an engine.
 */
final class KvmKeyboard implements KeyEventDispatcher {
    private static final int CONFIRM_PASTE_LENGTH = 200;
    /** Most key events queued while pasting, so Escape stops typing quickly. */
    private static final int PASTE_QUEUE = 16;

    private final Settings settings;
    private final KeyTranslator translator;
    private final PacedSink sink;
    /** The modern console's view, whose engine always gets translated keys; null in HP's window. */
    private final Component console;
    private final RemoteScreen screen;
    private volatile boolean pasting;
    private volatile boolean cancelPaste;

    /** For HP's window: keys typed into any vendor video panel. */
    KvmKeyboard(Settings settings) {
        this(settings, null, null);
    }

    /** For the modern console: keys typed into {@code console} go to {@code engine}. */
    KvmKeyboard(Settings settings, Component console, ConsoleEngine engine) {
        this.settings = settings;
        this.translator = new KeyTranslator(settings.layout, settings.optionAsAlt);
        this.sink = new PacedSink(Long.getLong("rac.key.delay", 10));
        this.console = console;
        this.screen = engine == null ? null : engine.screen();
        if (engine != null) {
            sink.setChannel(KeyboardChannel.forEngine(engine));
        }
    }

    void setLayout(RemoteLayout layout) {
        settings.setLayout(layout);
        translator.setLayout(layout);
    }

    void setTranslate(boolean on) {
        releaseAll();
        settings.setTranslate(on);
    }

    void setOptionAsAlt(boolean on) {
        releaseAll();
        settings.setOptionAsAlt(on);
        translator.setOptionAsAlt(on);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        Component target = e.getComponent();
        if (console != null) {
            return target == console && dispatchToEngine(e);
        }
        KeyboardChannel channel = VendorKvm.channelFor(target);
        if (channel == null) {
            return false;
        }
        sink.setChannel(channel);
        if (pasting) {
            if (e.getID() == KeyEvent.KEY_PRESSED && e.getKeyCode() == KeyEvent.VK_ESCAPE) {
                cancelPaste = true;
            }
            e.consume();
            return true;
        }
        if (e.getID() == KeyEvent.KEY_PRESSED && (isShortcut(e, KeyEvent.VK_V) || isShortcut(e, KeyEvent.VK_C))) {
            final Component owner = SwingUtilities.getWindowAncestor(target);
            final boolean paste = e.getKeyCode() == KeyEvent.VK_V;
            SwingUtilities.invokeLater(new Runnable() {
                @Override
                public void run() {
                    if (paste) {
                        paste(owner);
                    } else {
                        copyScreenText(owner);
                    }
                }
            });
            e.consume();
            return true;
        }
        if (!settings.translate) {
            return false;
        }
        if (!translator.handle(e.getID(), e.getKeyCode(), e.getKeyChar(), e.getKeyLocation(), sink)) {
            Toolkit.getDefaultToolkit().beep();
        }
        e.consume();
        return true;
    }

    /**
     * Always translated: the engine has no key mapping of its own. Shortcuts
     * are left to the window's menus, and the translator sends nothing to the
     * remote while Cmd is held.
     */
    private boolean dispatchToEngine(KeyEvent e) {
        if (pasting) {
            if (e.getID() == KeyEvent.KEY_PRESSED && e.getKeyCode() == KeyEvent.VK_ESCAPE) {
                cancelPaste = true;
            }
            e.consume();
            return true;
        }
        if (isShortcut(e, KeyEvent.VK_V) || isShortcut(e, KeyEvent.VK_C)) {
            return false;
        }
        if (!translator.handle(e.getID(), e.getKeyCode(), e.getKeyChar(), e.getKeyLocation(), sink)) {
            Toolkit.getDefaultToolkit().beep();
        }
        if (Settings.MAC && (e.isMetaDown() || e.getKeyCode() == KeyEvent.VK_META)) {
            return false;
        }
        e.consume();
        return true;
    }

    /** Reads the remote screen's text into a window, and the clipboard. Call on the event thread. */
    void copyScreenText(Component owner) {
        ScreenTextWindow.show(owner, screen);
    }

    /** Cmd+key on a Mac, Ctrl+Shift+key elsewhere (Ctrl+V and Ctrl+C belong to the remote). */
    static boolean isShortcut(KeyEvent e, int keyCode) {
        if (e.getKeyCode() != keyCode || e.isAltDown()) {
            return false;
        }
        return Settings.MAC ? e.isMetaDown() && !e.isControlDown() : e.isControlDown() && e.isShiftDown();
    }

    /** Lets go of every key the remote sees pressed. Call on the event thread. */
    void releaseAll() {
        if (!pasting) {
            translator.releaseAll(sink);
        }
    }

    /** Sends a key combination, such as Ctrl+Alt+Del, as if typed on a PC keyboard. */
    void send(Component owner, int... usages) {
        if (pasting || !connect(owner)) {
            Toolkit.getDefaultToolkit().beep();
            return;
        }
        translator.releaseAll(sink);
        for (int usage : usages) {
            sink.press(usage);
        }
        for (int i = usages.length - 1; i >= 0; i--) {
            sink.release(usages[i]);
        }
    }

    /** Types the clipboard's text into the remote machine. Call on the event thread. */
    void paste(Component owner) {
        if (pasting) {
            return;
        }
        String text = normalize(clipboardText());
        if (text.isEmpty() || !connect(owner)) {
            Toolkit.getDefaultToolkit().beep();
            return;
        }
        final RemoteLayout layout = translator.layout();
        Set<Character> untypeable = new TreeSet<Character>();
        int enters = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n') {
                enters++;
            } else if (c != '\t' && !layout.canType(c)) {
                untypeable.add(c);
            }
        }
        if (enters > 0 || text.length() > CONFIRM_PASTE_LENGTH || !untypeable.isEmpty()) {
            StringBuilder message = new StringBuilder("Type ").append(text.length())
                    .append(" characters into the remote machine");
            if (enters > 0) {
                message.append(", pressing Enter ").append(enters == 1 ? "once" : enters + " times");
            }
            message.append('?');
            if (!untypeable.isEmpty()) {
                StringBuilder chars = new StringBuilder();
                for (char c : untypeable) {
                    chars.append(' ').append(c);
                }
                message.append("\n\nThe ").append(layout.name).append(" layout cannot type").append(chars)
                        .append(". They will be skipped.");
            }
            message.append("\n\nPress Escape in the console to stop typing.");
            int answer = JOptionPane.showConfirmDialog(owner, message.toString(), "Paste into the remote machine",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (answer != JOptionPane.OK_OPTION) {
                return;
            }
        }
        translator.releaseAll(sink);
        pasting = true;
        cancelPaste = false;
        final String toType = text;
        Thread typist = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    type(toType, layout);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    pasting = false;
                }
            }
        }, "RAC paste");
        typist.setDaemon(true);
        typist.start();
    }

    private void type(String text, RemoteLayout layout) throws InterruptedException {
        int mods = 0;
        for (int i = 0; i < text.length() && !cancelPaste; i++) {
            char c = text.charAt(i);
            RemoteLayout.Stroke[] strokes = c == '\n' ? new RemoteLayout.Stroke[] {new RemoteLayout.Stroke(Hid.ENTER, 0)}
                    : c == '\t' ? new RemoteLayout.Stroke[] {new RemoteLayout.Stroke(Hid.TAB, 0)}
                    : layout.strokesFor(c);
            if (strokes == null) {
                continue;
            }
            for (RemoteLayout.Stroke stroke : strokes) {
                mods = setModifiers(mods, stroke.mods);
                sink.press(stroke.usage);
                sink.release(stroke.usage);
            }
            sink.awaitPendingAtMost(PASTE_QUEUE);
        }
        setModifiers(mods, 0);
        sink.awaitPendingAtMost(0);
    }

    private int setModifiers(int current, int wanted) {
        toggle(current, wanted, RemoteLayout.SHIFT, Hid.LEFT_SHIFT);
        toggle(current, wanted, RemoteLayout.ALTGR, Hid.RIGHT_ALT);
        return wanted;
    }

    private void toggle(int current, int wanted, int mod, int usage) {
        if ((current & mod) != 0 && (wanted & mod) == 0) {
            sink.release(usage);
        } else if ((current & mod) == 0 && (wanted & mod) != 0) {
            sink.press(usage);
        }
    }

    private boolean connect(Component owner) {
        if (sink.channel() == null && owner != null) {
            sink.setChannel(VendorKvm.findChannel(owner));
        }
        return sink.channel() != null;
    }

    private static String clipboardText() {
        try {
            Transferable contents = Toolkit.getDefaultToolkit().getSystemClipboard().getContents(null);
            if (contents != null && contents.isDataFlavorSupported(DataFlavor.stringFlavor)) {
                return (String) contents.getTransferData(DataFlavor.stringFlavor);
            }
        } catch (Exception e) {
            System.err.println("vasistas: cannot read the clipboard: " + e);
        }
        return "";
    }

    /** Line breaks become \n; typographic quotes, dashes and spaces become ASCII. */
    static String normalize(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '\r':
                    out.append('\n');
                    if (i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                        i++;
                    }
                    break;
                case '\u00A0': case '\u2007': case '\u202F':
                    out.append(' ');
                    break;
                case '\u2018': case '\u2019': case '\u201A': case '\u2032':
                    out.append('\'');
                    break;
                case '\u201C': case '\u201D': case '\u201E': case '\u2033':
                    out.append('"');
                    break;
                case '\u2010': case '\u2011': case '\u2013': case '\u2014': case '\u2212':
                    out.append('-');
                    break;
                case '\u2026':
                    out.append("...");
                    break;
                case '\u200B': case '\u200C': case '\u200D': case '\uFEFF':
                    break;
                default:
                    out.append(c);
            }
        }
        return out.toString();
    }
}
