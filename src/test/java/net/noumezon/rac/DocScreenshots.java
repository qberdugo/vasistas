package net.noumezon.rac;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.LookAndFeel;
import javax.swing.RepaintManager;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import net.noumezon.rac.kvm.ModernConsole;

/**
 * Draws the README's pictures into a folder: the start window, the console
 * window around a demo screen with a launcher serving an ISO, its virtual
 * media panel, Copy Text's window over a login, and the logo. No card,
 * server or saved setting appears in them. Needs a display, but shows no
 * window. After ./build.sh:
 * <pre>
 * java -Dapple.awt.UIElement=true -cp build/test-classes:build/classes:build/stubs \
 *     net.noumezon.rac.DocScreenshots docs/images
 * </pre>
 */
public final class DocScreenshots {
    /** Pixels per point, as on a Retina screen. */
    public static final int SCALE = 2;

    private static final int TITLE_BAR = 28;
    private static final int CORNER = 10;

    private DocScreenshots() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            System.err.println("usage: DocScreenshots FOLDER");
            System.exit(2);
        }
        final File dir = new File(args[0]);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("cannot create " + dir);
        }
        System.setProperty("flatlaf.useNativeLibrary", "false");
        UIManager.setLookAndFeel((LookAndFeel) Class.forName("com.formdev.flatlaf.themes.FlatMacLightLaf")
                .getDeclaredConstructor().newInstance());
        SwingUtilities.invokeAndWait(() -> {
            try {
                JDialog dialog = new StartWindow.Form("192.0.2.10", true, null).pane()
                        .createDialog(null, StartWindow.TITLE);
                dialog.pack();
                write(window(StartWindow.TITLE, paint(dialog.getContentPane())), new File(dir, "start-window.png"));
                dialog.dispose();
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });
        String handshake = ViewerTls.describe("TLSv1", "SSL_RSA_WITH_3DES_EDE_CBC_SHA", true);
        ModernConsole.encrypted(ViewerMain.encryptionSummary(handshake), handshake);
        net.noumezon.rac.kvm.DocConsoleScreenshots.render(dir);
        write(AppIcon.image(256, AppIcon.Badge.CONSOLE), new File(dir, "icon.png"));
        System.exit(0);
    }

    /** {@code component}, laid out at its current size, drawn at {@link #SCALE}. */
    public static BufferedImage paint(Component component) {
        BufferedImage image = new BufferedImage(component.getWidth() * SCALE, component.getHeight() * SCALE,
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.scale(SCALE, SCALE);
        RepaintManager repaints = RepaintManager.currentManager(component);
        boolean buffered = repaints.isDoubleBufferingEnabled();
        repaints.setDoubleBufferingEnabled(false);
        try {
            if (component instanceof JComponent) {
                ((JComponent) component).setOpaque(true);
            }
            component.paint(g);
        } finally {
            repaints.setDoubleBufferingEnabled(buffered);
            g.dispose();
        }
        return image;
    }

    /** {@code content} in a plain light window frame titled {@code title}, with rounded corners. */
    public static BufferedImage window(String title, BufferedImage content) {
        int bar = TITLE_BAR * SCALE;
        int width = content.getWidth();
        int height = content.getHeight() + bar;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        RoundRectangle2D outline = new RoundRectangle2D.Float(0, 0, width, height, CORNER * 2 * SCALE,
                CORNER * 2 * SCALE);
        g.setClip(outline);
        g.setColor(new Color(0xE9E9E9));
        g.fillRect(0, 0, width, bar);
        g.setColor(new Color(0xD2D2D2));
        g.fillRect(0, bar - SCALE, width, SCALE);
        g.drawImage(content, 0, bar, null);
        int[] lights = {0xFF5F57, 0xFEBC2E, 0x28C840};
        for (int i = 0; i < lights.length; i++) {
            float x = (14 + 20 * i) * SCALE;
            float y = (TITLE_BAR / 2f - 6) * SCALE;
            g.setColor(new Color(lights[i]));
            g.fill(new Ellipse2D.Float(x, y, 12 * SCALE, 12 * SCALE));
        }
        g.setFont(new Font(Font.DIALOG, Font.BOLD, 13 * SCALE));
        FontMetrics metrics = g.getFontMetrics();
        g.setColor(new Color(0x4D4D4D));
        g.drawString(title, (width - metrics.stringWidth(title)) / 2,
                (bar - metrics.getHeight()) / 2 + metrics.getAscent());
        g.setClip(null);
        g.setColor(new Color(0, 0, 0, 70));
        g.setStroke(new BasicStroke(SCALE));
        g.draw(new RoundRectangle2D.Float(SCALE / 2f, SCALE / 2f, width - SCALE, height - SCALE, CORNER * 2 * SCALE,
                CORNER * 2 * SCALE));
        g.dispose();
        return image;
    }

    public static void write(BufferedImage image, File file) throws IOException {
        ImageIO.write(image, "png", file);
        System.out.println("wrote " + file + " (" + image.getWidth() + " x " + image.getHeight() + ")");
    }
}
