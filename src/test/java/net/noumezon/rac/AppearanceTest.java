package net.noumezon.rac;

import java.awt.AWTError;
import java.awt.HeadlessException;
import java.awt.Toolkit;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.JMenuBar;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

/** The look and Dock icon in a fresh macOS JVM with AWT running, as in the viewer, but with no window or Dock tile. */
final class AppearanceTest {
    private static final String SCREEN = "-Dapple.laf.useScreenMenuBar=true";
    private static final String WINDOW = "-Dapple.laf.useScreenMenuBar=false";

    private AppearanceTest() {}

    static void testConsoleMenuBarOpensInTheScreensMenuBar() throws Exception {
        String output = run(MenuBars.class, SCREEN);
        Check.isTrue(output.contains("Java's look: ok com.apple.laf.AquaMenuBarUI")
                && output.contains("this app's look: ok com.apple.laf.AquaMenuBarUI"), output);
    }

    static void testConsoleMenuBarOpensInTheWindow() throws Exception {
        String output = run(MenuBars.class, WINDOW);
        Check.isTrue(output.contains("this app's look: ok com.formdev.flatlaf.ui.FlatMenuBarUI"), output);
    }

    static void testHpsConsoleMenuBarOpensInTheScreensMenuBar() throws Exception {
        String output = run(MenuBars.class, SCREEN, kvmJar());
        Check.isTrue(output.contains("Java's look: ok com.apple.laf.AquaMenuBarUI")
                && output.contains("this app's look: ok com.apple.laf.AquaMenuBarUI"), output);
    }

    static void testHpsConsoleMenuBarOpensInTheWindow() throws Exception {
        String output = run(MenuBars.class, WINDOW, kvmJar());
        Check.isTrue(output.contains("Java's look: ok com.apple.laf.AquaMenuBarUI")
                && output.contains("this app's look: ok com.formdev.flatlaf.ui.FlatMenuBarUI"), output);
    }

    static void testLogoBecomesTheDockIcon() throws Exception {
        String output = run(DockIcons.class, SCREEN);
        Check.isTrue(output.contains("CONSOLE: true") && output.contains("DISC: true"), output);
    }

    private static String kvmJar() {
        String path = System.getenv("RAC_TEST_VENDOR_KVM");
        if (path == null || path.isEmpty()) {
            Check.skip("set RAC_TEST_VENDOR_KVM to a copy of the card's avctKVM.jar");
        }
        return path;
    }

    private static String run(Class<?> main, String option, String... args) throws Exception {
        if (!Appearance.isMac()) {
            Check.skip("the screen's menu bar and the Dock are macOS only");
        }
        List<String> command = new ArrayList<String>(Arrays.asList(
                new File(System.getProperty("java.home"), "bin/java").getPath(), "-Dapple.awt.UIElement=true", option,
                "-cp", System.getProperty("java.class.path"), main.getName()));
        command.addAll(Arrays.asList(args));
        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
        builder.environment().remove(Appearance.LOOK_VARIABLE);
        Process process = builder.start();
        StringBuilder out = new StringBuilder();
        BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), "UTF-8"));
        for (String line; (line = reader.readLine()) != null; ) {
            out.append(line).append('\n');
        }
        process.waitFor();
        if (out.indexOf("no display") >= 0) {
            Check.skip("AWT cannot start here: " + out);
        }
        return out.toString();
    }

    /**
     * Opens the console's menu bar under Java's look, then under this app's:
     * HP's own when given the card's avctKVM.jar, else a stand-in.
     */
    public static final class MenuBars {
        private MenuBars() {}

        public static void main(String[] args) throws Exception {
            exitWithoutDisplay();
            open("Java's look", args);
            Appearance.install();
            open("this app's look", args);
            System.exit(0);
        }

        private static void open(final String look, final String[] args) throws Exception {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    JMenuBar bar = args.length > 0 ? hpsMenuBar(new File(args[0])) : new StandIn();
                    System.out.println(look + ": ok " + bar.getUI().getClass().getName());
                } catch (Exception | LinkageError e) {
                    System.out.println(look + ": " + (e instanceof InvocationTargetException ? e.getCause() : e));
                }
            });
        }

        /** HP's console menu bar, built as its console builds it, with no session behind it. */
        private static JMenuBar hpsMenuBar(File jar) throws Exception {
            VendorClassLoader loader = new VendorClassLoader(Collections.singletonList(jar),
                    MenuBars.class.getClassLoader());
            try {
                Class<?> console = loader.loadClass("com.avocent.a.a.i");
                Object controller = console.getConstructor().newInstance();
                Field actions = console.getDeclaredField("w");
                actions.setAccessible(true);
                actions.set(controller, loader.loadClass("com.avocent.a.a.j").getConstructor(console).newInstance(controller));
                Class<?> macros = loader.loadClass("com.avocent.a.a.c.b");
                return (JMenuBar) loader.loadClass(VendorClassLoader.CONSOLE_MENU_BAR)
                        .getConstructor(console, macros, boolean.class)
                        .newInstance(controller, macros.getConstructor(console).newInstance(controller), false);
            } finally {
                loader.close();
            }
        }
    }

    /** Sets each Dock icon as the viewer JVMs do, after the look. */
    public static final class DockIcons {
        private DockIcons() {}

        public static void main(String[] args) {
            exitWithoutDisplay();
            Appearance.install();
            for (AppIcon.Badge badge : AppIcon.Badge.values()) {
                System.out.println(badge + ": " + AppIcon.showInDock(badge));
            }
            System.exit(0);
        }
    }

    private static void exitWithoutDisplay() {
        try {
            Toolkit.getDefaultToolkit().getScreenSize();
        } catch (HeadlessException | AWTError e) {
            System.out.println("no display: " + e);
            System.exit(0);
        }
    }

    /** What the constructor of HP's console menu bar does to free F10 for the server, on the superclass it gets. */
    static final class StandIn extends ConsoleMenuBar {
        private static final long serialVersionUID = 1L;

        StandIn() {
            Object key = getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(KeyStroke.getKeyStroke("F10"));
            getActionMap().getParent().remove(key);
        }
    }
}
