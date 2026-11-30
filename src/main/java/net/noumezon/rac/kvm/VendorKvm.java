package net.noumezon.rac.kvm;

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.event.KeyListener;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.RenderedImage;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;

/** Finds the vendor viewer's keyboard channel and screen image in its Swing components. */
final class VendorKvm {
    private static final String VIDEO_VIEW = "com.avocent.kvm.c.jb";
    private static final Map<Component, KeyboardChannel> CHANNELS = new WeakHashMap<Component, KeyboardChannel>();

    private VendorKvm() {}

    /** The keyboard channel of a component the viewer sends keys from, or null. Call on the event thread. */
    static KeyboardChannel channelFor(Component component) {
        if (component == null) {
            return null;
        }
        KeyboardChannel channel = CHANNELS.get(component);
        if (channel == null) {
            for (KeyListener listener : component.getKeyListeners()) {
                if (listener.getClass().getName().startsWith("com.avocent.")) {
                    channel = KeyboardChannel.forListener(listener);
                    if (channel != null) {
                        CHANNELS.put(component, channel);
                        break;
                    }
                }
            }
        }
        return channel;
    }

    static KeyboardChannel findChannel(Component root) {
        KeyboardChannel channel = channelFor(root);
        if (channel == null && root instanceof Container) {
            for (Component child : ((Container) root).getComponents()) {
                channel = findChannel(child);
                if (channel != null) {
                    break;
                }
            }
        }
        return channel;
    }

    /** A copy of the remote screen at its native resolution, or null before the first frame. */
    static BufferedImage screenImage(Component root) {
        Component video = videoView(root);
        if (video == null) {
            return null;
        }
        try {
            Method frame = interfaceNamed(video.getClass(), VIDEO_VIEW).getMethod("d");
            RenderedImage image = (RenderedImage) frame.invoke(video);
            if (image != null && image.getWidth() > 0 && image.getHeight() > 0) {
                BufferedImage copy = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
                Graphics2D g = copy.createGraphics();
                g.drawRenderedImage(image, new AffineTransform());
                g.dispose();
                return copy;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            System.err.println("vasistas: falling back to a window capture: " + e);
        }
        if (video.getWidth() <= 0 || video.getHeight() <= 0) {
            return null;
        }
        BufferedImage shot = new BufferedImage(video.getWidth(), video.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = shot.createGraphics();
        video.paint(g);
        g.dispose();
        return shot;
    }

    /** The viewer's video panel in {@code root}, preferring one on screen; null if there is none. */
    static Component videoView(Component root) {
        Component showing = findVideo(root, true);
        return showing != null ? showing : findVideo(root, false);
    }

    private static Component findVideo(Component c, boolean showing) {
        if (interfaceNamed(c.getClass(), VIDEO_VIEW) != null && (!showing || c.isShowing())) {
            return c;
        }
        if (c instanceof Container) {
            for (Component child : ((Container) c).getComponents()) {
                Component found = findVideo(child, showing);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static Class<?> interfaceNamed(Class<?> c, String name) {
        for (; c != null; c = c.getSuperclass()) {
            for (Class<?> i : c.getInterfaces()) {
                if (i.getName().equals(name)) {
                    return i;
                }
            }
        }
        return null;
    }
}
