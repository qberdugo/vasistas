package net.noumezon.rac;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.Arrays;

final class JnlpTest {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final Card CARD = Card.parse("192.0.2.10");

    static final String KVM = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<jnlp spec=\"1.0+\" codebase=\"http://192.0.2.10/\">\n"
            + "  <information><title>KVM</title></information>\n"
            + "  <resources>\n"
            + "    <j2se version=\"1.5+\"/>\n"
            + "    <jar href=\"http://192.0.2.10/software/avctKVM.jar\" main=\"true\"/>\n"
            + "  </resources>\n"
            + "  <application-desc main-class=\"com.avocent.kvm.client.Main\">\n"
            + "    <argument>ip=192.0.2.10</argument>\n"
            + "    <argument>platform=ast2100</argument>\n"
            + "    <argument>user=one-time-user</argument>\n"
            + "    <argument>passwd=one&amp;time&lt;pass</argument>\n"
            + "  </application-desc>\n"
            + "</jnlp>\n";

    private JnlpTest() {}

    static void testParse() throws IOException {
        Jnlp jnlp = Jnlp.parse(KVM.getBytes(UTF8));
        Check.equal("com.avocent.kvm.client.Main", jnlp.mainClass);
        Check.equal(Viewer.KVM, jnlp.viewer());
        Check.equal(Arrays.asList("http://192.0.2.10/software/avctKVM.jar"), jnlp.jars);
        Check.equal("192.0.2.10", jnlp.argument("ip"));
        Check.equal(Arrays.asList("one-time-user", "one&time<pass"), jnlp.secrets());
        jnlp.checkSource(CARD, Viewer.KVM);
    }

    static void testByteOrderMarkAndLeadingSpace() throws IOException {
        byte[] body = ("\n  " + KVM).getBytes(UTF8);
        byte[] data = new byte[body.length + 3];
        data[0] = (byte) 0xEF;
        data[1] = (byte) 0xBB;
        data[2] = (byte) 0xBF;
        System.arraycopy(body, 0, data, 3, body.length);
        Check.equal("com.avocent.kvm.client.Main", Jnlp.parse(data).mainClass);
    }

    static void testRejectsEntities() {
        final String xml = "<?xml version=\"1.0\"?>\n<!DOCTYPE jnlp [<!ENTITY x SYSTEM \"file:///etc/hosts\">]>\n"
                + "<jnlp><application-desc main-class=\"com.avocent.kvm.client.Main\">"
                + "<argument>&x;</argument></application-desc></jnlp>";
        Check.fails(IOException.class, new Check.Action() {
            @Override
            public void run() throws Exception {
                Jnlp.parse(xml.getBytes(UTF8));
            }
        });
    }

    static void testRefusesUnknownMainClass() throws IOException {
        final Jnlp jnlp = Jnlp.parse(KVM.replace("com.avocent.kvm.client.Main", "evil.Main").getBytes(UTF8));
        Check.fails(IOException.class, new Check.Action() {
            @Override
            public void run() throws Exception {
                jnlp.viewer();
            }
        });
    }

    static void testRefusesOtherCard() throws IOException {
        final Jnlp jnlp = Jnlp.parse(KVM.getBytes(UTF8));
        Check.fails(IOException.class, new Check.Action() {
            @Override
            public void run() throws Exception {
                jnlp.checkSource(Card.parse("192.0.2.11"), Viewer.KVM);
            }
        });
    }

    static void testRefusesJarFromElsewhere() throws IOException {
        final Jnlp jnlp = Jnlp.parse(KVM.replace("http://192.0.2.10/software/avctKVM.jar",
                "http://203.0.113.5/software/avctKVM.jar").getBytes(UTF8));
        Check.fails(IOException.class, new Check.Action() {
            @Override
            public void run() throws Exception {
                jnlp.checkSource(CARD, Viewer.KVM);
            }
        });
    }

    static void testRefusesWrongViewerJar() throws IOException {
        final Jnlp jnlp = Jnlp.parse(KVM.getBytes(UTF8));
        Check.fails(IOException.class, new Check.Action() {
            @Override
            public void run() throws Exception {
                jnlp.checkSource(CARD, Viewer.VMEDIA);
            }
        });
    }

    static void testRelativeJarUsesCodebase() throws IOException {
        Jnlp jnlp = Jnlp.parse(KVM.replace("http://192.0.2.10/software/avctKVM.jar", "software/avctKVM.jar")
                .getBytes(UTF8));
        jnlp.checkSource(CARD, Viewer.KVM);
    }

    static void testWithoutCredentials() throws IOException {
        Jnlp jnlp = Jnlp.parse(KVM.getBytes(UTF8)).withoutCredentials();
        Check.equal(Arrays.asList("ip=192.0.2.10", "platform=ast2100"), jnlp.arguments);
        Check.equal(0, jnlp.secrets().size());
    }

    static void testXmlRoundTrip() throws IOException {
        Jnlp original = new Jnlp("http://192.0.2.10/", "com.avocent.kvm.client.Main",
                Arrays.asList("ip=192.0.2.10", "passwd=a&b<c>\"d'\te\nf\rg"),
                Arrays.asList("http://192.0.2.10/software/avctKVM.jar"));
        Jnlp copy = Jnlp.parse(original.toXml().getBytes(UTF8));
        Check.equal(original.codebase, copy.codebase);
        Check.equal(original.mainClass, copy.mainClass);
        Check.equal(original.arguments, copy.arguments);
        Check.equal(original.jars, copy.jars);
    }

    static void testSizeLimit() {
        final byte[] big = new byte[Jnlp.MAX_SIZE + 1];
        Check.fails(IOException.class, new Check.Action() {
            @Override
            public void run() throws Exception {
                Jnlp.parse(big);
            }
        });
    }
}
