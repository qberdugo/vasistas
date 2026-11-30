package net.noumezon.rac;

import java.awt.image.BufferedImage;
import java.awt.image.MemoryImageSource;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import net.noumezon.rac.kvm.FrameSource;
import net.noumezon.rac.kvm.ModernConsole;
import net.noumezon.rac.kvm.RemoteScreen;

final class ModernConsoleTest {
    private static final String HP_VIDEO_VIEW = "com.avocent.kvm.c.pb";
    private static final String[] CHANGED = {"com.avocent.kvm.client.Main", "com.avocent.kvm.client.j",
        "com.avocent.kvm.c.pb", "com.avocent.kvm.c.qb", "com.avocent.kvm.c.rb"};

    private ModernConsoleTest() {}

    static void testTheCardsJarPassesTheSelfCheck() throws Exception {
        File jar = kvmJar();
        VendorClassLoader loader = new VendorClassLoader(Collections.singletonList(jar), parent(), true);
        try {
            Check.equal(null, ModernConsole.unavailableReason(Collections.singletonList(jar), loader));
            for (String name : CHANGED) {
                Class.forName(name, false, loader).getDeclaredMethods();
            }
            Check.equal(FrameSource.class, loader.loadClass(HP_VIDEO_VIEW).getDeclaredField("a").getType());
        } finally {
            loader.close();
        }
    }

    static void testTheCardsJarGetsTheModernConsoleSilently() throws Exception {
        ByteArrayOutputStream said = new ByteArrayOutputStream();
        VendorClassLoader loader = ViewerMain.vendorLoader(Viewer.KVM, Collections.singletonList(kvmJar()), parent(),
                true, new PrintStream(said, true, "UTF-8"));
        try {
            Check.isTrue(loader.isModernConsole(), "the modern console");
            Check.equal("", said.toString("UTF-8"));
        } finally {
            loader.close();
        }
    }

    /** Only the modern console changes HP's classes, and only these names in them. */
    static void testTheModernConsolesChangesToHpsClasses() throws Exception {
        ZipFile zip = new ZipFile(kvmJar());
        try {
            changes(zip, "com.avocent.kvm.client.Main", "com/avocent/kvm/client/j", "net/noumezon/rac/hp/HpFactory");
            changes(zip, "com.avocent.kvm.client.j", "com/avocent/a/a/b/e", "net/noumezon/rac/hp/HpWindow");
            changes(zip, "com.avocent.kvm.client.j", "com/avocent/a/a/b/d", "net/noumezon/rac/hp/HpFullScreen");
            for (String view : new String[] {"com.avocent.kvm.c.pb", "com.avocent.kvm.c.qb", "com.avocent.kvm.c.rb"}) {
                changes(zip, view, "java/awt/image/MemoryImageSource", "net/noumezon/rac/kvm/FrameSource");
            }
        } finally {
            zip.close();
        }
    }

    /** Without the card's jar: a view shaped like HP's decodes, through the modern loader, into the screen. */
    static void testAStandInVideoViewDecodesIntoTheRemoteScreen() throws Exception {
        File jar = standInJar(new File(scratch(), "standin.jar"));
        VendorClassLoader loader = new VendorClassLoader(Collections.singletonList(jar), parent(), true);
        RemoteScreen screen = new RemoteScreen();
        FrameSource.feed(screen);
        try {
            Class<?> view = loader.loadClass(HP_VIDEO_VIEW);
            Check.equal(FrameSource.class, view.getField("a").getType());
            Object decoder = view.getConstructor(int.class, int.class).newInstance(8, 6);
            view.getMethod("paint", int.class, int.class, int.class, int.class, int.class)
                    .invoke(decoder, 2, 1, 3, 2, 0x336699);
            BufferedImage shot = screen.snapshot();
            Check.equal(8, shot.getWidth());
            Check.equal(6, shot.getHeight());
            Check.equal(0x336699, shot.getRGB(2, 1) & 0xFFFFFF);
            Check.equal(0x336699, shot.getRGB(4, 2) & 0xFFFFFF);
            Check.equal(0, shot.getRGB(5, 2) & 0xFFFFFF);
        } finally {
            FrameSource.feed(null);
            loader.close();
        }
    }

    static void testHpsOwnWindowKeepsPlainImageSources() throws Exception {
        File jar = standInJar(new File(scratch(), "standin-classic.jar"));
        VendorClassLoader loader = new VendorClassLoader(Collections.singletonList(jar), parent());
        try {
            Check.equal(MemoryImageSource.class, loader.loadClass(HP_VIDEO_VIEW).getField("a").getType());
        } finally {
            loader.close();
        }
    }

    static void testAnUnknownJarFallsBackToHpsWindow() throws Exception {
        File jar = standInJar(new File(scratch(), "avctKVM.jar"));
        ByteArrayOutputStream said = new ByteArrayOutputStream();
        VendorClassLoader loader = ViewerMain.vendorLoader(Viewer.KVM, Collections.singletonList(jar), parent(), true,
                new PrintStream(said, true, "UTF-8"));
        try {
            Check.isTrue(!loader.isModernConsole(), "HP's window");
            Check.equal("vasistas: the modern console is not available (an avctKVM.jar it was not written"
                    + " for); using HP's console window.", said.toString("UTF-8").trim());
            Check.equal(MemoryImageSource.class, loader.loadClass(HP_VIDEO_VIEW).getField("a").getType());
        } finally {
            loader.close();
        }
    }

    static void testHpsWindowUnlessTheModernConsoleIsAskedFor() throws Exception {
        File jar = standInJar(new File(scratch(), "avctKVM.jar"));
        for (Viewer viewer : Viewer.values()) {
            ByteArrayOutputStream said = new ByteArrayOutputStream();
            boolean modern = viewer != Viewer.KVM;
            VendorClassLoader loader = ViewerMain.vendorLoader(viewer, Collections.singletonList(jar), parent(),
                    modern, new PrintStream(said, true, "UTF-8"));
            try {
                Check.isTrue(!loader.isModernConsole(), viewer + " uses HP's window");
                Check.equal("", said.toString("UTF-8"));
            } finally {
                loader.close();
            }
        }
        Check.equal("no avctKVM.jar", ModernConsole.unavailableReason(
                Collections.singletonList(new File(scratch(), "sw_avctVM.jar")), parent()));
    }

    static void testConsoleTakesAWindowStyleOrStaysTheEncryptionFlag() throws Exception {
        Main.Options modern = Main.Options.parse(new String[] {"--console", "modern"});
        Check.equal("modern", modern.consoleWindow);
        Check.isTrue(!modern.console, "not the encryption flag");
        Check.equal("classic", Main.Options.parse(new String[] {"--console", "Classic"}).consoleWindow);
        Main.Options flag = Main.Options.parse(new String[] {"--console", "--yes"});
        Check.isTrue(flag.console && flag.yes && flag.consoleWindow == null, "the encryption flag");
        Check.isTrue(Main.Options.parse(new String[] {"--console"}).console, "the encryption flag, last");
        Check.equal("modern", Main.Options.consoleWindow(null, " Modern "));
        Check.equal("classic", Main.Options.consoleWindow("classic", "modern"));
        Check.equal(null, Main.Options.consoleWindow(null, ""));
        Check.equal(null, Main.Options.consoleWindow(null, null));
        Check.fails(Main.UsageException.class, () -> Main.Options.consoleWindow(null, "fancy"));
    }

    static void testTheModernConsolesViewerOptions() {
        Check.equal(Arrays.asList("-Drac.console=modern", "--add-exports=java.desktop/com.apple.eawt=ALL-UNNAMED"),
                Main.modernConsoleOptions(true));
        Check.equal(Collections.singletonList("-D" + ModernConsole.PROPERTY + "=modern"),
                Main.modernConsoleOptions(false));
    }

    static void testTheStatusBarSummarisesTheViewersHandshakes() {
        Check.equal("Encrypted (TLSv1), key checked",
                ViewerMain.encryptionSummary(ViewerTls.describe("TLSv1", "SSL_RSA_WITH_3DES_EDE_CBC_SHA", true)));
        Check.equal("Encrypted (TLSv1), key not checked",
                ViewerMain.encryptionSummary(ViewerTls.describe("TLSv1", "SSL_RSA_WITH_3DES_EDE_CBC_SHA", false)));
        Check.equal(null, ViewerMain.encryptionSummary("vasistas: modern console; typing for a French"
                + " (AZERTY) remote keyboard, changed in its Keyboard menu."));
        Check.equal(null, ViewerMain.encryptionSummary(""));
    }

    private static void changes(ZipFile zip, String className, String hpName, String ourName) throws Exception {
        ZipEntry entry = zip.getEntry(className.replace('.', '/') + ".class");
        InputStream in = zip.getInputStream(entry);
        byte[] original;
        try {
            original = IO.readAll(in);
        } finally {
            in.close();
        }
        byte[] modern = VendorClassLoader.patch(className, original, true);
        byte[] classic = VendorClassLoader.patch(className, original, false);
        Check.isTrue(names(original, hpName) && !names(original, ourName), className + " as HP wrote it");
        Check.isTrue(names(modern, ourName) && !names(modern, hpName), className + " for the modern console");
        Check.isTrue(names(classic, hpName) && !names(classic, ourName), className + " for HP's window");
    }

    /** Whether the class file names the class, as a class constant or in a descriptor. */
    private static boolean names(byte[] classFile, String internalName) throws Exception {
        String text = new String(classFile, "ISO-8859-1");
        String constant = (char) (internalName.length() >> 8) + "" + (char) (internalName.length() & 0xFF) + internalName;
        return text.contains(constant) || text.contains("L" + internalName + ";");
    }

    /** A jar holding {@link StandInVideoView} under the name of HP's video view. */
    private static File standInJar(File jar) throws Exception {
        InputStream in = StandInVideoView.class.getResourceAsStream("StandInVideoView.class");
        byte[] bytes;
        try {
            bytes = IO.readAll(in);
        } finally {
            in.close();
        }
        byte[] renamed = ClassFileRewriter.rename(bytes, Collections.singletonMap(
                "net/noumezon/rac/StandInVideoView", HP_VIDEO_VIEW.replace('.', '/')));
        ZipOutputStream out = new ZipOutputStream(new FileOutputStream(jar));
        try {
            out.putNextEntry(new ZipEntry(HP_VIDEO_VIEW.replace('.', '/') + ".class"));
            out.write(renamed);
            out.closeEntry();
        } finally {
            out.close();
        }
        return jar;
    }

    private static File scratch() {
        File dir = new File(System.getProperty("java.io.tmpdir"), "modern-console-test");
        dir.mkdirs();
        return dir;
    }

    private static ClassLoader parent() {
        return ModernConsoleTest.class.getClassLoader();
    }

    private static File kvmJar() {
        String path = System.getenv("RAC_TEST_VENDOR_KVM");
        if (path == null || path.isEmpty()) {
            Check.skip("set RAC_TEST_VENDOR_KVM to a copy of the card's avctKVM.jar");
        }
        return new File(path);
    }
}
