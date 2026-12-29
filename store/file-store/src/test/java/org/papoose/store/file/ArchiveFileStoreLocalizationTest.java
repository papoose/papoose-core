// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.file;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.papoose.core.L18nResourceBundle;
import org.papoose.core.Papoose;
import org.papoose.core.spi.ArchiveStore;
import org.papoose.core.spi.Store;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/** Tests the localization resource bundles that a file archive store gives. */
public class ArchiveFileStoreLocalizationTest {
    private Store store;
    private ArchiveStore archiveStore;

    @Before
    public void setUp() throws Exception {
        File root = java.nio.file.Files.createTempDirectory("papoose").toFile();
        store = new FileStore(root);
        Papoose framework = new Papoose(store, new ScheduledThreadPoolExecutor(2));
        store.start();

        archiveStore = store.allocateArchiveStore(framework, 1, new ByteArrayInputStream(jar()));
    }

    @After
    public void tearDown() throws Exception {
        store.stop();
    }

    @Test
    public void resourceBundleOfBaseNameHasTheEntryContent() {
        L18nResourceBundle bundle = archiveStore.getResourceBundle("host/base", Locale.FRENCH);

        assertEquals("host", bundle.getString("key"));
    }

    @Test
    public void resourceBundleOfBaseNameIsNullForMissingEntry() {
        assertNull(archiveStore.getResourceBundle("host/base", Locale.GERMAN));
        assertNull(archiveStore.getResourceBundle("host/base", null));
    }

    @Test
    public void resourceBundleOfLocaleUsesBundleLocalizationHeader() {
        L18nResourceBundle bundle = archiveStore.getResourceBundle(Locale.FRENCH);

        assertEquals("own", bundle.getString("key"));
    }

    private static byte[] jar() throws Exception {
        Manifest manifest = new Manifest();
        Attributes attributes = manifest.getMainAttributes();
        attributes.put(Attributes.Name.MANIFEST_VERSION, "1.0");
        attributes.putValue("Bundle-ManifestVersion", "2");
        attributes.putValue("Bundle-SymbolicName", "org.papoose.test.localization");
        attributes.putValue("Bundle-Localization", "own/base");

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes, manifest)) {
            out.putNextEntry(new JarEntry("host/base_fr.properties"));
            out.write("key=host".getBytes(StandardCharsets.ISO_8859_1));
            out.closeEntry();
            out.putNextEntry(new JarEntry("own/base_fr.properties"));
            out.write("key=own".getBytes(StandardCharsets.ISO_8859_1));
            out.closeEntry();
        }
        return bytes.toByteArray();
    }
}
