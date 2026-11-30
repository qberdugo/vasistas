package net.noumezon.rac;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Picks up the JNLP the browser saves when the user clicks a launch button in
 * the card's web page. Its one-time credentials expire quickly, so it is used
 * as soon as it can be parsed, even while the browser still names it
 * {@code .crdownload}.
 */
final class DownloadWatcher {
    private static final long POLL_MILLIS = 300;
    private static final long CLOCK_SLACK_MILLIS = 2000;

    static final class Found {
        final File file;
        final byte[] data;

        Found(File file, byte[] data) {
            this.file = file;
            this.data = data;
        }
    }

    private DownloadWatcher() {}

    /** Returns the first JNLP for {@code viewer} saved in {@code dir} after this call, or null on timeout. */
    static Found await(File dir, Viewer viewer, long timeoutMillis) throws InterruptedException {
        long start = System.currentTimeMillis();
        long deadline = start + timeoutMillis;
        while (System.currentTimeMillis() < deadline) {
            Found found = scan(dir, viewer, start - CLOCK_SLACK_MILLIS);
            if (found != null) {
                return found;
            }
            Thread.sleep(POLL_MILLIS);
        }
        return null;
    }

    static Found scan(File dir, Viewer viewer, long notBefore) {
        File[] files = dir.listFiles();
        if (files == null) {
            return null;
        }
        List<long[]> recent = new ArrayList<long[]>();
        for (int i = 0; i < files.length; i++) {
            long modified = files[i].lastModified();
            if (modified >= notBefore && files[i].isFile() && files[i].length() <= Jnlp.MAX_SIZE) {
                recent.add(new long[] {modified, i});
            }
        }
        Collections.sort(recent, new Comparator<long[]>() {
            @Override
            public int compare(long[] a, long[] b) {
                return Long.compare(b[0], a[0]);
            }
        });
        for (long[] entry : recent) {
            File file = files[(int) entry[1]];
            byte[] data;
            try {
                data = IO.readFile(file, Jnlp.MAX_SIZE);
            } catch (IOException e) {
                continue;
            }
            if (Jnlp.looksLikeJnlp(data, data.length)) {
                try {
                    if (viewer.mainClass.equals(Jnlp.parse(data).mainClass)) {
                        return new Found(file, data);
                    }
                } catch (IOException stillDownloading) {
                    // Retried on the next poll.
                }
            }
            Arrays.fill(data, (byte) 0);
        }
        return null;
    }
}
