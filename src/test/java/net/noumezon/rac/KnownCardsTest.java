package net.noumezon.rac;

import java.io.File;
import java.nio.file.Files;

final class KnownCardsTest {
    private KnownCardsTest() {}

    static void testSavesReplacesAndForgets() throws Exception {
        File dir = Files.createTempDirectory("known-cards").toFile();
        KnownCards known = new KnownCards(new File(dir, "sub/known-cards"));
        Check.equal(null, known.get("192.0.2.10"));
        known.put(new KnownCards.Entry("192.0.2.10", 25669, "sha256/AAA=", KnownCards.FIRST_USE, "2026-11-29", "AB"));
        known.put(new KnownCards.Entry("rac.example", 443, "sha256/BBB=", KnownCards.VERIFIED, "2026-11-29", "CD"));
        known.put(new KnownCards.Entry("192.0.2.10", 25669, "sha256/CCC=", KnownCards.VERIFIED, "2026-11-30", "EF"));

        KnownCards.Entry entry = new KnownCards(known.file).get("192.0.2.10");
        Check.equal("sha256/CCC=", entry.pin);
        Check.equal(25669, entry.port);
        Check.isTrue(entry.verified(), "verified");
        Check.equal("sha256/BBB=", known.get("RAC.example").pin);

        String text = new String(Files.readAllBytes(known.file.toPath()), "UTF-8");
        Check.isTrue(text.startsWith("# Keys of the HP MicroServer"), text);
        Check.isTrue(!text.contains("sha256/AAA="), "replaced entry is gone: " + text);

        Check.equal("sha256/CCC=", known.remove("192.0.2.10").pin);
        Check.equal(null, known.get("192.0.2.10"));
        Check.equal(null, known.remove("192.0.2.10"));
        Check.equal("sha256/BBB=", known.get("rac.example").pin);
    }

    static void testIgnoresDamagedLines() throws Exception {
        File file = File.createTempFile("known-cards", "");
        Files.write(file.toPath(), ("# comment\ngarbage line\n192.0.2.10 x sha256/A= verified d f\n"
                + "192.0.2.10 443 sha256/B= trusted d f\n192.0.2.11 443 sha256/C= first-use 2026-01-01 AB\n")
                .getBytes("UTF-8"));
        KnownCards known = new KnownCards(file);
        Check.equal(null, known.get("192.0.2.10"));
        Check.equal("sha256/C=", known.get("192.0.2.11").pin);
    }
}
