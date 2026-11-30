package net.noumezon.rac.kvm;

import java.awt.image.ColorModel;
import java.awt.image.DirectColorModel;
import java.awt.image.IndexColorModel;
import java.awt.image.MemoryImageSource;

/**
 * A {@link MemoryImageSource} that also copies every change it announces into
 * a {@link RemoteScreen}. A console engine's decoder builds these in place of
 * plain ones (VendorClassLoader renames the class in HP's video views), so
 * changes arrive exactly as the decoder reports them, with no polling.
 */
public final class FrameSource extends MemoryImageSource {
    private static volatile RemoteScreen feed;

    final int width;
    final int height;
    private final RemoteScreen screen;
    private volatile Pixels pixels;

    public FrameSource(int w, int h, ColorModel model, byte[] pixels, int offset, int scan) {
        super(w, h, model, pixels, offset, scan);
        this.width = w;
        this.height = h;
        this.pixels = new Pixels(model, pixels, null, offset, scan);
        this.screen = feed;
        if (screen != null) {
            screen.sourceCreated(this);
        }
    }

    public FrameSource(int w, int h, ColorModel model, int[] pixels, int offset, int scan) {
        super(w, h, model, pixels, offset, scan);
        this.width = w;
        this.height = h;
        this.pixels = new Pixels(model, null, pixels, offset, scan);
        this.screen = feed;
        if (screen != null) {
            screen.sourceCreated(this);
        }
    }

    /** The screen that sources built from now on copy into; null for none. */
    public static void feed(RemoteScreen screen) {
        feed = screen;
    }

    /** MemoryImageSource's other {@code newPixels} methods all end here. */
    @Override
    public void newPixels(int x, int y, int w, int h, boolean frameNotify) {
        super.newPixels(x, y, w, h, frameNotify);
        if (screen != null) {
            screen.sourceChanged(this, x, y, w, h);
        }
    }

    @Override
    public void newPixels(byte[] newPixels, ColorModel model, int offset, int scan) {
        pixels = new Pixels(model, newPixels, null, offset, scan);
        super.newPixels(newPixels, model, offset, scan);
    }

    @Override
    public void newPixels(int[] newPixels, ColorModel model, int offset, int scan) {
        pixels = new Pixels(model, null, newPixels, offset, scan);
        super.newPixels(newPixels, model, offset, scan);
    }

    /** Converts {@code w} pixels of row {@code y}, from {@code x}, to 0xRRGGBB values. */
    void readRow(int x, int y, int w, int[] rgb) {
        pixels.read(x, y, w, rgb);
    }

    /** One pixel array with the colour model that reads it. */
    private static final class Pixels {
        private final ColorModel model;
        private final byte[] bytes;
        private final int[] ints;
        private final int offset;
        private final int scan;
        private final int[] palette;
        private final boolean rgb;

        Pixels(ColorModel model, byte[] bytes, int[] ints, int offset, int scan) {
            this.model = model;
            this.bytes = bytes;
            this.ints = ints;
            this.offset = offset;
            this.scan = scan;
            this.palette = bytes != null && model instanceof IndexColorModel ? palette((IndexColorModel) model) : null;
            this.rgb = ints != null && isRgb(model);
        }

        void read(int x, int y, int w, int[] out) {
            int start = offset + y * scan + x;
            if (rgb) {
                System.arraycopy(ints, start, out, 0, w);
            } else if (ints != null) {
                for (int i = 0; i < w; i++) {
                    out[i] = model.getRGB(ints[start + i]);
                }
            } else if (palette != null) {
                for (int i = 0; i < w; i++) {
                    out[i] = palette[bytes[start + i] & 0xFF];
                }
            } else {
                for (int i = 0; i < w; i++) {
                    out[i] = model.getRGB(bytes[start + i] & 0xFF);
                }
            }
        }

        private static int[] palette(IndexColorModel model) {
            int[] palette = new int[256];
            model.getRGBs(palette);
            return palette;
        }

        /** Pixels already laid out as 0x??RRGGBB, which TYPE_INT_RGB takes as they are. */
        private static boolean isRgb(ColorModel model) {
            if (!(model instanceof DirectColorModel)) {
                return false;
            }
            DirectColorModel direct = (DirectColorModel) model;
            return direct.getRedMask() == 0xFF0000 && direct.getGreenMask() == 0xFF00 && direct.getBlueMask() == 0xFF;
        }
    }
}
