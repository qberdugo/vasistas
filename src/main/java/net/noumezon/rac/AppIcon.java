package net.noumezon.rac;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GraphicsEnvironment;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Taskbar;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;

/**
 * The app's logo, drawn in code so it is sharp at every size: a MicroServer's
 * front on a blue tile, with the remote console's window in front of it, or a
 * disc for the virtual media viewer. Laid out on Apple's 1024-point icon grid.
 */
final class AppIcon {
    enum Badge { CONSOLE, DISC }

    /** Large enough for the Dock's biggest tiles on a Retina screen. */
    private static final int DOCK_SIZE = 512;
    private static final double GRID = 1024;
    private static final Shape TILE = round(100, 100, 824, 824, 185);

    private AppIcon() {}

    /** Writes the logo as an .iconset folder, for {@code iconutil -c icns}. */
    public static void main(String[] args) throws IOException {
        if (args.length != 1) {
            System.err.println("usage: AppIcon FOLDER.iconset");
            System.exit(2);
        }
        writeIconset(new File(args[0]));
    }

    static void writeIconset(File folder) throws IOException {
        if (!folder.isDirectory() && !folder.mkdirs()) {
            throw new IOException("cannot create " + folder);
        }
        for (int points : new int[] {16, 32, 128, 256, 512}) {
            String name = "icon_" + points + "x" + points;
            ImageIO.write(image(points, Badge.CONSOLE), "png", new File(folder, name + ".png"));
            ImageIO.write(image(2 * points, Badge.CONSOLE), "png", new File(folder, name + "@2x.png"));
        }
    }

    /** Makes the logo this JVM's Dock icon, on macOS. Returns whether it did. */
    static boolean showInDock(Badge badge) {
        if (!Appearance.isMac() || GraphicsEnvironment.isHeadless()) {
            return false;
        }
        if (!Taskbar.isTaskbarSupported() || !Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)) {
            return false;
        }
        Taskbar.getTaskbar().setIconImage(image(DOCK_SIZE, badge));
        return true;
    }

    static BufferedImage image(int size, Badge badge) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.scale(size / GRID, size / GRID);
            tile(g);
            server(g);
            if (badge == Badge.DISC) {
                disc(g);
            } else {
                console(g);
            }
        } finally {
            g.dispose();
        }
        return image;
    }

    private static void tile(Graphics2D g) {
        shadow(g, TILE, 12, 20, new Color(0, 0, 0, 90));
        g.setPaint(vertical(100, 924, rgb(0x4DA6FF), rgb(0x2C7BEF), rgb(0x1A4CC4)));
        g.fill(TILE);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(512, 40), 640, new float[] {0, 1},
                new Color[] {new Color(255, 255, 255, 80), new Color(255, 255, 255, 0)}));
        g.fill(TILE);
    }

    /** The MicroServer's front: optical bay and power button, then the honeycomb door. */
    private static void server(Graphics2D g) {
        Shape body = round(202, 204, 420, 548, 52);
        shadow(g, body, 18, 26, new Color(0, 0, 0, 120));
        g.setPaint(vertical(204, 752, rgb(0x4A515C), rgb(0x2C3139), rgb(0x1B1E23)));
        g.fill(body);
        g.setStroke(new BasicStroke(4));
        g.setPaint(vertical(204, 752, new Color(255, 255, 255, 90), new Color(255, 255, 255, 10)));
        g.draw(round(204, 206, 416, 544, 50));

        g.setColor(rgb(0x121418));
        g.fill(round(250, 282, 248, 18, 9));
        g.setColor(new Color(255, 255, 255, 40));
        g.fill(round(250, 302, 248, 3, 1.5));
        g.setPaint(new RadialGradientPaint(new Point2D.Double(564, 291), 46, new float[] {0, 1},
                new Color[] {new Color(80, 200, 255, 150), new Color(80, 200, 255, 0)}));
        g.fill(circle(564, 291, 46));
        g.setColor(rgb(0x121418));
        g.fill(circle(564, 291, 24));
        g.setPaint(new RadialGradientPaint(new Point2D.Double(560, 286), 18, new float[] {0, 1},
                new Color[] {rgb(0xD8F6FF), rgb(0x2EA6FF)}));
        g.fill(circle(564, 291, 17));

        RoundRectangle2D door = round(234, 352, 356, 368, 34);
        g.setColor(rgb(0x1A1D22));
        g.fill(door);
        honeycomb(g, door);
    }

    /**
     * Hexagonal holes 11 points apart, centred in {@code door}: an odd number
     * of rows, alternately one hole wider, so the pattern is symmetric.
     */
    private static void honeycomb(Graphics2D g, RoundRectangle2D door) {
        double r = 19;
        double pitchX = Math.sqrt(3) * r + 11;
        double pitchY = pitchX * Math.sqrt(3) / 2;
        int wide = (int) ((door.getWidth() - 2 * 20 - Math.sqrt(3) * r) / pitchX) + 1;
        int rows = (int) ((door.getHeight() - 2 * 10 - 2 * r) / pitchY) / 2 * 2 + 1;
        double top = door.getCenterY() - (rows - 1) * pitchY / 2;
        Area inside = new Area(door);
        for (int row = 0; row < rows; row++) {
            int holes = row % 2 == 0 ? wide : wide - 1;
            for (int i = 0; i < holes; i++) {
                double x = door.getCenterX() + (i - (holes - 1) / 2.0) * pitchX;
                double y = top + row * pitchY;
                Shape hole = hexagon(x, y, r);
                if (!inside.contains(hole.getBounds2D())) {
                    continue;
                }
                g.setColor(new Color(255, 255, 255, 30));
                g.fill(hexagon(x, y + 2.5, r));
                g.setColor(rgb(0x0C0E11));
                g.fill(hole);
            }
        }
    }

    /** The remote console: a window showing a prompt. */
    private static void console(Graphics2D g) {
        Shape frame = round(470, 528, 352, 292, 36);
        shadow(g, frame, 20, 30, new Color(0, 0, 0, 130));
        g.setPaint(vertical(528, 820, rgb(0xFFFFFF), rgb(0xDDE3EB)));
        g.fill(frame);
        int[] lights = {0xFF5F57, 0xFEBC2E, 0x28C840};
        for (int i = 0; i < lights.length; i++) {
            g.setColor(rgb(lights[i]));
            g.fill(circle(508 + 36 * i, 559, 11));
        }
        g.setPaint(vertical(588, 802, rgb(0x16263D), rgb(0x0A1220)));
        g.fill(round(488, 588, 316, 214, 22));

        Path2D chevron = new Path2D.Double();
        chevron.moveTo(570, 656);
        chevron.lineTo(612, 696);
        chevron.lineTo(570, 736);
        Area prompt = new Area(new BasicStroke(20, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                .createStrokedShape(chevron));
        prompt.add(new Area(round(634, 718, 88, 20, 10)));
        shadow(g, prompt, 0, 14, new Color(75, 227, 143, 140));
        g.setColor(rgb(0x4BE38F));
        g.fill(prompt);
    }

    /** The virtual media: an optical disc. */
    private static void disc(Graphics2D g) {
        double x = 664;
        double y = 690;
        double r = 160;
        Area disc = new Area(circle(x, y, r));
        disc.subtract(new Area(circle(x, y, 22)));
        shadow(g, disc, 20, 30, new Color(0, 0, 0, 130));
        g.setPaint(new RadialGradientPaint(new Point2D.Double(x, y), (float) r, new float[] {0, 0.3f, 1},
                new Color[] {rgb(0xFFFFFF), rgb(0xEEF1F5), rgb(0xC5CDD8)}));
        g.fill(disc);
        double hubRadius = 58;
        for (int degrees = 0; degrees < 360; degrees += 2) {
            double band = Math.cos(Math.toRadians(2 * (degrees - 40)));
            if (band <= 0) {
                continue;
            }
            Color hue = Color.getHSBColor((degrees % 180) / 180f, 0.55f, 1f);
            g.setColor(new Color(hue.getRed(), hue.getGreen(), hue.getBlue(), (int) (110 * band * band)));
            Path2D slice = new Path2D.Double();
            slice.append(new Arc2D.Double(x - r, y - r, 2 * r, 2 * r, degrees, 3, Arc2D.OPEN), false);
            slice.append(new Arc2D.Double(x - hubRadius, y - hubRadius, 2 * hubRadius, 2 * hubRadius, degrees + 3, -3,
                    Arc2D.OPEN), true);
            slice.closePath();
            g.fill(slice);
        }
        Area hub = new Area(circle(x, y, hubRadius));
        hub.subtract(new Area(circle(x, y, 22)));
        g.setColor(new Color(255, 255, 255, 170));
        g.fill(hub);
        g.setStroke(new BasicStroke(3));
        g.setColor(rgb(0x9AA5B3));
        g.draw(circle(x, y, r - 1.5));
        g.draw(circle(x, y, hubRadius));
        g.draw(circle(x, y, 22));
    }

    /** A blurred copy of {@code shape}, {@code dy} lower, under what is drawn next. */
    private static void shadow(Graphics2D g, Shape shape, double dy, double blur, Color color) {
        AffineTransform grid = g.getTransform();
        int radius = (int) Math.ceil(blur * grid.getScaleX());
        Shape device = grid.createTransformedShape(AffineTransform.getTranslateInstance(0, dy).createTransformedShape(shape));
        Rectangle box = device.getBounds();
        box.grow(2 * radius + 1, 2 * radius + 1);
        BufferedImage mask = new BufferedImage(box.width, box.height, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D m = mask.createGraphics();
        m.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        m.translate(-box.x, -box.y);
        m.setColor(color);
        m.fill(device);
        m.dispose();
        if (radius > 0) {
            mask = blur(mask, radius);
        }
        g.setTransform(new AffineTransform());
        g.drawImage(mask, box.x, box.y, null);
        g.setTransform(grid);
    }

    private static BufferedImage blur(BufferedImage image, int radius) {
        float[] weights = new float[2 * radius + 1];
        double sigma = radius / 2.0;
        float sum = 0;
        for (int i = -radius; i <= radius; i++) {
            weights[i + radius] = (float) Math.exp(-i * i / (2 * sigma * sigma));
            sum += weights[i + radius];
        }
        for (int i = 0; i < weights.length; i++) {
            weights[i] /= sum;
        }
        BufferedImage across = new ConvolveOp(new Kernel(weights.length, 1, weights), ConvolveOp.EDGE_NO_OP, null)
                .filter(image, null);
        return new ConvolveOp(new Kernel(1, weights.length, weights), ConvolveOp.EDGE_NO_OP, null).filter(across, null);
    }

    private static LinearGradientPaint vertical(double top, double bottom, Color... colors) {
        float[] stops = new float[colors.length];
        for (int i = 0; i < stops.length; i++) {
            stops[i] = (float) i / (stops.length - 1);
        }
        return new LinearGradientPaint(new Point2D.Double(0, top), new Point2D.Double(0, bottom), stops, colors);
    }

    private static RoundRectangle2D round(double x, double y, double width, double height, double radius) {
        return new RoundRectangle2D.Double(x, y, width, height, 2 * radius, 2 * radius);
    }

    private static Shape circle(double x, double y, double r) {
        return new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r);
    }

    /** Point up, like the holes in the MicroServer's door. */
    private static Shape hexagon(double x, double y, double r) {
        Path2D hexagon = new Path2D.Double();
        for (int i = 0; i < 6; i++) {
            double angle = Math.toRadians(60 * i - 90);
            if (i == 0) {
                hexagon.moveTo(x + r * Math.cos(angle), y + r * Math.sin(angle));
            } else {
                hexagon.lineTo(x + r * Math.cos(angle), y + r * Math.sin(angle));
            }
        }
        hexagon.closePath();
        return hexagon;
    }

    private static Color rgb(int value) {
        return new Color(value);
    }
}
