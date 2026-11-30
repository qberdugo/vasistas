package net.noumezon.rac.kvm;

import java.util.Locale;
import java.util.prefs.Preferences;

/** Keyboard choices, remembered between sessions. */
final class Settings {
    static final boolean MAC = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");

    private static final String LAYOUT = "remoteLayout";
    private static final String TRANSLATE = "translate";
    private static final String OPTION_AS_ALT = "optionAsAlt";

    private final Preferences prefs = Preferences.userRoot().node("net/noumezon/rac/kvm");

    volatile RemoteLayout layout;
    volatile boolean translate;
    volatile boolean optionAsAlt;

    Settings() {
        RemoteLayout requested = RemoteLayout.forId(System.getProperty("rac.remote.layout", ""));
        if (requested != null) {
            setLayout(requested);
        } else {
            RemoteLayout saved = RemoteLayout.forId(prefs.get(LAYOUT, ""));
            layout = saved != null ? saved : RemoteLayout.guess(Locale.getDefault());
        }
        translate = prefs.getBoolean(TRANSLATE, true);
        optionAsAlt = prefs.getBoolean(OPTION_AS_ALT, !MAC);
    }

    void setLayout(RemoteLayout layout) {
        this.layout = layout;
        prefs.put(LAYOUT, layout.id);
    }

    void setTranslate(boolean on) {
        translate = on;
        prefs.putBoolean(TRANSLATE, on);
    }

    void setOptionAsAlt(boolean on) {
        optionAsAlt = on;
        prefs.putBoolean(OPTION_AS_ALT, on);
    }
}
