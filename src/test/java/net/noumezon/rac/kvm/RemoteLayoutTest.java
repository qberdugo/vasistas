package net.noumezon.rac.kvm;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.noumezon.rac.Check;

final class RemoteLayoutTest {
    private RemoteLayoutTest() {}

    static void testEveryLayoutTypesAllPrintableAscii() {
        for (RemoteLayout layout : RemoteLayout.all()) {
            for (char c = 0x20; c < 0x7F; c++) {
                Check.isTrue(layout.canType(c), layout.id + " cannot type '" + c + "'");
            }
        }
    }

    static void testNoTwoCharactersShareAKey() {
        for (RemoteLayout layout : RemoteLayout.all()) {
            Map<RemoteLayout.Stroke, Character> seen = new HashMap<RemoteLayout.Stroke, Character>();
            for (char c : layout.characters()) {
                RemoteLayout.Stroke stroke = layout.keyFor(c);
                if (stroke != null) {
                    Character other = seen.put(stroke, c);
                    Check.isTrue(other == null, layout.id + ": '" + c + "' and '" + other + "' are both " + stroke);
                }
            }
        }
    }

    static void testUs() {
        RemoteLayout us = RemoteLayout.forId("us");
        Check.equal(stroke(0x04, 0), us.keyFor('a'));
        Check.equal(stroke(0x04, RemoteLayout.SHIFT), us.keyFor('A'));
        Check.equal(stroke(0x31, RemoteLayout.SHIFT), us.keyFor('|'));
        Check.equal(stroke(0x35, RemoteLayout.SHIFT), us.keyFor('~'));
        Check.equal(stroke(0x34, RemoteLayout.SHIFT), us.keyFor('"'));
        Check.equal(stroke(Hid.SPACE, 0), us.keyFor(' '));
        Check.isTrue(!us.canType('\u20AC'), "US has no euro sign");
    }

    static void testFrench() {
        RemoteLayout fr = RemoteLayout.forId("fr");
        Check.equal(stroke(0x14, 0), fr.keyFor('a'));
        Check.equal(stroke(0x04, 0), fr.keyFor('q'));
        Check.equal(stroke(0x1D, 0), fr.keyFor('w'));
        Check.equal(stroke(0x1A, 0), fr.keyFor('z'));
        Check.equal(stroke(0x33, 0), fr.keyFor('m'));
        Check.equal(stroke(0x33, RemoteLayout.SHIFT), fr.keyFor('M'));
        Check.equal(stroke(0x10, 0), fr.keyFor(','));
        Check.equal(stroke(0x37, RemoteLayout.SHIFT), fr.keyFor('/'));
        Check.equal(stroke(0x1E, RemoteLayout.SHIFT), fr.keyFor('1'));
        Check.equal(stroke(0x1F, 0), fr.keyFor('\u00E9'));
        Check.equal(stroke(0x23, RemoteLayout.ALTGR), fr.keyFor('|'));
        Check.equal(stroke(0x1F, RemoteLayout.ALTGR), fr.keyFor('~'));
        Check.equal(stroke(0x27, RemoteLayout.ALTGR), fr.keyFor('@'));
        Check.equal(stroke(0x25, RemoteLayout.ALTGR), fr.keyFor('\\'));
        Check.equal(stroke(Hid.ISO_KEY, 0), fr.keyFor('<'));
        Check.equal(stroke(0x08, RemoteLayout.ALTGR), fr.keyFor('\u20AC'));
        Check.equal(stroke(0x26, RemoteLayout.ALTGR), fr.keyFor('^'));
        Check.equal(new RemoteLayout.Stroke[] {stroke(0x2F, 0), stroke(0x08, 0)}, fr.strokesFor('\u00EA'));
        Check.equal(new RemoteLayout.Stroke[] {stroke(0x2F, 0), stroke(0x08, RemoteLayout.SHIFT)}, fr.strokesFor('\u00CA'));
        Check.equal(new RemoteLayout.Stroke[] {stroke(0x2F, RemoteLayout.SHIFT), stroke(0x0C, 0)}, fr.strokesFor('\u00EF'));
        Check.equal(new RemoteLayout.Stroke[] {stroke(0x2F, RemoteLayout.SHIFT), stroke(Hid.SPACE, 0)}, fr.strokesFor('\u00A8'));
    }

    static void testGerman() {
        RemoteLayout de = RemoteLayout.forId("de");
        Check.equal(stroke(0x1C, 0), de.keyFor('z'));
        Check.equal(stroke(0x1D, 0), de.keyFor('y'));
        Check.equal(stroke(0x14, RemoteLayout.ALTGR), de.keyFor('@'));
        Check.equal(stroke(0x38, 0), de.keyFor('-'));
        Check.equal(stroke(0x24, RemoteLayout.SHIFT), de.keyFor('/'));
        Check.equal(stroke(Hid.ISO_KEY, RemoteLayout.ALTGR), de.keyFor('|'));
        Check.equal(stroke(0x30, RemoteLayout.ALTGR), de.keyFor('~'));
        Check.equal(new RemoteLayout.Stroke[] {stroke(0x35, 0), stroke(Hid.SPACE, 0)}, de.strokesFor('^'));
        Check.equal(new RemoteLayout.Stroke[] {stroke(0x2E, RemoteLayout.SHIFT), stroke(Hid.SPACE, 0)}, de.strokesFor('`'));
        Check.equal(new RemoteLayout.Stroke[] {stroke(0x2E, 0), stroke(0x08, 0)}, de.strokesFor('\u00E9'));
    }

    static void testUk() {
        RemoteLayout uk = RemoteLayout.forId("uk");
        Check.equal(stroke(0x1F, RemoteLayout.SHIFT), uk.keyFor('"'));
        Check.equal(stroke(0x34, RemoteLayout.SHIFT), uk.keyFor('@'));
        Check.equal(stroke(0x32, 0), uk.keyFor('#'));
        Check.equal(stroke(Hid.ISO_KEY, 0), uk.keyFor('\\'));
        Check.equal(stroke(0x20, RemoteLayout.SHIFT), uk.keyFor('\u00A3'));
    }

    static void testGuessFromLocale() {
        Check.equal("fr", RemoteLayout.guess(Locale.FRANCE).id);
        Check.equal("fr", RemoteLayout.guess(Locale.CANADA_FRENCH).id);
        Check.equal("de", RemoteLayout.guess(Locale.GERMANY).id);
        Check.equal("uk", RemoteLayout.guess(Locale.UK).id);
        Check.equal("us", RemoteLayout.guess(Locale.US).id);
        Check.equal("us", RemoteLayout.guess(Locale.JAPAN).id);
    }

    static void testCompose() {
        Check.equal('\u00EA', RemoteLayout.compose('^', 'e'));
        Check.equal('\u00F1', RemoteLayout.compose('~', 'n'));
        Check.equal(null, RemoteLayout.compose('^', 'q'));
    }

    private static RemoteLayout.Stroke stroke(int usage, int mods) {
        return new RemoteLayout.Stroke(usage, mods);
    }
}
