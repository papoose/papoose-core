// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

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
import java.security.interfaces.DSAPublicKey;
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
        assertNull(SecurityUtils.getCertificates(hidden, TRUST_ALL));
    }

    @Test
    public void unsignedDirectoryWithContentGivesNoCertificates() throws Exception {
        byte[] signed = SignedJars.resource("signed-rsa.jar");
        byte[] extra = SignedJars.add(signed, "evil/Payload.class/", bytes("payload"));

        assertNull(certificates(extra));
        assertNull(SecurityUtils.getCertificates(extra, TRUST_ALL));
    }

    @Test
    public void wrongChecksumInCentralDirectoryGivesNoCertificates() throws Exception {
        byte[] damaged = SignedJars.resource("signed-rsa.jar");
        String text = new String(damaged, StandardCharsets.ISO_8859_1);
        int centralHeader = text.lastIndexOf(DATA) - 46;
        damaged[centralHeader + 16] ^= 1;

        assertNull(certificates(damaged));
        assertNull(SecurityUtils.getCertificates(damaged, TRUST_ALL));
    }

    @Test
    public void invalidDirectoryNameInCentralDirectoryGivesNoCertificates() throws Exception {
        byte[] signed = SignedJars.resource("signed-rsa.jar");
        byte[] damaged = SignedJars.add(signed, "empty/", new byte[0]);
        String text = new String(damaged, StandardCharsets.ISO_8859_1);
        damaged[text.lastIndexOf("empty/")] = 0;

        assertNull(certificates(damaged));
        assertNull(SecurityUtils.getCertificates(damaged, TRUST_ALL));
    }

    @Test
    public void directoryWithContentInCentralDirectoryGivesNoCertificates() throws Exception {
        byte[] signed = SignedJars.resource("signed-rsa.jar");
        byte[] directory = SignedJars.add(signed, "evil/", new byte[0]);
        byte[] second = SignedJars.add(directory, "evix/", new byte[0]);
        byte[] jar = SignedJars.add(second, "META-INF/extra.txt", bytes("extra"));
        String text = new String(jar, StandardCharsets.ISO_8859_1);
        int from = text.lastIndexOf("META-INF/extra.txt") - 46;
        int to = text.lastIndexOf("evil/") - 46;
        byte[] changed = jar.clone();
        System.arraycopy(jar, from + 16, changed, to + 16, 12);
        System.arraycopy(jar, from + 42, changed, to + 42, 4);

        assertNotNull(certificates(jar));
        assertNull(certificates(changed));
        assertNull(SecurityUtils.getCertificates(changed, TRUST_ALL));
        String changedText = new String(changed, StandardCharsets.ISO_8859_1);
        byte[] repeated =
                changedText.replace("evix/", "evil/").getBytes(StandardCharsets.ISO_8859_1);
        assertNull(certificates(repeated));
        assertNull(SecurityUtils.getCertificates(repeated, TRUST_ALL));
    }

    @Test
    public void emptySerialNumberInSignatureBlockGivesNoCertificates() throws Exception {
        byte[] signed = SignedJars.resource("signed-rsa.jar");
        X509Certificate signer = (X509Certificate) certificates(signed)[0];
        byte[] serial = signer.getSerialNumber().toByteArray();
        byte[] block = SignedJars.entry(signed, "META-INF/ONE.RSA");
        String blockText = new String(block, StandardCharsets.ISO_8859_1);
        int position = blockText.lastIndexOf(new String(serial, StandardCharsets.ISO_8859_1));

        byte[] emptied = removeContent(block, position, serial.length);
        byte[] changed = SignedJars.replace(signed, "META-INF/ONE.RSA", emptied);

        assertNull(certificates(changed));
        assertNull(SecurityUtils.getCertificates(changed, TRUST_ALL));
    }

    @Test
    public void zeroModulusInSignerKeyGivesNoCertificates() throws Exception {
        byte[] signed = SignedJars.resource("signed-dsa.jar");
        X509Certificate signer = (X509Certificate) certificates(signed)[0];
        byte[] modulus = ((DSAPublicKey) signer.getPublicKey()).getParams().getP().toByteArray();
        byte[] block = SignedJars.entry(signed, "META-INF/TWO.DSA");
        String blockText = new String(block, StandardCharsets.ISO_8859_1);
        int position = blockText.indexOf(new String(modulus, StandardCharsets.ISO_8859_1));

        // The modulus starts with a zero byte, and its header has a length of three bytes.
        int header = position - 4;
        byte[] oneByte = removeContent(block, position + 1, modulus.length - 1);
        byte[] zero = removeContent(oneByte, header, 2);
        zero[header] = 2;
        byte[] changed = SignedJars.replace(signed, "META-INF/TWO.DSA", zero);

        assertNull(certificates(changed));
        assertNull(SecurityUtils.getCertificates(changed, TRUST_ALL));
    }

    @Test
    public void invalidLocalHeaderNameGivesNoCertificates() throws Exception {
        byte[] damaged = SignedJars.resource("signed-rsa.jar");
        String text = new String(damaged, StandardCharsets.ISO_8859_1);
        damaged[text.indexOf(DATA)] = (byte) 0xFF;
        File file = SignedJars.write(folder.getRoot(), damaged);

        List<List<X509Certificate>> fromFile = SecurityUtils.getSignerChains(file);
        List<List<X509Certificate>> fromBytes = SecurityUtils.getSignerChains(damaged);

        assertTrue(fromFile.isEmpty());
        assertTrue(fromBytes.isEmpty());
    }

    @Test(expected = SecurityException.class)
    public void deniedReadOfArchiveIsNotUnsigned() {
        File denied =
                new File("denied.jar") {
                    private static final long serialVersionUID = 1L;

                    @Override
                    public String getPath() {
                        throw new SecurityException("The read is denied");
                    }
                };

        SecurityUtils.getSignerChains(denied);
    }

    @Test
    public void repeatedEmptyDirectoryKeepsCertificates() throws Exception {
        byte[] signed = SignedJars.resource("signed-rsa.jar");
        byte[] first = SignedJars.add(signed, "empty/one/", new byte[0]);
        byte[] second = SignedJars.add(first, "empty/two/", new byte[0]);
        String text = new String(second, StandardCharsets.ISO_8859_1);
        byte[] repeated =
                text.replace("empty/two/", "empty/one/").getBytes(StandardCharsets.ISO_8859_1);

        assertNotNull(certificates(repeated));
        assertNotNull(SecurityUtils.getCertificates(repeated, TRUST_ALL));
    }

    @Test
    public void onlyVerifiedEntriesAreRecorded() throws Exception {
        byte[] signed = SignedJars.resource("signed-rsa.jar");
        byte[] extra = SignedJars.add(signed, "META-INF/extra.txt", bytes("extra"));
        File file = SignedJars.write(folder.getRoot(), extra);
        JarDigests digests = new JarDigests();

        List<List<X509Certificate>> chains = SecurityUtils.getSignerChains(file, digests);

        assertEquals(1, chains.size());
        for (String name :
                new String[] {
                    "META-INF/MANIFEST.MF", "META-INF/ONE.SF", "META-INF/ONE.RSA", DATA
                }) {
            assertTrue(name, digests.matches(name, SignedJars.entry(signed, name)));
        }
        assertFalse(digests.matches("META-INF/extra.txt", bytes("extra")));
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

    /** Removes the content of a DER element, and corrects the lengths of the elements around it. */
    private static byte[] removeContent(byte[] der, int content, int count) {
        byte[] result = new byte[der.length - count];
        System.arraycopy(der, 0, result, 0, content);
        System.arraycopy(der, content + count, result, content, result.length - content);

        for (int element = 0; element < content; ) {
            int lengthBytes = der[element + 1] < 0 ? der[element + 1] & 0x7F : 0;
            int start = element + 2 + lengthBytes;
            int length = lengthBytes == 0 ? der[element + 1] : 0;
            for (int i = element + 2; i < start; i++) {
                length = length << 8 | der[i] & 0xFF;
            }

            if (start + length <= content) {
                element = start + length;
            } else {
                int newLength = length - count;
                result[start - 1] = (byte) newLength;
                if (lengthBytes > 1) {
                    result[start - 2] = (byte) (newLength >> 8);
                }
                boolean constructed = (der[element] & 0x20) != 0;
                element = constructed ? start : content;
            }
        }

        return result;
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
