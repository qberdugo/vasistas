package net.noumezon.rac.kvm;

import java.awt.image.BufferedImage;
import java.util.Arrays;
import net.noumezon.rac.Check;

final class ScreenTextTest {
    private ScreenTextTest() {}

    static void testLayoutKeepsRowsAndColumns() {
        int width = 2048;
        int height = 1536;
        double charWidth = 16.0 / width;
        double lineHeight = 32.0 / height;
        String text = ScreenText.layout(Arrays.asList(
                line(0, 1, "root@server:~# ls", charWidth, lineHeight),
                line(20, 2, "b", charWidth, lineHeight),
                line(0, 2, "enp2s0", charWidth, lineHeight),
                line(4, 3, "indented \u00D8", charWidth, lineHeight)), width, height);
        Check.equal("root@server:~# ls\nenp2s0              b\n    indented 0\n", text);
    }

    static void testLayoutKeepsBlankRows() {
        double charWidth = 16.0 / 2048;
        double lineHeight = 32.0 / 1536;
        String text = ScreenText.layout(Arrays.asList(
                line(0, 0, "Ubuntu tty1", charWidth, lineHeight),
                line(0, 2, "server login: root", charWidth, lineHeight),
                line(0, 3, "Password:", charWidth, lineHeight),
                line(0, 7, "root@server:~#", charWidth, lineHeight)), 2048, 1536);
        Check.equal("Ubuntu tty1\n\nserver login: root\nPassword:\n\n\n\nroot@server:~#\n", text);
    }

    /** Vision's boxes sit a few pixels off their row; across a long gap, that must not add up. */
    static void testLayoutCountsLongGapsFromUnevenRows() {
        double charWidth = 16.0 / 2048;
        double lineHeight = 32.0 / 1536;
        String text = ScreenText.layout(Arrays.asList(
                line(0, 0, "first", charWidth, lineHeight),
                line(0, 1.06, "second", charWidth, lineHeight),
                line(0, 1.94, "third", charWidth, lineHeight),
                line(0, 3.03, "fourth", charWidth, lineHeight),
                line(0, 30, "last", charWidth, lineHeight)), 2048, 1536);
        Check.equal("first\nsecond\nthird\nfourth\n" + "\n".repeat(26) + "last\n", text);
    }

    static void testPromptTildes() {
        double charWidth = 16.0 / 2048;
        double lineHeight = 32.0 / 1536;
        String text = ScreenText.layout(Arrays.asList(
                line(0, 0, "root@server:\"# uptime", charWidth, lineHeight),
                line(0, 1, "operator@server:*/src$ ls", charWidth, lineHeight),
                line(0, 2, "[root@server \"]# ls", charWidth, lineHeight),
                line(0, 3, "scp notes operator@server:\"/tmp/a b\"", charWidth, lineHeight),
                line(0, 4, "operator@server:/etc$ ls *", charWidth, lineHeight)), 2048, 1536);
        Check.equal("root@server:~# uptime\noperator@server:~/src$ ls\n[root@server ~]# ls\n"
                + "scp notes operator@server:\"/tmp/a b\"\noperator@server:/etc$ ls *\n", text);
    }

    static void testNothingFound() {
        Check.equal("", ScreenText.layout(Arrays.<ScreenText.Line>asList(), 100, 100));
    }

    static void testPrepareMakesDarkScreensLight() {
        BufferedImage screen = new BufferedImage(4, 2, BufferedImage.TYPE_INT_RGB);
        screen.setRGB(0, 0, 0xFFFFFF);
        BufferedImage prepared = ScreenText.prepare(screen);
        Check.equal(8, prepared.getWidth());
        Check.equal(4, prepared.getHeight());
        Check.equal(0xFFFFFF, prepared.getRGB(7, 3) & 0xFFFFFF);
    }

    /** A recognized line at a character column and text row, as Vision reports it (origin bottom left). */
    private static ScreenText.Line line(int column, double row, String text, double charWidth, double lineHeight) {
        double height = lineHeight * 0.7;
        double top = row * lineHeight;
        return new ScreenText.Line(column * charWidth, 1 - top - height, text.length() * charWidth, height, text);
    }
}
