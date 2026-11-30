package net.noumezon.rac.kvm;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * What the console window asks of the launcher that started it, which holds
 * the sign-in to the card: the server's power, which the launcher confirms
 * with the user each time, and the virtual media window and what it serves.
 * Calls block, so they never run on the event thread.
 */
public interface ServerControl {
    /** The card's power commands, as its Power Control page offers them. */
    enum Power {
        ON("Power On"), OFF("Power Off"), CYCLE("Power Cycle"), RESET("Reset");

        public final String title;

        Power(String title) {
            this.title = title;
        }
    }

    /** The server's power, and what the card lets the signed-in user do. */
    final class State {
        /** Null when the card does not say. */
        public final Boolean on;
        public final boolean powerAllowed;
        public final boolean mediaAllowed;

        public State(Boolean on, boolean powerAllowed, boolean mediaAllowed) {
            this.on = on;
            this.powerAllowed = powerAllowed;
            this.mediaAllowed = mediaAllowed;
        }

        /** As the card's page: Power On while the server is off, the others while it is on. */
        public boolean offers(Power power) {
            return powerAllowed && on != null && (power == Power.ON) != on.booleanValue();
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof State)) {
                return false;
            }
            State other = (State) o;
            return (on == null ? other.on == null : on.equals(other.on)) && powerAllowed == other.powerAllowed
                    && mediaAllowed == other.mediaAllowed;
        }

        @Override
        public int hashCode() {
            return (on == null ? 0 : on ? 1 : 2) * 4 + (powerAllowed ? 2 : 0) + (mediaAllowed ? 1 : 0);
        }

        @Override
        public String toString() {
            return "power " + (on == null ? "unknown" : on ? "on" : "off") + (powerAllowed ? ", power control" : "")
                    + (mediaAllowed ? ", media" : "");
        }
    }

    /** The card's drives that the virtual media window maps images to. */
    enum Drive {
        CD("CD/DVD"), FLOPPY("Floppy/USB");

        public final String title;

        Drive(String title) {
            this.title = title;
        }

        /** HP's media window takes ISO images for the CD drive and other images for the floppy. */
        public static Drive of(String fileName) {
            return fileName.toLowerCase(Locale.ROOT).endsWith(".iso") ? CD : FLOPPY;
        }
    }

    /** An image the virtual media window serves the server, and how much the server read from it. */
    final class MappedImage {
        public final Drive drive;
        public final String name;
        public final long bytesRead;
        public final long bytesPerSecond;

        public MappedImage(Drive drive, String name, long bytesRead, long bytesPerSecond) {
            this.drive = drive;
            this.name = name;
            this.bytesRead = bytesRead;
            this.bytesPerSecond = bytesPerSecond;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof MappedImage)) {
                return false;
            }
            MappedImage other = (MappedImage) o;
            return drive == other.drive && name.equals(other.name) && bytesRead == other.bytesRead
                    && bytesPerSecond == other.bytesPerSecond;
        }

        @Override
        public int hashCode() {
            return Objects.hash(drive, name, bytesRead, bytesPerSecond);
        }

        @Override
        public String toString() {
            return drive.title + " " + name + ", " + bytesRead + " bytes read, " + bytesPerSecond + " bytes/s";
        }
    }

    /**
     * The virtual media window opened from this console, if it is open, and
     * what it serves; images is empty until the window reports.
     */
    final class Media {
        public static final Media CLOSED = new Media(false, false, Collections.<MappedImage>emptyList());

        public final boolean windowOpen;
        /** False when the open window has not reported lately, so what it serves is not known. */
        public final boolean reporting;
        public final List<MappedImage> images;
        /**
         * The last image whose mapping the card released, perhaps because the
         * server ejected the disc, or null; {@code releases} counts them since
         * the window opened.
         */
        public final MappedImage released;
        public final int releases;

        public Media(boolean windowOpen, boolean reporting, List<MappedImage> images) {
            this(windowOpen, reporting, images, null, 0);
        }

        public Media(boolean windowOpen, boolean reporting, List<MappedImage> images, MappedImage released,
                int releases) {
            this.windowOpen = windowOpen;
            this.reporting = windowOpen && reporting;
            this.images = Collections.unmodifiableList(new ArrayList<MappedImage>(this.reporting ? images
                    : Collections.<MappedImage>emptyList()));
            this.released = this.reporting && releases > 0 ? released : null;
            this.releases = this.released == null ? 0 : releases;
        }

        /** The image in {@code drive}, or null when it is empty. */
        public MappedImage in(Drive drive) {
            for (MappedImage image : images) {
                if (image.drive == drive) {
                    return image;
                }
            }
            return null;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Media)) {
                return false;
            }
            Media other = (Media) o;
            return windowOpen == other.windowOpen && reporting == other.reporting && images.equals(other.images)
                    && Objects.equals(released, other.released) && releases == other.releases;
        }

        @Override
        public int hashCode() {
            return Objects.hash(windowOpen, reporting, images, released, releases);
        }

        @Override
        public String toString() {
            return (!windowOpen ? "closed " : reporting ? "open " : "open, not reporting ") + images
                    + (released == null ? "" : ", released " + releases + ": " + released);
        }
    }

    State state() throws IOException;

    /** True once the card took the command; false when the user said no. */
    boolean setPower(Power power) throws IOException;

    /** Starts the virtual media window, where the user maps images, or brings it forward when it is open. */
    void openMedia() throws IOException;

    Media mediaStatus() throws IOException;
}
