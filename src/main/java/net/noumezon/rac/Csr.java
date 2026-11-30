package net.noumezon.rac;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.List;
import javax.security.auth.x500.X500Principal;

/**
 * A PKCS #10 certificate signing request, as the card makes one with a new
 * key. Parsing checks its signature: only the holder of the key could make it.
 */
final class Csr {
    final byte[] encoded;
    /** The DER subject name, copied into the certificate as it is. */
    final byte[] subject;
    /** The DER SubjectPublicKeyInfo, copied into the certificate as it is. */
    final byte[] publicKeyInfo;
    final PublicKey publicKey;
    final String signatureAlgorithm;

    private Csr(byte[] encoded, byte[] subject, byte[] publicKeyInfo, PublicKey publicKey, String signatureAlgorithm) {
        this.encoded = encoded;
        this.subject = subject;
        this.publicKeyInfo = publicKeyInfo;
        this.publicKey = publicKey;
        this.signatureAlgorithm = signatureAlgorithm;
    }

    /** Reads a request in PEM or DER form. */
    static Csr parse(byte[] data) throws IOException {
        byte[] der = Certificates.fromPem(data, "CERTIFICATE REQUEST", "NEW CERTIFICATE REQUEST");
        try {
            List<Der.Element> parts = Der.parse(der).expect(Der.SEQUENCE).children();
            if (parts.size() != 3) {
                throw new IOException("A certificate request has three parts, this one " + parts.size());
            }
            Der.Element info = parts.get(0).expect(Der.SEQUENCE);
            List<Der.Element> fields = info.children();
            if (fields.size() < 3 || fields.get(0).integer().signum() != 0) {
                throw new IOException("Unsupported certificate request version");
            }
            byte[] subject = fields.get(1).expect(Der.SEQUENCE).encoded();
            Der.Element keyInfo = fields.get(2).expect(Der.SEQUENCE);
            String algorithm = signatureName(parts.get(1).expect(Der.SEQUENCE).child(0).oid());
            byte[] signature = parts.get(2).bits();

            PublicKey key = KeyFactory.getInstance(keyAlgorithm(keyInfo.child(0).child(0).oid()))
                    .generatePublic(new X509EncodedKeySpec(keyInfo.encoded()));
            Signature verifier = Signature.getInstance(algorithm);
            verifier.initVerify(key);
            verifier.update(info.encoded());
            if (!verifier.verify(signature)) {
                throw new IOException("Its signature does not match the key it contains");
            }
            return new Csr(der, subject, keyInfo.encoded(), key, algorithm);
        } catch (GeneralSecurityException e) {
            throw new IOException("Not a usable certificate request: " + e.getMessage(), e);
        } catch (IOException e) {
            throw new IOException("Not a usable certificate request: " + e.getMessage(), e);
        }
    }

    String subjectName() {
        return Certificates.name(new X500Principal(subject));
    }

    String pin() {
        return Certificates.pin(publicKeyInfo);
    }

    String keyDescription() {
        return Certificates.keyDescription(publicKey);
    }

    private static String keyAlgorithm(String oid) throws IOException {
        if (oid.equals("1.2.840.113549.1.1.1")) {
            return "RSA";
        }
        if (oid.equals("1.2.840.10045.2.1")) {
            return "EC";
        }
        throw new IOException("Unsupported key type " + oid);
    }

    private static String signatureName(String oid) throws IOException {
        if (oid.equals("1.2.840.113549.1.1.4")) {
            return "MD5withRSA";
        }
        if (oid.equals("1.2.840.113549.1.1.5")) {
            return "SHA1withRSA";
        }
        if (oid.equals("1.2.840.113549.1.1.11")) {
            return "SHA256withRSA";
        }
        if (oid.equals("1.2.840.113549.1.1.12")) {
            return "SHA384withRSA";
        }
        if (oid.equals("1.2.840.113549.1.1.13")) {
            return "SHA512withRSA";
        }
        if (oid.equals("1.2.840.10045.4.3.2")) {
            return "SHA256withECDSA";
        }
        if (oid.equals("1.2.840.10045.4.3.3")) {
            return "SHA384withECDSA";
        }
        throw new IOException("Unsupported signature algorithm " + oid);
    }
}
