package net.noumezon.rac.kvm;

/** Where a console session stands, as a console engine reports it. Immutable. */
public final class ConsoleStatus {
    /** Why the engine shows no picture, if it doesn't. */
    public enum Video {
        RUNNING(""),
        NO_SIGNAL("No signal"),
        OUT_OF_RANGE("Out of range"),
        CALIBRATING("Calibrating"),
        STOPPED("Video stopped");

        public final String label;

        Video(String label) {
            this.label = label;
        }
    }

    public static final ConsoleStatus CONNECTING = new ConsoleStatus(false, false, false, Video.RUNNING, "");

    public final boolean connected;
    public final boolean readOnly;
    public final boolean ended;
    public final Video video;
    /** The engine's own words for {@link #video}, or "". */
    public final String detail;

    private ConsoleStatus(boolean connected, boolean readOnly, boolean ended, Video video, String detail) {
        this.connected = connected;
        this.readOnly = readOnly;
        this.ended = ended;
        this.video = video;
        this.detail = detail;
    }

    public ConsoleStatus connected() {
        return new ConsoleStatus(true, readOnly, ended, video, detail);
    }

    public ConsoleStatus readOnly(boolean on) {
        return new ConsoleStatus(connected, on, ended, video, detail);
    }

    public ConsoleStatus ended() {
        return new ConsoleStatus(connected, readOnly, true, video, detail);
    }

    public ConsoleStatus video(Video state, String words) {
        return new ConsoleStatus(connected, readOnly, ended, state, words == null ? "" : words);
    }

    /** A few words for a status bar. */
    public String describe() {
        if (ended) {
            return "Session ended";
        }
        if (!connected) {
            return "Connecting\u2026";
        }
        if (video == Video.STOPPED && !detail.isEmpty()) {
            return detail;
        }
        if (video != Video.RUNNING) {
            return video.label;
        }
        return readOnly ? "View only" : "Connected";
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof ConsoleStatus)) {
            return false;
        }
        ConsoleStatus that = (ConsoleStatus) other;
        return connected == that.connected && readOnly == that.readOnly && ended == that.ended
                && video == that.video && detail.equals(that.detail);
    }

    @Override
    public int hashCode() {
        return (connected ? 1 : 0) + (readOnly ? 2 : 0) + (ended ? 4 : 0) + 8 * video.hashCode() + 31 * detail.hashCode();
    }

    @Override
    public String toString() {
        return describe();
    }
}
