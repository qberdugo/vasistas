package net.noumezon.rac.kvm;

import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.util.Arrays;
import net.noumezon.rac.Check;

final class ConsoleViewTest {
    private ConsoleViewTest() {}

    static void testThePointerMovesInRemotePixels() throws Exception {
        FakeEngine engine = new FakeEngine();
        engine.firstFrame(1024, 768);
        ConsoleView view = new ConsoleView(engine);
        view.setSize(1200, 700);
        mouse(view, MouseEvent.MOUSE_ENTERED, 600, 350, 0, 0);
        mouse(view, MouseEvent.MOUSE_MOVED, 134, 0, 0, 0);
        mouse(view, MouseEvent.MOUSE_MOVED, 1066, 699, 0, 0);
        mouse(view, MouseEvent.MOUSE_MOVED, 20, 350, 0, 0);
        Check.equal(Arrays.asList("enter 512,384", "move 0,0", "move 1023,767", "move 0,384"), engine.calls);
    }

    static void testButtonsAndDragsKeepTheirPlace() throws Exception {
        FakeEngine engine = new FakeEngine();
        engine.firstFrame(800, 600);
        ConsoleView view = new ConsoleView(engine);
        view.setZoom(2);
        view.setSize(1600, 1200);
        mouse(view, MouseEvent.MOUSE_PRESSED, 401, 201, MouseEvent.BUTTON1, 1);
        mouse(view, MouseEvent.MOUSE_DRAGGED, 801, 601, 0, 1);
        mouse(view, MouseEvent.MOUSE_RELEASED, 801, 601, MouseEvent.BUTTON1, 1);
        mouse(view, MouseEvent.MOUSE_PRESSED, 1599, 1199, MouseEvent.BUTTON3, 1);
        mouse(view, MouseEvent.MOUSE_RELEASED, 1599, 1199, MouseEvent.BUTTON3, 1);
        mouse(view, MouseEvent.MOUSE_PRESSED, 0, 0, MouseEvent.BUTTON2, 2);
        Check.equal(Arrays.asList("press 1 at 200,100 x1", "move 400,300", "release 1 at 400,300",
                "press 3 at 799,599 x1", "release 3 at 799,599", "press 2 at 0,0 x2"), engine.calls);
    }

    static void testTrackpadScrollingAddsUpToWholeNotches() throws Exception {
        FakeEngine engine = new FakeEngine();
        engine.firstFrame(1024, 768);
        ConsoleView view = new ConsoleView(engine);
        view.setZoom(1);
        view.setSize(1024, 768);
        for (int i = 0; i < 5; i++) {
            wheel(view, 10, 20, 0.4);
        }
        wheel(view, 10, 20, -3);
        Check.equal(Arrays.asList("wheel 1 at 10,20", "wheel 1 at 10,20", "wheel -3 at 10,20"), engine.calls);
    }

    static void testNothingIsSentBeforeTheFirstFrame() {
        FakeEngine engine = new FakeEngine();
        ConsoleView view = new ConsoleView(engine);
        view.setSize(800, 600);
        mouse(view, MouseEvent.MOUSE_MOVED, 10, 10, 0, 0);
        mouse(view, MouseEvent.MOUSE_PRESSED, 10, 10, MouseEvent.BUTTON1, 1);
        Check.equal(0, engine.calls.size());
        Check.equal(1024, view.getPreferredSize().width);
    }

    static void testAFixedZoomAsksForThePicturesSize() throws Exception {
        FakeEngine engine = new FakeEngine();
        engine.firstFrame(1024, 768);
        ConsoleView view = new ConsoleView(engine);
        Check.equal(1024, view.getPreferredSize().width);
        view.setZoom(2);
        Check.equal(2048, view.getPreferredSize().width);
        Check.equal(1536, view.getPreferredSize().height);
        view.setZoom(ConsoleView.FIT);
        Check.isTrue(view.getScrollableTracksViewportWidth(), "fitting follows the window");
    }

    private static void mouse(ConsoleView view, int id, int x, int y, int button, int clicks) {
        int modifiers = button == MouseEvent.BUTTON1 || id == MouseEvent.MOUSE_DRAGGED ? InputEvent.BUTTON1_DOWN_MASK
                : button == MouseEvent.BUTTON3 ? InputEvent.BUTTON3_DOWN_MASK
                : button == MouseEvent.BUTTON2 ? InputEvent.BUTTON2_DOWN_MASK : 0;
        view.dispatchEvent(new MouseEvent(view, id, System.currentTimeMillis(), modifiers, x, y, clicks, false, button));
    }

    private static void wheel(ConsoleView view, int x, int y, double rotation) {
        view.dispatchEvent(new MouseWheelEvent(view, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), 0, x, y, x, y,
                0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 1, (int) rotation, rotation));
    }
}
