package net.noumezon.rac.kvm;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.swing.JPanel;
import net.noumezon.rac.Check;

final class KvmKeyboardTest {
    private KvmKeyboardTest() {}

    static void testNormalizePastedText() {
        Check.equal("a\nb\nc\n", KvmKeyboard.normalize("a\r\nb\rc\n"));
        Check.equal("echo 'it''s' \"x\" - ... ok", KvmKeyboard.normalize(
                "echo \u2018it\u2019\u2019s\u2019 \u201Cx\u201D \u2013 \u2026\u00A0ok"));
        Check.equal("zero", KvmKeyboard.normalize("ze\u200Bro\uFEFF"));
    }

    static void testTheModernConsoleTypesIntoItsEngine() throws Exception {
        FakeEngine engine = new FakeEngine();
        JPanel console = new JPanel();
        KvmKeyboard keyboard = new KvmKeyboard(usSettings(), console, engine);
        Check.isTrue(keyboard.dispatchKeyEvent(key(console, KeyEvent.KEY_PRESSED, KeyEvent.VK_A, 'a', 0)), "took the press");
        Check.isTrue(keyboard.dispatchKeyEvent(key(console, KeyEvent.KEY_TYPED, KeyEvent.VK_UNDEFINED, 'a', 0)), "took the char");
        Check.isTrue(keyboard.dispatchKeyEvent(key(console, KeyEvent.KEY_RELEASED, KeyEvent.VK_A, 'a', 0)), "took the release");
        Check.isTrue(!keyboard.dispatchKeyEvent(key(new JPanel(), KeyEvent.KEY_PRESSED, KeyEvent.VK_B, 'b', 0)),
                "left other components alone");
        Check.equal(Arrays.asList("+4", "-4"), waitFor(engine, 2));
    }

    /** Cmd shortcuts are the window's menus; the remote gets nothing while Cmd is held. */
    static void testTheModernConsoleLeavesCommandKeysToItsMenus() throws Exception {
        if (!Settings.MAC) {
            Check.skip("Cmd is a Mac key");
        }
        FakeEngine engine = new FakeEngine();
        JPanel console = new JPanel();
        KvmKeyboard keyboard = new KvmKeyboard(usSettings(), console, engine);
        int cmd = InputEvent.META_DOWN_MASK;
        Check.isTrue(!keyboard.dispatchKeyEvent(key(console, KeyEvent.KEY_PRESSED, KeyEvent.VK_META, KeyEvent.CHAR_UNDEFINED, cmd)),
                "Cmd itself");
        Check.isTrue(!keyboard.dispatchKeyEvent(key(console, KeyEvent.KEY_PRESSED, KeyEvent.VK_R, 'r', cmd)), "Cmd+R");
        Check.isTrue(!keyboard.dispatchKeyEvent(key(console, KeyEvent.KEY_PRESSED, KeyEvent.VK_V, 'v', cmd)), "Cmd+V");
        Check.isTrue(!keyboard.dispatchKeyEvent(key(console, KeyEvent.KEY_RELEASED, KeyEvent.VK_V, 'v', cmd)), "Cmd+V up");
        Check.isTrue(!keyboard.dispatchKeyEvent(key(console, KeyEvent.KEY_RELEASED, KeyEvent.VK_META, KeyEvent.CHAR_UNDEFINED, 0)),
                "Cmd up");
        keyboard.dispatchKeyEvent(key(console, KeyEvent.KEY_PRESSED, KeyEvent.VK_B, 'b', 0));
        keyboard.dispatchKeyEvent(key(console, KeyEvent.KEY_TYPED, KeyEvent.VK_UNDEFINED, 'b', 0));
        keyboard.dispatchKeyEvent(key(console, KeyEvent.KEY_RELEASED, KeyEvent.VK_B, 'b', 0));
        Check.equal(Arrays.asList("+5", "-5"), waitFor(engine, 2));
    }

    private static Settings usSettings() {
        Settings settings = new Settings();
        settings.layout = RemoteLayout.forId("us");
        settings.translate = false;
        settings.optionAsAlt = false;
        return settings;
    }

    private static KeyEvent key(JPanel source, int id, int code, char c, int modifiers) {
        return new KeyEvent(source, id, System.currentTimeMillis(), modifiers, code, c,
                id == KeyEvent.KEY_TYPED ? KeyEvent.KEY_LOCATION_UNKNOWN : KeyEvent.KEY_LOCATION_STANDARD);
    }

    /** The keyboard paces its keys on its own thread. */
    private static List<String> waitFor(FakeEngine engine, int count) throws InterruptedException {
        for (int i = 0; i < 200 && engine.calls.size() < count; i++) {
            Thread.sleep(10);
        }
        Thread.sleep(50);
        return new ArrayList<String>(engine.calls);
    }
}
