package net.noumezon.rac;

import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.Charset;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Also writes what it logs to a file, so a --debug run can be read back. Lines arrive redacted. */
final class FileLog implements Log, Closeable {
    final File file;
    private final Log out;
    private final PrintWriter writer;

    private FileLog(File file, Log out) throws IOException {
        this.file = file;
        this.out = out;
        this.writer = new PrintWriter(new OutputStreamWriter(new FileOutputStream(file), Charset.forName("UTF-8")));
    }

    static FileLog create(File dir, String name, Log out) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("cannot create " + dir);
        }
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date());
        return new FileLog(new File(dir, name + "-" + stamp + ".log"), out);
    }

    @Override
    public synchronized void line(String message) {
        out.line(message);
        writer.println(message);
        writer.flush();
    }

    @Override
    public synchronized void close() {
        writer.close();
    }
}
