package net.noumezon.rac;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the viewer JVM's trace of exceptions into one line per exception.
 * The vendor code catches and drops most errors, such as the one behind its
 * bare "Connection failed." message; this shows them.
 */
final class ExceptionTrace implements Log {
    /** What makes the viewer JVM log its exceptions, without the log's decorations. */
    static final List<String> JVM_OPTIONS = Collections.singletonList("-Xlog:exceptions=info::none");
    /** An exception's line has its type, maybe followed by {0x...}, and may end with (0x...) and where it was thrown. */
    private static final Pattern EXCEPTION = Pattern.compile(
            "Exception <a '([^']+)'(?:\\{0x[0-9a-f]+\\})?(?:: (.*?))?>(?: \\(0x[0-9a-f]+\\).*|\\s*)");
    private static final Set<String> ROUTINE = new HashSet<String>(Arrays.asList(
            "java/lang/ClassNotFoundException",
            "java/lang/NoSuchFieldError",
            "java/lang/NoSuchMethodError",
            "java/lang/NoSuchMethodException",
            "java/lang/NumberFormatException",
            "java/io/FileNotFoundException",
            "java/security/PrivilegedActionException",
            "java/util/MissingResourceException",
            "com/sun/org/apache/xerces/internal/impl/XMLEntityScanner$1"));
    private static final String[] DETAILS = {" thrown in ", " at bci ", "thrown [", "for thread ", "Thread 0x",
        "Found catch-all handler for exception ", "Found matching handler for exception "};

    private final Log out;
    private final Set<String> shown = new HashSet<String>();

    ExceptionTrace(Log out) {
        this.out = out;
    }

    @Override
    public void line(String line) {
        Matcher exception = EXCEPTION.matcher(line);
        if (exception.matches()) {
            String type = exception.group(1);
            String message = exception.group(2);
            String summary = type.replace('/', '.') + (message != null ? ": " + message : "");
            // The JVM reports an exception again in each frame it leaves.
            if (!ROUTINE.contains(type) && shown.add(summary)) {
                out.line("vasistas: exception " + summary);
            }
            return;
        }
        for (String detail : DETAILS) {
            if (line.startsWith(detail)) {
                return;
            }
        }
        out.line(line);
    }
}
