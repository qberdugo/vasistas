package net.noumezon.rac.hp;

import com.avocent.kvm.c.v;
import javax.swing.SwingUtilities;

/**
 * HP's video view. HP only decodes into a view that is on screen, and both of
 * its views get every change; the one in HP's hidden window counts as shown,
 * so exactly one keeps the modern console's copy of the screen current.
 */
final class HpVideoView extends com.avocent.kvm.c.pb {
    private final HpEngine engine;

    HpVideoView(String name, HpEngine engine) {
        super(name);
        this.engine = engine;
    }

    @Override
    public boolean isShowing() {
        return isDisplayable() && SwingUtilities.getWindowAncestor(this) instanceof HpWindow;
    }

    /** HP's words over the picture: "No Signal", "Out of Range"…; null when the picture runs. */
    @Override
    public void a(String message) {
        super.a(message);
        if (engine != null) {
            engine.videoMessage(message);
        }
    }

    @Override
    public void a(v connection) {
        super.a(connection);
        if (engine != null) {
            engine.connectionAttached(connection);
        }
    }
}
