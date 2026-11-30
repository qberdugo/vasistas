package net.noumezon.rac.kvm;

import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.SystemFlavorMap;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * A screenshot on the clipboard. Java on macOS writes TIFF bytes under every
 * image type it declares, PNG and JPEG included, so there this encodes the
 * PNG and the TIFF itself and declares no JPEG. Elsewhere Java's own image
 * conversion is right.
 */
final class ScreenshotSelection implements Transferable {
    static final DataFlavor PNG = new DataFlavor("image/png; class=java.io.InputStream", "PNG image");
    static final DataFlavor TIFF = new DataFlavor("image/tiff; class=java.io.InputStream", "TIFF image");

    private final BufferedImage image;
    private final DataFlavor[] flavors;
    private final Map<DataFlavor, byte[]> encoded = new HashMap<DataFlavor, byte[]>();

    ScreenshotSelection(BufferedImage image, boolean encodeHere) {
        this.image = image;
        this.flavors = encodeHere ? new DataFlavor[] {PNG, TIFF} : new DataFlavor[] {DataFlavor.imageFlavor};
    }

    /** The selection for this computer's clipboard. */
    static ScreenshotSelection forClipboard(BufferedImage image) {
        if (Settings.MAC) {
            mapToMacTypes();
        }
        return new ScreenshotSelection(image, Settings.MAC);
    }

    /** "PNG" and "TIFF" are the names Java's macOS clipboard gives public.png and public.tiff. */
    static void mapToMacTypes() {
        SystemFlavorMap map = (SystemFlavorMap) SystemFlavorMap.getDefaultFlavorMap();
        map.setNativesForFlavor(PNG, new String[] {"PNG"});
        map.setNativesForFlavor(TIFF, new String[] {"TIFF"});
    }

    @Override
    public DataFlavor[] getTransferDataFlavors() {
        return flavors.clone();
    }

    @Override
    public boolean isDataFlavorSupported(DataFlavor flavor) {
        for (DataFlavor offered : flavors) {
            if (offered.equals(flavor)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException, IOException {
        if (!isDataFlavorSupported(flavor)) {
            throw new UnsupportedFlavorException(flavor);
        }
        if (DataFlavor.imageFlavor.equals(flavor)) {
            return image;
        }
        return new ByteArrayInputStream(bytes(flavor));
    }

    private synchronized byte[] bytes(DataFlavor flavor) throws IOException {
        byte[] bytes = encoded.get(flavor);
        if (bytes == null) {
            String format = PNG.equals(flavor) ? "png" : "tiff";
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (!ImageIO.write(image, format, out)) {
                throw new IOException("this Java cannot write " + format.toUpperCase(Locale.ROOT));
            }
            bytes = out.toByteArray();
            encoded.put(flavor, bytes);
        }
        return bytes;
    }
}
