// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.memory;

import static org.junit.Assert.assertNull;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.papoose.core.Papoose;
import org.papoose.core.descriptions.NativeCodeDescription;
import org.papoose.core.spi.ArchiveStore;
import org.papoose.core.spi.Store;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.Clock;
import java.util.TreeSet;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.jar.Attributes;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/** Tests the native code methods of the memory archive store. */
public class ArchiveMemoryStoreNativeCodeTest {
    private ScheduledThreadPoolExecutor executor;
    private Store store;
    private ArchiveStore archiveStore;

    @Before
    public void setUp() throws Exception {
        executor = new ScheduledThreadPoolExecutor(2);
        store = new MemoryStore(Clock.systemUTC());
        Papoose framework = new Papoose(store, executor);
        store.start();

        archiveStore = store.allocateArchiveStore(framework, 1, jar());
    }

    @After
    public void tearDown() throws Exception {
        store.stop();
        executor.shutdownNow();
    }

    @Test
    public void loadLibraryReturnsNull() {
        assertNull(archiveStore.loadLibrary("acme"));
    }

    @Test
    public void assignAcceptsEmptySet() throws Exception {
        archiveStore.assignNativeCodeDescriptions(new TreeSet<NativeCodeDescription>());
    }

    private static ByteArrayInputStream jar() throws Exception {
        Manifest manifest = new Manifest();
        Attributes attributes = manifest.getMainAttributes();
        attributes.put(Attributes.Name.MANIFEST_VERSION, "1.0");
        attributes.putValue("Bundle-ManifestVersion", "2");
        attributes.putValue("Bundle-SymbolicName", "org.papoose.test.native-code");

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes, manifest)) {
            out.flush();
        }
        return new ByteArrayInputStream(bytes.toByteArray());
    }
}
