package net.noumezon.rac;

import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.Charset;
import java.util.Collections;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.noumezon.rac.kvm.ServerControl;

/** Runs against HP's avctVM.jar from the card, when RAC_TEST_VENDOR_VM points at a copy. */
final class VendorVmTest {
    private static final String PLATFORM_HELPER = "com/avocent/lib/e/a";

    private VendorVmTest() {}

    static void testNoDriveLibraryOrPlatformCheckRemains() throws Exception {
        ZipFile zip = new ZipFile(jar());
        try {
            int pickers = 0;
            for (Enumeration<? extends ZipEntry> e = zip.entries(); e.hasMoreElements(); ) {
                ZipEntry entry = e.nextElement();
                String name = entry.getName();
                if (!name.endsWith(".class") || name.matches("com/avocent/vm/avm(Win|Linux|Solaris)Library\\.class")) {
                    continue;
                }
                String className = name.substring(0, name.length() - 6).replace('/', '.');
                String patched = latin1(VendorClassLoader.patch(className, read(zip, entry)));
                Check.isTrue(!patched.contains("com/avocent/vm/avm"), className + " still refers to a drive library");
                if (patched.contains("net/noumezon/rac/vm/PortablePlatform")) {
                    pickers++;
                    String classEntry = "\u0001\u0000" + (char) PLATFORM_HELPER.length() + PLATFORM_HELPER;
                    Check.isTrue(!patched.contains(classEntry) && !patched.contains("L" + PLATFORM_HELPER + ";"),
                            className + " still uses the OS helper");
                }
            }
            Check.equal(3, pickers);
        } finally {
            zip.close();
        }
    }

    static void testEveryClassLinksAgainstTheRealInterface() throws Exception {
        File jar = jar();
        VendorClassLoader loader = new VendorClassLoader(Collections.singletonList(jar), VendorVmTest.class.getClassLoader());
        ZipFile zip = new ZipFile(jar);
        try {
            for (Enumeration<? extends ZipEntry> e = zip.entries(); e.hasMoreElements(); ) {
                String name = e.nextElement().getName();
                if (name.endsWith(".class") && !name.matches("com/avocent/vm/avm(Win|Linux|Solaris)Library\\.class")) {
                    Class<?> c = Class.forName(name.substring(0, name.length() - 6).replace('/', '.'), false, loader);
                    c.getDeclaredMethods();
                    c.getDeclaredFields();
                }
            }
            Class<?> library = loader.loadClass("com.avocent.vm.InterfaceNativeLibrary");
            Class<?> shim = loader.loadClass("net.noumezon.rac.vm.PortableDriveLibrary");
            Check.isTrue(library.getClassLoader() == loader, "the vendor's interface, not the compile-time stub");
            Check.isTrue(shim.getClassLoader() == loader, "shim defined next to the vendor classes");
            Check.isTrue(library.isAssignableFrom(shim), "shim implements the vendor interface");
            for (Method m : library.getMethods()) {
                shim.getMethod(m.getName(), m.getParameterTypes());
            }
        } finally {
            zip.close();
            loader.close();
        }
    }

    static void testLocalDrivesPicksThePortableLibrary() throws Exception {
        VendorClassLoader loader = new VendorClassLoader(Collections.singletonList(jar()), VendorVmTest.class.getClassLoader());
        try {
            Class<?> drives = loader.loadClass("com.avocent.vm.LocalDrives");
            Object instance = drives.getConstructor(boolean.class).newInstance(false);
            Check.equal(0, drives.getMethod("getNumberLocalDrives").invoke(instance));
            Field library = drives.getDeclaredField("m_nativeLibrary");
            library.setAccessible(true);
            Check.equal("net.noumezon.rac.vm.PortableDriveLibrary", library.get(null).getClass().getName());
        } finally {
            loader.close();
        }
    }

    static void testTheDriveLibraryNextToHpsClassesReportsToTheApp() throws Exception {
        VendorClassLoader loader = new VendorClassLoader(Collections.singletonList(jar()), VendorVmTest.class.getClassLoader());
        File image = File.createTempFile("served", ".iso");
        MediaActivity.forget();
        try {
            Class<?> shim = loader.loadClass("net.noumezon.rac.vm.PortableDriveLibrary");
            Check.isTrue(shim.getClassLoader() == loader && shim != net.noumezon.rac.vm.PortableDriveLibrary.class,
                    "the copy next to HP's classes");
            Method open = shim.getDeclaredMethod("open", String.class, boolean.class, boolean.class);
            open.setAccessible(true);
            int handle = (Integer) open.invoke(null, image.getPath(), false, true);
            Check.isTrue(handle > 0, "opened");
            Check.equal(Collections.singletonList(new ServerControl.MappedImage(ServerControl.Drive.CD,
                    image.getName(), 0, 0)), MediaActivity.sample(System.nanoTime()).images);
            shim.getMethod("closeDrive", int.class, boolean.class).invoke(shim.getConstructor().newInstance(), handle,
                    false);
            ServerControl.Media after = MediaActivity.sample(System.nanoTime());
            Check.equal(Collections.emptyList(), after.images);
            Check.equal(null, after.released);
        } finally {
            MediaActivity.forget();
            image.delete();
            loader.close();
        }
    }

    private static File jar() {
        String path = System.getenv("RAC_TEST_VENDOR_VM");
        if (path == null || path.isEmpty()) {
            Check.skip("set RAC_TEST_VENDOR_VM to a copy of the card's avctVM.jar");
        }
        return new File(path);
    }

    private static byte[] read(ZipFile zip, ZipEntry entry) throws Exception {
        InputStream in = zip.getInputStream(entry);
        try {
            return IO.readAll(in);
        } finally {
            in.close();
        }
    }

    private static String latin1(byte[] bytes) {
        return new String(bytes, Charset.forName("ISO-8859-1"));
    }
}
