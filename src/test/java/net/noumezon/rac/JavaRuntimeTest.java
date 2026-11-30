package net.noumezon.rac;

import java.io.File;
import java.nio.file.Files;
import java.util.Locale;

final class JavaRuntimeTest {
    private JavaRuntimeTest() {}

    static void testReadsFeatureVersions() {
        Check.equal(8, JavaRuntime.feature("1.8.0_514"));
        Check.equal(8, JavaRuntime.feature("1.8"));
        Check.equal(27, JavaRuntime.feature("27.0.1.0.3"));
        Check.equal(27, JavaRuntime.feature("27"));
        Check.equal(11, JavaRuntime.feature("11.0.2+9"));
        Check.equal(21, JavaRuntime.feature("21-ea"));
        Check.equal(0, JavaRuntime.feature(""));
        Check.equal(0, JavaRuntime.feature("unknown"));
    }

    static void testReadsTheRuntimesReleaseFile() throws Exception {
        File root = Files.createTempDirectory("rac-java").toFile();
        try {
            File modern = runtime(new File(root, "jdk-27"), "JAVA_VERSION=\"27.0.1.0.3\"");
            Check.equal(27, JavaRuntime.version(new File(modern, "bin/java").getPath()));
            File old = runtime(new File(root, "jdk8"), "IMPLEMENTOR=\"Azul Systems, Inc.\"\nJAVA_VERSION=\"1.8.0_514\"");
            File nested = new File(old, "jre/bin/java");
            Check.isTrue(nested.getParentFile().mkdirs() && nested.createNewFile(), "made " + nested);
            Check.equal(8, JavaRuntime.fromRelease(nested));
            Check.equal(0, JavaRuntime.fromRelease(new File(root, "elsewhere/bin/java")));
        } finally {
            IO.deleteRecursively(root);
        }
    }

    static void testAsksARuntimeWithoutReleaseFile() throws Exception {
        if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) {
            Check.skip("needs a shell script");
        }
        File root = Files.createTempDirectory("rac-java").toFile();
        try {
            File java = new File(root, "bin/java");
            Check.isTrue(java.getParentFile().mkdirs(), "made " + java.getParent());
            Files.write(java.toPath(), ("#!/bin/sh\n[ \"$1\" = -version ] || exit 2\n"
                    + "echo 'openjdk version \"17.0.2\" 2022-01-18' >&2\n").getBytes("UTF-8"));
            Check.isTrue(java.setExecutable(true), "executable");
            Check.equal(17, JavaRuntime.version(java.getPath()));
        } finally {
            IO.deleteRecursively(root);
        }
    }

    static void testKnowsItsOwnVersion() {
        Check.equal(JavaRuntime.feature(System.getProperty("java.specification.version")), JavaRuntime.version(null));
        Check.isTrue(JavaRuntime.version(null) >= JavaRuntime.MINIMUM, "this JVM");
    }

    static void testRefusesAJavaTooOldForTheViewers() throws Exception {
        File root = Files.createTempDirectory("rac-java").toFile();
        try {
            String old = new File(runtime(new File(root, "jdk8"), "JAVA_VERSION=\"1.8.0_514\""), "bin/java").getPath();
            Check.equal(old + " is Java 8; the viewers need Java 21 or newer", JavaRuntime.tooOld(old));
            Check.equal(null, JavaRuntime.tooOld(new File(runtime(new File(root, "jdk-21"), "JAVA_VERSION=\"21.0.5\""),
                    "bin/java").getPath()));
            Check.equal(null, JavaRuntime.tooOld(new File(root, "unknown/bin/java").getPath()));
            Main.Options options = Main.Options.parse(new String[] {"--host", "card.example", "--java", old});
            Check.fails(Main.UsageException.class, () -> options.java());
        } finally {
            IO.deleteRecursively(root);
        }
    }

    private static File runtime(File home, String release) throws Exception {
        File java = new File(home, "bin/java");
        Check.isTrue(java.getParentFile().mkdirs() && java.createNewFile(), "made " + java);
        Files.write(new File(home, "release").toPath(), (release + "\n").getBytes("UTF-8"));
        return home;
    }
}
