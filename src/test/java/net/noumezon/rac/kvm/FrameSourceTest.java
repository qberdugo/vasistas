package net.noumezon.rac.kvm;

import java.awt.EventQueue;
import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;
import java.awt.image.DirectColorModel;
import java.awt.image.IndexColorModel;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.noumezon.rac.Check;

final class FrameSourceTest {
    private FrameSourceTest() {}

    static void testIntPixelsInTheDefaultRgbModelReachTheScreen() throws Exception {
        Recorder seen = new Recorder();
        RemoteScreen screen = screen(seen);
        int[] pixels = new int[4 * 3];
        FrameSource source = feeding(screen, new Builder() {
            @Override
            public FrameSource build() {
                return new FrameSource(4, 3, ColorModel.getRGBdefault(), pixels, 0, 4);
            }
        });
        Check.equal(4, screen.width());
        Check.equal(3, screen.height());
        pixels[1 * 4 + 2] = 0xFF123456;
        source.newPixels(2, 1, 1, 1);
        flush();
        Check.equal(0x123456, rgb(screen, 2, 1));
        Check.equal(0, rgb(screen, 0, 0));
        Check.equal(Arrays.asList("resized 4x3", "changed 2,1 1x1"), seen.events);
    }

    static void testBytePixelsWithAPaletteReachTheScreen() throws Exception {
        RemoteScreen screen = screen(new Recorder());
        byte[] red = {0, (byte) 0xFF, 0, 0x10};
        byte[] green = {0, 0, (byte) 0xFF, 0x20};
        byte[] blue = {0, 0, 0, 0x30};
        IndexColorModel palette = new IndexColorModel(8, 4, red, green, blue);
        byte[] pixels = new byte[5 * 2];
        FrameSource source = feeding(screen, new Builder() {
            @Override
            public FrameSource build() {
                return new FrameSource(5, 2, palette, pixels, 0, 5);
            }
        });
        pixels[0] = 1;
        pixels[5 + 3] = 2;
        pixels[5 + 4] = 3;
        source.newPixels(0, 0, 5, 2);
        flush();
        Check.equal(0xFF0000, rgb(screen, 0, 0));
        Check.equal(0x00FF00, rgb(screen, 3, 1));
        Check.equal(0x102030, rgb(screen, 4, 1));
        Check.equal(0, rgb(screen, 1, 0));
    }

    static void testOtherColourModelsAreConverted() throws Exception {
        RemoteScreen screen = screen(new Recorder());
        DirectColorModel rgb565 = new DirectColorModel(16, 0xF800, 0x07E0, 0x001F);
        int[] pixels = new int[2 * 2];
        FrameSource source = feeding(screen, new Builder() {
            @Override
            public FrameSource build() {
                return new FrameSource(2, 2, rgb565, pixels, 0, 2);
            }
        });
        pixels[3] = 0xF800;
        source.newPixels(1, 1, 1, 1);
        flush();
        Check.equal(0xFF0000, rgb(screen, 1, 1));
    }

    static void testChangesBeforeARepaintMergeIntoOne() throws Exception {
        final Recorder seen = new Recorder();
        final RemoteScreen screen = screen(seen);
        final int[] pixels = new int[10 * 10];
        final FrameSource source = feeding(screen, new Builder() {
            @Override
            public FrameSource build() {
                return new FrameSource(10, 10, ColorModel.getRGBdefault(), pixels, 0, 10);
            }
        });
        seen.events.clear();
        EventQueue.invokeAndWait(new Runnable() {
            @Override
            public void run() {
                source.newPixels(1, 2, 2, 2);
                source.newPixels(6, 7, 3, 1);
            }
        });
        flush();
        Check.equal(Arrays.asList("changed 1,2 8x6"), seen.events);
        Check.equal(2L, screen.updates());
    }

    static void testEveryNewPixelsVariantCopies() throws Exception {
        RemoteScreen screen = screen(new Recorder());
        final int[] first = new int[3 * 2];
        FrameSource source = feeding(screen, new Builder() {
            @Override
            public FrameSource build() {
                return new FrameSource(3, 2, ColorModel.getRGBdefault(), first, 0, 3);
            }
        });
        Arrays.fill(first, 0xFF0000FF);
        source.newPixels();
        flush();
        Check.equal(0x0000FF, rgb(screen, 2, 1));

        int[] second = new int[3 * 2];
        Arrays.fill(second, 0xFF00FF00);
        source.newPixels(second, ColorModel.getRGBdefault(), 0, 3);
        flush();
        Check.equal(0x00FF00, rgb(screen, 0, 0));

        byte[] indexed = new byte[3 * 2];
        indexed[4] = 1;
        source.newPixels(indexed, new IndexColorModel(8, 2, new byte[] {0, 9}, new byte[] {0, 8}, new byte[] {0, 7}), 0, 3);
        flush();
        Check.equal(0x090807, rgb(screen, 1, 1));
        Check.equal(0, rgb(screen, 0, 0));
    }

    static void testANewSourceOfAnotherSizeResizesTheScreen() throws Exception {
        Recorder seen = new Recorder();
        RemoteScreen screen = screen(seen);
        feeding(screen, new Builder() {
            @Override
            public FrameSource build() {
                return new FrameSource(4, 3, ColorModel.getRGBdefault(), new int[12], 0, 4);
            }
        });
        final int[] large = new int[8 * 6];
        FrameSource resized = feeding(screen, new Builder() {
            @Override
            public FrameSource build() {
                return new FrameSource(8, 6, ColorModel.getRGBdefault(), large, 0, 8);
            }
        });
        Check.equal(4, screen.width());
        large[5 * 8 + 7] = 0xFFABCDEF;
        resized.newPixels(7, 5, 1, 1);
        flush();
        Check.equal(8, screen.width());
        Check.equal(6, screen.height());
        Check.equal(0xABCDEF, rgb(screen, 7, 5));
        Check.equal(Arrays.asList("resized 4x3", "resized 8x6"), seen.events);
    }

    /** HP has two video views on one decoder; only the one it draws into updates. */
    static void testTheScreenFollowsTheSourceThatUpdates() throws Exception {
        RemoteScreen screen = screen(new Recorder());
        final int[] shared = new int[2 * 2];
        final FrameSource hidden = feeding(screen, new Builder() {
            @Override
            public FrameSource build() {
                return new FrameSource(2, 2, ColorModel.getRGBdefault(), new int[4], 0, 2);
            }
        });
        FrameSource drawn = feeding(screen, new Builder() {
            @Override
            public FrameSource build() {
                return new FrameSource(2, 2, ColorModel.getRGBdefault(), shared, 0, 2);
            }
        });
        shared[0] = 0xFF445566;
        drawn.newPixels(0, 0, 1, 1);
        flush();
        Check.equal(0x445566, rgb(screen, 0, 0));
        shared[3] = 0xFF778899;
        drawn.newPixels(1, 1, 1, 1);
        flush();
        Check.equal(0x778899, rgb(screen, 1, 1));
        Check.isTrue(hidden != drawn, "two sources");
    }

    static void testSnapshotsAreCopies() throws Exception {
        RemoteScreen screen = screen(new Recorder());
        Check.equal(null, screen.snapshot());
        final int[] pixels = new int[4];
        FrameSource source = feeding(screen, new Builder() {
            @Override
            public FrameSource build() {
                return new FrameSource(2, 2, ColorModel.getRGBdefault(), pixels, 0, 2);
            }
        });
        pixels[0] = 0xFF010203;
        source.newPixels(0, 0, 1, 1);
        BufferedImage shot = screen.snapshot();
        shot.setRGB(0, 0, 0xFFFFFF);
        Check.equal(0x010203, rgb(screen, 0, 0));
    }

    static void testSourcesBuiltWithoutAFeedStayPlain() {
        FrameSource.feed(null);
        FrameSource source = new FrameSource(2, 2, ColorModel.getRGBdefault(), new int[4], 0, 2);
        source.newPixels(0, 0, 2, 2);
        source.newPixels();
    }

    private interface Builder {
        FrameSource build();
    }

    private static FrameSource feeding(RemoteScreen screen, Builder builder) throws Exception {
        FrameSource.feed(screen);
        try {
            return builder.build();
        } finally {
            FrameSource.feed(null);
            flush();
        }
    }

    private static RemoteScreen screen(Recorder listener) {
        RemoteScreen screen = new RemoteScreen();
        screen.addListener(listener);
        return screen;
    }

    private static int rgb(RemoteScreen screen, int x, int y) {
        return screen.snapshot().getRGB(x, y) & 0xFFFFFF;
    }

    private static void flush() throws Exception {
        EventQueue.invokeAndWait(new Runnable() {
            @Override
            public void run() {
            }
        });
    }

    private static final class Recorder implements RemoteScreen.Listener {
        final List<String> events = new ArrayList<String>();

        @Override
        public void screenResized(int width, int height) {
            events.add("resized " + width + "x" + height);
        }

        @Override
        public void screenChanged(int x, int y, int width, int height) {
            events.add("changed " + x + "," + y + " " + width + "x" + height);
        }
    }
}
