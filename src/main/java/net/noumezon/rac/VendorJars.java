package net.noumezon.rac;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.zip.ZipFile;

/**
 * HP's viewer jars, downloaded from the card on first use and cached per card.
 * They are never redistributed with this client.
 */
final class VendorJars {
    private static final int MAX_JAR_SIZE = 32 * 1024 * 1024;
    private static final String VM_INTERFACE = "com/avocent/vm/InterfaceNativeLibrary.class";

    private final File dir;

    VendorJars(File cacheRoot, Card card) {
        this.dir = new File(cacheRoot, card.cacheKey());
    }

    static File defaultCacheRoot() {
        String override = System.getenv("RAC_CACHE");
        if (override != null && !override.isEmpty()) {
            return new File(override);
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String home = System.getProperty("user.home");
        if (os.contains("mac")) {
            return new File(home, "Library/Caches/vasistas");
        }
        if (os.contains("win")) {
            String local = System.getenv("LOCALAPPDATA");
            return new File(local != null ? local : home, "vasistas");
        }
        String xdg = System.getenv("XDG_CACHE_HOME");
        return new File(xdg != null && !xdg.isEmpty() ? xdg : home + "/.cache", "vasistas");
    }

    File file(Viewer viewer) {
        return new File(dir, viewer.jar);
    }

    boolean has(Viewer viewer) {
        return file(viewer).isFile();
    }

    /**
     * Returns the cached jar, downloading it through {@code endpoint} when
     * missing or when {@code refresh} is set. The viewer runs this code, so
     * it comes over the card's pinned HTTPS when the card has HTTPS.
     */
    File ensure(Viewer viewer, boolean refresh, Endpoint endpoint, Log log) throws IOException {
        File target = file(viewer);
        if (!refresh && target.isFile()) {
            return target;
        }
        String path = "software/" + viewer.jar;
        URL url = endpoint.url(path);
        log.line("Downloading " + url + " (" + endpoint.security() + ")");
        try {
            HttpURLConnection connection = endpoint.open(path);
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(30000);
            try {
                int status = connection.getResponseCode();
                if (status != HttpURLConnection.HTTP_OK) {
                    throw new IOException("The card answered HTTP " + status + " for " + url);
                }
                long length = connection.getContentLengthLong();
                if (length > MAX_JAR_SIZE) {
                    throw new IOException(url + " is unexpectedly large (" + length + " bytes)");
                }
                InputStream in = connection.getInputStream();
                try {
                    install(viewer, in, target, log);
                } finally {
                    in.close();
                }
            } finally {
                connection.disconnect();
            }
        } catch (IOException e) {
            throw endpoint.explain(e);
        }
        return target;
    }

    /** Copies a jar the user already has (from the card or an earlier download) into the cache. */
    Viewer importJar(File source, Log log) throws IOException {
        Viewer viewer = identify(source);
        InputStream in = new FileInputStream(source);
        try {
            install(viewer, in, file(viewer), log);
        } finally {
            in.close();
        }
        return viewer;
    }

    private void install(Viewer viewer, InputStream in, File target, Log log) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("Cannot create " + dir);
        }
        File temp = File.createTempFile(viewer.jar + ".", ".part", dir);
        try {
            MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
            OutputStream out = new FileOutputStream(temp);
            try {
                byte[] buffer = new byte[65536];
                long total = 0;
                for (int n; (n = in.read(buffer)) > 0; ) {
                    total += n;
                    if (total > MAX_JAR_SIZE) {
                        throw new IOException(viewer.jar + " is larger than " + MAX_JAR_SIZE + " bytes");
                    }
                    sha256.update(buffer, 0, n);
                    out.write(buffer, 0, n);
                }
            } finally {
                out.close();
            }
            validate(temp, viewer);
            try {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            log.line("Saved " + target + " (SHA-256 " + hex(sha256.digest()) + ")");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        } finally {
            temp.delete();
        }
    }

    private static Viewer identify(File jar) throws IOException {
        for (Viewer viewer : Viewer.values()) {
            try {
                validate(jar, viewer);
                return viewer;
            } catch (IOException notThisOne) {
                // Try the next viewer.
            }
        }
        throw new IOException(jar + " is not one of the card's viewer jars ("
                + Viewer.KVM.jar + " or " + Viewer.VMEDIA.jar + ")");
    }

    private static void validate(File jar, Viewer viewer) throws IOException {
        InputStream in = new FileInputStream(jar);
        try {
            if (in.read() != 'P' || in.read() != 'K') {
                throw new IOException(jar + " is not a jar file");
            }
        } finally {
            in.close();
        }
        ZipFile zip = new ZipFile(jar);
        try {
            if (zip.getEntry(viewer.mainClassEntry()) == null) {
                throw new IOException(jar + " does not contain " + viewer.mainClass);
            }
            if (viewer == Viewer.VMEDIA && zip.getEntry(VM_INTERFACE) == null) {
                throw new IOException(jar + " does not contain the drive library interface");
            }
        } finally {
            zip.close();
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder s = new StringBuilder();
        for (byte b : bytes) {
            s.append(String.format("%02x", b & 0xFF));
        }
        return s.toString();
    }
}
