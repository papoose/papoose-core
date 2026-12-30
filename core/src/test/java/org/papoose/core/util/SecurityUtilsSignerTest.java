// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.papoose.core.DefaultTrustManager;
import org.papoose.core.spi.TrustManager;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.CodeSigner;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import javax.security.auth.x500.X500Principal;

/** Tests that the signer certificates of an archive follow the signed JAR rules of OSGi. */
public class SecurityUtilsSignerTest {
    private static final String DATA = "com/acme/shared/data.txt";
    private static final X500Principal SIGNER_ONE = new X500Principal("CN=Signer One,O=ACME,C=US");
    private static final X500Principal SIGNER_TWO = new X500Principal("CN=Signer Two,O=ACME,C=US");
    private static final X500Principal SIGNER_THREE =
            new X500Principal("CN=Signer Three,O=ACME,C=US");
    private static final X500Principal CHAIN_ROOT = new X500Principal("CN=Root,O=ACME,C=US");
    private static final TrustManager TRUST_ALL = new DefaultTrustManager();

    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void signatureResourcesAfterOtherResourceAreNotAccepted() throws Exception {
        byte[] signed = SignedJars.resource("signed-rsa.jar");
        byte[] moved = SignedJars.moveToEnd(signed, "META-INF/ONE.SF", "META-INF/ONE.RSA");

        assertNotNull(certificates(signed));
        assertNull(certificates(moved));
        assertEquals(1, jdkSigners(moved, DATA).length);
    }

    @Test
    public void fullySignedJarGivesSignerCertificates() throws Exception {
        byte[] signed = SignedJars.resource("signed-rsa.jar");

        Certificate[] fromFile = certificates(signed);
        Certificate[] fromBytes = SecurityUtils.getCertificates(signed, TRUST_ALL);

        assertEquals(1, fromFile.length);
        assertEquals(SIGNER_ONE, ((X509Certificate) fromFile[0]).getSubjectX500Principal());
        assertArrayEquals(fromFile, fromBytes);
    }

    @Test
    public void resourceWithoutSignatureGivesNoCertificates() throws Exception {
        byte[] signed = SignedJars.resource("signed-rsa.jar");
        byte[] extra = SignedJars.add(signed, "extra.txt", bytes("extra"));

        assertNotNull(certificates(signed));
        assertNull(certificates(extra));
    }

    @Test
    public void nameSectionsOfSignatureFileDoNotReplaceManifestDigest() throws Exception {
        byte[] signed = SignedJars.resource("signed-rsa.jar");
        byte[] changed =
                SignedJars.appendToManifest(
                        signed, "Name: META-INF/other.txt\r\nX-Other: other\r\n\r\n");

        assertNotNull(certificates(signed));
        assertNull(certificates(changed));
        assertEquals(1, jdkSigners(changed, DATA).length);
    }

    @Test
    public void changedSignedMetaInfEntryGivesNoCertificates() throws Exception {
        byte[] signed = SignedJars.resource("signed-rsa.jar");
        byte[] changed = SignedJars.replace(signed, "META-INF/info.txt", bytes("changed"));

        assertNotNull(certificates(signed));
        assertNull(certificates(changed));
    }

    @Test
    public void unsignedEntryInMetaInfSubDirectoryGivesNoCertificates() throws Exception {
        byte[] signed = SignedJars.resource("signed-rsa.jar");
        byte[] extra = SignedJars.add(signed, "META-INF/sub/extra.txt", bytes("extra"));

        assertNotNull(certificates(signed));
        assertNull(certificates(extra));
    }

    @Test
    public void unsignedEntryInMetaInfKeepsCertificates() throws Exception {
        byte[] signed = SignedJars.resource("signed-rsa.jar");
        byte[] extra = SignedJars.add(signed, "META-INF/extra.txt", bytes("extra"));

        assertNotNull(certificates(extra));
    }

    @Test
    public void unsignedSecondManifestKeepsCertificates() throws Exception {
        byte[] signed = SignedJars.resource("signed-rsa.jar");
        byte[] second = SignedJars.add(signed, "meta-inf/manifest.mf", bytes("second"));

        assertNotNull(certificates(second));
        assertNotNull(SecurityUtils.getCertificates(second, TRUST_ALL));
    }

    @Test
    public void changedSignedSecondManifestGivesNoCertificates() throws Exception {
        byte[] signed = SignedJars.resource("signed-second-manifest.jar");
        byte[] changed = SignedJars.replace(signed, "meta-inf/manifest.mf", bytes("changed"));

        assertNotNull(certificates(signed));
        assertNotNull(SecurityUtils.getCertificates(signed, TRUST_ALL));
        assertNull(certificates(changed));
        assertNull(SecurityUtils.getCertificates(changed, TRUST_ALL));
    }

    @Test
    public void oneInvalidSignatureGivesNoCertificates() throws Exception {
        byte[] signed = SignedJars.resource("signed-two.jar");
        byte[] otherBlock = SignedJars.entry(signed, "META-INF/ONE.RSA");
        byte[] broken = SignedJars.replace(signed, "META-INF/TWO.DSA", otherBlock);

        assertEquals(2, certificates(signed).length);
        assertNull(certificates(broken));
        CodeSigner[] jdkSigners = jdkSigners(broken, DATA);
        assertEquals(1, jdkSigners.length);
        X509Certificate jdkSigner =
                (X509Certificate) jdkSigners[0].getSignerCertPath().getCertificates().get(0);
        assertEquals(SIGNER_ONE, jdkSigner.getSubjectX500Principal());
    }

    @Test
    public void wrongManifestDigestInSignatureFileGivesNoCertificates() throws Exception {
        byte[] signed = SignedJars.resource("signed-two.jar");
        String signatureFile =
                new String(SignedJars.entry(signed, "META-INF/ONE.SF"), StandardCharsets.UTF_8);
        String key = "SHA-256-Digest-Manifest: ";
        int start = signatureFile.indexOf(key) + key.length();
        char first = signatureFile.charAt(start);
        String changed =
                signatureFile.substring(0, start)
                        + (first == 'A' ? 'B' : 'A')
                        + signatureFile.substring(start + 1);
        byte[] broken =
                SignedJars.replace(
                        signed, "META-INF/ONE.SF", changed.getBytes(StandardCharsets.UTF_8));

        assertNull(certificates(broken));
    }

    @Test
    public void entryThatOnlyCentralDirectoryListsGivesNoCertificates() throws Exception {
        byte[] signed = SignedJars.resource("signed-rsa.jar");
        byte[] extra = SignedJars.add(signed, "evil/Payload.class", bytes("payload"));
        byte[] hidden =
                SignedJars.renameInLocalHeader(extra, "evil/Payload.class", "META-INF/abcdefghi");

        assertNotNull(certificates(signed));
        assertNull(certificates(hidden));
    }

    @Test
    public void signedJarWithOnlyMetaInfResourcesGivesSignerCertificates() throws Exception {
        byte[] signed = SignedJars.resource("signed-meta-only.jar");

        Certificate[] fromFile = certificates(signed);
        Certificate[] fromBytes = SecurityUtils.getCertificates(signed, TRUST_ALL);

        assertNotNull(fromFile);
        assertEquals(SIGNER_THREE, ((X509Certificate) fromFile[0]).getSubjectX500Principal());
        assertArrayEquals(fromFile, fromBytes);
    }

    @Test
    public void signatureFileWithoutNameSectionsGivesSignerCertificates() throws Exception {
        byte[] signed = SignedJars.resource("signed-no-sections.jar");

        Certificate[] fromFile = certificates(signed);
        Certificate[] fromBytes = SecurityUtils.getCertificates(signed, TRUST_ALL);

        assertNotNull(fromFile);
        assertEquals(SIGNER_THREE, ((X509Certificate) fromFile[0]).getSubjectX500Principal());
        assertArrayEquals(fromFile, fromBytes);
    }

    @Test
    public void changedResourceOfSignatureFileWithoutNameSectionsGivesNoCertificates()
            throws Exception {
        byte[] signed = SignedJars.resource("signed-no-sections.jar");
        byte[] changed = SignedJars.replace(signed, DATA, bytes("changed"));

        assertNull(certificates(changed));
        assertNull(SecurityUtils.getCertificates(changed, TRUST_ALL));
    }

    @Test
    public void rsaSignedJarGivesSignerCertificates() throws Exception {
        byte[] signed = SignedJars.resource("signed-rsa.jar");

        Certificate[] certificates = certificates(signed);

        assertEquals(1, certificates.length);
        X509Certificate certificate = (X509Certificate) certificates[0];
        assertEquals(SIGNER_ONE, certificate.getSubjectX500Principal());
        assertEquals("RSA", certificate.getPublicKey().getAlgorithm());
    }

    @Test
    public void dsaSignedJarGivesSignerCertificates() throws Exception {
        byte[] signed = SignedJars.resource("signed-dsa.jar");

        Certificate[] certificates = certificates(signed);

        assertEquals(1, certificates.length);
        X509Certificate certificate = (X509Certificate) certificates[0];
        assertEquals(SIGNER_TWO, certificate.getSubjectX500Principal());
        assertEquals("DSA", certificate.getPublicKey().getAlgorithm());
    }

    @Test
    public void chainThatRootSignsIsTrusted() throws Exception {
        byte[] signed = SignedJars.resource("signed-chain.jar");
        TrustManager trustRoot = trustOnly(SignedJars.resource("chain-root.cer"));

        Certificate[] certificates = certificates(signed, trustRoot);

        assertNotNull(certificates);
        assertEquals(2, certificates.length);
        assertEquals(CHAIN_ROOT, ((X509Certificate) certificates[1]).getSubjectX500Principal());
    }

    @Test
    public void issuerCertificateThatDidNotSignSignerIsNotInChain() throws Exception {
        byte[] forged = SignedJars.resource("signed-forged-chain.jar");
        TrustManager trustRoot = trustOnly(SignedJars.resource("chain-root.cer"));

        List<List<X509Certificate>> chains = SecurityUtils.getSignerChains(forged);

        assertEquals(1, chains.size());
        assertEquals(1, chains.get(0).size());
        assertNull(certificates(forged, trustRoot));
        assertNull(SecurityUtils.getCertificates(forged, trustRoot));
    }

    @Test
    public void issuerCertificateThatIsNotCaIsNotInChain() throws Exception {
        byte[] forged = SignedJars.resource("signed-non-ca-chain.jar");
        TrustManager trustRoot = trustOnly(SignedJars.resource("non-ca-chain-root.cer"));

        List<List<X509Certificate>> chains = SecurityUtils.getSignerChains(forged);

        assertEquals(1, chains.size());
        assertEquals(1, chains.get(0).size());
        assertNull(certificates(forged, trustRoot));
        assertNull(SecurityUtils.getCertificates(forged, trustRoot));
    }

    private Certificate[] certificates(byte[] jar) throws IOException {
        return certificates(jar, TRUST_ALL);
    }

    private Certificate[] certificates(byte[] jar, TrustManager trustManager) throws IOException {
        File file = SignedJars.write(folder.getRoot(), jar);
        try (JarFile jarFile = new JarFile(file)) {
            return SecurityUtils.getCertificates(jarFile, trustManager);
        }
    }

    private static TrustManager trustOnly(byte[] encoded) throws CertificateException {
        CertificateFactory factory = CertificateFactory.getInstance("X.509");
        Certificate root = factory.generateCertificate(new ByteArrayInputStream(encoded));

        return new TrustManager() {
            @Override
            public boolean trusted(Certificate certificate) {
                return root.equals(certificate);
            }

            @Override
            public boolean revoked(Certificate certificate) {
                return false;
            }
        };
    }

    private CodeSigner[] jdkSigners(byte[] jar, String name) throws IOException {
        File file = SignedJars.write(folder.getRoot(), jar);
        try (JarFile jarFile = new JarFile(file)) {
            JarEntry entry = jarFile.getJarEntry(name);
            try (InputStream in = jarFile.getInputStream(entry)) {
                byte[] buffer = new byte[4096];
                while (in.read(buffer) != -1) {
                    // The verifier checks the entry only after a read to the end.
                }
            }

            return entry.getCodeSigners();
        }
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
