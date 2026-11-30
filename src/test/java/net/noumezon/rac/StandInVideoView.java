package net.noumezon.rac;

import java.awt.image.ColorModel;
import java.awt.image.MemoryImageSource;

/**
 * Decodes as HP's video view does: one MemoryImageSource over a frame
 * buffer, told of each changed rectangle. Tests rename it into HP's package
 * and load it as VendorClassLoader loads HP's view.
 */
public final class StandInVideoView {
    public MemoryImageSource a;
    private final int[] pixels;
    private final int width;

    public StandInVideoView(int width, int height) {
        this.width = width;
        pixels = new int[width * height];
        a = new MemoryImageSource(width, height, ColorModel.getRGBdefault(), pixels, 0, width);
        a.setAnimated(true);
        a.setFullBufferUpdates(false);
        a.newPixels();
    }

    public void paint(int x, int y, int w, int h, int rgb) {
        for (int row = y; row < y + h; row++) {
            for (int column = x; column < x + w; column++) {
                pixels[row * width + column] = 0xFF000000 | rgb;
            }
        }
        a.newPixels(x, y, w, h);
    }
}
