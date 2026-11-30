package net.noumezon.rac;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

final class IO {
    private IO() {}

    static byte[] readAll(InputStream in) throws IOException {
        return readAll(in, Integer.MAX_VALUE);
    }

    static byte[] readAll(InputStream in, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int n; (n = in.read(buffer)) > 0; ) {
            if (out.size() > max - n) {
                throw new IOException("Input is larger than " + max + " bytes");
            }
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }

    static byte[] readFile(File file, int max) throws IOException {
        InputStream in = new FileInputStream(file);
        try {
            return readAll(in, max);
        } finally {
            in.close();
        }
    }

    static void deleteRecursively(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        file.delete();
    }
}
