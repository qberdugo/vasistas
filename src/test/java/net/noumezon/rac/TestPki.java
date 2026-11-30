package net.noumezon.rac;

import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.X509Certificate;
import java.util.Date;

/** Keys, signing requests and certificates for tests. */
final class TestPki {
    private static final SecureRandom RANDOM = new SecureRandom();

    private TestPki() {}

    static KeyPair rsa(int bits) throws GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(bits, RANDOM);
        return generator.generateKeyPair();
    }

    static X509Certificate selfSigned(KeyPair pair, String commonName) throws Exception {
        return CertificateIssuer.selfSigned(pair, commonName, RANDOM);
    }

    /** Like the card's factory certificate: version 1, SHA1withRSA, issued by "tfa" to itself, expired in 2012. */
    static X509Certificate factory(KeyPair pair) throws Exception {
        byte[] name = Der.sequence(Der.set(Der.sequence(Der.oid("2.5.4.3"), Der.utf8("tfa"))));
        byte[] algorithm = Der.sequence(Der.oid("1.2.840.113549.1.1.5"), Der.nul());
        byte[] tbs = Der.sequence(Der.integer(1), algorithm, name,
                Der.sequence(Der.time(new Date(1009843200000L)), Der.time(new Date(1325376000000L))),
                name, pair.getPublic().getEncoded());
        Signature signature = Signature.getInstance("SHA1withRSA");
        signature.initSign(pair.getPrivate());
        signature.update(tbs);
        return Certificates.parse(Der.sequence(tbs, algorithm, Der.bitString(signature.sign())));
    }

    static byte[] name(String commonName, String organization, String country) {
        return Der.sequence(
                Der.set(Der.sequence(Der.oid("2.5.4.6"), Der.encode(0x13, country.getBytes()))),
                Der.set(Der.sequence(Der.oid("2.5.4.10"), Der.utf8(organization))),
                Der.set(Der.sequence(Der.oid("2.5.4.3"), Der.utf8(commonName))));
    }

    /** A PKCS #10 request for {@code pair}, signed with SHA1withRSA as old firmware does. */
    static byte[] csr(KeyPair pair, byte[] subject) throws GeneralSecurityException {
        return csr(pair, subject, pair);
    }

    /** A request carrying {@code pair}'s key but signed by {@code signer}: a forgery when they differ. */
    static byte[] csr(KeyPair pair, byte[] subject, KeyPair signer) throws GeneralSecurityException {
        byte[] info = Der.sequence(Der.integer(0), subject, pair.getPublic().getEncoded(), Der.encode(0xA0, new byte[0]));
        Signature signature = Signature.getInstance("SHA1withRSA");
        signature.initSign(signer.getPrivate());
        signature.update(info);
        return Der.sequence(info, Der.sequence(Der.oid("1.2.840.113549.1.1.5"), Der.nul()),
                Der.bitString(signature.sign()));
    }
}
