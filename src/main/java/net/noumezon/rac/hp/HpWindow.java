package net.noumezon.rac.hp;

import com.avocent.a.a.i;

/**
 * HP's console window, packed but never shown, so its video view can still
 * make images. HP showing it shows the modern console instead.
 */
public class HpWindow extends com.avocent.a.a.b.e {
    public HpWindow(i controller) {
        super(controller);
    }

    @Override
    public void setVisible(boolean visible) {
        if (visible) {
            HpEngine.current().showRequested();
        }
    }
}
