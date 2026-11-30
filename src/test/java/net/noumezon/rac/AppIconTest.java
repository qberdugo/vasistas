package net.noumezon.rac;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import javax.imageio.ImageIO;

final class AppIconTest {
    private AppIconTest() {}

    static void testDrawsAnOpaqueTileWithClearCornersAtEverySize() {
        for (AppIcon.Badge badge : AppIcon.Badge.values()) {
            for (int size : new int[] {16, 32, 128, 512}) {
                BufferedImage image = AppIcon.image(size, badge);
                Check.equal(size, image.getWidth());
                Check.equal(size, image.getHeight());
                Check.equal(0, alpha(image, 0, 0));
                Check.equal(0, alpha(image, size - 1, 0));
                Check.equal(255, alpha(image, size / 2, size / 2));
            }
        }
    }

    static void testWritesEveryImageOfAMacIconset() throws Exception {
        File folder = Files.createTempDirectory("app-icon-").toFile();
        try {
            File iconset = new File(folder, "AppIcon.iconset");
            AppIcon.writeIconset(iconset);
            Check.equal(10, iconset.list().length);
            for (int points : new int[] {16, 32, 128, 256, 512}) {
                String name = "icon_" + points + "x" + points;
                Check.equal(points, ImageIO.read(new File(iconset, name + ".png")).getWidth());
                Check.equal(2 * points, ImageIO.read(new File(iconset, name + "@2x.png")).getWidth());
            }
        } finally {
            IO.deleteRecursively(folder);
        }
    }

    private static int alpha(BufferedImage image, int x, int y) {
        return image.getRGB(x, y) >>> 24;
    }
}
