package net.noumezon.rac;

import java.io.InputStream;
import java.util.Collections;
import java.util.Map;

final class ClassFileRewriterTest {
    public static final class Old {
        public static String who() {
            return "old";
        }
    }

    public static final class New {
        public static String who() {
            return "new";
        }
    }

    public static final class Sample {
        public static Old field;

        public static String call() {
            return Old.who() + ":" + (field == null);
        }
    }

    private ClassFileRewriterTest() {}

    static void testRenamesClassReferences() throws Exception {
        String sample = Sample.class.getName();
        byte[] original = bytes(Sample.class);
        Map<String, String> renames = Collections.singletonMap(
                Old.class.getName().replace('.', '/'), New.class.getName().replace('.', '/'));
        final byte[] rewritten = ClassFileRewriter.rename(original, renames);
        Check.isTrue(rewritten != original, "class was rewritten");
        ClassLoader loader = new ClassLoader(ClassFileRewriterTest.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (!name.equals(Sample.class.getName())) {
                    return super.loadClass(name, resolve);
                }
                synchronized (getClassLoadingLock(name)) {
                    Class<?> c = findLoadedClass(name);
                    return c != null ? c : defineClass(name, rewritten, 0, rewritten.length);
                }
            }
        };
        Class<?> renamed = loader.loadClass(sample);
        Check.equal(New.class, renamed.getField("field").getType());
        Check.equal("new:true", renamed.getMethod("call").invoke(null));
    }

    static void testUnchangedClassIsReturnedAsIs() throws Exception {
        byte[] original = bytes(New.class);
        Check.isTrue(ClassFileRewriter.rename(original, Collections.singletonMap("no/Such", "other/Name")) == original,
                "unchanged class is returned as is");
    }

    private static byte[] bytes(Class<?> c) throws Exception {
        InputStream in = c.getClassLoader().getResourceAsStream(c.getName().replace('.', '/') + ".class");
        try {
            return IO.readAll(in);
        } finally {
            in.close();
        }
    }
}
