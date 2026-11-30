package net.noumezon.rac.kvm;

import java.awt.Desktop;
import java.awt.EventQueue;
import java.awt.Window;
import java.awt.desktop.QuitEvent;
import java.awt.desktop.QuitHandler;
import java.awt.desktop.QuitResponse;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * The desktop's own window commands, where Java reaches them: the
 * application's Quit command, and macOS's full screen. Java has full screen
 * only in com.apple.eawt, which the launcher opens to the viewer JVM; the
 * compiler does not open it, so it is reached by name.
 */
final class NativeWindowing {
    /** Told on the event thread whenever a window enters or leaves full screen, however it did. */
    interface FullScreenListener {
        void fullScreenChanged(boolean on);
    }

    private NativeWindowing() {}

    /**
     * macOS's own full screen for {@code window}, the green button's: returns
     * what toggles it, or null where Java does not reach it.
     */
    static Runnable nativeFullScreen(final Window window, final FullScreenListener listener) {
        try {
            Class<?> eawt = Class.forName("com.apple.eawt.Application");
            final Object application = eawt.getMethod("getApplication").invoke(null);
            final Method toggle = eawt.getMethod("requestToggleFullScreen", Window.class);
            Class<?> utilities = Class.forName("com.apple.eawt.FullScreenUtilities");
            Class<?> listenerType = Class.forName("com.apple.eawt.FullScreenListener");
            utilities.getMethod("setWindowCanFullScreen", Window.class, boolean.class).invoke(null, window, true);
            Object proxy = Proxy.newProxyInstance(NativeWindowing.class.getClassLoader(), new Class<?>[] {listenerType},
                    new InvocationHandler() {
                        @Override
                        public Object invoke(Object proxy, Method method, Object[] args) {
                            if (method.getName().equals("windowEnteredFullScreen")) {
                                tell(listener, true);
                            } else if (method.getName().equals("windowExitedFullScreen")) {
                                tell(listener, false);
                            } else if (method.getDeclaringClass() == Object.class) {
                                return objectMethod(proxy, method, args);
                            }
                            return null;
                        }
                    });
            utilities.getMethod("addFullScreenListenerTo", Window.class, listenerType).invoke(null, window, proxy);
            return new Runnable() {
                @Override
                public void run() {
                    try {
                        toggle.invoke(application, window);
                    } catch (Exception e) {
                        System.err.println("vasistas: macOS did not switch full screen: " + e);
                    }
                }
            };
        } catch (Exception | LinkageError e) {
            return null;
        }
    }

    private static void tell(final FullScreenListener listener, final boolean on) {
        if (EventQueue.isDispatchThread()) {
            listener.fullScreenChanged(on);
        } else {
            EventQueue.invokeLater(new Runnable() {
                @Override
                public void run() {
                    listener.fullScreenChanged(on);
                }
            });
        }
    }

    /** Makes the application's Quit command run {@code close} instead of exiting at once; false where it cannot. */
    static boolean onQuit(final Runnable close) {
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.APP_QUIT_HANDLER)) {
            return false;
        }
        Desktop.getDesktop().setQuitHandler(new QuitHandler() {
            @Override
            public void handleQuitRequestWith(QuitEvent event, QuitResponse response) {
                response.cancelQuit();
                EventQueue.invokeLater(close);
            }
        });
        return true;
    }

    /** What a proxy answers to Object's own methods. */
    private static Object objectMethod(Object proxy, Method method, Object[] args) {
        if (method.getName().equals("equals") && args != null && args.length == 1) {
            return proxy == args[0];
        }
        if (method.getName().equals("hashCode")) {
            return System.identityHashCode(proxy);
        }
        if (method.getName().equals("toString")) {
            return "vasistas handler";
        }
        return null;
    }
}
