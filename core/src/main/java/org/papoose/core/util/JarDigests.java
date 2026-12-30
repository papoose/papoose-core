// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.Map;

/**
 * The digests of the entries of a JAR file at one point in time. An instance shows if the content
 * of an entry is still the same.
 *
 * <p>An instance is not safe for concurrent changes. Concurrent calls of {@link #matches} are safe
 * after the last {@link #add}.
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
        try {
            return MessageDigest.getInstance(ALGORITHM).digest(content);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Missing digest algorithm " + ALGORITHM, e);
        }
    }
}
