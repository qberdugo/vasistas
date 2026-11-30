package net.noumezon.rac.kvm;

import java.awt.Rectangle;

/**
 * Where the remote screen sits in the console view, and which remote pixel a
 * point of the view falls on. View units are logical points; the picture's
 * edges are aligned to device pixels, so a whole zoom stays sharp on HiDPI.
 * Immutable.
 */
final class ScreenMapping {
    final int remoteWidth;
    final int remoteHeight;
    /** The picture's rectangle in the view. */
    final double x;
    final double y;
    final double width;
    final double height;

    private ScreenMapping(int remoteWidth, int remoteHeight, double x, double y, double width, double height) {
        this.remoteWidth = remoteWidth;
        this.remoteHeight = remoteHeight;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    /**
     * Places a remote screen in a view: {@code zoom} is view units per remote
     * pixel, or 0 or less to fit the view, keeping the screen's proportions;
     * {@code deviceScale} is device pixels per view unit (2 on Retina). A
     * picture smaller than the view is centred; a larger one starts at the top left.
     */
    static ScreenMapping place(int viewWidth, int viewHeight, int remoteWidth, int remoteHeight, double zoom,
            double deviceScale) {
        int rw = Math.max(remoteWidth, 1);
        int rh = Math.max(remoteHeight, 1);
        double device = deviceScale > 0 ? deviceScale : 1;
        double scale = zoom > 0 ? zoom : Math.min((double) Math.max(viewWidth, 1) / rw, (double) Math.max(viewHeight, 1) / rh);
        double w = Math.max(snap(rw * scale, device), 1 / device);
        double h = Math.max(snap(rh * scale, device), 1 / device);
        double x = viewWidth > w ? snap((viewWidth - w) / 2, device) : 0;
        double y = viewHeight > h ? snap((viewHeight - h) / 2, device) : 0;
        return new ScreenMapping(rw, rh, x, y, w, h);
    }

    /**
     * The remote column under view column {@code viewX}, clamped to the
     * screen. The picture's first and last view columns map to the screen's
     * first and last pixels, so the pointer reaches every corner at any zoom.
     */
    int remoteX(int viewX) {
        return clamp((int) Math.floor((viewX - x) * remoteWidth / Math.max(width - 1, 1)), remoteWidth);
    }

    int remoteY(int viewY) {
        return clamp((int) Math.floor((viewY - y) * remoteHeight / Math.max(height - 1, 1)), remoteHeight);
    }

    /** Whether the view point is on the picture rather than in the bars around it. */
    boolean contains(int viewX, int viewY) {
        return viewX + 0.5 >= x && viewX + 0.5 < x + width && viewY + 0.5 >= y && viewY + 0.5 < y + height;
    }

    /** The view rectangle covering the given remote pixels, rounded outwards. */
    Rectangle toView(int rx, int ry, int rw, int rh) {
        double sx = width / remoteWidth;
        double sy = height / remoteHeight;
        int left = (int) Math.floor(x + rx * sx);
        int top = (int) Math.floor(y + ry * sy);
        int right = (int) Math.ceil(x + (rx + rw) * sx);
        int bottom = (int) Math.ceil(y + (ry + rh) * sy);
        return new Rectangle(left, top, right - left, bottom - top);
    }

    private static double snap(double value, double device) {
        return Math.round(value * device) / device;
    }

    private static int clamp(int value, int size) {
        return value < 0 ? 0 : value >= size ? size - 1 : value;
    }
}
