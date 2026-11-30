package net.noumezon.rac.hp;

import com.avocent.a.a.i;
import com.avocent.kvm.c.cb;
import com.avocent.kvm.c.jb;
import com.avocent.kvm.c.kb;
import com.avocent.kvm.c.lb;
import com.avocent.kvm.c.pb;
import com.avocent.kvm.c.v;
import java.awt.Component;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.Callable;
import javax.swing.Action;
import javax.swing.JFrame;
import net.noumezon.rac.kvm.FrameSource;

/**
 * The adapter's self-check, run before any window opens: links the adapter
 * against HP's classes as VendorClassLoader changed them, and resolves every
 * HP class, method and constructor it uses. Returns null, or what is missing.
 */
public final class HpCheck implements Callable<String> {
    private static final Class<?>[] BUTTON = {int.class, int.class, int.class, boolean.class, boolean.class,
        boolean.class, int.class};

    @Override
    public String call() {
        try {
            for (Class<?> adapter : new Class<?>[] {HpFactory.class, HpWindow.class, HpFullScreen.class,
                HpVideoView.class, HpEngine.class, Class.forName(HpEngine.class.getName() + "$SessionListener")}) {
                adapter.getDeclaredMethods();
            }
            com.avocent.kvm.client.j.class.getConstructor();
            need(com.avocent.kvm.client.j.class, jb.class, "a", String.class);
            need(com.avocent.kvm.client.j.class, cb.class, "a", i.class, Component.class);
            need(com.avocent.kvm.client.j.class, JFrame.class, "b", i.class);
            need(com.avocent.kvm.client.j.class, JFrame.class, "c", i.class);
            com.avocent.a.a.b.e.class.getConstructor(i.class);
            com.avocent.a.a.b.d.class.getConstructor(i.class);
            pb.class.getConstructor(String.class);
            need(pb.class, void.class, "a", String.class);
            need(pb.class, void.class, "a", v.class);
            need(jb.class, Component.class, "c");
            cb.class.getConstructor();
            need(i.class, v.class, "a");
            need(i.class, com.avocent.a.a.j.class, "l");
            for (String action : new String[] {"h", "i", "j"}) {
                need(com.avocent.a.a.j.class, Action.class, action);
            }
            need(v.class, void.class, "a");
            need(v.class, kb.class, "d");
            need(v.class, lb.class, "e");
            need(v.class, void.class, "a", com.avocent.kvm.c.a.a.class);
            need(kb.class, void.class, "a", int.class);
            need(kb.class, void.class, "b", int.class);
            for (String move : new String[] {"a", "c", "d"}) {
                need(lb.class, void.class, move, int.class, int.class);
            }
            need(lb.class, void.class, "a", BUTTON);
            need(lb.class, void.class, "b", BUTTON);
            com.avocent.kvm.c.a.b.class.getConstructor();
            need(com.avocent.kvm.c.a.b.class, void.class, "a", v.class);
            need(com.avocent.kvm.c.a.b.class, void.class, "b", v.class);
            Method text = need(com.avocent.a.e.class, String.class, "b", String.class);
            if (!Modifier.isStatic(text.getModifiers())) {
                return "com.avocent.a.e.b(String) is not static";
            }
            if (pb.class.getDeclaredField("a").getType() != FrameSource.class) {
                return "HP's video view does not decode into this app's frame sources";
            }
            return null;
        } catch (ReflectiveOperationException | LinkageError e) {
            return e.toString();
        }
    }

    private static Method need(Class<?> owner, Class<?> returns, String name, Class<?>... parameters)
            throws NoSuchMethodException {
        Method method = owner.getMethod(name, parameters);
        if (method.getReturnType() != returns) {
            throw new NoSuchMethodException(owner.getName() + "." + name + " returns " + method.getReturnType().getName());
        }
        return method;
    }
}
