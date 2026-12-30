// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import java.io.ByteArrayInputStream;
import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.SignatureException;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.security.auth.x500.X500Principal;

/**
 * Verifies a PKCS#7 signature block of a signed JAR. The block holds a detached signature of the
 * signature file and the certificates of the signer.
 */
final class SignatureBlock {
    private static final int SEQUENCE = 0x30;
    private static final int SET = 0x31;
    private static final int INTEGER = 0x02;
    private static final int OCTET_STRING = 0x04;
    private static final int OBJECT_IDENTIFIER = 0x06;
    private static final int CONTEXT_0 = 0xA0;
    private static final int CONTEXT_1 = 0xA1;
    private static final int KEY_CERT_SIGN = 5;
    private static final String SIGNED_DATA = "1.2.840.113549.1.7.2";
    private static final String DATA = "1.2.840.113549.1.7.1";
    private static final String CONTENT_TYPE = "1.2.840.113549.1.9.3";
    private static final String MESSAGE_DIGEST = "1.2.840.113549.1.9.4";
    private static final Map<String, String> DIGESTS = new HashMap<>();

    static {
        DIGESTS.put("1.3.14.3.2.26", "SHA-1");
        DIGESTS.put("2.16.840.1.101.3.4.2.4", "SHA-224");
        DIGESTS.put("2.16.840.1.101.3.4.2.1", "SHA-256");
        DIGESTS.put("2.16.840.1.101.3.4.2.2", "SHA-384");
        DIGESTS.put("2.16.840.1.101.3.4.2.3", "SHA-512");
    }

    private SignatureBlock() {}

    /**
     * Verifies a signature block against the content that it signs. The block must hold exactly one
     * signer.
     *
     * @param block the DER encoding of the PKCS#7 signed data
     * @param content the signed content, that is the bytes of the signature file
     * @return the certificate chain of the signer, signer certificate first
     * @throws GeneralSecurityException if the block is malformed, uses an unknown algorithm, or
     *     does not hold a valid signature of the content
     */
    static List<X509Certificate> verify(byte[] block, byte[] content)
            throws GeneralSecurityException {
        Element contentInfo = Element.read(block, 0, block.length);
        if (contentInfo.end() != block.length) {
            throw new SignatureException("Data after the signature block");
        }

        List<Element> contentInfoFields = contentInfo.children(SEQUENCE);
        expectSize(contentInfoFields, 2);
        if (!SIGNED_DATA.equals(contentInfoFields.get(0).oid())) {
            throw new SignatureException("Signature block is not signed data");
        }
        List<Element> wrapper = contentInfoFields.get(1).children(CONTEXT_0);
        expectSize(wrapper, 1);

        List<Element> signedData = wrapper.get(0).children(SEQUENCE);
        if (signedData.size() < 4) {
            throw new SignatureException("Signed data is too short");
        }
        signedData.get(0).expect(INTEGER);
        signedData.get(1).expect(SET);
        List<Element> encapsulated = signedData.get(2).children(SEQUENCE);
        if (encapsulated.size() != 1 || !DATA.equals(encapsulated.get(0).oid())) {
            throw new SignatureException("Signature block is not detached");
        }

        List<X509Certificate> certificates = new ArrayList<>();
        int index = 3;
        if (signedData.get(index).tag == CONTEXT_0) {
            certificates = readCertificates(signedData.get(index));
            index++;
        }
        if (index < signedData.size() && signedData.get(index).tag == CONTEXT_1) {
            index++;
        }
        if (index != signedData.size() - 1) {
            throw new SignatureException("Signed data has unknown fields");
        }

        List<Element> signerInfos = signedData.get(index).children(SET);
        expectSize(signerInfos, 1);

        return verifySigner(signerInfos.get(0), certificates, content);
    }

    private static List<X509Certificate> verifySigner(
            Element signerInfo, List<X509Certificate> certificates, byte[] content)
            throws GeneralSecurityException {
        List<Element> fields = signerInfo.children(SEQUENCE);
        if (fields.size() < 5) {
            throw new SignatureException("Signer info is too short");
        }
        fields.get(0).expect(INTEGER);

        List<Element> issuerAndSerial = fields.get(1).children(SEQUENCE);
        expectSize(issuerAndSerial, 2);
        X509Certificate signer = findSigner(issuerAndSerial, certificates);

        String digestAlgorithm = digestAlgorithm(fields.get(2));

        int index = 3;
        Element attributes = null;
        if (fields.get(index).tag == CONTEXT_0) {
            attributes = fields.get(index);
            index++;
        }
        if (fields.size() < index + 2) {
            throw new SignatureException("Signer info is too short");
        }
        fields.get(index).expect(SEQUENCE);
        Element signatureValue = fields.get(index + 1);
        signatureValue.expect(OCTET_STRING);

        byte[] signed = content;
        if (attributes != null) {
            checkAttributes(attributes, digestAlgorithm, content);
            signed = attributes.encoded();
            signed[0] = (byte) SET;
        }

        PublicKey key = signer.getPublicKey();
        String algorithm = signatureAlgorithm(digestAlgorithm, key);
        Signature signature = Signature.getInstance(algorithm);
        signature.initVerify(key);
        signature.update(signed);
        byte[] value = signatureValue.content();
        if (!signature.verify(value)) {
            throw new SignatureException("Signature does not match");
        }

        return chain(signer, certificates);
    }

    private static void checkAttributes(Element attributes, String digestAlgorithm, byte[] content)
            throws GeneralSecurityException {
        byte[] messageDigest = null;

        for (Element attribute : attributes.children(CONTEXT_0)) {
            List<Element> fields = attribute.children(SEQUENCE);
            expectSize(fields, 2);
            String type = fields.get(0).oid();
            List<Element> values = fields.get(1).children(SET);

            if (MESSAGE_DIGEST.equals(type)) {
                expectSize(values, 1);
                values.get(0).expect(OCTET_STRING);
                messageDigest = values.get(0).content();
            } else if (CONTENT_TYPE.equals(type)) {
                expectSize(values, 1);
                if (!DATA.equals(values.get(0).oid())) {
                    throw new SignatureException("Signed content type is not data");
                }
            }
        }

        if (messageDigest == null) {
            throw new SignatureException("Signed attributes have no message digest");
        }

        byte[] actual = MessageDigest.getInstance(digestAlgorithm).digest(content);
        if (!MessageDigest.isEqual(messageDigest, actual)) {
            throw new SignatureException("Message digest does not match");
        }
    }

    private static List<X509Certificate> readCertificates(Element set)
            throws GeneralSecurityException {
        CertificateFactory factory = CertificateFactory.getInstance("X.509");
        List<X509Certificate> result = new ArrayList<>();

        for (Element element : set.children(CONTEXT_0)) {
            element.expect(SEQUENCE);
            byte[] encoded = element.encoded();
            Certificate certificate =
                    factory.generateCertificate(new ByteArrayInputStream(encoded));
            if (!(certificate instanceof X509Certificate)) {
                throw new SignatureException("Certificate is not X.509");
            }
            result.add((X509Certificate) certificate);
        }

        return result;
    }

    private static X509Certificate findSigner(
            List<Element> issuerAndSerial, List<X509Certificate> certificates)
            throws SignatureException {
        Element issuerElement = issuerAndSerial.get(0);
        issuerElement.expect(SEQUENCE);
        Element serialElement = issuerAndSerial.get(1);
        serialElement.expect(INTEGER);

        X500Principal issuer;
        try {
            issuer = new X500Principal(issuerElement.encoded());
        } catch (IllegalArgumentException e) {
            throw new SignatureException("Malformed issuer name", e);
        }
        byte[] serialContent = serialElement.content();
        if (serialContent.length == 0) {
            throw new SignatureException("Malformed serial number");
        }
        BigInteger serial = new BigInteger(serialContent);

        for (X509Certificate certificate : certificates) {
            if (issuer.equals(certificate.getIssuerX500Principal())
                    && serial.equals(certificate.getSerialNumber())) {
                checkKeyUsage(certificate);

                return certificate;
            }
        }

        throw new SignatureException("Signature block has no signer certificate");
    }

    private static void checkKeyUsage(X509Certificate certificate) throws SignatureException {
        boolean[] keyUsage = certificate.getKeyUsage();
        if (keyUsage != null && !keyUsage[0] && !(keyUsage.length > 1 && keyUsage[1])) {
            throw new SignatureException("Signer key is not for digital signatures");
        }
    }

    /**
     * Returns the signer certificate, then each issuer certificate that the block holds. An issuer
     * certificate is in the chain only if it is a CA certificate and its key signs the certificate
     * before it.
     */
    private static List<X509Certificate> chain(
            X509Certificate signer, List<X509Certificate> certificates) {
        List<X509Certificate> chain = new ArrayList<>();
        chain.add(signer);

        X509Certificate current = signer;
        while (!current.getIssuerX500Principal().equals(current.getSubjectX500Principal())) {
            X509Certificate issuer = null;
            for (X509Certificate candidate : certificates) {
                if (!chain.contains(candidate)
                        && candidate
                                .getSubjectX500Principal()
                                .equals(current.getIssuerX500Principal())
                        && isCa(candidate, chain.size() - 1)
                        && signs(candidate, current)) {
                    issuer = candidate;
                    break;
                }
            }
            if (issuer == null) {
                break;
            }
            chain.add(issuer);
            current = issuer;
        }

        return Collections.unmodifiableList(chain);
    }

    /**
     * Returns whether a certificate can issue other certificates. The basic constraints must
     * identify a CA and permit the number of CA certificates below it. If the certificate has a key
     * usage, the key usage must include certificate signing.
     *
     * @param certificate the issuer certificate
     * @param casBelow the number of CA certificates between the issuer and the signer
     */
    private static boolean isCa(X509Certificate certificate, int casBelow) {
        boolean[] keyUsage = certificate.getKeyUsage();
        if (keyUsage != null && !keyUsage[KEY_CERT_SIGN]) {
            return false;
        }

        return certificate.getBasicConstraints() >= casBelow;
    }

    /** Returns whether the key of {@code issuer} gives a valid signature of {@code subject}. */
    private static boolean signs(X509Certificate issuer, X509Certificate subject) {
        PublicKey key = issuer.getPublicKey();
        try {
            subject.verify(key);

            return true;
        } catch (GeneralSecurityException e) {
            return false;
        }
    }

    private static String digestAlgorithm(Element algorithmIdentifier) throws SignatureException {
        List<Element> fields = algorithmIdentifier.children(SEQUENCE);
        if (fields.isEmpty()) {
            throw new SignatureException("Empty algorithm identifier");
        }

        String oid = fields.get(0).oid();
        String name = DIGESTS.get(oid);
        if (name == null) {
            throw new SignatureException("Unknown digest algorithm " + oid);
        }

        return name;
    }

    private static String signatureAlgorithm(String digestAlgorithm, PublicKey key)
            throws SignatureException {
        String digest = digestAlgorithm.replace("-", "");
        String keyAlgorithm = key.getAlgorithm();

        if ("RSA".equals(keyAlgorithm) || "DSA".equals(keyAlgorithm)) {
            return digest + "with" + keyAlgorithm;
        }

        throw new SignatureException("Unknown key algorithm " + keyAlgorithm);
    }

    private static void expectSize(List<Element> elements, int size) throws SignatureException {
        if (elements.size() != size) {
            throw new SignatureException("Expected " + size + " fields, found " + elements.size());
        }
    }

    /** One DER element: a tag, a definite length and the content. */
    private static final class Element {
        private final byte[] data;
        private final int tag;
        private final int offset;
        private final int contentOffset;
        private final int contentLength;

        private Element(byte[] data, int tag, int offset, int contentOffset, int contentLength) {
            this.data = data;
            this.tag = tag;
            this.offset = offset;
            this.contentOffset = contentOffset;
            this.contentLength = contentLength;
        }

        /** Reads the element that starts at {@code offset} and ends at or before {@code limit}. */
        static Element read(byte[] data, int offset, int limit) throws SignatureException {
            if (limit - offset < 2) {
                throw new SignatureException("Truncated DER element");
            }

            int tag = data[offset] & 0xFF;
            if ((tag & 0x1F) == 0x1F) {
                throw new SignatureException("Unsupported DER tag");
            }

            int position = offset + 1;
            int first = data[position++] & 0xFF;
            long length = first;
            if (first >= 0x80) {
                int count = first & 0x7F;
                if (count == 0 || count > 4) {
                    throw new SignatureException("Unsupported DER length");
                }
                length = 0;
                for (int i = 0; i < count; i++) {
                    if (position >= limit) {
                        throw new SignatureException("Truncated DER length");
                    }
                    length = (length << 8) | (data[position++] & 0xFF);
                }
            }
            if (length > limit - position) {
                throw new SignatureException("DER length is past the end");
            }

            return new Element(data, tag, offset, position, (int) length);
        }

        int end() {
            return contentOffset + contentLength;
        }

        void expect(int expectedTag) throws SignatureException {
            if (tag != expectedTag) {
                throw new SignatureException("Unexpected DER tag " + tag);
            }
        }

        /** Returns the elements in the content of this element, after a check of its tag. */
        List<Element> children(int expectedTag) throws SignatureException {
            expect(expectedTag);

            List<Element> result = new ArrayList<>();
            int position = contentOffset;
            while (position < end()) {
                Element child = read(data, position, end());
                result.add(child);
                position = child.end();
            }

            return result;
        }

        byte[] encoded() {
            return Arrays.copyOfRange(data, offset, end());
        }

        byte[] content() {
            return Arrays.copyOfRange(data, contentOffset, end());
        }

        String oid() throws SignatureException {
            expect(OBJECT_IDENTIFIER);
            if (contentLength == 0) {
                throw new SignatureException("Empty object identifier");
            }

            StringBuilder result = new StringBuilder();
            long value = 0;
            boolean first = true;
            for (int i = contentOffset; i < end(); i++) {
                int b = data[i] & 0xFF;
                if (value > (Long.MAX_VALUE >> 7)) {
                    throw new SignatureException("Object identifier is too large");
                }
                value = (value << 7) | (b & 0x7F);
                if ((b & 0x80) != 0) {
                    continue;
                }

                if (first) {
                    long top = Math.min(value / 40, 2);
                    result.append(top).append('.').append(value - top * 40);
                    first = false;
                } else {
                    result.append('.').append(value);
                }
                value = 0;
            }
            if ((data[end() - 1] & 0x80) != 0) {
                throw new SignatureException("Truncated object identifier");
            }

            return result.toString();
        }
    }
}
