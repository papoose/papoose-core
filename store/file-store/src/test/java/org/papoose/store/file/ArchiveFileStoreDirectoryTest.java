// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.file;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.apache.xbean.classloader.ResourceHandle;
import org.apache.xbean.classloader.ResourceLocation;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.papoose.core.Papoose;
import org.papoose.core.spi.ArchiveStore;
import org.papoose.core.spi.Store;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/** Tests the resource handles that an archive store gives for implicit directories. */
public class ArchiveFileStoreDirectoryTest {
    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    @Test
    public void directoryWithoutAnEntryHasAHandleThatCanBeRead() throws Exception {
        File root = java.nio.file.Files.createTempDirectory("papoose").toFile();
        Store store = new FileStore(root);
        Papoose framework = new Papoose(store, new ScheduledThreadPoolExecutor(2));
        store.start();

        ArchiveStore archiveStore =
                store.allocateArchiveStore(framework, 1, new ByteArrayInputStream(jar()));
        ResourceLocation location = archiveStore.registerClassPathElement(".");

        ResourceHandle handle = location.getResourceHandle("com/");

        assertNotNull(handle);
        assertEquals("com/", handle.getName());
        assertTrue(handle.isDirectory());

        store.stop();
    }

    @Test
    public void classPathDirectoryWithoutAnEntryIsRegistered() throws Exception {
        Store store = new FileStore(storage.getRoot());
        ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(2);
        Papoose framework = new Papoose(store, executor);
        store.start();
        try {
            byte[] bytes = jar();
            ByteArrayInputStream input = new ByteArrayInputStream(bytes);
            ArchiveStore archiveStore = store.allocateArchiveStore(framework, 1, input);

            ResourceLocation location = archiveStore.registerClassPathElement("com");

            assertNotNull(location);
            assertNotNull(location.getResourceHandle("example.txt"));
        } finally {
            store.stop();
            executor.shutdownNow();
        }
    }

    private static byte[] jar() throws Exception {
        Manifest manifest = new Manifest();
        Attributes attributes = manifest.getMainAttributes();
        attributes.put(Attributes.Name.MANIFEST_VERSION, "1.0");
        attributes.putValue("Bundle-ManifestVersion", "2");
        attributes.putValue("Bundle-SymbolicName", "org.papoose.test.implicit-directory");

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes, manifest)) {
            out.putNextEntry(new JarEntry("com/example.txt"));
            out.write(1);
            out.closeEntry();
        }
        return bytes.toByteArray();
    }
}
