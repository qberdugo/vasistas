package net.noumezon.rac.kvm;

import java.util.List;
import javax.swing.Action;

/**
 * What the modern console window needs from a remote console: the session,
 * its picture, and its keyboard and mouse. The window knows nothing else of
 * the engine, so engines can be replaced piece by piece.
 * Coordinates are remote pixels; keys are USB HID usages.
 */
public interface ConsoleEngine {
    /** The window showing an engine; called on the event thread. */
    interface Host {
        /** The session is ready to be seen. */
        void showConsole();

        /** The engine's own controls asked for full screen, or for leaving it. */
        void requestFullScreen(boolean on);

        void statusChanged(ConsoleStatus status);
    }

    /** Called once, on the event thread; the host then hears of every change. */
    void attach(Host host);

    RemoteScreen screen();

    ConsoleStatus status();

    /** May be called from any thread, like the other input methods. */
    void pressKey(int usage);

    void releaseKey(int usage);

    void movePointer(int x, int y);

    /** The local pointer came onto the console at the given point. */
    void pointerEntered(int x, int y);

    void pointerExited(int x, int y);

    /** {@code button} is 1 for the left button, 2 for the middle one, 3 for the right one. */
    void pressButton(int x, int y, int button, int clicks);

    void releaseButton(int x, int y, int button, int clicks);

    /** {@code notches} is positive for scrolling down, like {@link java.awt.event.MouseWheelEvent}'s rotation. */
    void turnWheel(int x, int y, int notches);

    /** Asks the remote end to send the whole picture again. */
    void refreshScreen();

    /** The engine's own commands for a menu, such as its settings dialogs. */
    List<Action> actions();

    /** Ends the session the engine's normal way, so the card frees the console. */
    void close();
}
