package net.noumezon.rac.vm;

import com.avocent.vm.InterfaceNativeLibrary;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.HashMap;
import java.util.Map;
import net.noumezon.rac.MediaActivity;

/**
 * Pure-Java replacement for HP's per-OS drive libraries (libavmlinux.so,
 * avmWin32.dll). HP's client sends ISO and floppy image I/O through this
 * interface as well, so images work on any OS; physical drives are not
 * offered, and images are only ever opened read-only. Conventions follow the
 * Linux library: capacity queries return 1 on success and fill
 * {blocks, blockSize}, openDrive returns -1 on failure, and reads return the
 * number of bytes read.
 */
public final class PortableDriveLibrary implements InterfaceNativeLibrary {
    private static final int CD_BLOCK = 2048;
    private static final int FLOPPY_BLOCK = 512;
    /** HP's handler of a mapped drive, the one class that opens an image to serve it. */
    static final String MAPPING_CALLER = "com.avocent.vm.ApplianceSession$FileStuff";
    /** The thread HP starts to unmap a drive when the card releases its mapping. */
    static final String RELEASE_THREAD = "com.avocent.vm.ApplianceSession$4";

    /** Handles are shared: the viewer opens a file through one instance and may read it through another. */
    private static final Object LOCK = new Object();
    private static final Map<Integer, RandomAccessFile> FILES = new HashMap<Integer, RandomAccessFile>();
    private static int nextHandle = 1;

    @Override
    public void initLib() {
    }

    @Override
    public int findDrives(String[] names, String[] descriptions) {
        return 0;
    }

    @Override
    public boolean storageCheckVerify(String path) {
        return new File(path).isFile();
    }

    @Override
    public boolean hasAccessRights(String path) {
        return new File(path).canRead();
    }

    @Override
    public int getCdCapacity(String path, int[] capacity) {
        return capacity(path, CD_BLOCK, capacity);
    }

    @Override
    public int getCdToc(String path, byte[] toc) {
        return 0;
    }

    @Override
    public int getFloppyCapacity(String path, int[] capacity) {
        return capacity(path, FLOPPY_BLOCK, capacity);
    }

    @Override
    public int lockCd(String path) {
        return 0;
    }

    @Override
    public int unlockCd(String path) {
        return 0;
    }

    @Override
    public int ejectCd(String path) {
        return 0;
    }

    @Override
    public int openDrive(String path, boolean write, boolean exclusive) {
        return open(path, write, openedForMapping());
    }

    /**
     * HP's media window also opens an image to look at it when it is added;
     * only {@link #MAPPING_CALLER} opens one to serve it.
     */
    static boolean openedForMapping() {
        return mappingCaller(new Throwable().getStackTrace());
    }

    /** Whether the first caller outside this class is {@link #MAPPING_CALLER}. */
    static boolean mappingCaller(StackTraceElement[] frames) {
        for (StackTraceElement frame : frames) {
            if (!frame.getClassName().equals(PortableDriveLibrary.class.getName())) {
                return frame.getClassName().equals(MAPPING_CALLER);
            }
        }
        return false;
    }

    static int open(String path, boolean write, boolean mapping) {
        if (write || !new File(path).isFile()) {
            return -1;
        }
        RandomAccessFile file;
        try {
            file = new RandomAccessFile(path, "r");
        } catch (IOException e) {
            return -1;
        }
        int handle;
        synchronized (LOCK) {
            while (nextHandle <= 0 || FILES.containsKey(nextHandle)) {
                nextHandle = nextHandle <= 0 ? 1 : nextHandle + 1;
            }
            handle = nextHandle++;
            FILES.put(handle, file);
        }
        if (mapping) {
            MediaActivity.mapped(handle, path);
        }
        return handle;
    }

    /** Whether any frame of {@code frames} runs in {@code className}. */
    static boolean calledFrom(StackTraceElement[] frames, String className) {
        for (StackTraceElement frame : frames) {
            if (frame.getClassName().equals(className)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void closeDrive(int handle, boolean unused) {
        MediaActivity.closed(handle, calledFrom(new Throwable().getStackTrace(), RELEASE_THREAD));
        RandomAccessFile file;
        synchronized (LOCK) {
            file = FILES.remove(handle);
        }
        if (file != null) {
            try {
                file.close();
            } catch (IOException ignored) {
                // Read-only: nothing is lost.
            }
        }
    }

    @Override
    public void seekDrive(int handle, long offset) throws com.avocent.lib.b.a {
        RandomAccessFile file = file(handle);
        synchronized (file) {
            try {
                file.seek(offset);
            } catch (IOException e) {
                throw failure(e);
            }
        }
    }

    @Override
    public int readDrive(int handle, int length, byte[] buffer) throws com.avocent.lib.b.a {
        RandomAccessFile file = file(handle);
        synchronized (file) {
            return counted(handle, read(file, buffer, Math.min(length, buffer.length)));
        }
    }

    @Override
    public int readDrive(int handle, byte[] buffer) throws com.avocent.lib.b.a {
        RandomAccessFile file = file(handle);
        synchronized (file) {
            return counted(handle, read(file, buffer, buffer.length));
        }
    }

    @Override
    public int readDrive(int handle, int block, int blockSize, byte[] buffer) throws com.avocent.lib.b.a {
        RandomAccessFile file = file(handle);
        synchronized (file) {
            try {
                file.seek((block & 0xFFFFFFFFL) * blockSize);
            } catch (IOException e) {
                throw failure(e);
            }
            return counted(handle, read(file, buffer, buffer.length));
        }
    }

    private static int counted(int handle, int bytes) {
        MediaActivity.read(handle, bytes);
        return bytes;
    }

    @Override
    public int readCDDevice(int handle, int block, byte[] buffer) throws com.avocent.lib.b.a {
        return readDrive(handle, block, CD_BLOCK, buffer);
    }

    @Override
    public int writeDrive(int handle, byte[] buffer) {
        return -1;
    }

    @Override
    public int writeSectors(int handle, int block, int count, int blockSize, byte[] buffer) {
        return -1;
    }

    @Override
    public boolean isFloppyWritable(int handle) {
        return false;
    }

    @Override
    public boolean isDeviceWritable(int handle) {
        return false;
    }

    private static RandomAccessFile file(int handle) throws com.avocent.lib.b.a {
        RandomAccessFile file;
        synchronized (LOCK) {
            file = FILES.get(handle);
        }
        if (file == null) {
            throw new com.avocent.lib.b.a("No open drive with handle " + handle);
        }
        return file;
    }

    private static int read(RandomAccessFile file, byte[] buffer, int length) throws com.avocent.lib.b.a {
        try {
            int total = 0;
            while (total < length) {
                int n = file.read(buffer, total, length - total);
                if (n < 0) {
                    break;
                }
                total += n;
            }
            return total;
        } catch (IOException e) {
            throw failure(e);
        }
    }

    private static int capacity(String path, int blockSize, int[] capacity) {
        File file = new File(path);
        if (!file.isFile() || capacity == null || capacity.length < 2) {
            return 0;
        }
        capacity[0] = (int) Math.min(Integer.MAX_VALUE, file.length() / blockSize);
        capacity[1] = blockSize;
        return 1;
    }

    private static com.avocent.lib.b.a failure(IOException e) {
        return new com.avocent.lib.b.a(String.valueOf(e.getMessage()));
    }
}
