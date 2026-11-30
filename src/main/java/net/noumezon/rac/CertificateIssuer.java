package net.noumezon.rac;

import java.io.IOException;
import java.math.BigInteger;
import java.net.InetAddress;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;

/**
 * Issues the card's certificate for the key in its signing request. The
 * signing key is made for this one certificate and then dropped: the app
 * trusts the card's key itself (its pin), not whoever signed the certificate.
 */
final class CertificateIssuer {
    /**
     * The card checks the dates against its own clock, which may be far off;
     * the app checks the pinned key, not the dates.
     */
    static final Date NOT_BEFORE = utc(2000, 1, 1, 0, 0, 0);
    static final Date NOT_AFTER = utc(2049, 12, 31, 23, 59, 59);

    private static final String SHA256_WITH_RSA = "1.2.840.113549.1.1.11";
    private static final String SERVER_AUTH = "1.3.6.1.5.5.7.3.1";

    private CertificateIssuer() {}

    /** A certificate for the card's key, valid for the card's addresses and names. */
    static X509Certificate issue(Csr csr, List<String> dnsNames, List<InetAddress> addresses, SecureRandom random)
            throws IOException, GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048, random);
        KeyPair signer = generator.generateKeyPair();
        byte[] issuer = name("Vasistas one-off issuer " + Certificates.date(new Date()));
        List<byte[]> extensions = new ArrayList<byte[]>();
        extensions.add(extension("2.5.29.19", true, Der.sequence()));
        extensions.add(extension("2.5.29.15", true, Der.namedBits(0, 2)));
        extensions.add(extension("2.5.29.37", false, Der.sequence(Der.oid(SERVER_AUTH))));
        List<byte[]> altNames = new ArrayList<byte[]>();
        for (String dns : dnsNames) {
            altNames.add(Der.implicit(2, dns.getBytes("US-ASCII")));
        }
        for (InetAddress address : addresses) {
            altNames.add(Der.implicit(7, address.getAddress()));
        }
        if (!altNames.isEmpty()) {
            extensions.add(extension("2.5.29.17", false, Der.sequence(altNames.toArray(new byte[0][]))));
        }
        extensions.add(extension("2.5.29.14", false, Der.octetString(keyIdentifier(csr.publicKeyInfo))));
        extensions.add(extension("2.5.29.35", false,
                Der.sequence(Der.implicit(0, keyIdentifier(signer.getPublic().getEncoded())))));
        return certificate(serial(random), issuer, csr.subject, csr.publicKeyInfo, extensions, signer.getPrivate());
    }

    /** A self-signed server certificate, for test servers. */
    static X509Certificate selfSigned(KeyPair pair, String commonName, SecureRandom random)
            throws IOException, GeneralSecurityException {
        byte[] name = name(commonName);
        List<byte[]> extensions = new ArrayList<byte[]>();
        extensions.add(extension("2.5.29.19", true, Der.sequence()));
        extensions.add(extension("2.5.29.15", true, Der.namedBits(0, 2)));
        extensions.add(extension("2.5.29.37", false, Der.sequence(Der.oid(SERVER_AUTH))));
        return certificate(serial(random), name, name, pair.getPublic().getEncoded(), extensions, pair.getPrivate());
    }

    static X509Certificate certificate(BigInteger serial, byte[] issuer, byte[] subject, byte[] publicKeyInfo,
            List<byte[]> extensions, PrivateKey signer) throws IOException, GeneralSecurityException {
        byte[] algorithm = Der.sequence(Der.oid(SHA256_WITH_RSA), Der.nul());
        byte[] tbs = Der.sequence(
                Der.explicit(0, Der.integer(2)),
                Der.integer(serial),
                algorithm,
                issuer,
                Der.sequence(Der.time(NOT_BEFORE), Der.time(NOT_AFTER)),
                subject,
                publicKeyInfo,
                Der.explicit(3, Der.sequence(extensions.toArray(new byte[0][]))));
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(signer);
        signature.update(tbs);
        return Certificates.parse(Der.sequence(tbs, algorithm, Der.bitString(signature.sign())));
    }

    static byte[] name(String commonName) {
        return Der.sequence(
                Der.set(Der.sequence(Der.oid("2.5.4.10"), Der.utf8("Vasistas"))),
                Der.set(Der.sequence(Der.oid("2.5.4.3"), Der.utf8(commonName))));
    }

    private static byte[] extension(String oid, boolean critical, byte[] value) {
        return critical
                ? Der.sequence(Der.oid(oid), Der.bool(true), Der.octetString(value))
                : Der.sequence(Der.oid(oid), Der.octetString(value));
    }

    /** RFC 5280's method 1: the SHA-1 of the key's bits. */
    private static byte[] keyIdentifier(byte[] publicKeyInfo) throws IOException, GeneralSecurityException {
        byte[] key = Der.parse(publicKeyInfo).child(1).bits();
        return MessageDigest.getInstance("SHA-1").digest(key);
    }

    /** 16 random bytes: positive, and always 16 bytes long. */
    private static BigInteger serial(SecureRandom random) {
        byte[] bytes = new byte[16];
        random.nextBytes(bytes);
        bytes[0] = (byte) ((bytes[0] & 0x7F) | 0x40);
        return new BigInteger(1, bytes);
    }

    private static Date utc(int year, int month, int day, int hour, int minute, int second) {
        Calendar calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        calendar.clear();
        calendar.set(year, month - 1, day, hour, minute, second);
        return calendar.getTime();
    }
}
