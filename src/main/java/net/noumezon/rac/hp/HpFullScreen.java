package net.noumezon.rac.hp;

import com.avocent.a.a.i;

/** HP's full-screen frame, never shown: HP showing or hiding it switches the modern console's full screen. */
public class HpFullScreen extends com.avocent.a.a.b.d {
    public HpFullScreen(i controller) {
        super(controller);
    }

    @Override
    public void setVisible(boolean visible) {
        HpEngine.current().fullScreenRequested(visible);
    }
}
