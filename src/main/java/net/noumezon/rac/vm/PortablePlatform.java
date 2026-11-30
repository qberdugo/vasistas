package net.noumezon.rac.vm;

/**
 * Stands in for HP's OS helper ({@code com.avocent.lib.e.a}) in the classes
 * that choose a drive library, so they take the Linux branch on every OS and
 * end up with {@link PortableDriveLibrary}. Method names match HP's
 * obfuscated ones.
 */
public final class PortablePlatform {
    private PortablePlatform() {
    }

    /** Windows. */
    public static boolean b() {
        return false;
    }

    /** Solaris. */
    public static boolean c() {
        return false;
    }

    /** Linux. */
    public static boolean d() {
        return true;
    }
}
