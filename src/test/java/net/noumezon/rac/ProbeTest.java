package net.noumezon.rac;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ProbeTest {
    private ProbeTest() {}

    static void testFindsTheFieldsAPageLoads() {
        String page = "var fieldList = [ new FieldMapping('pwState'), new FieldMapping( \"label\", \"hostName\" ),\n"
                + " CheckboxMapping('kvmEnabled'), new FieldMapping('x', null, FieldMapping.TYPE_TEXT) ];\n"
                + "loadDataURL('data?get=sensorList,fanList,', cb);";
        Check.equal(Arrays.asList("pwState", "hostName", "kvmEnabled", "x", "sensorList", "fanList"),
                Probe.dataNames(page));
    }

    static void testFollowsSameCardLinksOnly() {
        String page = "<script src=\"/scripts/vkvm.js\"></script><a href=\"power.html\">"
                + " <a href=\"http://example.org/x.html\"> <a href=\"../up.html\"> top.location='sub/page.html';";
        List<String> links = new ArrayList<String>();
        Matcher m = Probe.LINK.matcher(page);
        while (m.find()) {
            links.add(m.group(1));
        }
        Check.equal(Arrays.asList("scripts/vkvm.js", "power.html", "sub/page.html"), links);
    }

    static void testSavesPagesAndFieldsThenSignsOut() throws Exception {
        FakeCard card = FakeCard.start();
        card.pages.put("/index.html", "<frame src=\"globalnav.html\"><a href=\"power.html\">Power</a>"
                + "<a href=\"logout.html\">Sign out</a>");
        card.pages.put("/power.html", "<script src=\"/scripts/power.js\"></script>"
                + "var fieldList = [ new FieldMapping('pwState') ];");
        card.pages.put("/scripts/power.js", "function apply() { sendPost('data?set=pwState:' + v); }");
        File cache = Files.createTempDirectory("probe-test").toFile();
        try {
            File out = Probe.run(card.endpoint(), FakeCard.USER, FakeCard.PASSWORD.toCharArray(), cache, new Log() {
                @Override
                public void line(String message) {}
            });
            Check.isTrue(new File(out, "pages/power.html").isFile(), "power page saved");
            Check.isTrue(new File(out, "pages/scripts_power.js").isFile(), "script saved");
            Check.isTrue(new File(out, "data/power.html.xml").isFile(), "fields saved");
            Check.isTrue(!new File(out, "pages/logout.html").exists(), "sign-out page not opened");
            Check.isTrue(card.signedOut, "signed out");
            String summary = new String(Files.readAllBytes(new File(out, "summary.txt").toPath()), "UTF-8");
            Check.isTrue(!summary.contains("pa:ss") && !summary.contains("_appwebSessionId_=s"), summary);
        } finally {
            card.stop();
            IO.deleteRecursively(cache);
        }
    }

    static void testMasksWhatSecretElementsHold() {
        Check.equal("<root><user_pwd>****</user_pwd><name>bob</name></root>",
                Probe.maskSecretElements("<root><user_pwd>s3cret</user_pwd><name>bob</name></root>"));
        Check.equal("<Passwords>****</Passwords> <token>open",
                Probe.maskSecretElements("<Passwords><item>a</item>\n<item>b</item></PASSWORDS> <token>open"));
    }

    static void testMasksLikeTheEquivalentRegex() {
        Pattern regex = Pattern.compile(
                "(?is)<([A-Za-z0-9_]*(?:pass|pwd|secret|key|community|token)[A-Za-z0-9_]*)>(.*?)</\\1>");
        for (String xml : Arrays.asList("<pwd>a<pwd>b</pwd>c</pwd>", "<snmpCommunity>public</snmpcommunity>",
                "<key>x</keys></key>", "<a><pass>1</pass><pass>2</pass></a>", "</pass>x<pass>",
                "<pwd><key>k</key></pwd>", "<<pwd>>x</pwd>>", "<pwd>x</ pwd></pwd>", "<keyboard>us</keyboard>")) {
            Check.equal(regex.matcher(xml).replaceAll("<$1>****</$1>"), Probe.maskSecretElements(xml));
        }
    }

    static void testMasksAHostileResponseQuickly() {
        StringBuilder openings = new StringBuilder("<pwd>");
        StringBuilder name = new StringBuilder("<pwd");
        for (int i = 0; i < 200000; i++) {
            openings.append("<key>a");
            name.append("key");
        }
        long start = System.nanoTime();
        Check.equal(openings.toString(), Probe.maskSecretElements(openings.toString()));
        Check.equal(name.toString(), Probe.maskSecretElements(name.toString()));
        Check.isTrue(System.nanoTime() - start < TimeUnit.SECONDS.toNanos(5), "masking took too long");
    }

    static void testFindsTheForwardPage() {
        Check.equal("index.html", Probe.linkTarget("index.html?ST1=abc"));
        Check.equal("index.html", Probe.linkTarget("/index.html"));
        Check.equal("index.html", Probe.linkTarget("http://192.0.2.10/index.html"));
        Check.equal(null, Probe.linkTarget("javascript:void(0)"));
    }
}
