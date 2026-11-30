package net.noumezon.rac.kvm;

import java.awt.event.KeyEvent;

/** USB HID keyboard usages, which is what the card sends to the server's virtual keyboard. */
final class Hid {
    static final int ENTER = 0x28;
    static final int ESCAPE = 0x29;
    static final int BACKSPACE = 0x2A;
    static final int TAB = 0x2B;
    static final int SPACE = 0x2C;
    static final int F1 = 0x3A;
    static final int DELETE = 0x4C;
    static final int ISO_KEY = 0x64;

    static final int LEFT_CTRL = 0xE0;
    static final int LEFT_SHIFT = 0xE1;
    static final int LEFT_ALT = 0xE2;
    static final int RIGHT_CTRL = 0xE4;
    static final int RIGHT_SHIFT = 0xE5;
    /** AltGr on layouts that have one. */
    static final int RIGHT_ALT = 0xE6;

    private Hid() {}

    static boolean isModifier(int usage) {
        return usage >= 0xE0 && usage <= 0xE7;
    }

    /** Keys that type no character, by position. Returns -1 for any other key. */
    static int forFunctionKey(int keyCode, int location) {
        if (keyCode >= KeyEvent.VK_F1 && keyCode <= KeyEvent.VK_F12) {
            return F1 + keyCode - KeyEvent.VK_F1;
        }
        if (keyCode >= KeyEvent.VK_F13 && keyCode <= KeyEvent.VK_F24) {
            return 0x68 + keyCode - KeyEvent.VK_F13;
        }
        switch (keyCode) {
            case KeyEvent.VK_ENTER: return location == KeyEvent.KEY_LOCATION_NUMPAD ? 0x58 : ENTER;
            case KeyEvent.VK_ESCAPE: return ESCAPE;
            case KeyEvent.VK_BACK_SPACE: return BACKSPACE;
            case KeyEvent.VK_TAB: return TAB;
            case KeyEvent.VK_PRINTSCREEN: return 0x46;
            case KeyEvent.VK_SCROLL_LOCK: return 0x47;
            case KeyEvent.VK_PAUSE: return 0x48;
            case KeyEvent.VK_INSERT:
            case KeyEvent.VK_HELP: return 0x49;
            case KeyEvent.VK_HOME: return 0x4A;
            case KeyEvent.VK_PAGE_UP: return 0x4B;
            case KeyEvent.VK_DELETE: return DELETE;
            case KeyEvent.VK_END: return 0x4D;
            case KeyEvent.VK_PAGE_DOWN: return 0x4E;
            case KeyEvent.VK_RIGHT:
            case KeyEvent.VK_KP_RIGHT: return 0x4F;
            case KeyEvent.VK_LEFT:
            case KeyEvent.VK_KP_LEFT: return 0x50;
            case KeyEvent.VK_DOWN:
            case KeyEvent.VK_KP_DOWN: return 0x51;
            case KeyEvent.VK_UP:
            case KeyEvent.VK_KP_UP: return 0x52;
            case KeyEvent.VK_NUM_LOCK: return 0x53;
            case KeyEvent.VK_CONTEXT_MENU: return 0x65;
            default: return -1;
        }
    }

    /** The US-layout position of a key, for Ctrl and Alt combinations without a known character. */
    static int forUsPosition(int keyCode) {
        if (keyCode >= KeyEvent.VK_A && keyCode <= KeyEvent.VK_Z) {
            return 0x04 + keyCode - KeyEvent.VK_A;
        }
        if (keyCode >= KeyEvent.VK_1 && keyCode <= KeyEvent.VK_9) {
            return 0x1E + keyCode - KeyEvent.VK_1;
        }
        switch (keyCode) {
            case KeyEvent.VK_0: return 0x27;
            case KeyEvent.VK_SPACE: return SPACE;
            case KeyEvent.VK_MINUS: return 0x2D;
            case KeyEvent.VK_EQUALS: return 0x2E;
            case KeyEvent.VK_OPEN_BRACKET: return 0x2F;
            case KeyEvent.VK_CLOSE_BRACKET: return 0x30;
            case KeyEvent.VK_BACK_SLASH: return 0x31;
            case KeyEvent.VK_SEMICOLON: return 0x33;
            case KeyEvent.VK_QUOTE: return 0x34;
            case KeyEvent.VK_BACK_QUOTE: return 0x35;
            case KeyEvent.VK_COMMA: return 0x36;
            case KeyEvent.VK_PERIOD: return 0x37;
            case KeyEvent.VK_SLASH: return 0x38;
            case KeyEvent.VK_LESS: return ISO_KEY;
            default: return -1;
        }
    }
}
