package net.noumezon.rac;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;

final class DownloadWatcherTest {
    private DownloadWatcherTest() {}

    static void testPicksNewestMatchingJnlp() throws IOException {
        File dir = Files.createTempDirectory("downloads").toFile();
        try {
            long now = System.currentTimeMillis();
            write(new File(dir, "old.jnlp"), JnlpTest.KVM, now - 60000);
            write(new File(dir, "notes.txt"), "<jnlp but not xml", now);
            write(new File(dir, "vm.jnlp"), JnlpTest.KVM.replace("com.avocent.kvm.client.Main",
                    "com.avocent.vm.VirtualMedia"), now);
            write(new File(dir, "Unconfirmed 123.crdownload"), JnlpTest.KVM, now - 1000);
            DownloadWatcher.Found found = DownloadWatcher.scan(dir, Viewer.KVM, now - 5000);
            Check.isTrue(found != null, "found a JNLP");
            Check.equal("Unconfirmed 123.crdownload", found.file.getName());
            Check.equal(null, DownloadWatcher.scan(dir, Viewer.KVM, now + 5000));
            Check.equal("vm.jnlp", DownloadWatcher.scan(dir, Viewer.VMEDIA, now - 5000).file.getName());
        } finally {
            IO.deleteRecursively(dir);
        }
    }

    static void testIgnoresHalfWrittenFile() throws IOException {
        File dir = Files.createTempDirectory("downloads").toFile();
        try {
            long now = System.currentTimeMillis();
            write(new File(dir, "partial.jnlp"), JnlpTest.KVM.substring(0, JnlpTest.KVM.length() / 2), now);
            Check.equal(null, DownloadWatcher.scan(dir, Viewer.KVM, now - 5000));
        } finally {
            IO.deleteRecursively(dir);
        }
    }

    private static void write(File file, String content, long modified) throws IOException {
        FileOutputStream out = new FileOutputStream(file);
        try {
            out.write(content.getBytes(Charset.forName("UTF-8")));
        } finally {
            out.close();
        }
        file.setLastModified(modified);
    }
}
