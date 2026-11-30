package net.noumezon.rac;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Signs in once and saves the card's web interface: every page and script it
 * links to, and the values each page loads when it opens. This client copies
 * the card's requests from that code instead of guessing them. The probe makes
 * only the reads a browser makes when showing those pages, masks secrets
 * before writing anything, and signs out at the end.
 */
final class Probe {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    static final Pattern LINK = Pattern.compile(
            "(?<![A-Za-z0-9_.:/-])/?([A-Za-z0-9_-]+(?:/[A-Za-z0-9_-]+)*\\.(?:html|js))");
    private static final Pattern SKIPPED = Pattern.compile("(?i)log_?out|sign_?out|login|^help/|^public/");
    /** The pages' field lists: FieldMapping(fieldName, dataName, ...), dataName defaulting to fieldName. */
    static final Pattern FIELD = Pattern.compile(
            "(?:Field|Checkbox|Radio)Mapping\\s*\\(\\s*(['\"])([^'\"]*)\\1\\s*(?:,\\s*(['\"])([^'\"]*)\\3)?");
    static final Pattern GET_LIST = Pattern.compile("data\\?get=([A-Za-z0-9_,\\[\\]]+)");
    private static final Pattern TAG = Pattern.compile("<(/?)([A-Za-z0-9_]+)>");
    private static final Pattern SECRET_NAME = Pattern.compile("(?i)pass|pwd|secret|key|community|token");
    private static final Pattern TOKEN = Pattern.compile("[0-9A-Fa-f]{16,}");
    private static final String[] START = {"index.html", "globalnav.html", "header.html", "vkvm.html"};
    private static final int MAX_FILES = 150;

    private Probe() {}

    static File run(Endpoint endpoint, String user, char[] password, File cacheRoot, Log log) throws IOException {
        Card card = endpoint.card;
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date());
        File out = new File(cacheRoot, "probe-" + stamp);
        File pagesDir = new File(out, "pages");
        File dataDir = new File(out, "data");
        if (!pagesDir.mkdirs() || !dataDir.mkdirs()) {
            throw new IOException("cannot create " + out);
        }
        List<String> summary = new ArrayList<String>();
        log.line("Signing in to " + card + " (" + endpoint.security() + ")...");
        WebSession session = WebSession.login(endpoint, user, password);
        List<String> secrets = new ArrayList<String>(session.cookieValues());
        secrets.add(new String(password));
        Redactor redactor = new Redactor(secrets);
        try {
            summary.add("card: " + card);
            summary.add("login: ok, forwardUrl=" + mask(redactor, String.valueOf(session.forwardUrl)));
            summary.add("cookies set by the card (values masked): " + session.cookieNames());
            Deque<String> queue = new ArrayDeque<String>();
            String forward = linkTarget(session.forwardUrl);
            if (forward != null) {
                queue.add(forward);
            }
            queue.addAll(Arrays.asList(START));
            Set<String> seen = new LinkedHashSet<String>();
            while (!queue.isEmpty() && seen.size() < MAX_FILES) {
                String name = queue.poll();
                if (!seen.add(name) || SKIPPED.matcher(name).find()) {
                    continue;
                }
                WebSession.Response response;
                try {
                    response = session.get(name);
                } catch (WebSession.ExpiredException e) {
                    summary.add(name + ": the session ended; stopping");
                    break;
                }
                summary.add(name + ": HTTP " + response.status + ", " + response.body.length + " bytes, "
                        + response.contentType + (response.location != null
                                ? ", to " + mask(redactor, response.location) : ""));
                if (response.status != 200) {
                    continue;
                }
                log.line("Read " + name);
                String text = mask(redactor, response.text());
                Files.write(new File(pagesDir, fileName(name)).toPath(), text.getBytes(UTF8));
                Matcher links = LINK.matcher(text);
                while (links.find()) {
                    String link = links.group(1);
                    if (!seen.contains(link) && !queue.contains(link)) {
                        queue.add(link);
                    }
                }
                List<String> fields = dataNames(text);
                if (!fields.isEmpty() && name.endsWith(".html")) {
                    readFields(session, name, fields, redactor, dataDir, summary);
                }
            }
            if (!queue.isEmpty()) {
                summary.add("not read (limit of " + MAX_FILES + " files): " + queue);
            }
        } finally {
            session.close();
            summary.add("signed out with GET " + WebSession.LOGOUT_PATH);
        }
        File file = new File(out, "summary.txt");
        Files.write(file.toPath(), summary, UTF8);
        return out;
    }

    /** What the page loads when it opens: the same data?get request, saved with secrets masked. */
    private static void readFields(WebSession session, String page, List<String> fields, Redactor redactor,
            File dataDir, List<String> summary) throws IOException {
        StringBuilder path = new StringBuilder("data?get=");
        for (String field : fields) {
            path.append(field).append(',');
        }
        WebSession.Response response;
        try {
            response = session.post(path.toString(), "");
        } catch (WebSession.ExpiredException e) {
            summary.add("  " + page + " fields: the session ended");
            return;
        }
        String xml = maskSecretElements(response.text());
        Files.write(new File(dataDir, fileName(page) + ".xml").toPath(), mask(redactor, xml).getBytes(UTF8));
        summary.add("  " + page + " fields (HTTP " + response.status + "): " + fields);
    }

    static List<String> dataNames(String text) {
        Set<String> names = new LinkedHashSet<String>();
        Matcher fields = FIELD.matcher(text);
        while (fields.find()) {
            String name = fields.group(4) != null && !fields.group(4).isEmpty() ? fields.group(4) : fields.group(2);
            if (name.matches("[A-Za-z0-9_\\[\\]]+")) {
                names.add(name);
            }
        }
        Matcher gets = GET_LIST.matcher(text);
        while (gets.find()) {
            for (String name : gets.group(1).split(",")) {
                if (!name.isEmpty()) {
                    names.add(name);
                }
            }
        }
        return new ArrayList<String>(names);
    }

    /** The page a URL from the card points to, relative to the card's root, or null. */
    static String linkTarget(String url) {
        if (url == null) {
            return null;
        }
        String s = url.trim();
        int cut = s.indexOf('?');
        if (cut >= 0) {
            s = s.substring(0, cut);
        }
        s = s.replaceFirst("^https?://[^/]+", "");
        Matcher m = LINK.matcher(s);
        return m.matches() ? m.group(1) : null;
    }

    /**
     * Replaces what each element named like a secret holds, nested elements
     * included, with {@code ****}. Closing tags match without regard to case.
     * Runs in about linear time, since the text comes from the network.
     */
    static String maskSecretElements(String xml) {
        List<MatchResult> secrets = new ArrayList<MatchResult>();
        Map<String, TreeSet<Integer>> closings = new HashMap<String, TreeSet<Integer>>();
        Matcher tag = TAG.matcher(xml);
        while (tag.find()) {
            String name = tag.group(2);
            if (!tag.group(1).isEmpty()) {
                String key = name.toLowerCase(Locale.ROOT);
                TreeSet<Integer> starts = closings.get(key);
                if (starts == null) {
                    starts = new TreeSet<Integer>();
                    closings.put(key, starts);
                }
                starts.add(tag.start());
            } else if (SECRET_NAME.matcher(name).find()) {
                secrets.add(tag.toMatchResult());
            }
        }
        StringBuilder masked = new StringBuilder();
        int from = 0;
        for (MatchResult open : secrets) {
            if (open.start() < from) {
                continue;
            }
            String name = open.group(2);
            TreeSet<Integer> starts = closings.get(name.toLowerCase(Locale.ROOT));
            Integer close = starts == null ? null : starts.ceiling(open.end());
            if (close != null) {
                masked.append(xml, from, open.end()).append("****</").append(name).append('>');
                from = close + name.length() + 3;
            }
        }
        return masked.append(xml, from, xml.length()).toString();
    }

    private static String fileName(String name) {
        return name.replace('/', '_');
    }

    private static String mask(Redactor redactor, String text) {
        return TOKEN.matcher(redactor.redact(text)).replaceAll("<token>");
    }
}
