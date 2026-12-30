// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.file;

import org.papoose.core.util.CentralDirectory;
import org.papoose.core.util.JarDigests;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Records the digests of the entries of a nested JAR file. The class reads only the verified
 * content in memory. It does not use a file.
 *
 * <p>The entries are the entries of the central directory, as for {@link java.util.zip.ZipFile}.
 */
final class NestedJarDigests {
    private static final Logger LOGGER = Logger.getLogger(NestedJarDigests.class.getName());

    private NestedJarDigests() {}

    /**
     * Records the digests of the entries of a JAR file. The result does not contain empty
     * directories or damaged entries. An entry is damaged if its content cannot be read, or if its
     * content does not agree with its checksum. If two entries have the same name, the last one
     * applies.
     *
     * @param jar the verified content of the JAR file
     * @return the digests of the intact entries
     * @throws IOException if the content has no valid central directory
     */
    static JarDigests of(byte[] jar) throws IOException {
        Map<String, CentralDirectory.Entry> lastEntries = new HashMap<>();
        for (CentralDirectory.Entry entry : CentralDirectory.read(jar).getEntries()) {
            lastEntries.put(entry.getName(), entry);
        }

        JarDigests digests = new JarDigests();
        for (CentralDirectory.Entry entry : lastEntries.values()) {
            record(entry, digests);
        }

        return digests;
    }

    private static void record(CentralDirectory.Entry entry, JarDigests digests) {
        String name = entry.getName();
        try {
            byte[] content = entry.readContent();
            if (content.length > 0 || !name.endsWith("/")) {
                digests.add(name, content);
            }
        } catch (IOException e) {
            LOGGER.log(Level.FINE, "Entry of a nested jar is damaged " + name, e);
        }
    }
}
