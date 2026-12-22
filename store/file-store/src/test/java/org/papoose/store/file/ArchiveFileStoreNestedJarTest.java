// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.file;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import org.apache.xbean.classloader.ResourceHandle;
import org.apache.xbean.classloader.ResourceLocation;
import org.junit.Test;
import org.papoose.core.Papoose;
import org.papoose.core.spi.ArchiveStore;
import org.papoose.core.spi.Store;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.cert.Certificate;
import java.util.concurrent.ScheduledThreadPoolExecutor;

/** Tests that the resources of a nested jar have the code source and signers of the bundle. */
public class ArchiveFileStoreNestedJarTest {
    @Test
    public void nestedResourceHasCodeSourceAndCertificatesOfBundle() throws Exception {
        File root = Files.createTempDirectory("papoose").toFile();
        Store store = new FileStore(root);
        Papoose framework = new Papoose(store, new ScheduledThreadPoolExecutor(2));
        store.start();
        ArchiveStore archiveStore;
        try (InputStream in =
                getClass().getClassLoader().getResourceAsStream("signed-nested.jar")) {
            archiveStore = store.allocateArchiveStore(framework, 1, in);
        }
        ResourceLocation rootLocation = archiveStore.registerClassPathElement(".");
        ResourceLocation nestedLocation = archiveStore.registerClassPathElement("nested.jar");

        ResourceHandle rootHandle = rootLocation.getResourceHandle("nested.jar");
        ResourceHandle nestedHandle = nestedLocation.getResourceHandle("inner/data.txt");
        Certificate[] certificates = nestedHandle.getCertificates();

        assertEquals(rootHandle.getCodeSourceUrl(), nestedHandle.getCodeSourceUrl());
        assertNotNull(certificates);
        assertArrayEquals(archiveStore.getCertificates(), certificates);

        store.stop();
    }
}
