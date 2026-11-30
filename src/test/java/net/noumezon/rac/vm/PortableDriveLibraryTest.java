package net.noumezon.rac.vm;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.noumezon.rac.Check;
import net.noumezon.rac.MediaActivity;
import net.noumezon.rac.kvm.ServerControl;

final class PortableDriveLibraryTest {
    private PortableDriveLibraryTest() {}

    static void testCapacityAndSequentialReads() throws Exception {
        File image = image(5000);
        try {
            PortableDriveLibrary library = new PortableDriveLibrary();
            int[] capacity = new int[2];
            Check.equal(1, library.getCdCapacity(image.getPath(), capacity));
            Check.equal(new int[] {2, 2048}, capacity);
            Check.equal(1, library.getFloppyCapacity(image.getPath(), capacity));
            Check.equal(new int[] {9, 512}, capacity);

            int handle = library.openDrive(image.getPath(), false, false);
            Check.isTrue(handle > 0, "positive handle");
            byte[] buffer = new byte[4096];
            Check.equal(4096, library.readDrive(handle, buffer));
            Check.equal(pattern(0, 4096), buffer);
            Check.equal(904, library.readDrive(handle, buffer));
            Check.equal(pattern(4096, 904), Arrays.copyOf(buffer, 904));
            Check.equal(0, library.readDrive(handle, buffer));

            library.seekDrive(handle, 2048);
            Check.equal(100, library.readDrive(handle, 100, buffer));
            Check.equal(pattern(2048, 100), Arrays.copyOf(buffer, 100));

            byte[] block = new byte[512];
            Check.equal(512, library.readDrive(handle, 3, 512, block));
            Check.equal(pattern(1536, 512), block);
            library.closeDrive(handle, false);
        } finally {
            image.delete();
        }
    }

    static void testHandlesAreSharedBetweenInstances() throws Exception {
        File image = image(1024);
        try {
            int handle = new PortableDriveLibrary().openDrive(image.getPath(), false, false);
            byte[] buffer = new byte[16];
            PortableDriveLibrary other = new PortableDriveLibrary();
            other.seekDrive(handle, 16);
            Check.equal(16, other.readDrive(handle, buffer));
            Check.equal(pattern(16, 16), buffer);
            other.closeDrive(handle, false);
        } finally {
            image.delete();
        }
    }

    static void testOffsetsBeyondFourGigabytes() throws Exception {
        if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) {
            Check.skip("sparse files are not reliable on Windows");
        }
        File image = File.createTempFile("big", ".iso");
        try {
            long offset = (4L << 30) + 4096;
            RandomAccessFile file = new RandomAccessFile(image, "rw");
            try {
                file.setLength(offset + 2048);
                file.seek(offset);
                file.write(pattern(7, 2048));
            } finally {
                file.close();
            }
            PortableDriveLibrary library = new PortableDriveLibrary();
            int[] capacity = new int[2];
            library.getCdCapacity(image.getPath(), capacity);
            Check.equal((int) ((offset + 2048) / 2048), capacity[0]);
            int handle = library.openDrive(image.getPath(), false, false);
            byte[] buffer = new byte[2048];
            library.seekDrive(handle, offset);
            Check.equal(2048, library.readDrive(handle, buffer));
            Check.equal(pattern(7, 2048), buffer);
            Check.equal(2048, library.readCDDevice(handle, (int) (offset / 2048), buffer));
            Check.equal(pattern(7, 2048), buffer);
            library.closeDrive(handle, false);
        } finally {
            image.delete();
        }
    }

    static void testReadOnly() throws Exception {
        File image = image(512);
        try {
            PortableDriveLibrary library = new PortableDriveLibrary();
            Check.equal(-1, library.openDrive(image.getPath(), true, false));
            int handle = library.openDrive(image.getPath(), false, false);
            Check.equal(-1, library.writeDrive(handle, new byte[512]));
            Check.equal(-1, library.writeSectors(handle, 0, 1, 512, new byte[512]));
            Check.isTrue(!library.isFloppyWritable(handle), "floppy not writable");
            Check.isTrue(!library.isDeviceWritable(handle), "device not writable");
            library.closeDrive(handle, false);
            Check.equal(pattern(0, 512), readFile(image));
        } finally {
            image.delete();
        }
    }

    static void testMissingFilesAndClosedHandles() throws Exception {
        final PortableDriveLibrary library = new PortableDriveLibrary();
        Check.equal(-1, library.openDrive("/no/such/file.iso", false, false));
        Check.equal(-1, library.openDrive(System.getProperty("java.io.tmpdir"), false, false));
        Check.equal(0, library.getCdCapacity("/no/such/file.iso", new int[2]));
        Check.equal(0, library.findDrives(new String[8], new String[8]));
        File image = image(512);
        try {
            final int handle = library.openDrive(image.getPath(), false, false);
            library.closeDrive(handle, false);
            library.closeDrive(handle, false);
            Check.fails(com.avocent.lib.b.a.class, new Check.Action() {
                @Override
                public void run() throws Exception {
                    library.readDrive(handle, new byte[16]);
                }
            });
        } finally {
            image.delete();
        }
    }

    static void testOnlyHpsDriveHandlerMapsAnImage() throws Exception {
        File image = image(5000);
        try {
            PortableDriveLibrary library = new PortableDriveLibrary();
            int probe = library.openDrive(image.getPath(), false, false);
            Check.equal(100, library.readDrive(probe, 100, new byte[100]));
            Check.equal(Collections.emptyList(), MediaActivity.sample(System.nanoTime()).images);

            int mapped = PortableDriveLibrary.open(image.getPath(), false, true);
            Check.equal(2048, library.readDrive(mapped, new byte[2048]));
            Check.equal(2048, library.readCDDevice(mapped, 1, new byte[2048]));
            Check.equal(904, library.readDrive(mapped, 2, 2048, new byte[2048]));
            library.seekDrive(mapped, 0);
            Check.equal(10, library.readDrive(mapped, 10, new byte[64]));
            library.closeDrive(probe, false);
            List<ServerControl.MappedImage> images = MediaActivity.sample(System.nanoTime()).images;
            Check.equal(1, images.size());
            Check.equal(image.getName(), images.get(0).name);
            Check.equal(ServerControl.Drive.FLOPPY, images.get(0).drive);
            Check.equal(2048L + 2048 + 904 + 10, images.get(0).bytesRead);
            library.closeDrive(mapped, false);
            ServerControl.Media after = MediaActivity.sample(System.nanoTime());
            Check.equal(Collections.emptyList(), after.images);
            Check.equal(null, after.released);
        } finally {
            image.delete();
        }
    }

    static void testTheMappingCallerIsTheFirstFrameOutsideTheLibrary() {
        StackTraceElement library = frame(PortableDriveLibrary.class.getName(), "openDrive");
        StackTraceElement handler = frame("com.avocent.vm.ApplianceSession$FileStuff", "openFile");
        StackTraceElement probe = frame("com.avocent.vm.LocalDrive", "checkMedia");
        Check.isTrue(PortableDriveLibrary.mappingCaller(new StackTraceElement[] {library, library, handler, probe}),
                "HP's drive handler maps");
        Check.isTrue(!PortableDriveLibrary.mappingCaller(new StackTraceElement[] {library, probe, handler}),
                "a look at an image added to the list");
        Check.isTrue(!PortableDriveLibrary.mappingCaller(new StackTraceElement[] {library}), "no caller");
        Check.isTrue(!PortableDriveLibrary.openedForMapping(), "a test is not HP's drive handler");
        StackTraceElement release = frame(PortableDriveLibrary.RELEASE_THREAD, "run");
        Check.isTrue(PortableDriveLibrary.calledFrom(new StackTraceElement[] {library, handler, release},
                PortableDriveLibrary.RELEASE_THREAD), "the card released the mapping");
        Check.isTrue(!PortableDriveLibrary.calledFrom(new StackTraceElement[] {library, handler},
                PortableDriveLibrary.RELEASE_THREAD), "the user unmapped");
    }

    /** Runs against HP's avctVM.jar from the card, when RAC_TEST_VENDOR_VM points at a copy. */
    static void testInHpsJarOnlyTheDriveHandlerAndTwoProbesOpenImages() throws Exception {
        Check.equal(Arrays.asList(PortableDriveLibrary.MAPPING_CALLER, "com.avocent.vm.LocalDrive",
                "com.avocent.vm.LocalDrives$CheckFloppyWriteable$1"), classesNaming("openDrive"));
    }

    /** Runs against HP's avctVM.jar from the card, when RAC_TEST_VENDOR_VM points at a copy. */
    static void testInHpsJarOnlyTheCardsReleaseStartsTheReleaseThread() throws Exception {
        String thread = PortableDriveLibrary.RELEASE_THREAD.replace('.', '/');
        Check.equal(Collections.singletonList("com.avocent.vm.ApplianceSession"), classesNaming(thread));
        String session = latin1(classBytes("com/avocent/vm/ApplianceSession.class"));
        int handler = session.indexOf(utf8("responseReleaseMapping"));
        Check.isTrue(handler > 0, "ApplianceSession handles the card's release message");
        String code = latin1(classBytes(thread + ".class"));
        Check.isTrue(code.contains(utf8("unmapDrive")) && code.contains(utf8("ejectCd")), "it unmaps, then ejects");
    }

    /** The classes in HP's jar other than the drive libraries whose constants include {@code text}. */
    private static List<String> classesNaming(String text) throws Exception {
        List<String> classes = new ArrayList<String>();
        ZipFile zip = new ZipFile(vendorJar());
        try {
            for (Enumeration<? extends ZipEntry> e = zip.entries(); e.hasMoreElements(); ) {
                ZipEntry entry = e.nextElement();
                String name = entry.getName();
                if (!name.endsWith(".class") || name.equals(text + ".class") || name.matches(
                        "com/avocent/vm/(avm(Win|Linux|Solaris)Library|InterfaceNativeLibrary)\\.class")) {
                    continue;
                }
                InputStream in = zip.getInputStream(entry);
                try {
                    if (latin1(in.readAllBytes()).contains(utf8(text))) {
                        classes.add(name.substring(0, name.length() - 6).replace('/', '.'));
                    }
                } finally {
                    in.close();
                }
            }
        } finally {
            zip.close();
        }
        Collections.sort(classes);
        return classes;
    }

    private static byte[] classBytes(String entry) throws Exception {
        ZipFile zip = new ZipFile(vendorJar());
        try {
            InputStream in = zip.getInputStream(zip.getEntry(entry));
            try {
                return in.readAllBytes();
            } finally {
                in.close();
            }
        } finally {
            zip.close();
        }
    }

    private static String vendorJar() {
        String path = System.getenv("RAC_TEST_VENDOR_VM");
        if (path == null || path.isEmpty()) {
            Check.skip("set RAC_TEST_VENDOR_VM to a copy of the card's avctVM.jar");
        }
        return path;
    }

    /** {@code text} as a class file constant: its tag, its length, then its ASCII characters. */
    private static String utf8(String text) {
        return "\u0001" + (char) (text.length() >> 8) + (char) (text.length() & 0xFF) + text;
    }

    private static String latin1(byte[] bytes) {
        return new String(bytes, StandardCharsets.ISO_8859_1);
    }

    private static StackTraceElement frame(String className, String method) {
        return new StackTraceElement(className, method, null, -1);
    }

    private static File image(int size) throws IOException {
        File image = File.createTempFile("image", ".img");
        RandomAccessFile file = new RandomAccessFile(image, "rw");
        try {
            file.write(pattern(0, size));
        } finally {
            file.close();
        }
        return image;
    }

    private static byte[] readFile(File f) throws IOException {
        RandomAccessFile file = new RandomAccessFile(f, "r");
        try {
            byte[] data = new byte[(int) file.length()];
            file.readFully(data);
            return data;
        } finally {
            file.close();
        }
    }

    private static byte[] pattern(int start, int length) {
        byte[] data = new byte[length];
        for (int i = 0; i < length; i++) {
            data[i] = (byte) ((start + i) * 31 + ((start + i) >> 8));
        }
        return data;
    }
}
