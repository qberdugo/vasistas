package net.noumezon.rac;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.noumezon.rac.kvm.ServerControl;

/**
 * What the virtual media viewer serves the server: the images mapped to the
 * card's drives and the bytes read from each, as its drive library sees them.
 * HP's classes and this app's share it in the viewer JVM, so it lives outside
 * the packages the vendor loader defines itself.
 */
public final class MediaActivity {
    private static final class Mapping {
        final String name;
        long bytesRead;
        long sampledBytes;
        long sampledNanos;

        Mapping(String name, long nanos) {
            this.name = name;
            this.sampledNanos = nanos;
        }

        ServerControl.MappedImage image(long bytesPerSecond) {
            return new ServerControl.MappedImage(ServerControl.Drive.of(name), name, bytesRead, bytesPerSecond);
        }
    }

    private static final Map<Integer, Mapping> MAPPED = new LinkedHashMap<Integer, Mapping>();
    private static ServerControl.MappedImage released;
    private static int releases;

    private MediaActivity() {}

    /** The drive library opened {@code path} as {@code handle} to serve one of the card's drives. */
    public static void mapped(int handle, String path) {
        Mapping mapping = new Mapping(new File(path).getName(), System.nanoTime());
        synchronized (MAPPED) {
            MAPPED.put(handle, mapping);
        }
    }

    /** The server read {@code bytes} through {@code handle}; reads of images that are not mapped do not count. */
    public static void read(int handle, int bytes) {
        if (bytes <= 0) {
            return;
        }
        synchronized (MAPPED) {
            Mapping mapping = MAPPED.get(handle);
            if (mapping != null) {
                mapping.bytesRead += bytes;
            }
        }
    }

    /** {@code handle} is closed; {@code byTheCard} when the card released its mapping, rather than the user. */
    public static void closed(int handle, boolean byTheCard) {
        synchronized (MAPPED) {
            Mapping mapping = MAPPED.remove(handle);
            if (mapping != null && byTheCard) {
                released = mapping.image(0);
                releases++;
            }
        }
    }

    /**
     * What the window serves at {@code nanos}; each image's speed is the bytes
     * per second read since the previous sample.
     */
    public static ServerControl.Media sample(long nanos) {
        List<ServerControl.MappedImage> images = new ArrayList<ServerControl.MappedImage>();
        synchronized (MAPPED) {
            for (Mapping mapping : MAPPED.values()) {
                long elapsed = nanos - mapping.sampledNanos;
                long rate = elapsed > 0 ? (mapping.bytesRead - mapping.sampledBytes) * 1000000000L / elapsed : 0;
                mapping.sampledBytes = mapping.bytesRead;
                mapping.sampledNanos = nanos;
                images.add(mapping.image(rate));
            }
            return new ServerControl.Media(true, true, images, released, releases);
        }
    }

    static void forget() {
        synchronized (MAPPED) {
            MAPPED.clear();
            released = null;
            releases = 0;
        }
    }
}
