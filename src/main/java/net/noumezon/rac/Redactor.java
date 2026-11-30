package net.noumezon.rac;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/** Masks known secrets, and anything that looks like a credential argument, in viewer output. */
final class Redactor {
    private static final Pattern CREDENTIAL = Pattern.compile("(?i)\\b(user|passwd|password)=([^\\s&,;\"'<>]+)");
    private static final String MASK = "****";

    private final List<String> secrets = new ArrayList<String>();

    Redactor(Collection<String> values) {
        for (String value : values) {
            if (value == null || value.length() < 3) {
                continue;
            }
            secrets.add(value);
            try {
                String encoded = URLEncoder.encode(value, "UTF-8");
                if (!encoded.equals(value)) {
                    secrets.add(encoded);
                }
            } catch (UnsupportedEncodingException e) {
                throw new AssertionError(e);
            }
        }
        Collections.sort(secrets, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return b.length() - a.length();
            }
        });
    }

    String redact(String line) {
        String s = line;
        for (String secret : secrets) {
            s = s.replace(secret, MASK);
        }
        return CREDENTIAL.matcher(s).replaceAll("$1=" + MASK);
    }
}
