package net.noumezon.rac;

import java.util.Arrays;
import java.util.Collections;
import net.noumezon.rac.kvm.ServerControl;

final class MediaActivityTest {
    private MediaActivityTest() {}

    static void testRatesCountTheBytesReadSinceTheLastSample() {
        MediaActivity.forget();
        try {
            MediaActivity.mapped(7, "/Users/someone/Downloads/ubuntu-26.04.1-live-server-amd64.iso");
            MediaActivity.read(7, 1000);
            MediaActivity.read(99, 500);
            MediaActivity.read(7, 0);
            MediaActivity.read(7, -1);
            long start = System.nanoTime() + 1000000000L;
            Check.equal(1000L, MediaActivity.sample(start).images.get(0).bytesRead);
            MediaActivity.read(7, 4096);
            ServerControl.Media reading = MediaActivity.sample(start + 500000000L);
            Check.equal(new ServerControl.Media(true, true, Collections.singletonList(new ServerControl.MappedImage(
                    ServerControl.Drive.CD, "ubuntu-26.04.1-live-server-amd64.iso", 5096, 8192))), reading);
            Check.equal(0L, MediaActivity.sample(start + 1000000000L).images.get(0).bytesPerSecond);
            MediaActivity.closed(7, false);
            Check.equal(new ServerControl.Media(true, true, Collections.<ServerControl.MappedImage>emptyList()),
                    MediaActivity.sample(start + 1500000000L));
        } finally {
            MediaActivity.forget();
        }
    }

    static void testTheCardsReleasesAreCounted() {
        MediaActivity.forget();
        try {
            MediaActivity.mapped(3, "/tmp/ubuntu.iso");
            MediaActivity.read(3, 2048);
            MediaActivity.mapped(4, "/tmp/boot.img");
            MediaActivity.closed(4, false);
            MediaActivity.closed(3, true);
            MediaActivity.closed(3, true);
            MediaActivity.closed(42, true);
            ServerControl.Media media = MediaActivity.sample(System.nanoTime());
            Check.equal(Collections.emptyList(), media.images);
            Check.equal(new ServerControl.MappedImage(ServerControl.Drive.CD, "ubuntu.iso", 2048, 0), media.released);
            Check.equal(1, media.releases);
            MediaActivity.mapped(5, "/tmp/boot.img");
            MediaActivity.closed(5, true);
            media = MediaActivity.sample(System.nanoTime());
            Check.equal("boot.img", media.released.name);
            Check.equal(2, media.releases);
        } finally {
            MediaActivity.forget();
        }
    }

    static void testTheDriveFollowsTheImagesKind() {
        MediaActivity.forget();
        try {
            MediaActivity.mapped(1, "/tmp/UBUNTU.ISO");
            MediaActivity.mapped(2, "C:\\images\\boot disk.img");
            MediaActivity.mapped(3, "/tmp/stick");
            Check.equal(Arrays.asList(ServerControl.Drive.CD, ServerControl.Drive.FLOPPY, ServerControl.Drive.FLOPPY),
                    Arrays.asList(drive(0), drive(1), drive(2)));
        } finally {
            MediaActivity.forget();
        }
    }

    private static ServerControl.Drive drive(int index) {
        return MediaActivity.sample(System.nanoTime()).images.get(index).drive;
    }
}
