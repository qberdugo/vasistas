package net.noumezon.rac.kvm;

import java.awt.EventQueue;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.WritableRaster;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * This app's copy of the remote screen, kept current by a console engine's
 * {@link FrameSource}s. Changes arrive on the engine's decoding thread and are
 * copied at once; listeners hear of them on the event thread, merged into one
 * rectangle per turn of the event loop.
 */
public final class RemoteScreen {
    /** Told on the event thread. */
    public interface Listener {
        /** The remote screen has a new size, or a first one: redraw everything. */
        void screenResized(int width, int height);

        /** Part of the remote screen changed; in remote pixels. */
        void screenChanged(int x, int y, int width, int height);
    }

    private final Object lock = new Object();
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<Listener>();
    private final Runnable delivery = new Runnable() {
        @Override
        public void run() {
            deliver();
        }
    };

    private FrameSource source;
    private BufferedImage image;
    private WritableRaster raster;
    private int[] row = new int[0];
    private int width;
    private int height;
    private boolean resized;
    private int dirtyLeft = Integer.MAX_VALUE;
    private int dirtyTop = Integer.MAX_VALUE;
    private int dirtyRight = Integer.MIN_VALUE;
    private int dirtyBottom = Integer.MIN_VALUE;
    private boolean scheduled;
    private long updates;

    public void addListener(Listener listener) {
        listeners.add(listener);
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    /** The remote screen's width in pixels; 0 before the first frame. */
    public int width() {
        synchronized (lock) {
            return width;
        }
    }

    public int height() {
        synchronized (lock) {
            return height;
        }
    }

    /** How many batches of changes listeners have heard of; frames per second, over time. */
    public long updates() {
        synchronized (lock) {
            return updates;
        }
    }

    /**
     * Draws the screen into the rectangle at ({@code x}, {@code y}), of
     * {@code w} by {@code h} in the graphics' units; false before the first frame.
     */
    public boolean draw(Graphics2D g, double x, double y, double w, double h) {
        synchronized (lock) {
            if (image == null) {
                return false;
            }
            g.drawImage(image, new AffineTransform(w / width, 0, 0, h / height, x, y), null);
            return true;
        }
    }

    /** A copy of the screen as it is now, or null before the first frame. */
    public BufferedImage snapshot() {
        synchronized (lock) {
            if (image == null) {
                return null;
            }
            BufferedImage copy = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            image.copyData(copy.getRaster());
            return copy;
        }
    }

    /** A source was built: the first one becomes the screen; later ones once they update. */
    void sourceCreated(FrameSource created) {
        synchronized (lock) {
            if (source == null) {
                follow(created);
            }
        }
    }

    /** Called by {@code changed} as it announces new pixels in the given rectangle. */
    void sourceChanged(FrameSource changed, int x, int y, int w, int h) {
        synchronized (lock) {
            if (changed != source) {
                follow(changed);
                return;
            }
            copy(x, y, w, h);
        }
    }

    private void follow(FrameSource next) {
        source = next;
        if (image == null || next.width != width || next.height != height) {
            width = next.width;
            height = next.height;
            image = new BufferedImage(Math.max(width, 1), Math.max(height, 1), BufferedImage.TYPE_INT_RGB);
            raster = image.getRaster();
            row = new int[width];
            resized = true;
        }
        copy(0, 0, width, height);
    }

    private void copy(int x, int y, int w, int h) {
        int left = Math.max(x, 0);
        int top = Math.max(y, 0);
        int right = (int) Math.min((long) x + w, width);
        int bottom = (int) Math.min((long) y + h, height);
        if (left >= right || top >= bottom) {
            return;
        }
        for (int line = top; line < bottom; line++) {
            source.readRow(left, line, right - left, row);
            raster.setDataElements(left, line, right - left, 1, row);
        }
        dirtyLeft = Math.min(dirtyLeft, left);
        dirtyTop = Math.min(dirtyTop, top);
        dirtyRight = Math.max(dirtyRight, right);
        dirtyBottom = Math.max(dirtyBottom, bottom);
        if (!scheduled) {
            scheduled = true;
            EventQueue.invokeLater(delivery);
        }
    }

    private void deliver() {
        boolean wasResized;
        int w;
        int h;
        int left;
        int top;
        int right;
        int bottom;
        synchronized (lock) {
            scheduled = false;
            wasResized = resized;
            resized = false;
            w = width;
            h = height;
            left = dirtyLeft;
            top = dirtyTop;
            right = dirtyRight;
            bottom = dirtyBottom;
            dirtyLeft = dirtyTop = Integer.MAX_VALUE;
            dirtyRight = dirtyBottom = Integer.MIN_VALUE;
            if (!wasResized && left >= right) {
                return;
            }
            updates++;
        }
        for (Listener listener : listeners) {
            if (wasResized) {
                listener.screenResized(w, h);
            } else {
                listener.screenChanged(left, top, right - left, bottom - top);
            }
        }
    }
}
