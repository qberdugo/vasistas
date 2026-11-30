package net.noumezon.rac.kvm;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * A keyboard connection to the card. Pressing and releasing take USB HID
 * usages, the same values the vendor viewer's own translation tables produce.
 */
abstract class KeyboardChannel {
    private static final String VIDEO_KEY_LISTENER = "com.avocent.kvm.c.ab";
    private static final String MACRO_KEY_LISTENER = "com.avocent.kvm.c.t";
    private static final String KEYBOARD = "com.avocent.kvm.c.kb";
    private static volatile boolean warned;

    abstract void press(int usage) throws Exception;

    abstract void release(int usage) throws Exception;

    /** The keyboard of a console engine. */
    static KeyboardChannel forEngine(final ConsoleEngine engine) {
        return new KeyboardChannel() {
            @Override
            void press(int usage) {
                engine.pressKey(usage);
            }

            @Override
            void release(int usage) {
                engine.releaseKey(usage);
            }
        };
    }

    /**
     * The vendor viewer's channel behind the key listener it puts on its video
     * panel, or null for any other listener or vendor version.
     */
    static KeyboardChannel forListener(Object listener) {
        try {
            Class<?> video = superclassNamed(listener.getClass(), VIDEO_KEY_LISTENER);
            if (video != null) {
                Field session = accessible(video.getDeclaredField("a"));
                Field connection = accessible(session.getType().getDeclaredField("c"));
                Method keyboard = connection.getType().getMethod("d");
                return checked(new Vendor(listener, new Field[] {session, connection}, keyboard,
                        keyboard.getReturnType()), keyboard.getReturnType());
            }
            Class<?> macro = superclassNamed(listener.getClass(), MACRO_KEY_LISTENER);
            if (macro != null) {
                Field keyboard = accessible(macro.getDeclaredField("a"));
                return checked(new Vendor(listener, new Field[] {keyboard}, null, keyboard.getType()),
                        keyboard.getType());
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            if (!warned) {
                warned = true;
                System.err.println("vasistas: keyboard translation does not support this viewer version: " + e);
            }
        }
        return null;
    }

    private static KeyboardChannel checked(KeyboardChannel channel, Class<?> keyboard) {
        return keyboard.getName().equals(KEYBOARD) ? channel : null;
    }

    private static Class<?> superclassNamed(Class<?> c, String name) {
        for (; c != null; c = c.getSuperclass()) {
            if (c.getName().equals(name)) {
                return c;
            }
        }
        return null;
    }

    private static Field accessible(Field field) {
        field.setAccessible(true);
        return field;
    }

    /** Reached through the vendor's key listener, by reflection. */
    private static final class Vendor extends KeyboardChannel {
        private final Object listener;
        private final Field[] path;
        private final Method lookup;
        private final Method press;
        private final Method release;

        Vendor(Object listener, Field[] path, Method lookup, Class<?> keyboard) throws NoSuchMethodException {
            this.listener = listener;
            this.path = path;
            this.lookup = lookup;
            this.press = keyboard.getMethod("a", int.class);
            this.release = keyboard.getMethod("b", int.class);
        }

        @Override
        void press(int usage) throws Exception {
            Object keyboard = keyboard();
            if (keyboard != null) {
                press.invoke(keyboard, usage);
            }
        }

        @Override
        void release(int usage) throws Exception {
            Object keyboard = keyboard();
            if (keyboard != null) {
                release.invoke(keyboard, usage);
            }
        }

        /** Null until the viewer is connected. */
        private Object keyboard() throws ReflectiveOperationException {
            Object o = listener;
            for (Field field : path) {
                o = field.get(o);
                if (o == null) {
                    return null;
                }
            }
            return lookup == null ? o : lookup.invoke(o);
        }
    }
}
