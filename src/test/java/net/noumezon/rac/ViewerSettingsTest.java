package net.noumezon.rac;

import java.io.IOException;
import java.util.Collections;

final class ViewerSettingsTest {
    private ViewerSettingsTest() {}

    static void testChangesEncryptionLikeThePage() throws Exception {
        FakeCard card = FakeCard.startHttps();
        try {
            WebSession session = WebSession.login(card.endpoint(), FakeCard.USER, FakeCard.PASSWORD.toCharArray());
            ViewerSettings now = ViewerSettings.read(session);
            Check.isTrue(now.consoleEnabled() && !now.consoleEncrypted() && !now.mediaEncrypted(), now.describe());
            now.withEncryption(true, null).write(session);
            Check.equal(Collections.singletonList(
                    "kvmEnabled:1,kvmMaxSessions:1,kvmPort:2068,kvmEncEnabled:1,vmEncEnabled:0,vmFloppyEmul:0"),
                    card.writes);
            ViewerSettings after = ViewerSettings.read(session);
            Check.isTrue(after.consoleEncrypted() && !after.mediaEncrypted(), after.describe());
            Check.equal("Console encryption:       on\nVirtual media encryption: off", after.describe());
            session.close();
        } finally {
            card.stop();
        }
    }

    static void testReportsARefusedChange() throws Exception {
        final FakeCard card = FakeCard.startHttps();
        card.refuseSettings = true;
        try {
            final WebSession session = WebSession.login(card.endpoint(), FakeCard.USER,
                    FakeCard.PASSWORD.toCharArray());
            final ViewerSettings wanted = ViewerSettings.read(session).withEncryption(true, true);
            IOException e = Check.fails(IOException.class, new Check.Action() {
                @Override
                public void run() throws Exception {
                    wanted.write(session);
                }
            });
            Check.isTrue(e.getMessage().contains("kvmEncEnabled") && e.getMessage().contains("configuration right"),
                    e.getMessage());
            Check.equal("0", card.settings.get("kvmEncEnabled"));
            session.close();
        } finally {
            card.stop();
        }
    }

    static void testReadsValuesLikeThePage() {
        Check.isTrue(!ViewerSettings.encrypted("NONE") && !ViewerSettings.encrypted("0")
                && !ViewerSettings.encrypted("") && !ViewerSettings.encrypted(null), "off values");
        Check.isTrue(ViewerSettings.encrypted("1") && ViewerSettings.encrypted("AES"), "on values");
        Check.isTrue(ViewerSettings.checked("1") && ViewerSettings.checked(""), "checked like the page");
        Check.isTrue(!ViewerSettings.checked(" 0 ") && !ViewerSettings.checked(null), "unchecked");
    }
}
