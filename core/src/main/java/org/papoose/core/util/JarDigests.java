// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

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

    /** Creates an instance without entries. */
    public JarDigests() {}

    /**
     * Records the entries of a JAR file that a byte array holds. The entries are the entries of the
     * central directory. Directories are not recorded. This method writes the content to a file in
     * the default temporary directory, and deletes the file before it returns.
     *
     * @param jar the content of the JAR file
     * @return the digests of the entries
     * @throws IOException if the JAR file cannot be read, or if the file cannot be written or
     *     deleted
     */
    public static JarDigests of(byte[] jar) throws IOException {
        JarDigests result = new JarDigests();

        Path file = Files.createTempFile("papoose", ".jar");
        try {
            Files.write(file, jar);

            try (ZipFile zip = new ZipFile(file.toFile())) {
                Enumeration<? extends ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    if (!entry.isDirectory()) {
                        try (InputStream in = zip.getInputStream(entry)) {
                            byte[] content = Util.readAll(in);
                            result.add(entry.getName(), content);
                        }
                    }
                }
            }
        } finally {
            Files.delete(file);
        }

        return result;
    }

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

    private static byte[] digest(byte[] content) {
        try {
            return MessageDigest.getInstance(ALGORITHM).digest(content);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Missing digest algorithm " + ALGORITHM, e);
        }
    }
}
