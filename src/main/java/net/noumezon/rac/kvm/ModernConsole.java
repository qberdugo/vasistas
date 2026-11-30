package net.noumezon.rac.kvm;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;

/**
 * The console window this app draws itself, around a console engine; HP's
 * engine for now. Opt-in: the launcher's {@code --console modern} or
 * {@code RAC_CONSOLE=modern} sets {@value #PROPERTY} in the viewer JVM.
 */
public final class ModernConsole {
    public static final String PROPERTY = "rac.console";
    /** The only avctKVM.jar the HP adapter is written for: the one this card serves. */
    static final String KVM_JAR_SHA256 = "201a15d99d7010f3fb9a3caba8b58226a8b6cf252be4253fcd998aa72162c45a";
    static final String KVM_JAR = "avctKVM.jar";
    private static final String ADAPTER_CHECK = "net.noumezon.rac.hp.HpCheck";
    private static volatile String cardName = "";
    private static volatile String[] encryption;
    private static volatile ServerControl serverControl;

    private ModernConsole() {}

    /** Gives the console window a Server menu. Call before HP's console starts. */
    public static void serverControl(ServerControl control) {
        serverControl = control;
    }

    /** What the Server menu asks, or null when the launcher offered nothing. */
    static ServerControl serverControl() {
        return serverControl;
    }

    /**
     * The viewer's connection to the card is encrypted: a few words for the
     * status bar, and the full report. Any thread, any time.
     */
    public static void encrypted(String summary, String report) {
        encryption = new String[] {summary, report};
    }

    /** The summary and report of the last encrypted connection, or null when there was none. */
    static String[] encryption() {
        return encryption;
    }

    public static boolean requested() {
        return "modern".equals(System.getProperty(PROPERTY, "").trim().toLowerCase(Locale.ROOT));
    }

    /**
     * Null when HP's console from {@code jars} can run in the modern console
     * through {@code vendorLoader}, a loader made for it; else why not, in a
     * few words. Loads HP's classes but runs none of them.
     */
    public static String unavailableReason(List<File> jars, ClassLoader vendorLoader) {
        File kvmJar = null;
        for (File jar : jars) {
            if (jar.getName().equals(KVM_JAR)) {
                kvmJar = jar;
            }
        }
        if (kvmJar == null) {
            return "no " + KVM_JAR;
        }
        try {
            if (!KVM_JAR_SHA256.equals(sha256(kvmJar))) {
                return "an " + KVM_JAR + " it was not written for";
            }
            @SuppressWarnings("unchecked")
            Callable<String> check = (Callable<String>) Class.forName(ADAPTER_CHECK, true, vendorLoader)
                    .getDeclaredConstructor().newInstance();
            String missing = check.call();
            return missing == null ? null : "HP's console lacks " + missing;
        } catch (IOException e) {
            return KVM_JAR + " unreadable: " + e.getMessage();
        } catch (Exception | LinkageError e) {
            return "its HP adapter failed to load: " + e;
        }
    }

    /** What the console's title calls the card. Call before HP's console starts. */
    public static void prepare(String card) {
        cardName = card == null ? "" : card.trim();
    }

    /** Called by an engine on the event thread once its session is set up; the window shows when the engine says. */
    public static void engineReady(ConsoleEngine engine) {
        new ConsoleWindow(engine, cardName);
    }

    static String sha256(File file) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        InputStream in = new FileInputStream(file);
        try {
            byte[] buffer = new byte[65536];
            for (int n; (n = in.read(buffer)) > 0;) {
                digest.update(buffer, 0, n);
            }
        } finally {
            in.close();
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) {
            hex.append(String.format("%02x", b & 0xFF));
        }
        return hex.toString();
    }
}
