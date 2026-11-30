package net.noumezon.rac.hp;

import com.avocent.a.a.i;
import com.avocent.kvm.c.kb;
import com.avocent.kvm.c.lb;
import com.avocent.kvm.c.v;
import java.awt.EventQueue;
import java.awt.event.ActionEvent;
import java.awt.event.WindowEvent;
import java.beans.PropertyChangeEvent;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.JFrame;
import net.noumezon.rac.kvm.ConsoleEngine;
import net.noumezon.rac.kvm.ConsoleStatus;
import net.noumezon.rac.kvm.FrameSource;
import net.noumezon.rac.kvm.ModernConsole;
import net.noumezon.rac.kvm.RemoteScreen;

/**
 * HP's console session as a {@link ConsoleEngine}. HP keeps the connection,
 * the video decoding and the keyboard and mouse encoding; its windows stay
 * hidden and everything shown is the modern console's.
 */
final class HpEngine implements ConsoleEngine {
    private static HpEngine current;

    private final RemoteScreen screen = new RemoteScreen();
    private volatile i controller;
    private volatile JFrame window;
    private volatile boolean inputFailed;
    private boolean listening;
    private Host host;
    private ConsoleStatus status = ConsoleStatus.CONNECTING;

    private HpEngine() {}

    /** The engine of this JVM's session; HP's frame sources copy into its screen from now on. */
    static synchronized HpEngine current() {
        if (current == null) {
            current = new HpEngine();
            FrameSource.feed(current.screen);
        }
        return current;
    }

    /** HP built its window, so the session is set up: the modern console can be built, hidden for now. */
    void windowBuilt(i sessionController, JFrame hpWindow) {
        controller = sessionController;
        window = hpWindow;
        ModernConsole.engineReady(this);
    }

    /**
     * HP showed its window, which it does once connected; this engine may
     * have started listening too late to hear that.
     */
    void showRequested() {
        later(new Runnable() {
            @Override
            public void run() {
                update(status.connected());
                if (host != null) {
                    host.showConsole();
                }
            }
        });
    }

    void fullScreenRequested(final boolean on) {
        later(new Runnable() {
            @Override
            public void run() {
                if (host != null) {
                    host.requestFullScreen(on);
                }
            }
        });
    }

    /** HP's video views show {@code message} over the picture; null when the picture runs. */
    void videoMessage(String message) {
        final ConsoleStatus.Video video = video(message);
        final String words = message == null ? "" : message.trim();
        later(new Runnable() {
            @Override
            public void run() {
                update(status.video(video, words));
            }
        });
    }

    /** A video view got the session's connection; the first one makes this engine listen to it. */
    synchronized void connectionAttached(v connection) {
        if (!listening && connection != null) {
            listening = true;
            connection.a(new SessionListener());
        }
    }

    @Override
    public void attach(Host newHost) {
        host = newHost;
        host.statusChanged(status);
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
        kb keyboard = keyboard();
        if (keyboard != null) {
            try {
                keyboard.a(usage);
            } catch (IOException e) {
                inputFailed(e);
            }
        }
    }

    @Override
    public void releaseKey(int usage) {
        kb keyboard = keyboard();
        if (keyboard != null) {
            try {
                keyboard.b(usage);
            } catch (IOException e) {
                inputFailed(e);
            }
        }
    }

    @Override
    public void movePointer(int x, int y) {
        lb mouse = mouse();
        if (mouse != null) {
            try {
                mouse.a(x, y);
            } catch (IOException e) {
                inputFailed(e);
            }
        }
    }

    @Override
    public void pointerEntered(int x, int y) {
        lb mouse = mouse();
        if (mouse != null) {
            try {
                mouse.c(x, y);
            } catch (IOException e) {
                inputFailed(e);
            }
        }
    }

    @Override
    public void pointerExited(int x, int y) {
        lb mouse = mouse();
        if (mouse != null) {
            try {
                mouse.d(x, y);
            } catch (IOException e) {
                inputFailed(e);
            }
        }
    }

    @Override
    public void pressButton(int x, int y, int button, int clicks) {
        lb mouse = mouse();
        if (mouse != null) {
            try {
                mouse.a(x, y, 0, button == 1, button == 2, button == 3, clicks);
            } catch (IOException e) {
                inputFailed(e);
            }
        }
    }

    @Override
    public void releaseButton(int x, int y, int button, int clicks) {
        lb mouse = mouse();
        if (mouse != null) {
            try {
                mouse.b(x, y, 0, button == 1, button == 2, button == 3, clicks);
            } catch (IOException e) {
                inputFailed(e);
            }
        }
    }

    /** HP sends the wheel as a press of no button, with the rotation upwards. */
    @Override
    public void turnWheel(int x, int y, int notches) {
        lb mouse = mouse();
        if (mouse != null) {
            try {
                mouse.a(x, y, -notches, false, false, false, 0);
            } catch (IOException e) {
                inputFailed(e);
            }
        }
    }

    @Override
    public void refreshScreen() {
        v connection = connection();
        if (connection != null) {
            try {
                connection.a();
            } catch (IOException e) {
                System.err.println("vasistas: the console did not refresh the picture: " + e.getMessage());
            }
        }
    }

    /** HP's settings, about and help, under this app's names; its power, macros and exit stay out. */
    @Override
    public List<Action> actions() {
        i session = controller;
        com.avocent.a.a.j hpActions = session == null ? null : session.l();
        if (hpActions == null) {
            return Collections.emptyList();
        }
        List<Action> actions = new ArrayList<Action>();
        add(actions, "Session Options\u2026", hpActions.h());
        add(actions, "About HP\u2019s Console\u2026", hpActions.i());
        add(actions, "HP Console Help", hpActions.j());
        return actions;
    }

    /** HP's window listener ends the session, freeing the card's console, then exits. */
    @Override
    public void close() {
        JFrame hpWindow = window;
        if (hpWindow != null) {
            hpWindow.dispatchEvent(new WindowEvent(hpWindow, WindowEvent.WINDOW_CLOSING));
        } else {
            System.exit(0);
        }
    }

    private static void add(List<Action> actions, String name, final Action hpAction) {
        if (hpAction == null) {
            return;
        }
        actions.add(new AbstractAction(name) {
            @Override
            public void actionPerformed(ActionEvent e) {
                hpAction.actionPerformed(e);
            }
        });
    }

    private v connection() {
        i session = controller;
        return session == null ? null : session.a();
    }

    private kb keyboard() {
        v connection = connection();
        return connection == null ? null : connection.d();
    }

    private lb mouse() {
        v connection = connection();
        return connection == null ? null : connection.e();
    }

    private void inputFailed(IOException e) {
        if (!inputFailed) {
            inputFailed = true;
            System.err.println("vasistas: the console lost keyboard or mouse input: " + e.getMessage());
        }
    }

    private void update(ConsoleStatus next) {
        if (next.equals(status)) {
            return;
        }
        status = next;
        if (host != null) {
            host.statusChanged(next);
        }
    }

    private static ConsoleStatus.Video video(String message) {
        if (message == null || message.trim().isEmpty()) {
            return ConsoleStatus.Video.RUNNING;
        }
        String text = message.trim();
        if (text.equals(hpText("VideoStopped_NoSignal"))) {
            return ConsoleStatus.Video.NO_SIGNAL;
        }
        if (text.equals(hpText("VideoStopped_OutOfRange"))) {
            return ConsoleStatus.Video.OUT_OF_RANGE;
        }
        if (text.equals(hpText("VideoStopped_Calibrating"))) {
            return ConsoleStatus.Video.CALIBRATING;
        }
        return ConsoleStatus.Video.STOPPED;
    }

    private static String hpText(String key) {
        try {
            String text = com.avocent.a.e.b(key);
            return text == null ? null : text.trim();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static void later(Runnable task) {
        if (EventQueue.isDispatchThread()) {
            task.run();
        } else {
            EventQueue.invokeLater(task);
        }
    }

    /** HP's connection events: connected, ended, and switched to view only by another user. */
    private final class SessionListener extends com.avocent.kvm.c.a.b {
        @Override
        public void a(v connection) {
            later(new Runnable() {
                @Override
                public void run() {
                    update(status.connected());
                }
            });
        }

        @Override
        public void b(v connection) {
            later(new Runnable() {
                @Override
                public void run() {
                    update(status.ended());
                }
            });
        }

        @Override
        public void propertyChange(PropertyChangeEvent event) {
            if ("View Only".equals(event.getPropertyName()) && event.getNewValue() instanceof Boolean) {
                final boolean on = (Boolean) event.getNewValue();
                later(new Runnable() {
                    @Override
                    public void run() {
                        update(status.readOnly(on));
                    }
                });
            }
        }
    }
}
