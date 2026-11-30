package net.noumezon.rac;

import java.util.Arrays;

/** Assertions for the tests. */
public final class Check {
    public static final class Skipped extends RuntimeException {
        Skipped(String reason) {
            super(reason);
        }
    }

    public interface Action {
        void run() throws Exception;
    }

    private Check() {}

    public static void equal(Object expected, Object actual) {
        boolean same = expected == null ? actual == null
                : expected.getClass().isArray() && actual != null && actual.getClass().isArray()
                ? Arrays.deepEquals(new Object[] {expected}, new Object[] {actual})
                : expected.equals(actual);
        if (!same) {
            throw new AssertionError("expected " + show(expected) + " but got " + show(actual));
        }
    }

    public static void isTrue(boolean condition, String what) {
        if (!condition) {
            throw new AssertionError(what);
        }
    }

    public static <T extends Throwable> T fails(Class<T> type, Action action) {
        try {
            action.run();
        } catch (Throwable t) {
            if (type.isInstance(t)) {
                return type.cast(t);
            }
            throw new AssertionError("expected " + type.getSimpleName() + " but got " + t, t);
        }
        throw new AssertionError("expected " + type.getSimpleName() + " but nothing was thrown");
    }

    public static void skip(String reason) {
        throw new Skipped(reason);
    }

    private static String show(Object o) {
        if (o instanceof Object[]) {
            return Arrays.deepToString((Object[]) o);
        }
        if (o instanceof byte[]) {
            return Arrays.toString((byte[]) o);
        }
        if (o instanceof int[]) {
            return Arrays.toString((int[]) o);
        }
        return String.valueOf(o);
    }
}
