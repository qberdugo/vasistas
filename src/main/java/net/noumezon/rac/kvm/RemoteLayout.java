package net.noumezon.rac.kvm;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The keyboard layout the remote machine is configured with: which key, with
 * which modifiers, types each character there. Layouts follow the standard
 * PC (ISO) keyboards on Linux and Windows.
 */
final class RemoteLayout {
    static final int SHIFT = 1;
    static final int ALTGR = 2;
    private static final char NONE = 0;

    static final class Stroke {
        final int usage;
        final int mods;

        Stroke(int usage, int mods) {
            this.usage = usage;
            this.mods = mods;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Stroke && ((Stroke) o).usage == usage && ((Stroke) o).mods == mods;
        }

        @Override
        public int hashCode() {
            return usage * 4 + mods;
        }

        @Override
        public String toString() {
            return ((mods & SHIFT) != 0 ? "Shift+" : "") + ((mods & ALTGR) != 0 ? "AltGr+" : "")
                    + String.format("0x%02X", usage);
        }
    }

    /** Dead accent, the letters it combines with, and the results. */
    private static final Map<Character, String[]> ACCENTS = new HashMap<Character, String[]>();

    static {
        ACCENTS.put('^', new String[] {"aeiouAEIOU", "\u00E2\u00EA\u00EE\u00F4\u00FB\u00C2\u00CA\u00CE\u00D4\u00DB"});
        ACCENTS.put('\u00A8', new String[] {"aeiouyAEIOU", "\u00E4\u00EB\u00EF\u00F6\u00FC\u00FF\u00C4\u00CB\u00CF\u00D6\u00DC"});
        ACCENTS.put('\u00B4', new String[] {"aeiouyAEIOUY", "\u00E1\u00E9\u00ED\u00F3\u00FA\u00FD\u00C1\u00C9\u00CD\u00D3\u00DA\u00DD"});
        ACCENTS.put('`', new String[] {"aeiouAEIOU", "\u00E0\u00E8\u00EC\u00F2\u00F9\u00C0\u00C8\u00CC\u00D2\u00D9"});
        ACCENTS.put('~', new String[] {"anoANO", "\u00E3\u00F1\u00F5\u00C3\u00D1\u00D5"});
    }

    private static final List<RemoteLayout> ALL = Collections.unmodifiableList(Arrays.asList(us(), fr(), de(), uk()));

    final String id;
    final String name;
    private final Map<Character, Stroke[]> strokes = new HashMap<Character, Stroke[]>();

    private RemoteLayout(String id, String name) {
        this.id = id;
        this.name = name;
        key(Hid.SPACE, ' ', NONE);
    }

    static List<RemoteLayout> all() {
        return ALL;
    }

    static RemoteLayout forId(String id) {
        for (RemoteLayout layout : ALL) {
            if (layout.id.equalsIgnoreCase(id)) {
                return layout;
            }
        }
        return null;
    }

    /** A guess for when the user has not chosen: the local language's usual layout. */
    static RemoteLayout guess(Locale locale) {
        String language = locale.getLanguage();
        if (language.equals("fr")) {
            return forId("fr");
        }
        if (language.equals("de")) {
            return forId("de");
        }
        if (language.equals("en") && "GB".equals(locale.getCountry())) {
            return forId("uk");
        }
        return forId("us");
    }

    /** Key strokes that type {@code c} on this layout, or null if it cannot be typed. */
    Stroke[] strokesFor(char c) {
        Stroke[] sequence = strokes.get(c);
        return sequence == null ? null : sequence.clone();
    }

    /** The single key that types {@code c}, or null. */
    Stroke keyFor(char c) {
        Stroke[] sequence = strokes.get(c);
        return sequence != null && sequence.length == 1 ? sequence[0] : null;
    }

    boolean canType(char c) {
        return strokes.containsKey(c);
    }

    Set<Character> characters() {
        return Collections.unmodifiableSet(strokes.keySet());
    }

    static Character compose(char accent, char base) {
        String[] table = ACCENTS.get(accent);
        int i = table == null ? -1 : table[0].indexOf(base);
        return i < 0 ? null : table[1].charAt(i);
    }

    @Override
    public String toString() {
        return name;
    }

    private void put(char c, Stroke... sequence) {
        if (c != NONE && !strokes.containsKey(c)) {
            strokes.put(c, sequence);
        }
    }

    private void key(int usage, char plain, char shifted) {
        put(plain, new Stroke(usage, 0));
        put(shifted, new Stroke(usage, SHIFT));
    }

    private void key(int usage, char plain, char shifted, char altGr) {
        key(usage, plain, shifted);
        put(altGr, new Stroke(usage, ALTGR));
    }

    private void altGr(int usage, char c) {
        put(c, new Stroke(usage, ALTGR));
    }

    /** Letters on the 26 keys that type a to z on a US keyboard, in that order; '-' skips a key. */
    private void letters(String atUsPositions) {
        for (int i = 0; i < atUsPositions.length(); i++) {
            char c = atUsPositions.charAt(i);
            if (c != '-') {
                key(0x04 + i, c, Character.toUpperCase(c));
            }
        }
    }

    /** A dead key: register it after the plain keys, whose characters it combines with. */
    private void dead(int usage, int mods, char accent) {
        Stroke deadKey = new Stroke(usage, mods);
        put(accent, deadKey, new Stroke(Hid.SPACE, 0));
        String[] table = ACCENTS.get(accent);
        for (int i = 0; i < table[0].length(); i++) {
            Stroke base = keyFor(table[0].charAt(i));
            if (base != null) {
                put(table[1].charAt(i), deadKey, base);
            }
        }
    }

    private static RemoteLayout us() {
        RemoteLayout l = new RemoteLayout("us", "US (QWERTY)");
        l.letters("abcdefghijklmnopqrstuvwxyz");
        l.key(0x1E, '1', '!');
        l.key(0x1F, '2', '@');
        l.key(0x20, '3', '#');
        l.key(0x21, '4', '$');
        l.key(0x22, '5', '%');
        l.key(0x23, '6', '^');
        l.key(0x24, '7', '&');
        l.key(0x25, '8', '*');
        l.key(0x26, '9', '(');
        l.key(0x27, '0', ')');
        l.key(0x2D, '-', '_');
        l.key(0x2E, '=', '+');
        l.key(0x2F, '[', '{');
        l.key(0x30, ']', '}');
        l.key(0x31, '\\', '|');
        l.key(0x33, ';', ':');
        l.key(0x34, '\'', '"');
        l.key(0x35, '`', '~');
        l.key(0x36, ',', '<');
        l.key(0x37, '.', '>');
        l.key(0x38, '/', '?');
        return l;
    }

    private static RemoteLayout uk() {
        RemoteLayout l = new RemoteLayout("uk", "UK (QWERTY)");
        l.letters("abcdefghijklmnopqrstuvwxyz");
        l.key(0x1E, '1', '!');
        l.key(0x1F, '2', '"');
        l.key(0x20, '3', '\u00A3');
        l.key(0x21, '4', '$', '\u20AC');
        l.key(0x22, '5', '%');
        l.key(0x23, '6', '^');
        l.key(0x24, '7', '&');
        l.key(0x25, '8', '*');
        l.key(0x26, '9', '(');
        l.key(0x27, '0', ')');
        l.key(0x2D, '-', '_');
        l.key(0x2E, '=', '+');
        l.key(0x2F, '[', '{');
        l.key(0x30, ']', '}');
        l.key(0x32, '#', '~');
        l.key(0x33, ';', ':');
        l.key(0x34, '\'', '@');
        l.key(0x35, '`', '\u00AC', '\u00A6');
        l.key(0x36, ',', '<');
        l.key(0x37, '.', '>');
        l.key(0x38, '/', '?');
        l.key(Hid.ISO_KEY, '\\', '|');
        return l;
    }

    private static RemoteLayout fr() {
        RemoteLayout l = new RemoteLayout("fr", "French (AZERTY)");
        l.letters("qbcdefghijkl-noparstuvzxyw");
        l.key(0x33, 'm', 'M');
        l.key(0x35, '\u00B2', NONE);
        l.key(0x1E, '&', '1');
        l.key(0x1F, '\u00E9', '2', '~');
        l.key(0x20, '"', '3', '#');
        l.key(0x21, '\'', '4', '{');
        l.key(0x22, '(', '5', '[');
        l.key(0x23, '-', '6', '|');
        l.key(0x24, '\u00E8', '7', '`');
        l.key(0x25, '_', '8', '\\');
        l.key(0x26, '\u00E7', '9', '^');
        l.key(0x27, '\u00E0', '0', '@');
        l.key(0x2D, ')', '\u00B0', ']');
        l.key(0x2E, '=', '+', '}');
        l.key(0x30, '$', '\u00A3');
        l.key(0x34, '\u00F9', '%');
        l.key(0x31, '*', '\u00B5');
        l.key(Hid.ISO_KEY, '<', '>');
        l.key(0x10, ',', '?');
        l.key(0x36, ';', '.');
        l.key(0x37, ':', '/');
        l.key(0x38, '!', '\u00A7');
        l.altGr(0x08, '\u20AC');
        l.dead(0x2F, 0, '^');
        l.dead(0x2F, SHIFT, '\u00A8');
        return l;
    }

    private static RemoteLayout de() {
        RemoteLayout l = new RemoteLayout("de", "German (QWERTZ)");
        l.letters("abcdefghijklmnopqrstuvwxzy");
        l.key(0x1E, '1', '!');
        l.key(0x1F, '2', '"', '\u00B2');
        l.key(0x20, '3', '\u00A7', '\u00B3');
        l.key(0x21, '4', '$');
        l.key(0x22, '5', '%');
        l.key(0x23, '6', '&');
        l.key(0x24, '7', '/', '{');
        l.key(0x25, '8', '(', '[');
        l.key(0x26, '9', ')', ']');
        l.key(0x27, '0', '=', '}');
        l.key(0x2D, '\u00DF', '?', '\\');
        l.key(0x2F, '\u00FC', '\u00DC');
        l.key(0x30, '+', '*', '~');
        l.key(0x31, '#', '\'');
        l.key(0x33, '\u00F6', '\u00D6');
        l.key(0x34, '\u00E4', '\u00C4');
        l.key(Hid.ISO_KEY, '<', '>', '|');
        l.key(0x36, ',', ';');
        l.key(0x37, '.', ':');
        l.key(0x38, '-', '_');
        l.key(0x35, NONE, '\u00B0');
        l.altGr(0x14, '@');
        l.altGr(0x08, '\u20AC');
        l.altGr(0x10, '\u00B5');
        l.dead(0x35, 0, '^');
        l.dead(0x2E, 0, '\u00B4');
        l.dead(0x2E, SHIFT, '`');
        return l;
    }
}
