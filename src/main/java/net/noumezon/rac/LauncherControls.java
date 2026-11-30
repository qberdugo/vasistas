package net.noumezon.rac;

import java.io.Closeable;
import java.io.IOException;
import java.util.Collections;
import net.noumezon.rac.kvm.ServerControl;

/**
 * What the launcher does when its console window asks through the
 * {@link ControlLink}, with the launcher's own web session: each power
 * command once the user confirms it here, where the viewer's code cannot
 * answer for them, and the virtual media window, which reports here what it
 * serves.
 */
final class LauncherControls implements ServerControl, ControlLink.MediaReports, Closeable {
    /** Asks the user; true to go ahead. {@code go} labels the button that does it. */
    interface Confirmation {
        boolean confirm(String action, String details, String go) throws IOException;
    }

    /** Runs the virtual media viewer until it closes; the viewer reports to {@code controls}. */
    interface MediaWindow {
        void run(LauncherControls controls) throws Exception;
    }

    /** The media window reports twice a second; after this long without a report, what it serves is unknown. */
    static final long REPORTS_LAPSE_NANOS = 5000000000L;
    private static final String ABRUPT = "The server's system does not shut down first, so unsaved work on the"
            + " server is lost.";

    private final String card;
    private final CardApi api;
    private final Confirmation confirmation;
    private final MediaWindow media;
    private final Log log;
    private CardApi.Rights rights;
    private Thread mediaThread;
    /** The media window's last report since it opened, or null. */
    private Media reported;
    private long reportedNanos;
    private boolean raise;

    LauncherControls(String card, CardApi api, Confirmation confirmation, MediaWindow media, Log log) {
        this.card = card;
        this.api = api;
        this.confirmation = confirmation;
        this.media = media;
        this.log = log;
    }

    @Override
    public State state() throws IOException {
        CardApi.Rights granted = rights();
        return new State(api.power(), granted.controlServer(), granted.media());
    }

    @Override
    public boolean setPower(Power power) throws IOException {
        if (!rights().controlServer()) {
            throw new IOException("Power control needs the card's server control right.");
        }
        if (!confirmation.confirm(action(power, card), details(power), power.title)) {
            log.line(power.title + " from the console window: cancelled.");
            return false;
        }
        api.setPower(cardState(power));
        log.line(power.title + " from the console window: the card took the command.");
        return true;
    }

    @Override
    public void openMedia() throws IOException {
        if (!rights().media()) {
            throw new IOException("Virtual media needs the card's virtual media right.");
        }
        synchronized (this) {
            if (mediaThread != null && mediaThread.isAlive()) {
                raise = true;
                return;
            }
            forgetReports();
            mediaThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        media.run(LauncherControls.this);
                    } catch (Exception e) {
                        log.line("The virtual media window did not open: " + e.getMessage());
                    } finally {
                        synchronized (LauncherControls.this) {
                            forgetReports();
                        }
                    }
                }
            }, "rac-media-window");
            mediaThread.start();
        }
    }

    @Override
    public synchronized boolean report(Media media) {
        reported = media;
        reportedNanos = System.nanoTime();
        boolean wanted = raise;
        raise = false;
        return wanted;
    }

    @Override
    public synchronized Media mediaStatus() {
        boolean open = mediaThread != null && mediaThread.isAlive();
        boolean recent = reported != null && System.nanoTime() - reportedNanos < REPORTS_LAPSE_NANOS;
        return reported == null ? new Media(open, false, Collections.<MappedImage>emptyList())
                : new Media(open, recent, reported.images, reported.released, reported.releases);
    }

    private void forgetReports() {
        reported = null;
        raise = false;
    }

    /** Waits for a virtual media window opened from the console: it needs this sign-in. */
    @Override
    public void close() {
        Thread running;
        synchronized (this) {
            running = mediaThread;
        }
        if (running != null && running.isAlive()) {
            log.line("The virtual media window is still open; this app signs out of the card when it closes.");
            try {
                running.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private synchronized CardApi.Rights rights() throws IOException {
        if (rights == null) {
            rights = api.rights();
        }
        return rights;
    }

    static int cardState(Power power) {
        switch (power) {
            case ON:
                return CardApi.POWER_ON;
            case OFF:
                return CardApi.POWER_OFF;
            case CYCLE:
                return CardApi.POWER_CYCLE;
            default:
                return CardApi.POWER_RESET;
        }
    }

    static String action(Power power, String card) {
        switch (power) {
            case ON:
                return "Power on the server at " + card;
            case OFF:
                return "Power off the server at " + card;
            case CYCLE:
                return "Power cycle the server at " + card;
            default:
                return "Reset the server at " + card;
        }
    }

    /** What the card's Power Control page does for each; it has no command that shuts the server down cleanly. */
    static String details(Power power) {
        switch (power) {
            case ON:
                return "The card turns the server on (its Power On System command).";
            case OFF:
                return "The card cuts the server's power at once (its Power Off System command). " + ABRUPT;
            case CYCLE:
                return "The card cuts the server's power, then turns it back on (its Power Cycle System command). "
                        + ABRUPT;
            default:
                return "The card restarts the server at once, like a reset button (its Hard Reset command). " + ABRUPT;
        }
    }
}
