package net.noumezon.rac.kvm;

import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.swing.JPanel;
import net.noumezon.rac.Check;

/** Runs against HP's avctKVM.jar from the card, when RAC_TEST_VENDOR_KVM points at a copy. */
final class VendorKvmTest {
    private VendorKvmTest() {}

    static void testChannelBehindTheVideoKeyListener() throws Exception {
        URLClassLoader loader = loader();
        try {
            List<String> calls = new ArrayList<String>();
            Class<?> session = loader.loadClass("com.avocent.kvm.c.y");
            Object state = session.getConstructor().newInstance();
            Field connection = session.getDeclaredField("c");
            connection.setAccessible(true);
            connection.set(state, connection(loader, keyboard(loader, calls)));
            Constructor<?> listenerType = loader.loadClass("com.avocent.kvm.c.ab").getDeclaredConstructor(session);
            listenerType.setAccessible(true);
            KeyListener listener = (KeyListener) listenerType.newInstance(state);

            JPanel video = new JPanel();
            video.addKeyListener(listener);
            KeyboardChannel channel = VendorKvm.channelFor(video);
            Check.isTrue(channel != null, "found the keyboard channel");
            channel.press(0x14);
            channel.release(0x14);
            Check.equal(Arrays.asList("+14", "-14"), calls);

            connection.set(state, null);
            channel.press(0x04);
            Check.equal(2, calls.size());
        } finally {
            loader.close();
        }
    }

    static void testDispatcherTypesThroughTheViewer() throws Exception {
        URLClassLoader loader = loader();
        try {
            List<String> calls = java.util.Collections.synchronizedList(new ArrayList<String>());
            Class<?> session = loader.loadClass("com.avocent.kvm.c.y");
            Object state = session.getConstructor().newInstance();
            Field connection = session.getDeclaredField("c");
            connection.setAccessible(true);
            connection.set(state, connection(loader, keyboard(loader, calls)));
            Constructor<?> listenerType = loader.loadClass("com.avocent.kvm.c.ab").getDeclaredConstructor(session);
            listenerType.setAccessible(true);
            JPanel video = new JPanel();
            video.addKeyListener((KeyListener) listenerType.newInstance(state));

            Settings settings = new Settings();
            settings.layout = RemoteLayout.forId("fr");
            settings.translate = true;
            settings.optionAsAlt = false;
            KvmKeyboard keyboard = new KvmKeyboard(settings);
            long now = System.currentTimeMillis();
            Check.isTrue(keyboard.dispatchKeyEvent(new KeyEvent(video, KeyEvent.KEY_PRESSED, now, 0,
                    KeyEvent.VK_A, 'a', KeyEvent.KEY_LOCATION_STANDARD)), "took the key press");
            keyboard.dispatchKeyEvent(new KeyEvent(video, KeyEvent.KEY_TYPED, now, 0,
                    KeyEvent.VK_UNDEFINED, 'a', KeyEvent.KEY_LOCATION_UNKNOWN));
            keyboard.dispatchKeyEvent(new KeyEvent(video, KeyEvent.KEY_RELEASED, now, 0,
                    KeyEvent.VK_A, 'a', KeyEvent.KEY_LOCATION_STANDARD));
            Check.isTrue(!keyboard.dispatchKeyEvent(new KeyEvent(new JPanel(), KeyEvent.KEY_PRESSED, now, 0,
                    KeyEvent.VK_A, 'a', KeyEvent.KEY_LOCATION_STANDARD)), "left other components alone");
            for (int i = 0; i < 200 && calls.size() < 2; i++) {
                Thread.sleep(10);
            }
            Check.equal(Arrays.asList("+14", "-14"), calls);
        } finally {
            loader.close();
        }
    }

    static void testChannelBehindTheMacroKeyListener() throws Exception {
        URLClassLoader loader = loader();
        try {
            List<String> calls = new ArrayList<String>();
            Class<?> type = loader.loadClass("com.avocent.kvm.c.t");
            Object listener = type.getConstructor().newInstance();
            type.getMethod("a", loader.loadClass("com.avocent.kvm.c.kb")).invoke(listener, keyboard(loader, calls));
            KeyboardChannel channel = KeyboardChannel.forListener(listener);
            Check.isTrue(channel != null, "found the keyboard channel");
            channel.press(0xE1);
            Check.equal(Arrays.asList("+E1"), calls);
        } finally {
            loader.close();
        }
    }

    static void testOtherListenersAreLeftAlone() {
        Check.equal(null, KeyboardChannel.forListener(new java.awt.event.KeyAdapter() {}));
        Check.equal(null, VendorKvm.channelFor(new JPanel()));
    }

    private static URLClassLoader loader() throws Exception {
        String path = System.getenv("RAC_TEST_VENDOR_KVM");
        if (path == null || path.isEmpty()) {
            Check.skip("set RAC_TEST_VENDOR_KVM to a copy of the card's avctKVM.jar");
        }
        return new URLClassLoader(new URL[] {new File(path).toURI().toURL()}, null);
    }

    private static Object keyboard(ClassLoader loader, final List<String> calls) throws Exception {
        return Proxy.newProxyInstance(loader, new Class<?>[] {loader.loadClass("com.avocent.kvm.c.kb")},
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] args) {
                        if (args != null && args.length == 1 && args[0] instanceof Integer) {
                            calls.add((method.getName().equals("a") ? "+" : "-") + String.format("%02X", args[0]));
                        }
                        return null;
                    }
                });
    }

    private static Object connection(ClassLoader loader, final Object keyboard) throws Exception {
        return Proxy.newProxyInstance(loader, new Class<?>[] {loader.loadClass("com.avocent.kvm.c.v")},
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] args) {
                        return method.getName().equals("d") && args == null ? keyboard : null;
                    }
                });
    }
}
