package net.noumezon.rac.hp;

import com.avocent.a.a.i;
import com.avocent.kvm.c.cb;
import com.avocent.kvm.c.jb;
import java.awt.Component;
import javax.swing.JFrame;

/**
 * HP's console UI factory with the modern console's parts. VendorClassLoader
 * makes HP's main build this instead of HP's own, and HP's factory build
 * {@link HpWindow} and {@link HpFullScreen}, so HP's frames stay hidden while
 * the session runs in the modern console.
 */
public class HpFactory extends com.avocent.kvm.client.j {
    private final HpEngine engine = HpEngine.current();

    public HpFactory() {
    }

    /** Always HP's plain video view: its accelerated variants draw for the screen, which these never reach. */
    @Override
    public jb a(String name) {
        return new HpVideoView(name, engine);
    }

    /**
     * The plain mouse listener: with no single-cursor setting, HP's own choice
     * hides and moves the local pointer itself. The modern console sends the
     * pointer without it.
     */
    @Override
    public cb a(i controller, Component video) {
        return new cb();
    }

    @Override
    public JFrame b(i controller) {
        JFrame window = super.b(controller);
        engine.windowBuilt(controller, window);
        return window;
    }
}
