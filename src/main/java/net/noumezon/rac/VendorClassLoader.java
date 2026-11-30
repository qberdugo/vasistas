package net.noumezon.rac;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Loads HP's viewer classes straight from the jars served by the card, swaps
 * its Windows/Linux/Solaris-only drive libraries for the portable ones in
 * {@code net.noumezon.rac.vm}, and bases the console's menu bar on
 * {@link ConsoleMenuBar}. For the modern console it also makes HP's console
 * build the adapter's classes in {@code net.noumezon.rac.hp} and decode into
 * {@link net.noumezon.rac.kvm.FrameSource}s. Classes are defined from bytes,
 * so the jars' obsolete signatures are never checked.
 */
final class VendorClassLoader extends ClassLoader {
    private static final String SHIM_PACKAGE = "net.noumezon.rac.vm.";
    /** The modern console's subclasses of HP's classes, which must be defined beside them. */
    private static final String ADAPTER_PACKAGE = "net.noumezon.rac.hp.";
    /** Never delegated: compile-time stubs of these classes must not shadow the real ones. */
    private static final String VENDOR_PACKAGE = "com.avocent.";
    private static final String PORTABLE_LIBRARY = "net/noumezon/rac/vm/PortableDriveLibrary";

    /** Applied to every vendor class: each drive library becomes the portable one. */
    private static final Map<String, String> LIBRARY_RENAMES = new HashMap<String, String>();
    /** Applied to the classes that pick a drive library from the OS helper. */
    private static final Map<String, String> PLATFORM_RENAMES = new HashMap<String, String>();
    private static final List<String> LIBRARY_PICKERS = new ArrayList<String>();
    /** HP's console menu bar, a direct subclass of JMenuBar that names it nowhere else. */
    static final String CONSOLE_MENU_BAR = "com.avocent.a.a.d.b";
    private static final Map<String, String> MENU_BAR_RENAMES = new HashMap<String, String>();
    /**
     * The modern console's changes, by class: HP's main builds the adapter's UI
     * factory, the factory the adapter's hidden frames, and the video views
     * decode into frame sources. All three views name the inherited image
     * source field, so they change together.
     */
    static final Map<String, Map<String, String>> CONSOLE_RENAMES = new HashMap<String, Map<String, String>>();

    static {
        LIBRARY_RENAMES.put("com/avocent/vm/avmWinLibrary", PORTABLE_LIBRARY);
        LIBRARY_RENAMES.put("com/avocent/vm/avmLinuxLibrary", PORTABLE_LIBRARY);
        LIBRARY_RENAMES.put("com/avocent/vm/avmSolarisLibrary", PORTABLE_LIBRARY);
        PLATFORM_RENAMES.putAll(LIBRARY_RENAMES);
        PLATFORM_RENAMES.put("com/avocent/lib/e/a", "net/noumezon/rac/vm/PortablePlatform");
        LIBRARY_PICKERS.add("com.avocent.vm.ApplianceSession");
        LIBRARY_PICKERS.add("com.avocent.vm.LocalDrive");
        LIBRARY_PICKERS.add("com.avocent.vm.LocalDrives");
        MENU_BAR_RENAMES.putAll(LIBRARY_RENAMES);
        MENU_BAR_RENAMES.put("javax/swing/JMenuBar", "net/noumezon/rac/ConsoleMenuBar");
        consoleRename("com.avocent.kvm.client.Main", "com/avocent/kvm/client/j", "net/noumezon/rac/hp/HpFactory");
        consoleRename("com.avocent.kvm.client.j", "com/avocent/a/a/b/e", "net/noumezon/rac/hp/HpWindow");
        consoleRename("com.avocent.kvm.client.j", "com/avocent/a/a/b/d", "net/noumezon/rac/hp/HpFullScreen");
        for (String view : new String[] {"com.avocent.kvm.c.pb", "com.avocent.kvm.c.qb", "com.avocent.kvm.c.rb"}) {
            consoleRename(view, "java/awt/image/MemoryImageSource", "net/noumezon/rac/kvm/FrameSource");
        }
    }

    private static void consoleRename(String className, String from, String to) {
        Map<String, String> renames = CONSOLE_RENAMES.get(className);
        if (renames == null) {
            renames = new HashMap<String, String>(LIBRARY_RENAMES);
            CONSOLE_RENAMES.put(className, renames);
        }
        renames.put(from, to);
    }

    private final List<File> jarPaths;
    private final List<ZipFile> jars = new ArrayList<ZipFile>();
    private final boolean modernConsole;

    VendorClassLoader(List<File> jarPaths, ClassLoader parent) throws IOException {
        this(jarPaths, parent, false);
    }

    /** With {@code modernConsole}, HP's console runs inside the modern console window. */
    VendorClassLoader(List<File> jarPaths, ClassLoader parent, boolean modernConsole) throws IOException {
        super(parent);
        this.modernConsole = modernConsole;
        this.jarPaths = new ArrayList<File>(jarPaths);
        try {
            for (File f : jarPaths) {
                jars.add(new ZipFile(f));
            }
        } catch (IOException e) {
            close();
            throw e;
        }
    }

    boolean isModernConsole() {
        return modernConsole;
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (!name.startsWith(SHIM_PACKAGE) && !name.startsWith(ADAPTER_PACKAGE) && !name.startsWith(VENDOR_PACKAGE)) {
            return super.loadClass(name, resolve);
        }
        synchronized (getClassLoadingLock(name)) {
            Class<?> c = findLoadedClass(name);
            if (c == null) {
                c = findClass(name);
            }
            if (resolve) {
                resolveClass(c);
            }
            return c;
        }
    }

    @Override
    protected Class<?> findClass(String name) throws ClassNotFoundException {
        String path = name.replace('.', '/') + ".class";
        try {
            byte[] bytes;
            if (name.startsWith(SHIM_PACKAGE) || name.startsWith(ADAPTER_PACKAGE)) {
                bytes = readOwnResource(path);
            } else {
                bytes = readVendorEntry(path);
                if (bytes != null) {
                    bytes = patch(name, bytes, modernConsole);
                }
            }
            if (bytes == null) {
                throw new ClassNotFoundException(name);
            }
            return defineClass(name, bytes, 0, bytes.length);
        } catch (IOException e) {
            throw new ClassNotFoundException(name, e);
        }
    }

    /** The vendor class as this loader defines it for HP's own console window. */
    static byte[] patch(String className, byte[] classFile) throws IOException {
        return patch(className, classFile, false);
    }

    /** The vendor class as this loader defines it, for the modern console or HP's own window. */
    static byte[] patch(String className, byte[] classFile, boolean modernConsole) throws IOException {
        Map<String, String> renames = LIBRARY_PICKERS.contains(className) ? PLATFORM_RENAMES
                : CONSOLE_MENU_BAR.equals(className) ? MENU_BAR_RENAMES : LIBRARY_RENAMES;
        if (modernConsole && CONSOLE_RENAMES.containsKey(className)) {
            renames = CONSOLE_RENAMES.get(className);
        }
        return ClassFileRewriter.rename(classFile, renames);
    }

    @Override
    public URL getResource(String name) {
        URL url = findResource(name);
        return url != null ? url : super.getResource(name);
    }

    @Override
    protected URL findResource(String name) {
        for (int i = 0; i < jars.size(); i++) {
            if (jars.get(i).getEntry(name) != null) {
                try {
                    return URI.create("jar:" + jarPaths.get(i).toURI() + "!/" + name).toURL();
                } catch (MalformedURLException | IllegalArgumentException e) {
                    return null;
                }
            }
        }
        return null;
    }

    @Override
    protected Enumeration<URL> findResources(String name) {
        List<URL> found = new ArrayList<URL>();
        URL url = findResource(name);
        if (url != null) {
            found.add(url);
        }
        return Collections.enumeration(found);
    }

    void close() {
        for (ZipFile jar : jars) {
            try {
                jar.close();
            } catch (IOException ignored) {
                // Nothing left to release.
            }
        }
        jars.clear();
    }

    private byte[] readVendorEntry(String path) throws IOException {
        for (ZipFile jar : jars) {
            ZipEntry entry = jar.getEntry(path);
            if (entry != null) {
                InputStream in = jar.getInputStream(entry);
                try {
                    return IO.readAll(in);
                } finally {
                    in.close();
                }
            }
        }
        return null;
    }

    private static byte[] readOwnResource(String path) throws IOException {
        InputStream in = VendorClassLoader.class.getClassLoader().getResourceAsStream(path);
        if (in == null) {
            return null;
        }
        try {
            return IO.readAll(in);
        } finally {
            in.close();
        }
    }
}
