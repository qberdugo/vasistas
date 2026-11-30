package net.noumezon.rac.kvm;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Sends key presses to the card from a background thread, spaced out, so a
 * paste does not reach the remote keyboard as one burst.
 */
final class PacedSink implements KeyTranslator.Sink {
    private final LinkedBlockingQueue<Integer> queue = new LinkedBlockingQueue<Integer>();
    private final AtomicInteger pending = new AtomicInteger();
    private final long gapMillis;
    private volatile KeyboardChannel channel;

    PacedSink(long gapMillis) {
        this.gapMillis = gapMillis;
        Thread sender = new Thread(new Runnable() {
            @Override
            public void run() {
                send();
            }
        }, "RAC keyboard");
        sender.setDaemon(true);
        sender.start();
    }

    void setChannel(KeyboardChannel channel) {
        this.channel = channel;
    }

    KeyboardChannel channel() {
        return channel;
    }

    @Override
    public void press(int usage) {
        pending.incrementAndGet();
        queue.add(usage);
    }

    @Override
    public void release(int usage) {
        pending.incrementAndGet();
        queue.add(-usage);
    }

    /** Blocks until at most {@code count} key events are waiting to be sent. */
    void awaitPendingAtMost(int count) throws InterruptedException {
        while (pending.get() > count) {
            Thread.sleep(5);
        }
    }

    private void send() {
        while (true) {
            int event;
            try {
                event = queue.take();
            } catch (InterruptedException e) {
                return;
            }
            KeyboardChannel target = channel;
            try {
                if (target != null) {
                    if (event > 0) {
                        target.press(event);
                    } else {
                        target.release(-event);
                    }
                }
            } catch (Exception e) {
                System.err.println("vasistas: could not send a key: " + e);
            } finally {
                pending.decrementAndGet();
            }
            try {
                Thread.sleep(gapMillis);
            } catch (InterruptedException e) {
                return;
            }
        }
    }
}
