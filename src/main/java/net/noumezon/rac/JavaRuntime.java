package net.noumezon.rac;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The Java runtimes a viewer can run on, and their feature versions (8, 11, 27…). */
final class JavaRuntime {
    /** The oldest Java this app's classes run on, in the viewer JVM too; build.sh compiles for it. */
    static final int MINIMUM = 21;
    private static final Pattern RELEASE_VERSION = Pattern.compile("(?m)^JAVA_VERSION=\"([^\"]+)\"");
    private static final Pattern VERSION_OUTPUT = Pattern.compile("version \"([^\"]+)\"");
    private static final Pattern FEATURE = Pattern.compile("^(?:1\\.)?(\\d+)");

    private JavaRuntime() {}

    /** The feature version of the {@code java} executable, or of this JVM when null; 0 when unknown. */
    static int version(String java) {
        if (java == null) {
            return feature(System.getProperty("java.specification.version", ""));
        }
        int version = fromRelease(new File(java));
        return version > 0 ? version : fromOutput(java);
    }

    /** "1.8.0_514" is 8, "27.0.1" is 27; anything else is 0. */
    static int feature(String version) {
        Matcher matcher = FEATURE.matcher(version.trim());
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : 0;
    }

    /** Why the {@code java} executable cannot run a viewer, or null when it can or its version is unknown. */
    static String tooOld(String java) {
        int version = version(java);
        return version > 0 && version < MINIMUM
                ? java + " is Java " + version + "; the viewers need Java " + MINIMUM + " or newer"
                : null;
    }

    /** From the release file of the runtime holding {@code java}, following links; 0 when there is none. */
    static int fromRelease(File java) {
        try {
            for (File exe : new File[] {java.getAbsoluteFile(), java.getCanonicalFile()}) {
                File home = exe.getParentFile() == null ? null : exe.getParentFile().getParentFile();
                for (int level = 0; home != null && level < 2; level++, home = home.getParentFile()) {
                    File release = new File(home, "release");
                    if (release.isFile()) {
                        Matcher matcher = RELEASE_VERSION.matcher(new String(IO.readFile(release, 1 << 16), "UTF-8"));
                        return matcher.find() ? feature(matcher.group(1)) : 0;
                    }
                    if (!home.getName().equals("jre")) {
                        break;
                    }
                }
            }
        } catch (IOException e) {
            // Then ask the runtime itself.
        }
        return 0;
    }

    private static int fromOutput(String java) {
        try {
            Process process = new ProcessBuilder(java, "-version").redirectErrorStream(true).start();
            process.getOutputStream().close();
            InputStream in = process.getInputStream();
            byte[] output = IO.readAll(in, 1 << 16);
            in.close();
            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroy();
                return 0;
            }
            Matcher matcher = VERSION_OUTPUT.matcher(new String(output, "UTF-8"));
            return matcher.find() ? feature(matcher.group(1)) : 0;
        } catch (IOException e) {
            return 0;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return 0;
        }
    }
}
