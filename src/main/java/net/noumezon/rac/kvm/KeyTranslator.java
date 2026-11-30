package net.noumezon.rac.kvm;

import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Turns local key events into USB HID key presses for the remote layout.
 *
 * <p>Printable characters are typed by what they are, so the local layout (a
 * Mac AZERTY, say) no longer has to match the remote one. Keys that type no
 * character (Enter, arrows, F-keys...) and Ctrl combinations go by position.
 * Shift is forwarded as soon as it is pressed, so holding it works in boot
 * menus; Ctrl and Alt are only forwarded with a key that needs them, because
 * on a Mac Option also types characters. Command is never forwarded.
 *
 * <p>Not thread-safe: call from the AWT event thread.
 */
final class KeyTranslator {
    interface Sink {
        void press(int usage);

        void release(int usage);
    }

    private volatile RemoteLayout layout;
    private volatile boolean optionAsAlt;

    /** Usages currently pressed on the remote keyboard. */
    private final Set<Integer> down = new LinkedHashSet<Integer>();
    /** Modifiers the user holds that the remote should see held too. */
    private final Set<Integer> forwarded = new HashSet<Integer>();
    /** Keys sent by position, by local key, until they are released. */
    private final Map<Integer, Integer> held = new HashMap<Integer, Integer>();
    private boolean leftCtrl;
    private boolean rightCtrl;
    private boolean alt;
    private boolean altGraph;
    private boolean meta;
    private char pendingAccent;

    KeyTranslator(RemoteLayout layout, boolean optionAsAlt) {
        this.layout = layout;
        this.optionAsAlt = optionAsAlt;
    }

    RemoteLayout layout() {
        return layout;
    }

    void setLayout(RemoteLayout layout) {
        this.layout = layout;
    }

    void setOptionAsAlt(boolean on) {
        optionAsAlt = on;
    }

    /** Returns false if the event typed a character the remote layout cannot type. */
    boolean handle(int id, int keyCode, char keyChar, int location, Sink sink) {
        switch (id) {
            case KeyEvent.KEY_PRESSED:
                pressed(keyCode, location, sink);
                return true;
            case KeyEvent.KEY_RELEASED:
                released(keyCode, location, sink);
                return true;
            case KeyEvent.KEY_TYPED:
                return typed(keyChar, sink);
            default:
                return true;
        }
    }

    /** Types {@code c} with the remote layout, whatever modifiers are held. */
    boolean type(char c, Sink sink) {
        RemoteLayout.Stroke[] strokes = layout.strokesFor(c == '\u00A0' ? ' ' : c);
        if (strokes == null) {
            return false;
        }
        for (RemoteLayout.Stroke stroke : strokes) {
            setModifiers(modifiers(stroke.mods), sink);
            if (down.contains(stroke.usage)) {
                release(stroke.usage, sink);
            }
            press(stroke.usage, sink);
            release(stroke.usage, sink);
        }
        setModifiers(forwarded, sink);
        return true;
    }

    /** Releases every key the remote sees pressed, e.g. when the window loses focus. */
    void releaseAll(Sink sink) {
        for (Integer usage : new ArrayList<Integer>(down)) {
            if (!Hid.isModifier(usage)) {
                release(usage, sink);
            }
        }
        for (Integer usage : new ArrayList<Integer>(down)) {
            release(usage, sink);
        }
        held.clear();
        forwarded.clear();
        leftCtrl = rightCtrl = alt = altGraph = meta = false;
        pendingAccent = 0;
    }

    private void pressed(int keyCode, int location, Sink sink) {
        boolean right = location == KeyEvent.KEY_LOCATION_RIGHT;
        switch (keyCode) {
            case KeyEvent.VK_SHIFT:
                int shift = right ? Hid.RIGHT_SHIFT : Hid.LEFT_SHIFT;
                forwarded.add(shift);
                press(shift, sink);
                return;
            case KeyEvent.VK_CONTROL:
                if (right) {
                    rightCtrl = true;
                } else {
                    leftCtrl = true;
                }
                return;
            case KeyEvent.VK_ALT:
                alt = true;
                return;
            case KeyEvent.VK_ALT_GRAPH:
                altGraph = true;
                return;
            case KeyEvent.VK_META:
            case KeyEvent.VK_WINDOWS:
                meta = true;
                return;
            case KeyEvent.VK_CAPS_LOCK:
                return;
            default:
                break;
        }
        int key = localKey(keyCode, location);
        if (meta || held.containsKey(key)) {
            return;
        }
        int usage = Hid.forFunctionKey(keyCode, location);
        if (usage >= 0) {
            forwardHeldModifiers();
            setModifiers(forwarded, sink);
            press(usage, sink);
            held.put(key, usage);
        } else if (isCombo()) {
            combo(key, keyCode, sink);
        } else {
            char accent = accentOf(keyCode);
            if (accent != 0) {
                pendingAccent = accent;
            }
        }
    }

    private void released(int keyCode, int location, Sink sink) {
        boolean right = location == KeyEvent.KEY_LOCATION_RIGHT;
        switch (keyCode) {
            case KeyEvent.VK_SHIFT:
                drop(right ? Hid.RIGHT_SHIFT : Hid.LEFT_SHIFT, sink);
                return;
            case KeyEvent.VK_CONTROL:
                if (right) {
                    rightCtrl = false;
                } else {
                    leftCtrl = false;
                }
                drop(right ? Hid.RIGHT_CTRL : Hid.LEFT_CTRL, sink);
                return;
            case KeyEvent.VK_ALT:
                alt = false;
                drop(Hid.LEFT_ALT, sink);
                return;
            case KeyEvent.VK_ALT_GRAPH:
                altGraph = false;
                return;
            case KeyEvent.VK_META:
            case KeyEvent.VK_WINDOWS:
                meta = false;
                return;
            case KeyEvent.VK_CAPS_LOCK:
                return;
            default:
                break;
        }
        Integer usage = held.remove(localKey(keyCode, location));
        if (usage != null) {
            release(usage, sink);
            setModifiers(forwarded, sink);
        }
    }

    private boolean typed(char c, Sink sink) {
        if (meta || isCombo() || c == KeyEvent.CHAR_UNDEFINED || c < 0x20 || c == 0x7F) {
            return true;
        }
        char accent = pendingAccent;
        pendingAccent = 0;
        if (accent == 0) {
            return type(c, sink);
        }
        if (c == accent || c == ' ' || c == '\u00A0') {
            return type(accent, sink);
        }
        Character composed = RemoteLayout.compose(accent, c);
        if (composed != null) {
            return type(composed, sink);
        }
        if (c > 0x7F && Character.isLetter(c)) {
            return type(c, sink);
        }
        boolean typedAccent = type(accent, sink);
        return type(c, sink) && typedAccent;
    }

    /** Ctrl+key, or Alt+key when Alt is used as Alt rather than to type characters. */
    private boolean isCombo() {
        boolean ctrl = leftCtrl || rightCtrl;
        return ctrl && !alt && !altGraph || alt && optionAsAlt && !ctrl;
    }

    private void combo(int key, int keyCode, Sink sink) {
        forwardHeldModifiers();
        char base = baseChar(keyCode);
        RemoteLayout.Stroke stroke = base == 0 ? null : layout.keyFor(base);
        int usage = stroke != null ? stroke.usage : Hid.forUsPosition(keyCode);
        if (usage < 0) {
            return;
        }
        Set<Integer> mods = new HashSet<Integer>(forwarded);
        if (stroke != null) {
            mods.addAll(modifiers(stroke.mods));
        }
        setModifiers(mods, sink);
        press(usage, sink);
        held.put(key, usage);
    }

    private void forwardHeldModifiers() {
        if (leftCtrl) {
            forwarded.add(Hid.LEFT_CTRL);
        }
        if (rightCtrl) {
            forwarded.add(Hid.RIGHT_CTRL);
        }
        if (alt) {
            forwarded.add(Hid.LEFT_ALT);
        }
    }

    private Set<Integer> modifiers(int mods) {
        Set<Integer> usages = new HashSet<Integer>();
        if ((mods & RemoteLayout.SHIFT) != 0) {
            usages.add(down.contains(Hid.RIGHT_SHIFT) && !down.contains(Hid.LEFT_SHIFT) ? Hid.RIGHT_SHIFT : Hid.LEFT_SHIFT);
        }
        if ((mods & RemoteLayout.ALTGR) != 0) {
            usages.add(Hid.RIGHT_ALT);
        }
        return usages;
    }

    private void setModifiers(Set<Integer> wanted, Sink sink) {
        for (Integer usage : new ArrayList<Integer>(down)) {
            if (Hid.isModifier(usage) && !wanted.contains(usage)) {
                release(usage, sink);
            }
        }
        for (Integer usage : wanted) {
            press(usage, sink);
        }
    }

    private void drop(int modifier, Sink sink) {
        forwarded.remove(modifier);
        release(modifier, sink);
    }

    private void press(int usage, Sink sink) {
        if (down.add(usage)) {
            sink.press(usage);
        }
    }

    private void release(int usage, Sink sink) {
        if (down.remove(usage)) {
            sink.release(usage);
        }
    }

    private static int localKey(int keyCode, int location) {
        return keyCode * 8 + location;
    }

    private static char baseChar(int keyCode) {
        if (keyCode >= KeyEvent.VK_A && keyCode <= KeyEvent.VK_Z) {
            return (char) ('a' + keyCode - KeyEvent.VK_A);
        }
        if (keyCode >= KeyEvent.VK_0 && keyCode <= KeyEvent.VK_9) {
            return (char) ('0' + keyCode - KeyEvent.VK_0);
        }
        return keyCode == KeyEvent.VK_SPACE ? ' ' : 0;
    }

    private static char accentOf(int keyCode) {
        switch (keyCode) {
            case KeyEvent.VK_DEAD_GRAVE: return '`';
            case KeyEvent.VK_DEAD_ACUTE: return '\u00B4';
            case KeyEvent.VK_DEAD_CIRCUMFLEX: return '^';
            case KeyEvent.VK_DEAD_TILDE: return '~';
            case KeyEvent.VK_DEAD_DIAERESIS: return '\u00A8';
            default: return 0;
        }
    }
}
