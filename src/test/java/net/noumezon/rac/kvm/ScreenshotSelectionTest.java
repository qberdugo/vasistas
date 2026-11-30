package net.noumezon.rac.kvm;

import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.SystemFlavorMap;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import javax.imageio.ImageIO;
import net.noumezon.rac.Check;

final class ScreenshotSelectionTest {
    private ScreenshotSelectionTest() {}

    static void testTheMacClipboardGetsARealPngAndTiff() throws Exception {
        BufferedImage shot = picture();
        ScreenshotSelection selection = new ScreenshotSelection(shot, true);
        Check.equal(Arrays.asList(ScreenshotSelection.PNG, ScreenshotSelection.TIFF),
                Arrays.asList(selection.getTransferDataFlavors()));

        byte[] png = bytes(selection, ScreenshotSelection.PNG);
        Check.equal("89504e47", hex(png, 4));
        same(shot, ImageIO.read(new ByteArrayInputStream(png)));

        byte[] tiff = bytes(selection, ScreenshotSelection.TIFF);
        String tiffHeader = hex(tiff, 4);
        Check.isTrue(tiffHeader.equals("4d4d002a") || tiffHeader.equals("49492a00"), "a TIFF header: " + tiffHeader);
        same(shot, ImageIO.read(new ByteArrayInputStream(tiff)));

        Check.isTrue(!selection.isDataFlavorSupported(DataFlavor.imageFlavor), "no Java image for Java to convert");
        Check.fails(UnsupportedFlavorException.class, () -> selection.getTransferData(DataFlavor.imageFlavor));
    }

    static void testElsewhereJavaConvertsItsOwnImage() throws Exception {
        BufferedImage shot = picture();
        ScreenshotSelection selection = new ScreenshotSelection(shot, false);
        Check.equal(Collections.singletonList(DataFlavor.imageFlavor), Arrays.asList(selection.getTransferDataFlavors()));
        Check.isTrue(selection.getTransferData(DataFlavor.imageFlavor) == shot, "the screenshot itself");
        Check.fails(UnsupportedFlavorException.class, () -> selection.getTransferData(ScreenshotSelection.PNG));
    }

    static void testThePngAndTiffGoToTheMacClipboardsOwnTypes() {
        ScreenshotSelection.mapToMacTypes();
        SystemFlavorMap map = (SystemFlavorMap) SystemFlavorMap.getDefaultFlavorMap();
        Check.equal(Collections.singletonList("PNG"), map.getNativesForFlavor(ScreenshotSelection.PNG));
        Check.equal(Collections.singletonList("TIFF"), map.getNativesForFlavor(ScreenshotSelection.TIFF));
    }

    private static BufferedImage picture() {
        BufferedImage image = new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                image.setRGB(x, y, (x * 6) << 16 | (y * 8) << 8 | (x + y) * 3);
            }
        }
        return image;
    }

    private static byte[] bytes(ScreenshotSelection selection, DataFlavor flavor) throws Exception {
        try (InputStream in = (InputStream) selection.getTransferData(flavor)) {
            return in.readAllBytes();
        }
    }

    private static void same(BufferedImage expected, BufferedImage actual) {
        Check.isTrue(actual != null, "decodes");
        Check.equal(expected.getWidth() + "x" + expected.getHeight(), actual.getWidth() + "x" + actual.getHeight());
        for (int y = 0; y < expected.getHeight(); y++) {
            for (int x = 0; x < expected.getWidth(); x++) {
                if ((expected.getRGB(x, y) & 0xFFFFFF) != (actual.getRGB(x, y) & 0xFFFFFF)) {
                    Check.equal(Integer.toHexString(expected.getRGB(x, y) & 0xFFFFFF) + " at " + x + "," + y,
                            Integer.toHexString(actual.getRGB(x, y) & 0xFFFFFF) + " at " + x + "," + y);
                }
            }
        }
    }

    private static String hex(byte[] bytes, int count) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < Math.min(count, bytes.length); i++) {
            out.append(String.format("%02x", bytes[i] & 0xFF));
        }
        return out.toString();
    }
}
