// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.jar.Attributes;
import java.util.jar.Manifest;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/** Finds the signers of an archive with the signed JAR rules of OSGi. */
final class SignedJarVerifier {
    private static final Logger LOGGER = Logger.getLogger(SignedJarVerifier.class.getName());
    private static final String META_INF = "META-INF/";
    private static final String MANIFEST_NAME = "META-INF/MANIFEST.MF";
    private static final String DIGEST_SUFFIX = "-DIGEST";
    private static final String DIGEST_MANIFEST_SUFFIX = "-DIGEST-MANIFEST";

    private SignedJarVerifier() {}

    /**
     * Returns the signer chains of an archive file. The entries are the entries of the central
     * directory. The local headers in stream order must give the same entries.
     *
     * @param archive the archive file
     * @param digests receives each entry, with the content that this method verifies. If the
     *     archive is unsigned, the entries in {@code digests} are incomplete.
     * @return the signer chains, or an empty list if the archive is unsigned
     */
    static List<List<X509Certificate>> getSignerChains(File archive, JarDigests digests) {
        try {
            List<String> streamNames;
            try (InputStream in = new FileInputStream(archive)) {
                streamNames = new ArrayList<>(readStream(in, false).keySet());
            }

            try (ZipFile zip = new ZipFile(archive)) {
                Map<String, ZipEntry> entries = new LinkedHashMap<>();
                Enumeration<? extends ZipEntry> enumeration = zip.entries();
                while (enumeration.hasMoreElements()) {
                    ZipEntry entry = enumeration.nextElement();
                    if (!entry.isDirectory() && entries.put(entry.getName(), entry) != null) {
                        return unsigned("Duplicate entry " + entry.getName());
                    }
                }

                Set<String> streamSet = new HashSet<>(streamNames);
                if (!streamSet.equals(entries.keySet())) {
                    return unsigned("Local headers and central directory differ");
                }

                List<String> names = new ArrayList<>(entries.keySet());

                Set<String> unread = new HashSet<>(names);
                EntryReader reader =
                        name -> {
                            byte[] content = readEntry(zip, entries.get(name));
                            digests.add(name, content);
                            unread.remove(name);

                            return content;
                        };

                List<List<X509Certificate>> chains = verify(streamNames, names, reader);

                if (!chains.isEmpty()) {
                    digests.setManifestName(streamNames.get(0));
                    for (String name : new ArrayList<>(unread)) {
                        reader.read(name);
                    }
                }

                return chains;
            }
        } catch (IOException | GeneralSecurityException e) {
            LOGGER.log(Level.FINE, "Archive is treated as unsigned", e);

            return Collections.emptyList();
        }
    }

    /**
     * Returns the signer chains of an archive that a byte array holds. The entries are the local
     * headers in stream order.
     *
     * @param archive the content of the archive
     * @return the signer chains, or an empty list if the archive is unsigned
     */
    static List<List<X509Certificate>> getSignerChains(byte[] archive) {
        try {
            Map<String, byte[]> entries = readStream(new ByteArrayInputStream(archive), true);
            List<String> names = new ArrayList<>(entries.keySet());

            return verify(names, names, entries::get);
        } catch (IOException | GeneralSecurityException e) {
            LOGGER.log(Level.FINE, "Archive is treated as unsigned", e);

            return Collections.emptyList();
        }
    }

    /**
     * Reads the entries of an archive in stream order. Directories are not in the result.
     *
     * @param in the stream of the archive
     * @param content {@code true} to keep the content of each entry, {@code false} to keep only the
     *     names
     * @return the entry names in stream order, each with its content or {@code null}
     * @throws IOException if the archive cannot be read or has a duplicate entry
     */
    private static Map<String, byte[]> readStream(InputStream in, boolean content)
            throws IOException {
        Map<String, byte[]> result = new LinkedHashMap<>();

        try (ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }

                String name = entry.getName();
                if (result.containsKey(name)) {
                    throw new IOException("Duplicate entry " + name);
                }
                result.put(name, content ? Util.readAll(zip) : null);
            }
        }

        return result;
    }

    /**
     * Verifies the signatures of an archive. The first entry in stream order is the manifest.
     *
     * @param streamOrder the entry names in stream order
     * @param names the entry names that the store serves
     * @param reader reads the content of an entry of {@code names}
     * @return the signer chains, or an empty list if the archive is unsigned
     */
    private static List<List<X509Certificate>> verify(
            List<String> streamOrder, List<String> names, EntryReader reader)
            throws IOException, GeneralSecurityException {
        if (!signatureResourcesFirst(streamOrder)) {
            return unsigned("Signature resources are not at the start of the archive");
        }

        Map<String, String> signatureFiles = new TreeMap<>();
        Map<String, String> signatureBlocks = new HashMap<>();
        for (String name : names) {
            String upperCaseName = name.toUpperCase(Locale.ENGLISH);
            if (!isSignatureResource(upperCaseName)) {
                continue;
            }

            String baseName = upperCaseName.substring(0, upperCaseName.lastIndexOf('.'));
            Map<String, String> target =
                    upperCaseName.endsWith(".SF") ? signatureFiles : signatureBlocks;
            if (target.put(baseName, name) != null) {
                return unsigned("Two signature resources for " + baseName);
            }
        }
        if (signatureFiles.isEmpty()) {
            return Collections.emptyList();
        }

        String manifestName = streamOrder.get(0);
        byte[] manifestBytes = reader.read(manifestName);

        List<List<X509Certificate>> chains = new ArrayList<>();
        for (Map.Entry<String, String> signatureFile : signatureFiles.entrySet()) {
            String blockName = signatureBlocks.get(signatureFile.getKey());
            if (blockName == null) {
                return unsigned("No signature block for " + signatureFile.getValue());
            }

            byte[] signatureFileBytes = reader.read(signatureFile.getValue());
            if (!manifestDigestsMatch(signatureFileBytes, manifestBytes)) {
                return unsigned("Manifest digest does not match in " + signatureFile.getValue());
            }

            byte[] blockBytes = reader.read(blockName);
            List<X509Certificate> chain = SignatureBlock.verify(blockBytes, signatureFileBytes);

            String keyAlgorithm = chain.get(0).getPublicKey().getAlgorithm();
            String extension = blockName.substring(blockName.lastIndexOf('.') + 1);
            if (!keyAlgorithm.equalsIgnoreCase(extension)) {
                return unsigned("Key algorithm does not agree with " + blockName);
            }

            chains.add(chain);
        }

        Manifest manifest = new Manifest(new ByteArrayInputStream(manifestBytes));
        for (String name : names) {
            String upperCaseName = name.toUpperCase(Locale.ENGLISH);
            if (name.equals(manifestName) || isSignatureResource(upperCaseName)) {
                continue;
            }

            Attributes attributes = manifest.getAttributes(name);
            Map<String, byte[]> digests = digests(attributes);
            if (digests.isEmpty()) {
                if (isDirectlyInMetaInf(upperCaseName)) {
                    continue;
                }
                return unsigned("Resource is not signed " + name);
            }

            byte[] content = reader.read(name);
            if (!digestsMatch(digests, content)) {
                return unsigned("Digest does not match for " + name);
            }
        }

        return chains;
    }

    private static boolean signatureResourcesFirst(List<String> streamOrder) {
        if (streamOrder.isEmpty()) {
            return false;
        }

        String first = streamOrder.get(0).toUpperCase(Locale.ENGLISH);
        if (!MANIFEST_NAME.equals(first)) {
            return false;
        }

        boolean otherResourceFound = false;
        for (String name : streamOrder.subList(1, streamOrder.size())) {
            String upperCaseName = name.toUpperCase(Locale.ENGLISH);
            if (!isSignatureResource(upperCaseName)) {
                otherResourceFound = true;
            } else if (otherResourceFound) {
                return false;
            }
        }

        return true;
    }

    /**
     * Returns the digests of a manifest section, by algorithm.
     *
     * @param attributes the attributes of the section, or {@code null}
     * @return the expected digests, or an empty map if the section has no digest
     */
    private static Map<String, byte[]> digests(Attributes attributes) {
        Map<String, byte[]> result = new HashMap<>();
        if (attributes == null) {
            return result;
        }

        for (Map.Entry<Object, Object> attribute : attributes.entrySet()) {
            String key = attribute.getKey().toString();
            if (!key.toUpperCase(Locale.ENGLISH).endsWith(DIGEST_SUFFIX)) {
                continue;
            }

            String algorithm = key.substring(0, key.length() - DIGEST_SUFFIX.length());
            String value = attribute.getValue().toString();
            result.put(algorithm, decode(value));
        }

        return result;
    }

    private static boolean manifestDigestsMatch(byte[] signatureFile, byte[] manifest)
            throws IOException {
        Manifest signatureManifest = new Manifest(new ByteArrayInputStream(signatureFile));
        Map<String, byte[]> digests = new HashMap<>();

        for (Map.Entry<Object, Object> attribute :
                signatureManifest.getMainAttributes().entrySet()) {
            String key = attribute.getKey().toString();
            if (!key.toUpperCase(Locale.ENGLISH).endsWith(DIGEST_MANIFEST_SUFFIX)) {
                continue;
            }

            String algorithm = key.substring(0, key.length() - DIGEST_MANIFEST_SUFFIX.length());
            String value = attribute.getValue().toString();
            digests.put(algorithm, decode(value));
        }

        return !digests.isEmpty() && digestsMatch(digests, manifest);
    }

    /** Returns {@code true} if each digest is known and matches the content. */
    private static boolean digestsMatch(Map<String, byte[]> digests, byte[] content) {
        for (Map.Entry<String, byte[]> digest : digests.entrySet()) {
            byte[] expected = digest.getValue();
            if (expected == null) {
                return false;
            }

            MessageDigest messageDigest;
            try {
                messageDigest = MessageDigest.getInstance(digest.getKey());
            } catch (NoSuchAlgorithmException e) {
                LOGGER.log(Level.FINE, "Unknown digest algorithm " + digest.getKey(), e);

                return false;
            }

            byte[] actual = messageDigest.digest(content);
            if (!MessageDigest.isEqual(expected, actual)) {
                return false;
            }
        }

        return true;
    }

    /** Returns the decoded Base64 value, or {@code null} if the value is not valid Base64. */
    private static byte[] decode(String value) {
        try {
            return Base64.getDecoder().decode(value.trim());
        } catch (IllegalArgumentException e) {
            LOGGER.log(Level.FINE, "Digest is not Base64 " + value, e);

            return null;
        }
    }

    private static boolean isDirectlyInMetaInf(String upperCaseName) {
        return upperCaseName.startsWith(META_INF)
                && upperCaseName.indexOf('/', META_INF.length()) < 0;
    }

    private static boolean isSignatureResource(String upperCaseName) {
        return isDirectlyInMetaInf(upperCaseName)
                && (upperCaseName.endsWith(".SF")
                        || upperCaseName.endsWith(".RSA")
                        || upperCaseName.endsWith(".DSA"));
    }

    private static List<List<X509Certificate>> unsigned(String reason) {
        LOGGER.fine(() -> "Archive is treated as unsigned: " + reason);

        return Collections.emptyList();
    }

    private static byte[] readEntry(ZipFile zip, ZipEntry entry) throws IOException {
        try (InputStream in = zip.getInputStream(entry)) {
            return Util.readAll(in);
        }
    }

    /** Reads the content of an entry of the archive. */
    private interface EntryReader {
        byte[] read(String name) throws IOException;
    }
}
