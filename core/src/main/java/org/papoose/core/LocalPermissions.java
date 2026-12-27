// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.service.permissionadmin.PermissionInfo;
import org.papoose.core.spi.ArchiveStore;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Reads the local permissions of a bundle archive. The bundle sets them in the permission resource
 * {@code OSGI-INF/permissions.perm} of its archive.
 */
final class LocalPermissions {
    private static final Logger LOGGER = Logger.getLogger(LocalPermissions.class.getName());
    private static final String PERMISSIONS_DIRECTORY = "OSGI-INF";
    private static final String PERMISSIONS_FILE = "permissions.perm";

    private LocalPermissions() {}

    /**
     * Reads the local permissions of an archive. The method ignores comment lines, empty lines and
     * lines that are not a valid encoded permission info. A failure to read the resource gives a
     * log message and the permissions that the method read before the failure.
     *
     * @param archiveStore the archive store of the bundle
     * @return a new list of the local permissions, or {@code null} if the archive has no permission
     *     resource
     */
    static List<PermissionInfo> read(ArchiveStore archiveStore) {
        Enumeration<URL> entries =
                archiveStore.findEntries(PERMISSIONS_DIRECTORY, PERMISSIONS_FILE, false, false);

        if (entries == null || !entries.hasMoreElements()) {
            return null;
        }

        List<PermissionInfo> result = new ArrayList<>();
        try (InputStream in =
                        archiveStore.getInputStreamForEntry(
                                PERMISSIONS_DIRECTORY + "/" + PERMISSIONS_FILE);
                BufferedReader reader =
                        new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) {
                    continue;
                }
                try {
                    result.add(new PermissionInfo(line));
                } catch (IllegalArgumentException iae) {
                    LOGGER.log(Level.WARNING, "Invalid local permission " + line, iae);
                }
            }
        } catch (IOException ioe) {
            LOGGER.log(Level.WARNING, "Unable to read the local permissions", ioe);
        }

        return result;
    }
}
