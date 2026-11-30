package net.noumezon.rac;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

final class StartWindowTest {
    private StartWindowTest() {}

    static void testEachButtonRunsItsViewer() {
        Check.equal(Arrays.asList("kvm", "--host", "192.0.2.10", "--console", "modern"),
                Arrays.asList(StartWindow.command(StartWindow.OPEN_CONSOLE, "192.0.2.10", true)));
        Check.equal(Arrays.asList("kvm", "--host", "rac.example", "--console", "classic"),
                Arrays.asList(StartWindow.command(StartWindow.OPEN_CONSOLE, "rac.example", false)));
        Check.equal(Arrays.asList("vmedia", "--host", "https://rac.example:25669"),
                Arrays.asList(StartWindow.command(StartWindow.OPEN_MEDIA, "https://rac.example:25669", true)));
        Check.equal(null, StartWindow.command(StartWindow.QUIT, "192.0.2.10", true));
        Check.equal(null, StartWindow.command(null, "192.0.2.10", true));
    }

    static void testTheTranscriptKeepsTheLastLinesAndPassesThemOn() {
        ByteArrayOutputStream through = new ByteArrayOutputStream();
        StartWindow.Transcript transcript = new StartWindow.Transcript(through);
        PrintStream err = new PrintStream(transcript, true, StandardCharsets.UTF_8);
        for (int i = 1; i <= 250; i++) {
            err.println("line " + i);
        }
        err.print("caf\u00E9 without an end");
        Check.equal(Arrays.asList("line 249", "line 250"), transcript.last(2));
        Check.equal(200, transcript.last(1000).size());
        Check.equal("line 51", transcript.last(1000).get(0));
        Check.isTrue(new String(through.toByteArray(), StandardCharsets.UTF_8).endsWith("line 250\ncaf\u00E9 without an end"),
                "everything still reaches standard error");

        err.println();
        Check.equal(Arrays.asList("caf\u00E9 without an end"), transcript.last(1));
        transcript.clear();
        Check.equal(0, transcript.last(5).size());
        char[] longLine = new char[5000];
        Arrays.fill(longLine, 'x');
        err.println(new String(longLine));
        Check.equal(2000, transcript.last(1).get(0).length());
    }
}
