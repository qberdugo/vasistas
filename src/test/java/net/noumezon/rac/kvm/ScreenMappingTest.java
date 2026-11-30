package net.noumezon.rac.kvm;

import java.awt.Rectangle;
import net.noumezon.rac.Check;

final class ScreenMappingTest {
    private ScreenMappingTest() {}

    static void testActualSizeMapsPointToPixel() {
        ScreenMapping m = ScreenMapping.place(1024, 768, 1024, 768, 1, 1);
        Check.equal(0.0, m.x);
        Check.equal(0.0, m.y);
        Check.equal(1024.0, m.width);
        Check.equal(0, m.remoteX(0));
        Check.equal(511, m.remoteX(511));
        Check.equal(1023, m.remoteX(1023));
        Check.equal(767, m.remoteY(767));
    }

    static void testFittingAWiderViewLeavesBarsLeftAndRight() {
        ScreenMapping m = ScreenMapping.place(1200, 700, 1024, 768, ConsoleView.FIT, 1);
        Check.equal(700.0, m.height);
        Check.equal(0.0, m.y);
        Check.isTrue(Math.abs(m.width - 933.3) < 0.5, "width " + m.width);
        Check.isTrue(Math.abs(m.x - (1200 - m.width) / 2) <= 0.5, "centred at " + m.x);
        int left = (int) Math.ceil(m.x);
        int right = (int) Math.floor(m.x + m.width) - 1;
        Check.equal(0, m.remoteX(left));
        Check.equal(1023, m.remoteX(right));
        Check.equal(0, m.remoteY(0));
        Check.equal(767, m.remoteY(699));
        Check.isTrue(Math.abs(m.remoteX(600) - 512) <= 1, "centre column " + m.remoteX(600));
        Check.isTrue(Math.abs(m.remoteY(350) - 384) <= 1, "centre row " + m.remoteY(350));
    }

    static void testFittingATallerViewLeavesBarsAboveAndBelow() {
        ScreenMapping m = ScreenMapping.place(800, 900, 1024, 768, ConsoleView.FIT, 1);
        Check.equal(800.0, m.width);
        Check.equal(600.0, m.height);
        Check.equal(0.0, m.x);
        Check.equal(150.0, m.y);
        Check.equal(0, m.remoteY(150));
        Check.equal(767, m.remoteY(749));
        Check.isTrue(m.contains(400, 450), "the middle is on the picture");
        Check.isTrue(!m.contains(400, 100), "the top bar is not");
    }

    static void testPointsInTheBarsAndBeyondAreClamped() {
        ScreenMapping m = ScreenMapping.place(800, 900, 1024, 768, ConsoleView.FIT, 1);
        Check.equal(0, m.remoteY(0));
        Check.equal(767, m.remoteY(899));
        Check.equal(0, m.remoteX(-40));
        Check.equal(1023, m.remoteX(5000));
    }

    static void testDoubleSizeIsLargerThanTheViewAndScrolls() {
        ScreenMapping m = ScreenMapping.place(1280, 800, 1024, 768, 2, 2);
        Check.equal(0.0, m.x);
        Check.equal(0.0, m.y);
        Check.equal(2048.0, m.width);
        Check.equal(1536.0, m.height);
        Check.equal(0, m.remoteX(1));
        Check.equal(1, m.remoteX(2));
        Check.equal(1023, m.remoteX(2047));
        Check.equal(767, m.remoteY(1535));
    }

    /** Each view point covers two remote pixels; the corners are still reached. */
    static void testHalfSizeIsCentredAndReachesTheCorners() {
        ScreenMapping m = ScreenMapping.place(1000, 1000, 1024, 768, 0.5, 1);
        Check.equal(512.0, m.width);
        Check.equal(384.0, m.height);
        Check.equal(244.0, m.x);
        Check.equal(308.0, m.y);
        Check.equal(0, m.remoteX(244));
        Check.equal(2, m.remoteX(245));
        Check.equal(1023, m.remoteX(244 + 511));
        Check.equal(0, m.remoteY(308));
        Check.equal(767, m.remoteY(308 + 383));
    }

    static void testEdgesLandOnDevicePixels() {
        for (double device : new double[] {1, 1.5, 2}) {
            ScreenMapping m = ScreenMapping.place(1203, 701, 1024, 768, ConsoleView.FIT, device);
            for (double edge : new double[] {m.x, m.y, m.x + m.width, m.y + m.height}) {
                double pixels = edge * device;
                Check.isTrue(Math.abs(pixels - Math.rint(pixels)) < 1e-9, "edge " + edge + " at scale " + device);
            }
        }
    }

    static void testRepaintsCoverTheChangedPixels() {
        ScreenMapping m = ScreenMapping.place(1200, 700, 1024, 768, ConsoleView.FIT, 2);
        Rectangle area = m.toView(100, 200, 10, 5);
        for (int vx = area.x; vx < area.x + area.width; vx++) {
            for (int vy = area.y; vy < area.y + area.height; vy++) {
                int rx = m.remoteX(vx);
                int ry = m.remoteY(vy);
                Check.isTrue(rx >= 99 && rx <= 110 && ry >= 199 && ry <= 205, "point " + vx + "," + vy);
            }
        }
        Check.isTrue(area.contains((int) Math.ceil(m.x + 100 * m.width / 1024), (int) Math.ceil(m.y + 200 * m.height / 768)),
                "covers the first pixel");
        Check.isTrue(area.contains((int) Math.floor(m.x + 110 * m.width / 1024) - 1,
                (int) Math.floor(m.y + 205 * m.height / 768) - 1), "covers the last pixel");
    }

    static void testATinyOrEmptyViewStillMaps() {
        ScreenMapping m = ScreenMapping.place(0, 0, 1024, 768, ConsoleView.FIT, 1);
        Check.isTrue(m.width > 0 && m.height > 0, "a picture of some size");
        Check.equal(0, m.remoteX(0));
    }
}
