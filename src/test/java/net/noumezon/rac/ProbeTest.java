package net.noumezon.rac;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;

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

    static void testFindsTheForwardPage() {
        Check.equal("index.html", Probe.linkTarget("index.html?ST1=abc"));
        Check.equal("index.html", Probe.linkTarget("/index.html"));
        Check.equal("index.html", Probe.linkTarget("http://192.0.2.10/index.html"));
        Check.equal(null, Probe.linkTarget("javascript:void(0)"));
    }
}
