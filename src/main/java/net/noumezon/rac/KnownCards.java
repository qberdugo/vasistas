package net.noumezon.rac;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The key each card must present over HTTPS, kept like SSH's known_hosts:
 * one line per card. Pins are hashes of public keys, not secrets.
 */
final class KnownCards {
    /** The app gave the card this key and saw the card present it. */
    static final String VERIFIED = "verified";
    /** Saved the first time the card was reached; nothing proves it is the card's own key. */
    static final String FIRST_USE = "first-use";

    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final String HEADER = String.join("\n",
            "# Keys of the HP MicroServer Remote Access Cards that Vasistas reaches over HTTPS.",
            "# One line per card: host, HTTPS port, key pin (SHA-256 of the public key), how the key",
            "# was obtained, date, SHA-256 of the certificate. \"verified\": this app gave the card the",
            "# key and checked it; \"first-use\": saved on the first connection, not verified.",
            "# Delete a card's line to make the app forget its key.",
            "");

    static final class Entry {
        final String host;
        final int port;
        final String pin;
        final String status;
        final String date;
        final String fingerprint;

        Entry(String host, int port, String pin, String status, String date, String fingerprint) {
            this.host = host;
            this.port = port;
            this.pin = pin;
            this.status = status;
            this.date = date;
            this.fingerprint = fingerprint;
        }

        static Entry of(String host, int port, X509Certificate certificate, String status) {
            return new Entry(host, port, Certificates.pin(certificate), status, Certificates.date(new Date()),
                    Certificates.fingerprint(certificate).replace(":", ""));
        }

        boolean verified() {
            return VERIFIED.equals(status);
        }

        String line() {
            return host + " " + port + " " + pin + " " + status + " " + date + " " + fingerprint;
        }

        /** Null for a line that is not an entry. */
        static Entry parse(String line) {
            String[] fields = line.trim().split("\\s+");
            if (fields.length != 6 || !fields[1].matches("\\d{1,5}") || !fields[2].startsWith("sha256/")
                    || !(fields[3].equals(VERIFIED) || fields[3].equals(FIRST_USE))) {
                return null;
            }
            return new Entry(fields[0], Integer.parseInt(fields[1]), fields[2], fields[3], fields[4], fields[5]);
        }
    }

    final File file;

    KnownCards(File file) {
        this.file = file;
    }

    /** RAC_CONFIG, else the platform's folder for application settings. */
    static File defaultFile() {
        String override = System.getenv("RAC_CONFIG");
        if (override != null && !override.isEmpty()) {
            return new File(override, "known-cards");
        }
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String home = System.getProperty("user.home");
        File dir;
        if (os.contains("mac")) {
            dir = new File(home, "Library/Application Support/vasistas");
        } else if (os.contains("win")) {
            String appData = System.getenv("APPDATA");
            dir = new File(appData != null ? appData : home, "vasistas");
        } else {
            String xdg = System.getenv("XDG_CONFIG_HOME");
            dir = new File(xdg != null && !xdg.isEmpty() ? xdg : home + "/.config", "vasistas");
        }
        return new File(dir, "known-cards");
    }

    synchronized Entry get(String host) throws IOException {
        for (Entry entry : read()) {
            if (same(entry.host, host)) {
                return entry;
            }
        }
        return null;
    }

    /** Saves {@code entry}, replacing any earlier key of the same card. */
    synchronized void put(Entry entry) throws IOException {
        List<Entry> entries = read();
        List<Entry> kept = new ArrayList<Entry>();
        for (Entry other : entries) {
            if (!same(other.host, entry.host)) {
                kept.add(other);
            }
        }
        kept.add(entry);
        write(kept);
    }

    /** Forgets the card's key. Returns the forgotten entry, or null when there was none. */
    synchronized Entry remove(String host) throws IOException {
        List<Entry> kept = new ArrayList<Entry>();
        Entry removed = null;
        for (Entry entry : read()) {
            if (same(entry.host, host)) {
                removed = entry;
            } else {
                kept.add(entry);
            }
        }
        if (removed != null) {
            write(kept);
        }
        return removed;
    }

    private List<Entry> read() throws IOException {
        List<Entry> entries = new ArrayList<Entry>();
        if (!file.isFile()) {
            return entries;
        }
        for (String line : new String(Files.readAllBytes(file.toPath()), UTF8).split("\r?\n")) {
            Entry entry = line.startsWith("#") ? null : Entry.parse(line);
            if (entry != null) {
                entries.add(entry);
            }
        }
        return entries;
    }

    private void write(List<Entry> entries) throws IOException {
        File dir = file.getAbsoluteFile().getParentFile();
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("Cannot create " + dir);
        }
        StringBuilder text = new StringBuilder(HEADER);
        for (Entry entry : entries) {
            text.append(entry.line()).append('\n');
        }
        File temp = File.createTempFile("known-cards.", ".part", dir);
        try {
            Files.write(temp.toPath(), text.toString().getBytes(UTF8));
            try {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            if (temp.exists() && !temp.delete()) {
                temp.deleteOnExit();
            }
        }
    }

    private static boolean same(String a, String b) {
        return a.toLowerCase(Locale.ROOT).equals(b.toLowerCase(Locale.ROOT));
    }
}
