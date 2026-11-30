package net.noumezon.rac;

import javax.swing.JMenuBar;
import javax.swing.SwingUtilities;
import javax.swing.plaf.ActionMapUIResource;

/**
 * The superclass {@link VendorClassLoader} gives HP's console menu bar in
 * place of {@link JMenuBar}. HP's constructor frees F10 for the server by
 * removing the look's F10 action from {@code getActionMap().getParent()},
 * but Java's Mac menu bar installs no keyboard actions while menus are in the
 * screen's menu bar, leaving no such map. An empty one stands in for it.
 * Public because HP's class, in another package and class loader, extends it.
 */
public class ConsoleMenuBar extends JMenuBar {
    private static final long serialVersionUID = 1L;

    @Override
    public void updateUI() {
        super.updateUI();
        if (SwingUtilities.getUIActionMap(this) == null) {
            SwingUtilities.replaceUIActionMap(this, new ActionMapUIResource());
        }
    }
}
