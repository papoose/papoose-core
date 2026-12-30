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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.jar.Attributes;
import java.util.jar.Manifest;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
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
     * Returns the signer chains of an archive file.
     *
     * @param archive the archive file
     * @param digests receives each entry that this method verifies, and the name of the manifest.
     *     If the archive is unsigned, the content of {@code digests} is not specified.
     * @return the signer chains, or an empty list if the archive is unsigned
     */
    static List<List<X509Certificate>> getSignerChains(File archive, JarDigests digests) {
        try (InputStream in = new FileInputStream(archive)) {
            JarDigests streamDigests = new JarDigests();
            List<String> streamNames = readStream(in, streamDigests);

            try (ZipFile zip = new ZipFile(archive)) {
                Map<String, EntryContent> entries = new HashMap<>();
                List<EntryContent> directories = new ArrayList<>();
                Enumeration<? extends ZipEntry> enumeration = zip.entries();
                while (enumeration.hasMoreElements()) {
                    ZipEntry entry = enumeration.nextElement();
                    addEntry(
                            entries,
                            directories,
                            streamDigests,
                            entry.getName(),
                            () -> readEntry(zip, entry));
                }

                return verify(streamNames, streamDigests, entries, directories, digests);
            }
        } catch (SecurityException e) {
            // A denied permission does not show that the archive is unsigned.
            throw e;
        } catch (IOException | GeneralSecurityException | RuntimeException e) {
            // The JDK throws a RuntimeException for some names and keys that are not valid.
            LOGGER.log(Level.FINE, "Archive is treated as unsigned", e);

            return Collections.emptyList();
        }
    }

    /**
     * Returns the signer chains of an archive that a byte array holds.
     *
     * @param archive the content of the archive
     * @param digests receives each entry that this method verifies, and the name of the manifest.
     *     If the archive is unsigned, the content of {@code digests} is not specified.
     * @return the signer chains, or an empty list if the archive is unsigned
     */
    static List<List<X509Certificate>> getSignerChains(byte[] archive, JarDigests digests) {
        try (InputStream in = new ByteArrayInputStream(archive)) {
            JarDigests streamDigests = new JarDigests();
            List<String> streamNames = readStream(in, streamDigests);

            Map<String, EntryContent> entries = new HashMap<>();
            List<EntryContent> directories = new ArrayList<>();
            CentralDirectory directory = CentralDirectory.read(archive);
            for (CentralDirectory.Entry entry : directory.getEntries()) {
                addEntry(entries, directories, streamDigests, entry.getName(), entry::readContent);
            }

            return verify(streamNames, streamDigests, entries, directories, digests);
        } catch (SecurityException e) {
            // A denied permission does not show that the archive is unsigned.
            throw e;
        } catch (IOException | GeneralSecurityException | RuntimeException e) {
            // The JDK throws a RuntimeException for some names and keys that are not valid.
            LOGGER.log(Level.FINE, "Archive is treated as unsigned", e);

            return Collections.emptyList();
        }
    }

    /** Adds an entry of the central directory. */
    private static void addEntry(
            Map<String, EntryContent> entries,
            List<EntryContent> directories,
            JarDigests streamDigests,
            String name,
            EntryContent content)
            throws ZipException {
        if (name.endsWith("/") && streamDigests.matches(name, new byte[0])) {
            directories.add(content);
        } else if (entries.put(name, content) != null) {
            throw new ZipException("Duplicate entry " + name);
        }
    }

    /**
     * Returns the signer chains of an archive. The local headers in stream order and the central
     * directory must give the same entries. They must give the same content for each entry that the
     * method verifies.
     *
     * <p>{@code directories} holds the entries of the central directory that are empty directories
     * in the local headers.
     */
    private static List<List<X509Certificate>> verify(
            List<String> streamNames,
            JarDigests streamDigests,
            Map<String, EntryContent> entries,
            List<EntryContent> directories,
            JarDigests digests)
            throws IOException, GeneralSecurityException {
        if (!entries.keySet().equals(new HashSet<>(streamNames))) {
            return unsigned("Local headers and central directory differ");
        }

        EntryReader reader =
                name -> {
                    byte[] content = entries.get(name).read();
                    if (!streamDigests.matches(name, content)) {
                        throw new ZipException("Local header and directory differ for " + name);
                    }

                    return content;
                };

        List<List<X509Certificate>> chains = verify(streamNames, reader, digests);
        if (chains.isEmpty()) {
            return chains;
        }

        for (EntryContent directory : directories) {
            if (directory.read().length > 0) {
                return unsigned("Directory has content");
            }
        }

        return chains;
    }

    /**
     * Reads the entries of an archive in stream order. Empty directories are not in the result.
     *
     * @param in the stream of the archive
     * @param digests receives each entry
     * @return the entry names in stream order
     * @throws IOException if the archive cannot be read or has a duplicate entry
     */
    private static List<String> readStream(InputStream in, JarDigests digests) throws IOException {
        Set<String> names = new LinkedHashSet<>();

        try (ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (names.contains(name)) {
                    throw new ZipException("Duplicate entry " + name);
                }

                long length = digests.add(name, zip);
                if (length > 0 || !entry.isDirectory()) {
                    names.add(name);
                }
            }
        }

        return new ArrayList<>(names);
    }

    /**
     * Verifies the signatures of an archive. The first entry in stream order is the manifest.
     *
     * @param names the entry names in stream order
     * @param reader reads the content of an entry of {@code names}
     * @param verified receives each entry that this method verifies, and the name of the manifest
     * @return the signer chains, or an empty list if the archive is unsigned
     */
    private static List<List<X509Certificate>> verify(
            List<String> names, EntryReader reader, JarDigests verified)
            throws IOException, GeneralSecurityException {
        if (!signatureResourcesFirst(names)) {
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

        String manifestName = names.get(0);
        byte[] manifestBytes = reader.read(manifestName);
        verified.setManifestName(manifestName);
        verified.add(manifestName, manifestBytes);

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

            verified.add(signatureFile.getValue(), signatureFileBytes);
            verified.add(blockName, blockBytes);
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
            verified.add(name, content);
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

    /** Tells if a resource is directly in META-INF. A slash at the end of the name is ignored. */
    private static boolean isDirectlyInMetaInf(String upperCaseName) {
        int slash = upperCaseName.indexOf('/', META_INF.length());

        return upperCaseName.startsWith(META_INF)
                && (slash < 0 || slash == upperCaseName.length() - 1);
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
        byte[] content;
        // On Java 8, the stream is null if the name of the entry is not valid.
        try (InputStream in = zip.getInputStream(entry)) {
            if (in == null) {
                throw new ZipException("Entry has no content " + entry.getName());
            }
            content = Util.readAll(in);
        }

        // ZipFile does not compare the content with the checksum.
        CRC32 checksum = new CRC32();
        checksum.update(content, 0, content.length);
        if (checksum.getValue() != entry.getCrc()) {
            throw new ZipException("Checksum is wrong for " + entry.getName());
        }

        return content;
    }

    /** Reads the content of an entry of the archive. */
    private interface EntryReader {
        byte[] read(String name) throws IOException;
    }

    /** Reads the content of one entry. */
    private interface EntryContent {
        byte[] read() throws IOException;
    }
}
