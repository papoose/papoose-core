// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.Map;

/**
 * The digests of the entries of a JAR file at one point in time. An instance shows if the content
 * of an entry is still the same.
 *
 * <p>An instance is not safe for concurrent changes. Concurrent calls of {@link #matches}, {@link
 * #containsFile}, {@link #canBeDirectory} and {@link #containsEntryIn} are safe after the last
 * {@link #add}.
 */
public final class JarDigests {
    private static final String ALGORITHM = "SHA-256";

    private final Map<String, byte[]> digests = new HashMap<>();
    private String manifestName;

    /** Creates an instance without entries. */
    public JarDigests() {}

    /**
     * Records an entry. This method replaces an earlier record with the same name.
     *
     * @param name the name of the entry
     * @param content the content of the entry
     */
    public void add(String name, byte[] content) {
        byte[] digest = digest(content);
        digests.put(name, digest);
    }

    /**
     * Records an entry. This method does not keep the content in memory. It replaces an earlier
     * record with the same name.
     *
     * @param name the name of the entry
     * @param content a stream of the content. This method reads the stream to its end and does not
     *     close it.
     * @return the length of the content
     * @throws IOException if the stream cannot be read
     */
    long add(String name, InputStream content) throws IOException {
        MessageDigest messageDigest = messageDigest();
        byte[] buffer = new byte[4096];
        long length = 0;
        int count;
        while ((count = content.read(buffer)) != -1) {
            messageDigest.update(buffer, 0, count);
            length += count;
        }

        digests.put(name, messageDigest.digest());

        return length;
    }

    /**
     * Compares the content of an entry with its recorded digest.
     *
     * @param name the name of the entry
     * @param content the content of the entry
     * @return {@code true} if the entry is recorded with the same content
     */
    public boolean matches(String name, byte[] content) {
        byte[] expected = digests.get(name);
        byte[] actual = digest(content);

        return expected != null && MessageDigest.isEqual(expected, actual);
    }

    /**
     * Tells if this instance has a record of a name. If the name ends with a slash, a record of the
     * name without the slash is also sufficient.
     *
     * @param name the name of an entry
     * @return {@code true} if this instance has a record
     */
    public boolean containsFile(String name) {
        String fileName = name.endsWith("/") ? name.substring(0, name.length() - 1) : name;

        return digests.containsKey(name) || digests.containsKey(fileName);
    }

    /**
     * Tells if an entry with a name that ends with a slash can be an empty directory. The entry
     * itself must have no record. If a signer check recorded a manifest and a file has the same
     * name without the slash, the directory must contain an entry with a record.
     *
     * @param name the name of the entry
     * @return {@code true} if the entry can be an empty directory
     */
    public boolean canBeDirectory(String name) {
        return name.endsWith("/")
                && !digests.containsKey(name)
                && (manifestName == null || !containsFile(name) || containsEntryIn(name));
    }

    /**
     * Tells if this instance has a record of an entry in a directory or in its sub directories.
     *
     * @param directory the name of the directory, with a slash at the end
     * @return {@code true} if this instance has a record of such an entry
     */
    public boolean containsEntryIn(String directory) {
        for (String name : digests.keySet()) {
            if (name.startsWith(directory) && name.length() > directory.length()) {
                return true;
            }
        }

        return false;
    }

    /**
     * Records the name of the verified manifest.
     *
     * @param manifestName the name of the entry
     */
    void setManifestName(String manifestName) {
        this.manifestName = manifestName;
    }

    /**
     * Returns the name of the manifest that the signers of the JAR file sign. The JAR file can have
     * more entries whose names differ from this name only in case. Those entries are not manifests.
     *
     * @return the name of the entry, or {@code null} if no signer check recorded a manifest
     */
    public String getManifestName() {
        return manifestName;
    }

    private static byte[] digest(byte[] content) {
        return messageDigest().digest(content);
    }

    private static MessageDigest messageDigest() {
        try {
            return MessageDigest.getInstance(ALGORITHM);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Missing digest algorithm " + ALGORITHM, e);
        }
    }
}
