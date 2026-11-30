package net.noumezon.rac;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import net.noumezon.rac.kvm.ServerControl;

final class LauncherControlsTest {
    private static final String CONTROL = "<script>\n\t CAN_LOGIN = true; \n\t CAN_VKVM = true; \n"
            + "\t CAN_EXE_CMDS = true; \n\t CAN_VMEDIA = true; \n</script>";
    private static final String CONSOLE_ONLY = "<script>\n\t CAN_LOGIN = true; \n\t CAN_VKVM = true; \n</script>";

    private LauncherControlsTest() {}

    /** Writes down each question, and gives the same answer to all. */
    private static final class Asked implements LauncherControls.Confirmation {
        final List<String> questions = Collections.synchronizedList(new ArrayList<String>());
        volatile boolean answer;

        @Override
        public boolean confirm(String action, String details, String go) {
            questions.add(action + " | " + details + " | " + go);
            return answer;
        }
    }

    private static LauncherControls controls(FakeCard card, Asked asked, LauncherControls.MediaWindow media,
            List<String> lines) throws IOException {
        WebSession session = WebSession.login(card.endpoint(), FakeCard.USER, FakeCard.PASSWORD.toCharArray());
        return new LauncherControls("192.0.2.9", new CardApi(session), asked, media, lines::add);
    }

    static void testPowerGoesToTheCardOnlyOnceTheUserConfirms() throws Exception {
        FakeCard card = FakeCard.start();
        card.pages.put("/index.html", CONTROL);
        try {
            Asked asked = new Asked();
            List<String> lines = new ArrayList<String>();
            LauncherControls controls = controls(card, asked, reports -> { }, lines);
            Check.equal(new ServerControl.State(Boolean.TRUE, true, true), controls.state());
            Check.isTrue(!controls.setPower(ServerControl.Power.OFF), "cancelled");
            Check.equal(Collections.emptyList(), card.writes);
            asked.answer = true;
            Check.isTrue(controls.setPower(ServerControl.Power.RESET), "sent");
            Check.equal(Collections.singletonList("pwState:3"), card.writes);
            Check.equal("Power off the server at 192.0.2.9 | The card cuts the server's power at once (its Power Off"
                    + " System command). The server's system does not shut down first, so unsaved work on the server"
                    + " is lost. | Power Off", asked.questions.get(0));
            Check.isTrue(asked.questions.get(1).startsWith("Reset the server at 192.0.2.9 | The card restarts the"
                    + " server at once"), asked.questions.get(1));
            Check.isTrue(asked.questions.get(1).endsWith(" | Reset"), asked.questions.get(1));
            Check.equal("[Power Off from the console window: cancelled., Reset from the console window: the card took"
                    + " the command.]", lines.toString());
        } finally {
            card.stop();
        }
    }

    static void testEachPowerCommandIsTheCardsOwn() {
        Check.equal(CardApi.POWER_ON, LauncherControls.cardState(ServerControl.Power.ON));
        Check.equal(CardApi.POWER_OFF, LauncherControls.cardState(ServerControl.Power.OFF));
        Check.equal(CardApi.POWER_CYCLE, LauncherControls.cardState(ServerControl.Power.CYCLE));
        Check.equal(CardApi.POWER_RESET, LauncherControls.cardState(ServerControl.Power.RESET));
        for (ServerControl.Power power : ServerControl.Power.values()) {
            Check.equal(CardApi.powerActionName(LauncherControls.cardState(power)), power.title);
            boolean abrupt = LauncherControls.details(power).contains("does not shut down first");
            Check.isTrue(abrupt == (power != ServerControl.Power.ON), power + ": " + LauncherControls.details(power));
        }
    }

    static void testWithoutTheRightNothingIsAskedOrSent() throws Exception {
        FakeCard card = FakeCard.start();
        card.pages.put("/index.html", CONSOLE_ONLY);
        try {
            Asked asked = new Asked();
            asked.answer = true;
            final LauncherControls controls = controls(card, asked, reports -> { }, new ArrayList<String>());
            Check.equal(new ServerControl.State(Boolean.TRUE, false, false), controls.state());
            IOException power = Check.fails(IOException.class, () -> controls.setPower(ServerControl.Power.CYCLE));
            Check.equal("Power control needs the card's server control right.", power.getMessage());
            IOException media = Check.fails(IOException.class, () -> controls.openMedia());
            Check.equal("Virtual media needs the card's virtual media right.", media.getMessage());
            Check.isTrue(asked.questions.isEmpty() && card.writes.isEmpty(), asked.questions + " " + card.writes);
        } finally {
            card.stop();
        }
    }

    static void testOneMediaWindowAtATimeAndTheLauncherWaitsForIt() throws Exception {
        FakeCard card = FakeCard.start();
        card.pages.put("/index.html", CONTROL);
        try {
            final CountDownLatch closed = new CountDownLatch(1);
            final AtomicInteger opened = new AtomicInteger();
            final List<LauncherControls> reportTo = Collections.synchronizedList(new ArrayList<LauncherControls>());
            List<String> lines = Collections.synchronizedList(new ArrayList<String>());
            final LauncherControls controls = controls(card, new Asked(), reports -> {
                reportTo.add(reports);
                opened.incrementAndGet();
                closed.await();
            }, lines);
            Check.equal(ServerControl.Media.CLOSED, controls.mediaStatus());
            controls.openMedia();
            Check.equal(new ServerControl.Media(true, false, Collections.<ServerControl.MappedImage>emptyList()),
                    controls.mediaStatus());
            ServerControl.Media serving = new ServerControl.Media(true, true, Collections.singletonList(
                    new ServerControl.MappedImage(ServerControl.Drive.CD, "ubuntu.iso", 4096, 2048)));
            Check.isTrue(!controls.report(serving), "nobody asked to see the window yet");
            Check.equal(serving, controls.mediaStatus());
            controls.openMedia();
            Check.isTrue(controls.report(serving), "a second Open brings the window forward");
            ServerControl.Media released = new ServerControl.Media(true, true,
                    Collections.<ServerControl.MappedImage>emptyList(), serving.images.get(0), 1);
            Check.isTrue(!controls.report(released), "once");
            Check.equal(released, controls.mediaStatus());
            Thread launcher = new Thread(controls::close);
            launcher.start();
            launcher.join(300);
            Check.isTrue(launcher.isAlive(), "the launcher waits for the media window");
            closed.countDown();
            launcher.join(5000);
            Check.isTrue(!launcher.isAlive(), "then it goes on");
            Check.equal(1, opened.get());
            Check.equal(Collections.singletonList(controls), reportTo);
            Check.equal(ServerControl.Media.CLOSED, controls.mediaStatus());
            Check.isTrue(lines.toString().contains("still open"), lines.toString());
        } finally {
            card.stop();
        }
    }
}
