package net.noumezon.rac;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PublicKey;
import java.security.cert.CertificateEncodingException;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.interfaces.ECPublicKey;
import java.security.interfaces.RSAPublicKey;
import java.text.SimpleDateFormat;
import java.util.Base64;
import java.util.Collections;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.security.auth.x500.X500Principal;

/** Reading, writing and identifying certificates and their keys. */
final class Certificates {
    /** The certificate every card ships with: issued in 2010 by HP's test authority "tfa", expired in 2012. */
    static final String HP_FACTORY_FINGERPRINT =
            "79:57:A3:3E:F6:48:2A:7D:11:ED:CC:88:67:E0:24:D3:14:70:9D:BE:22:5F:4F:12:DA:3F:70:C0:C3:53:4E:A7";

    private static final Charset ASCII = Charset.forName("US-ASCII");
    private static final Pattern PEM = Pattern.compile(
            "-----BEGIN ([A-Z0-9 ]+)-----([A-Za-z0-9+/=\\s]+)-----END \\1-----");

    private Certificates() {}

    /** The DER inside the first PEM block with one of {@code labels}, or {@code data} itself when it is DER. */
    static byte[] fromPem(byte[] data, String... labels) throws IOException {
        if (data.length > 0 && data[0] == Der.SEQUENCE) {
            return data;
        }
        Matcher block = PEM.matcher(new String(data, ASCII));
        while (block.find()) {
            for (String label : labels) {
                if (block.group(1).equals(label)) {
                    try {
                        return Base64.getMimeDecoder().decode(block.group(2).trim());
                    } catch (IllegalArgumentException e) {
                        throw new IOException("Damaged " + label + " block: " + e.getMessage());
                    }
                }
            }
        }
        throw new IOException("No " + labels[0] + " found");
    }

    static String toPem(String label, byte[] der) {
        String base64 = Base64.getEncoder().encodeToString(der);
        StringBuilder pem = new StringBuilder("-----BEGIN ").append(label).append("-----\n");
        for (int i = 0; i < base64.length(); i += 64) {
            pem.append(base64, i, Math.min(base64.length(), i + 64)).append('\n');
        }
        return pem.append("-----END ").append(label).append("-----\n").toString();
    }

    static X509Certificate parse(byte[] der) throws IOException {
        try {
            return (X509Certificate) CertificateFactory.getInstance("X.509")
                    .generateCertificate(new ByteArrayInputStream(der));
        } catch (CertificateException e) {
            throw new IOException("Not a valid certificate: " + e.getMessage(), e);
        }
    }

    /** The pin of a public key: the SHA-256 of its SubjectPublicKeyInfo, as curl's --pinnedpubkey. */
    static String pin(byte[] publicKeyInfo) {
        return "sha256/" + Base64.getEncoder().encodeToString(sha256(publicKeyInfo));
    }

    static String pin(X509Certificate certificate) {
        return pin(certificate.getPublicKey().getEncoded());
    }

    static String fingerprint(X509Certificate certificate) {
        try {
            return hex(sha256(certificate.getEncoded()));
        } catch (CertificateEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    static boolean isHpFactory(X509Certificate certificate) {
        return HP_FACTORY_FINGERPRINT.equals(fingerprint(certificate));
    }

    static String keyDescription(PublicKey key) {
        if (key instanceof RSAPublicKey) {
            return "RSA " + ((RSAPublicKey) key).getModulus().bitLength() + "-bit";
        }
        if (key instanceof ECPublicKey) {
            return "EC " + ((ECPublicKey) key).getParams().getCurve().getField().getFieldSize() + "-bit";
        }
        return key.getAlgorithm();
    }

    static String name(X500Principal principal) {
        return principal.getName(X500Principal.RFC2253, Collections.singletonMap("1.2.840.113549.1.9.1", "EMAIL"));
    }

    /** A few lines a person can compare with what the card's Security page shows. */
    static String describe(X509Certificate certificate) {
        StringBuilder text = new StringBuilder();
        text.append("  Subject:     ").append(name(certificate.getSubjectX500Principal())).append('\n');
        text.append("  Issuer:      ").append(name(certificate.getIssuerX500Principal())).append('\n');
        text.append("  Valid:       ").append(date(certificate.getNotBefore())).append(" to ")
                .append(date(certificate.getNotAfter())).append('\n');
        text.append("  Key:         ").append(keyDescription(certificate.getPublicKey()))
                .append(", pin ").append(pin(certificate)).append('\n');
        text.append("  Fingerprint: SHA-256 ").append(fingerprint(certificate));
        if (isHpFactory(certificate)) {
            text.append("\n  This is HP's factory certificate. Its key very likely ships in every card's firmware,")
                    .append("\n  so it encrypts the traffic but does not prove that you reach your card.");
        }
        return text.toString();
    }

    static String date(Date date) {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(date);
    }

    static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder();
        for (byte b : bytes) {
            if (text.length() > 0) {
                text.append(':');
            }
            text.append(String.format("%02X", b & 0xFF));
        }
        return text.toString();
    }
}
