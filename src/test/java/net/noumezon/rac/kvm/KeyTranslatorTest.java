package net.noumezon.rac.kvm;

import static java.awt.event.KeyEvent.CHAR_UNDEFINED;
import static java.awt.event.KeyEvent.KEY_LOCATION_LEFT;
import static java.awt.event.KeyEvent.KEY_LOCATION_NUMPAD;
import static java.awt.event.KeyEvent.KEY_LOCATION_RIGHT;
import static java.awt.event.KeyEvent.KEY_LOCATION_STANDARD;
import static java.awt.event.KeyEvent.KEY_LOCATION_UNKNOWN;
import static java.awt.event.KeyEvent.KEY_PRESSED;
import static java.awt.event.KeyEvent.KEY_RELEASED;
import static java.awt.event.KeyEvent.KEY_TYPED;
import static java.awt.event.KeyEvent.VK_A;
import static java.awt.event.KeyEvent.VK_ALT;
import static java.awt.event.KeyEvent.VK_ALT_GRAPH;
import static java.awt.event.KeyEvent.VK_B;
import static java.awt.event.KeyEvent.VK_C;
import static java.awt.event.KeyEvent.VK_CAPS_LOCK;
import static java.awt.event.KeyEvent.VK_CONTROL;
import static java.awt.event.KeyEvent.VK_DEAD_CIRCUMFLEX;
import static java.awt.event.KeyEvent.VK_DELETE;
import static java.awt.event.KeyEvent.VK_E;
import static java.awt.event.KeyEvent.VK_ENTER;
import static java.awt.event.KeyEvent.VK_F2;
import static java.awt.event.KeyEvent.VK_L;
import static java.awt.event.KeyEvent.VK_LEFT;
import static java.awt.event.KeyEvent.VK_META;
import static java.awt.event.KeyEvent.VK_Q;
import static java.awt.event.KeyEvent.VK_RIGHT;
import static java.awt.event.KeyEvent.VK_SEMICOLON;
import static java.awt.event.KeyEvent.VK_SHIFT;
import static java.awt.event.KeyEvent.VK_UNDEFINED;
import static java.awt.event.KeyEvent.VK_UP;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.noumezon.rac.Check;

/** Key sequences as a Mac with a French AZERTY keyboard reports them to Java. */
final class KeyTranslatorTest {
    private static final RemoteLayout FR = RemoteLayout.forId("fr");
    private static final RemoteLayout US = RemoteLayout.forId("us");

    private final KeyTranslator translator;
    private final List<String> sent = new ArrayList<String>();
    private final KeyTranslator.Sink sink = new KeyTranslator.Sink() {
        @Override
        public void press(int usage) {
            sent.add(String.format("+%02X", usage));
        }

        @Override
        public void release(int usage) {
            sent.add(String.format("-%02X", usage));
        }
    };

    private KeyTranslatorTest(RemoteLayout layout, boolean optionAsAlt) {
        translator = new KeyTranslator(layout, optionAsAlt);
    }

    static void testLetterTypesTheSameLetterRemotely() {
        KeyTranslatorTest t = new KeyTranslatorTest(FR, false);
        t.key(VK_A, 'a');
        t.expect("+14", "-14");
    }

    static void testShiftIsForwardedRightAway() {
        KeyTranslatorTest t = new KeyTranslatorTest(FR, false);
        t.press(VK_SHIFT, KEY_LOCATION_LEFT);
        t.expect("+E1");
        t.key(VK_A, 'A');
        t.expect("+E1", "+14", "-14");
        t.release(VK_SHIFT, KEY_LOCATION_LEFT);
        t.expect("+E1", "+14", "-14", "-E1");
    }

    static void testShiftedLocalCharacterThatIsUnshiftedRemotely() {
        KeyTranslatorTest t = new KeyTranslatorTest(US, false);
        t.press(VK_SHIFT, KEY_LOCATION_LEFT);
        t.press(VK_SEMICOLON, KEY_LOCATION_STANDARD);
        t.typed('.');
        t.release(VK_SEMICOLON, KEY_LOCATION_STANDARD);
        t.release(VK_SHIFT, KEY_LOCATION_LEFT);
        t.expect("+E1", "-E1", "+37", "-37", "+E1", "-E1");
    }

    static void testOptionCharacterIsTypedWithAltGr() {
        KeyTranslatorTest t = new KeyTranslatorTest(FR, false);
        t.press(VK_ALT, KEY_LOCATION_LEFT);
        t.press(VK_SHIFT, KEY_LOCATION_LEFT);
        t.press(VK_L, KEY_LOCATION_STANDARD);
        t.typed('|');
        t.release(VK_L, KEY_LOCATION_STANDARD);
        t.release(VK_SHIFT, KEY_LOCATION_LEFT);
        t.release(VK_ALT, KEY_LOCATION_LEFT);
        t.expect("+E1", "-E1", "+E6", "+23", "-23", "-E6", "+E1", "-E1");
    }

    static void testCtrlLetterUsesTheRemoteLetterKey() {
        KeyTranslatorTest t = new KeyTranslatorTest(FR, false);
        t.press(VK_CONTROL, KEY_LOCATION_LEFT);
        t.press(VK_A, KEY_LOCATION_STANDARD);
        t.typed('\u0001');
        t.release(VK_A, KEY_LOCATION_STANDARD);
        t.release(VK_CONTROL, KEY_LOCATION_LEFT);
        t.expect("+E0", "+14", "-14", "-E0");
    }

    static void testCtrlCIsInterruptOnTheRemote() {
        KeyTranslatorTest t = new KeyTranslatorTest(FR, false);
        t.press(VK_CONTROL, KEY_LOCATION_LEFT);
        t.press(VK_C, KEY_LOCATION_STANDARD);
        t.release(VK_C, KEY_LOCATION_STANDARD);
        t.release(VK_CONTROL, KEY_LOCATION_LEFT);
        t.expect("+E0", "+06", "-06", "-E0");
    }

    static void testOptionWithFunctionKeySendsAlt() {
        KeyTranslatorTest t = new KeyTranslatorTest(FR, false);
        t.press(VK_ALT, KEY_LOCATION_LEFT);
        t.press(VK_F2, KEY_LOCATION_STANDARD);
        t.release(VK_F2, KEY_LOCATION_STANDARD);
        t.release(VK_ALT, KEY_LOCATION_LEFT);
        t.expect("+E2", "+3B", "-3B", "-E2");
    }

    static void testCtrlAltDelete() {
        KeyTranslatorTest t = new KeyTranslatorTest(FR, false);
        t.press(VK_CONTROL, KEY_LOCATION_LEFT);
        t.press(VK_ALT, KEY_LOCATION_LEFT);
        t.press(VK_DELETE, KEY_LOCATION_STANDARD);
        Check.equal(Arrays.asList("+E0", "+E2", "+4C"), t.sent);
    }

    static void testShiftArrowSelects() {
        KeyTranslatorTest t = new KeyTranslatorTest(FR, false);
        t.press(VK_SHIFT, KEY_LOCATION_RIGHT);
        t.press(VK_UP, KEY_LOCATION_STANDARD);
        t.release(VK_UP, KEY_LOCATION_STANDARD);
        t.release(VK_SHIFT, KEY_LOCATION_RIGHT);
        t.expect("+E5", "+52", "-52", "-E5");
    }

    static void testEnterAndKeypadEnter() {
        KeyTranslatorTest t = new KeyTranslatorTest(FR, false);
        t.press(VK_ENTER, KEY_LOCATION_STANDARD);
        t.typed('\n');
        t.release(VK_ENTER, KEY_LOCATION_STANDARD);
        t.press(VK_ENTER, KEY_LOCATION_NUMPAD);
        t.release(VK_ENTER, KEY_LOCATION_NUMPAD);
        t.expect("+28", "-28", "+58", "-58");
    }

    static void testHeldKeyRepeatsOnTheRemoteOnly() {
        KeyTranslatorTest t = new KeyTranslatorTest(FR, false);
        t.press(VK_LEFT, KEY_LOCATION_STANDARD);
        t.press(VK_LEFT, KEY_LOCATION_STANDARD);
        t.press(VK_LEFT, KEY_LOCATION_STANDARD);
        t.release(VK_LEFT, KEY_LOCATION_STANDARD);
        t.expect("+50", "-50");
    }

    static void testRepeatedCharacterIsTypedAgain() {
        KeyTranslatorTest t = new KeyTranslatorTest(FR, false);
        t.press(VK_A, KEY_LOCATION_STANDARD);
        t.typed('a');
        t.press(VK_A, KEY_LOCATION_STANDARD);
        t.typed('a');
        t.release(VK_A, KEY_LOCATION_STANDARD);
        t.expect("+14", "-14", "+14", "-14");
    }

    static void testDeadKeyIsComposedLocally() {
        KeyTranslatorTest t = new KeyTranslatorTest(FR, false);
        t.press(VK_DEAD_CIRCUMFLEX, KEY_LOCATION_STANDARD);
        t.release(VK_DEAD_CIRCUMFLEX, KEY_LOCATION_STANDARD);
        t.key(VK_E, 'e');
        t.expect("+2F", "-2F", "+08", "-08");
    }

    static void testDeadKeyAlreadyComposedBySystem() {
        KeyTranslatorTest t = new KeyTranslatorTest(FR, false);
        t.press(VK_DEAD_CIRCUMFLEX, KEY_LOCATION_STANDARD);
        t.release(VK_DEAD_CIRCUMFLEX, KEY_LOCATION_STANDARD);
        t.press(VK_E, KEY_LOCATION_STANDARD);
        t.typed('\u00EA');
        t.release(VK_E, KEY_LOCATION_STANDARD);
        t.expect("+2F", "-2F", "+08", "-08");
    }

    static void testDeadKeyThenSpaceTypesTheAccent() {
        KeyTranslatorTest t = new KeyTranslatorTest(FR, false);
        t.press(VK_DEAD_CIRCUMFLEX, KEY_LOCATION_STANDARD);
        t.typed(' ');
        t.expect("+E6", "+26", "-26", "-E6");
    }

    static void testDeadKeyThenOtherLetterTypesBoth() {
        KeyTranslatorTest t = new KeyTranslatorTest(US, false);
        t.press(VK_DEAD_CIRCUMFLEX, KEY_LOCATION_STANDARD);
        t.key(VK_Q, 'q');
        t.expect("+E1", "+23", "-23", "-E1", "+14", "-14");
    }

    static void testCommandShortcutsStayLocal() {
        KeyTranslatorTest t = new KeyTranslatorTest(FR, false);
        t.press(VK_META, KEY_LOCATION_LEFT);
        t.key(VK_Q, 'q');
        t.press(VK_F2, KEY_LOCATION_STANDARD);
        t.release(VK_F2, KEY_LOCATION_STANDARD);
        t.release(VK_META, KEY_LOCATION_LEFT);
        t.expect();
    }

    static void testOptionAsAlt() {
        KeyTranslatorTest t = new KeyTranslatorTest(FR, true);
        t.press(VK_ALT, KEY_LOCATION_LEFT);
        t.press(VK_B, KEY_LOCATION_STANDARD);
        t.typed('\u00DF');
        t.release(VK_B, KEY_LOCATION_STANDARD);
        t.release(VK_ALT, KEY_LOCATION_LEFT);
        t.expect("+E2", "+05", "-05", "-E2");
    }

    static void testAltGraphTypesCharactersEvenWithOptionAsAlt() {
        KeyTranslatorTest t = new KeyTranslatorTest(US, true);
        t.press(VK_CONTROL, KEY_LOCATION_LEFT);
        t.press(VK_ALT_GRAPH, KEY_LOCATION_RIGHT);
        t.press(VK_Q, KEY_LOCATION_STANDARD);
        t.typed('@');
        t.release(VK_Q, KEY_LOCATION_STANDARD);
        t.release(VK_ALT_GRAPH, KEY_LOCATION_RIGHT);
        t.release(VK_CONTROL, KEY_LOCATION_LEFT);
        t.expect("+E1", "+1F", "-1F", "-E1");
    }

    static void testUntypeableCharacterIsReported() {
        KeyTranslatorTest t = new KeyTranslatorTest(US, false);
        Check.isTrue(!t.translator.handle(KEY_TYPED, VK_UNDEFINED, '\u20AC', KEY_LOCATION_UNKNOWN, t.sink),
                "euro sign reported as typed");
        t.expect();
    }

    static void testCapsLockIsIgnored() {
        KeyTranslatorTest t = new KeyTranslatorTest(FR, false);
        t.press(VK_CAPS_LOCK, KEY_LOCATION_STANDARD);
        t.release(VK_CAPS_LOCK, KEY_LOCATION_STANDARD);
        t.typed('A');
        t.expect("+E1", "+14", "-14", "-E1");
    }

    static void testReleaseAll() {
        KeyTranslatorTest t = new KeyTranslatorTest(FR, false);
        t.press(VK_SHIFT, KEY_LOCATION_LEFT);
        t.press(VK_RIGHT, KEY_LOCATION_STANDARD);
        t.translator.releaseAll(t.sink);
        t.release(VK_RIGHT, KEY_LOCATION_STANDARD);
        t.release(VK_SHIFT, KEY_LOCATION_LEFT);
        t.expect("+E1", "+4F", "-4F", "-E1");
    }

    static void testLayoutChangeTakesEffect() {
        KeyTranslatorTest t = new KeyTranslatorTest(FR, false);
        t.translator.setLayout(US);
        t.key(VK_A, 'a');
        t.expect("+04", "-04");
    }

    private void key(int keyCode, char c) {
        press(keyCode, KEY_LOCATION_STANDARD);
        typed(c);
        release(keyCode, KEY_LOCATION_STANDARD);
    }

    private void press(int keyCode, int location) {
        translator.handle(KEY_PRESSED, keyCode, CHAR_UNDEFINED, location, sink);
    }

    private void release(int keyCode, int location) {
        translator.handle(KEY_RELEASED, keyCode, CHAR_UNDEFINED, location, sink);
    }

    private void typed(char c) {
        translator.handle(KEY_TYPED, VK_UNDEFINED, c, KEY_LOCATION_UNKNOWN, sink);
    }

    private void expect(String... events) {
        Check.equal(Arrays.asList(events), sent);
    }
}
