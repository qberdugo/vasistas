package net.noumezon.rac;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.Charset;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.security.cert.CertificateEncodingException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.w3c.dom.Document;

/**
 * Gives the card a key of its own and pins it. The card makes the key and a
 * signing request, and keeps the key; the app issues the certificate, uploads
 * it, and saves the key as verified once the restarted card presents it.
 */
final class Enrollment {
    static final long RESTART_TIMEOUT_MILLIS = 5 * 60 * 1000L;
    static final long POLL_MILLIS = 5000L;
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final String UPLOAD_PATH = "upload/upload.esp";

    /** Asks the person before each change to the card. */
    interface Questions {
        boolean confirm(String action, String details) throws IOException;
    }

    /** The names the card puts in its signing request, as its Generate Certificate page asks for them. */
    static final class Subject {
        String commonName;
        String organization = "Vasistas";
        String unit = "Remote Access Card";
        String locality = "Home";
        String state = "Home";
        String country;
        String email = "";

        static Subject defaults(Card card) {
            Subject subject = new Subject();
            subject.commonName = card.host;
            String country = Locale.getDefault().getCountry();
            subject.country = country.matches("[A-Z]{2}") ? country : "US";
            return subject;
        }

        /**
         * Stricter than the card's page, which lets commas and brackets through
         * although they break its own request format.
         */
        void validate() {
            check("common name", commonName, false);
            check("organization", organization, false);
            check("organizational unit", unit, false);
            check("locality", locality, false);
            check("state", state, false);
            check("email", email, true);
            if (country == null || !country.matches("[A-Z]{2}")) {
                throw new IllegalArgumentException("The country must be a two-letter code such as FR or US.");
            }
            if (!email.isEmpty() && !email.matches("[A-Za-z0-9._+-]+@[A-Za-z0-9.-]+")) {
                throw new IllegalArgumentException("Not an email address: " + email);
            }
        }

        private static void check(String label, String value, boolean optional) {
            if (value == null || value.trim().isEmpty()) {
                if (optional) {
                    return;
                }
                throw new IllegalArgumentException("The " + label + " cannot be empty.");
            }
            if (value.length() > 64 || !value.matches("[A-Za-z0-9 ._@+'/-]+")) {
                throw new IllegalArgumentException("The " + label + " may only use letters, digits, spaces and"
                        + " . _ @ + ' / - (at most 64 characters): " + value);
            }
        }

        /** The Generate Certificate page's request; the card answers with the signing request. */
        String request() {
            return "bindata?set=serverCSR(" + WebSession.uriComponent(commonName.trim())
                    + "," + WebSession.uriComponent(organization.trim())
                    + "," + WebSession.uriComponent(unit.trim())
                    + "," + WebSession.uriComponent(locality.trim())
                    + "," + WebSession.uriComponent(state.trim())
                    + "," + country
                    + "," + WebSession.uriComponent(email.trim()) + ")";
        }

        @Override
        public String toString() {
            return "CN=" + commonName + ", OU=" + unit + ", O=" + organization + ", L=" + locality + ", ST=" + state
                    + ", C=" + country + (email.isEmpty() ? "" : ", email " + email);
        }
    }

    private final WebSession session;
    private final KnownCards known;
    private final Questions questions;
    private final Log log;
    long restartTimeoutMillis = RESTART_TIMEOUT_MILLIS;
    long pollMillis = POLL_MILLIS;

    Enrollment(WebSession session, KnownCards known, Questions questions, Log log) {
        this.session = session;
        this.known = known;
        this.questions = questions;
        this.log = log;
    }

    /** Runs every step. Returns the card's new saved key, or null when the person stopped before a change. */
    KnownCards.Entry run(Subject subject) throws IOException {
        Endpoint endpoint = session.endpoint;
        Card card = endpoint.card;
        if (!endpoint.encrypted()) {
            throw new IOException("The card answers no HTTPS, so it would not use a new key.");
        }
        subject.validate();
        CardTls.Presented before = CardTls.peek(card.host, endpoint.httpsPort, 10000);
        log.line("The card presents now:\n" + Certificates.describe(before.certificate));

        if (!questions.confirm("Make a new key on the card",
                "The card makes a new private key, keeps it, and sends a signing request for\n  " + subject
                        + "\nIt keeps using its current certificate until the new one is uploaded.")) {
            return null;
        }
        Csr csr = requestCsr(subject);
        log.line("The card made a " + csr.keyDescription() + " key (pin " + csr.pin() + "); its request is signed"
                + " with " + csr.signatureAlgorithm + " and checks out.");
        if (csr.pin().equals(Certificates.pin(before.certificate))) {
            throw new IOException("The card reused the key it already presents instead of making a new one,"
                    + " so a certificate for it would prove nothing. Nothing was changed.");
        }

        X509Certificate certificate = issue(csr, card);
        log.line("Issued its certificate:\n" + Certificates.describe(certificate));

        if (!questions.confirm("Upload the certificate and restart the card",
                "The card installs the certificate and restarts, which takes a few minutes. The web session,\n"
                        + "the console, its keyboard and mouse, and any mounted media disconnect meanwhile;\n"
                        + "the server itself keeps running.")) {
            log.line("Stopped: the new key stays unused on the card, and the current certificate stays.");
            return null;
        }
        upload(certificate);
        restart();
        session.close();

        log.line("Waiting for the card to restart with its new key (up to "
                + restartTimeoutMillis / 60000 + " minutes)...");
        CardTls.Presented after = awaitKey(card, endpoint.httpsPort, csr.pin());
        KnownCards.Entry entry = KnownCards.Entry.of(card.host, endpoint.httpsPort, after.certificate,
                KnownCards.VERIFIED);
        known.put(entry);
        log.line("The card presents its new key (" + after.protocol + " " + after.suite + "). Saved as verified in "
                + known.file + ": from now on the app accepts only this key from " + card.host + ". "
                + Endpoint.VERIFIED_MEANS);
        return entry;
    }

    Csr requestCsr(Subject subject) throws IOException {
        WebSession.Response response = session.get(subject.request());
        if (response.status != 200) {
            throw new IOException("The card answered HTTP " + response.status + " to the signing request.");
        }
        if (looksLikeXml(response.body)) {
            Document answer = Xml.parse(response.body);
            throw new IOException("The card did not make a signing request: "
                    + describeStatus(Xml.text(answer, "status"), Xml.text(answer, "statusMessage")));
        }
        return Csr.parse(response.body);
    }

    static X509Certificate issue(Csr csr, Card card) throws IOException {
        List<String> names = new ArrayList<String>();
        List<InetAddress> addresses = new ArrayList<InetAddress>();
        if (isAddress(card.host)) {
            addresses.add(InetAddress.getByName(card.host));
        } else {
            names.add(card.host);
        }
        try {
            return CertificateIssuer.issue(csr, names, addresses, new SecureRandom());
        } catch (GeneralSecurityException e) {
            throw new IOException("Could not issue the certificate: " + e.getMessage(), e);
        }
    }

    /** Sends the certificate as the Upload Server Certificate page does. */
    void upload(X509Certificate certificate) throws IOException {
        String boundary = "----vasistas-" + Long.toHexString(new SecureRandom().nextLong());
        Multipart form = new Multipart(boundary);
        form.field("caller", "");
        form.field("pageCode", "");
        form.field("pageId", "2");
        form.field("pageName", "");
        form.field("index", "8");
        try {
            form.file("serverSSLCertificate", "vasistas.cer",
                    Certificates.toPem("CERTIFICATE", certificate.getEncoded()).getBytes(UTF8));
        } catch (CertificateEncodingException e) {
            throw new IOException(e);
        }
        form.field("CertType", "2");
        WebSession.Response response = session.post(UPLOAD_PATH, form.finish(),
                "multipart/form-data; boundary=" + boundary);
        if (response.status != 200) {
            throw new IOException("The card answered HTTP " + response.status + " to the certificate upload.");
        }
        Document answer = Xml.parse(response.body);
        String status = Xml.text(answer, "status");
        String message = Xml.text(answer, "statusMessage");
        if (!"ok".equals(trim(status)) || !trim(message).isEmpty()) {
            throw new IOException("The card refused the certificate: " + describeStatus(status, message)
                    + " It keeps its current certificate.");
        }
    }

    /** The page's next step after an upload, which has the card install the certificate and restart. */
    void restart() throws IOException {
        WebSession.Response response = session.post("data?set=", "");
        Document answer = Xml.parse(response.body);
        String status = Xml.text(answer, "status");
        String message = Xml.text(answer, "statusMessage");
        if (!"ok".equals(trim(status))) {
            throw new IOException("The card did not confirm the new certificate: " + describeStatus(status, message));
        }
        if (!trim(message).isEmpty()) {
            log.line("The card says: " + message.trim());
        }
    }

    CardTls.Presented awaitKey(Card card, int port, String pin) throws IOException {
        long deadline = System.currentTimeMillis() + restartTimeoutMillis;
        CardTls.Presented last = null;
        while (true) {
            try {
                last = CardTls.peek(card.host, port, 5000);
                if (pin.equals(Certificates.pin(last.certificate))) {
                    return last;
                }
            } catch (IOException e) {
                // Restarting.
            }
            if (System.currentTimeMillis() >= deadline) {
                break;
            }
            try {
                Thread.sleep(pollMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted while waiting for the card.");
            }
        }
        throw new IOException("The card did not present its new key within " + restartTimeoutMillis / 60000
                + " minutes" + (last == null ? " (its HTTPS port does not answer)."
                        : "; it presents:\n" + Certificates.describe(last.certificate))
                + "\nIts saved key was not changed; 'vasistas cert --host " + card.host
                + "' shows what it presents later.");
    }

    static String describeStatus(String status, String message) {
        String code = trim(message);
        if (code.equals("errorExistingCsrCantDetermine")) {
            return "it has no new key waiting for a certificate.";
        }
        if (code.equals("errorCsrValidationFailed")) {
            return "the certificate does not match the key it made.";
        }
        if (code.equals("errorCannotCopyCertificate")) {
            return "it could not store the certificate.";
        }
        return "status " + (status == null ? "missing" : "\"" + status.trim() + "\"")
                + (code.isEmpty() ? "." : ", " + code + ".");
    }

    static boolean isAddress(String host) {
        return host.matches("\\d{1,3}(\\.\\d{1,3}){3}") || host.indexOf(':') >= 0;
    }

    private static boolean looksLikeXml(byte[] body) {
        for (byte b : body) {
            if (!Character.isWhitespace(b)) {
                return b == '<';
            }
        }
        return false;
    }

    private static String trim(String text) {
        return text == null ? "" : text.trim();
    }

    /** A multipart/form-data body, as a browser sends a form with a file. */
    static final class Multipart {
        private final String boundary;
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        Multipart(String boundary) {
            this.boundary = boundary;
        }

        void field(String name, String value) {
            write("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n");
        }

        void file(String name, String filename, byte[] content) {
            write("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"; filename=\""
                    + filename + "\"\r\nContent-Type: application/octet-stream\r\n\r\n");
            out.write(content, 0, content.length);
            write("\r\n");
        }

        byte[] finish() {
            write("--" + boundary + "--\r\n");
            return out.toByteArray();
        }

        private void write(String text) {
            byte[] bytes = text.getBytes(UTF8);
            out.write(bytes, 0, bytes.length);
        }
    }
}
