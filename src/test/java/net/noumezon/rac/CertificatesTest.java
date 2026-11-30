package net.noumezon.rac;

import java.io.IOException;
import java.net.InetAddress;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import javax.security.auth.x500.X500Principal;

final class CertificatesTest {
    private CertificatesTest() {}

    static void testReadsAndChecksASigningRequest() throws Exception {
        KeyPair pair = TestPki.rsa(1024);
        byte[] der = TestPki.csr(pair, TestPki.name("192.0.2.10", "Vasistas", "FR"));
        Csr csr = Csr.parse(Certificates.toPem("NEW CERTIFICATE REQUEST", der).getBytes("US-ASCII"));
        Check.equal(Certificates.pin(pair.getPublic().getEncoded()), csr.pin());
        Check.equal("CN=192.0.2.10,O=Vasistas,C=FR", csr.subjectName());
        Check.equal("RSA 1024-bit", csr.keyDescription());
        Check.equal("SHA1withRSA", csr.signatureAlgorithm);
        Check.equal(csr.pin(), Csr.parse(der).pin());
    }

    static void testRejectsARequestSignedByAnotherKey() throws Exception {
        KeyPair pair = TestPki.rsa(1024);
        final byte[] forged = TestPki.csr(pair, TestPki.name("x", "y", "FR"), TestPki.rsa(1024));
        IOException e = Check.fails(IOException.class, new Check.Action() {
            @Override
            public void run() throws Exception {
                Csr.parse(forged);
            }
        });
        Check.isTrue(e.getMessage().contains("signature"), e.getMessage());
    }

    static void testIssuesAServerCertificateForTheRequestKey() throws Exception {
        KeyPair pair = TestPki.rsa(1024);
        Csr csr = Csr.parse(TestPki.csr(pair, TestPki.name("192.0.2.10", "Vasistas", "FR")));
        X509Certificate certificate = CertificateIssuer.issue(csr, Collections.<String>emptyList(),
                Collections.singletonList(InetAddress.getByName("192.0.2.10")), new SecureRandom());
        Check.equal(Arrays.toString(pair.getPublic().getEncoded()),
                Arrays.toString(certificate.getPublicKey().getEncoded()));
        Check.equal(new X500Principal(csr.subject), certificate.getSubjectX500Principal());
        Check.isTrue(!certificate.getIssuerX500Principal().equals(certificate.getSubjectX500Principal()),
                "issued by the one-off key");
        Check.equal("SHA256withRSA", certificate.getSigAlgName());
        Check.equal(-1, certificate.getBasicConstraints());
        Check.isTrue(certificate.getKeyUsage()[0] && certificate.getKeyUsage()[2], "signature and encipherment");
        Check.equal(Collections.singletonList("1.3.6.1.5.5.7.3.1"), certificate.getExtendedKeyUsage());
        Collection<List<?>> names = certificate.getSubjectAlternativeNames();
        Check.equal(Arrays.asList(7, "192.0.2.10"), names.iterator().next());
        Check.equal(CertificateIssuer.NOT_BEFORE, certificate.getNotBefore());
        Check.equal(CertificateIssuer.NOT_AFTER, certificate.getNotAfter());
        certificate.checkValidity();
    }

    static void testNamesAHostByItsDnsName() throws Exception {
        Csr csr = Csr.parse(TestPki.csr(TestPki.rsa(1024), TestPki.name("rac", "o", "FR")));
        X509Certificate certificate = CertificateIssuer.issue(csr, Collections.singletonList("rac.example"),
                Collections.<InetAddress>emptyList(), new SecureRandom());
        Check.equal(Arrays.asList(2, "rac.example"), certificate.getSubjectAlternativeNames().iterator().next());
    }

    static void testSelfSignedCertificatesVerify() throws Exception {
        KeyPair pair = TestPki.rsa(1024);
        X509Certificate certificate = TestPki.selfSigned(pair, "test");
        certificate.verify(pair.getPublic());
        Check.equal(new X500Principal("CN=test,O=Vasistas"), certificate.getSubjectX500Principal());
        Check.isTrue(!Certificates.isHpFactory(certificate), "not the factory certificate");
    }

    static void testPemRoundTrip() throws Exception {
        X509Certificate certificate = TestPki.selfSigned(TestPki.rsa(1024), "test");
        String pem = Certificates.toPem("CERTIFICATE", certificate.getEncoded());
        Check.isTrue(pem.startsWith("-----BEGIN CERTIFICATE-----\n") && pem.endsWith("-----END CERTIFICATE-----\n"),
                pem);
        byte[] der = Certificates.fromPem(("junk\n" + pem).getBytes("US-ASCII"), "CERTIFICATE");
        Check.equal(Certificates.fingerprint(certificate), Certificates.fingerprint(Certificates.parse(der)));
        Check.isTrue(Certificates.pin(certificate).matches("sha256/[A-Za-z0-9+/]{43}="), Certificates.pin(certificate));
    }
}
