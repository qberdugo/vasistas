package net.noumezon.rac;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** The settings of the card's vKVM & vMedia page, among them whether the viewers encrypt. */
final class ViewerSettings {
    /** The page's fields, in the order its Apply button sends them. */
    private static final String[] FIELDS = {
        "kvmEnabled", "kvmMaxSessions", "kvmPort", "kvmEncEnabled", "vmEncEnabled", "vmFloppyEmul"};
    private static final String CONSOLE_ENCRYPTION = "kvmEncEnabled";
    private static final String MEDIA_ENCRYPTION = "vmEncEnabled";

    private final Map<String, String> values;

    private ViewerSettings(Map<String, String> values) {
        this.values = values;
    }

    static ViewerSettings read(WebSession session) throws IOException {
        Map<String, String> values = session.data(FIELDS);
        for (String field : FIELDS) {
            if (values.get(field) == null) {
                throw new IOException("The card did not report its " + field + " setting.");
            }
        }
        return new ViewerSettings(values);
    }

    boolean consoleEnabled() {
        return checked(values.get("kvmEnabled"));
    }

    boolean consoleEncrypted() {
        return encrypted(values.get(CONSOLE_ENCRYPTION));
    }

    boolean mediaEncrypted() {
        return encrypted(values.get(MEDIA_ENCRYPTION));
    }

    /** A copy with encryption turned on or off; null leaves that viewer as it is. */
    ViewerSettings withEncryption(Boolean console, Boolean media) {
        Map<String, String> copy = new LinkedHashMap<String, String>(values);
        if (console != null) {
            copy.put(CONSOLE_ENCRYPTION, console ? "1" : "0");
        }
        if (media != null) {
            copy.put(MEDIA_ENCRYPTION, media ? "1" : "0");
        }
        return new ViewerSettings(copy);
    }

    /** Sends every field, as the page's Apply button does. */
    void write(WebSession session) throws IOException {
        Map<String, String> form = new LinkedHashMap<String, String>();
        form.put("kvmEnabled", consoleEnabled() ? "1" : "0");
        form.put("kvmMaxSessions", values.get("kvmMaxSessions").trim());
        form.put("kvmPort", values.get("kvmPort").trim());
        form.put(CONSOLE_ENCRYPTION, consoleEncrypted() ? "1" : "0");
        form.put(MEDIA_ENCRYPTION, mediaEncrypted() ? "1" : "0");
        form.put("vmFloppyEmul", checked(values.get("vmFloppyEmul")) ? "1" : "0");
        session.set(form);
    }

    String describe() {
        return "Console encryption:       " + (consoleEncrypted() ? "on" : "off")
                + (consoleEnabled() ? "" : " (the console is turned off on the card)")
                + "\nVirtual media encryption: " + (mediaEncrypted() ? "on" : "off");
    }

    /** How the page's check boxes read a value. */
    static boolean checked(String value) {
        return value != null && !value.trim().equals("0");
    }

    /** How the page reads the encryption values, which may also be NONE. */
    static boolean encrypted(String value) {
        String v = value == null ? "" : value.trim();
        return !(v.isEmpty() || v.equals("0") || v.equalsIgnoreCase("NONE"));
    }
}
