package net.noumezon.rac.kvm;

import java.awt.EventQueue;
import java.awt.image.ColorModel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.swing.Action;

/** A console engine that writes down what it is asked to do. */
final class FakeEngine implements ConsoleEngine {
    final RemoteScreen screen = new RemoteScreen();
    final List<String> calls = Collections.synchronizedList(new ArrayList<String>());
    final List<Action> actions = new ArrayList<Action>();
    volatile ConsoleStatus status = ConsoleStatus.CONNECTING;

    /** Gives the screen a size, as a decoder's first frame does. */
    void firstFrame(int width, int height) throws Exception {
        FrameSource.feed(screen);
        try {
            new FrameSource(width, height, ColorModel.getRGBdefault(), new int[width * height], 0, width);
        } finally {
            FrameSource.feed(null);
        }
        EventQueue.invokeAndWait(new Runnable() {
            @Override
            public void run() {
            }
        });
    }

    @Override
    public void attach(Host host) {
        host.statusChanged(status());
    }

    @Override
    public RemoteScreen screen() {
        return screen;
    }

    @Override
    public ConsoleStatus status() {
        return status;
    }

    @Override
    public void pressKey(int usage) {
        calls.add("+" + Integer.toHexString(usage));
    }

    @Override
    public void releaseKey(int usage) {
        calls.add("-" + Integer.toHexString(usage));
    }

    @Override
    public void movePointer(int x, int y) {
        calls.add("move " + x + "," + y);
    }

    @Override
    public void pointerEntered(int x, int y) {
        calls.add("enter " + x + "," + y);
    }

    @Override
    public void pointerExited(int x, int y) {
        calls.add("exit " + x + "," + y);
    }

    @Override
    public void pressButton(int x, int y, int button, int clicks) {
        calls.add("press " + button + " at " + x + "," + y + " x" + clicks);
    }

    @Override
    public void releaseButton(int x, int y, int button, int clicks) {
        calls.add("release " + button + " at " + x + "," + y);
    }

    @Override
    public void turnWheel(int x, int y, int notches) {
        calls.add("wheel " + notches + " at " + x + "," + y);
    }

    @Override
    public void refreshScreen() {
        calls.add("refresh");
    }

    @Override
    public List<Action> actions() {
        return actions;
    }

    @Override
    public void close() {
        calls.add("close");
    }
}
