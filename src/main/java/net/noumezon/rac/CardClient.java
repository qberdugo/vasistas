package net.noumezon.rac;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Requests the app makes of the card's web interface once signed in, as the card's own pages make them. */
final class CardClient {
    /** The vKVM page carries the card's own address, filled in by the card. */
    private static final Pattern PAGE_ADDRESS = Pattern.compile("var\\s+ipAddress\\s*=\\s*'([^']*)'");

    final WebSession session;

    CardClient(WebSession session) {
        this.session = session;
    }

    /** The launch file of {@code viewer}, with one-time credentials for its connection to the card. */
    byte[] launchFile(Viewer viewer) throws IOException {
        String parameters = launchParameters();
        String path = viewer == Viewer.KVM
                ? "viewer.jnlp(" + parameters + ")"
                : "data?type=jnlp&get=vmStart(" + parameters + ")";
        WebSession.Response response = session.get(path);
        if (response.status != 200) {
            throw new IOException("The card answered HTTP " + response.status + " when asked to launch the "
                    + viewer.title + ".");
        }
        return response.body;
    }

    /** The vKVM page's launch parameters: the card's address, its format, and the time as a cache breaker. */
    String launchParameters() throws IOException {
        String address = session.card.host;
        WebSession.Response page = session.get("vkvm.html");
        if (page.status == 200) {
            Matcher found = PAGE_ADDRESS.matcher(page.text());
            if (found.find() && !found.group(1).trim().isEmpty()) {
                address = found.group(1).trim();
            }
        }
        return addressAndFormat(address) + "@" + System.currentTimeMillis();
    }

    /** The page's getIPAddressAndFormat: "address@1" for a bracketed IPv6 address, else "address@0". */
    static String addressAndFormat(String hostAddress) {
        if (hostAddress.indexOf('[') >= 0) {
            int close = hostAddress.indexOf(']');
            return (close > 0 ? hostAddress.substring(1, close) : hostAddress.substring(1)) + "@1";
        }
        int colon = hostAddress.indexOf(':');
        return (colon > 0 ? hostAddress.substring(0, colon) : hostAddress) + "@0";
    }
}
