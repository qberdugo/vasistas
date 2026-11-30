package net.noumezon.rac;

import java.io.Closeable;
import java.io.IOException;

/**
 * Keeps a web session from timing out while a viewer runs, with the same
 * read-only request the power page makes. The card may tie the viewer's
 * one-time credentials to the session that asked for them.
 */
final class KeepAlive implements Closeable {
    static final long PERIOD_MILLIS = 4 * 60 * 1000L;

    private final Thread thread;

    KeepAlive(final WebSession session, final long periodMillis, final Log log) {
        thread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    while (!Thread.currentThread().isInterrupted()) {
                        Thread.sleep(periodMillis);
                        session.data("pwState");
                    }
                } catch (InterruptedException e) {
                    // Closed.
                } catch (WebSession.ExpiredException e) {
                    log.line("The card ended the web session; the viewer keeps its own connection.");
                } catch (IOException e) {
                    log.line("Could not keep the web session open: " + e.getMessage());
                }
            }
        }, "rac-keep-alive");
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public void close() {
        thread.interrupt();
        try {
            thread.join(5000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
