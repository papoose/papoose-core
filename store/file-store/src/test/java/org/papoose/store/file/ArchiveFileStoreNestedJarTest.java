// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.file;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.apache.xbean.classloader.ResourceHandle;
import org.apache.xbean.classloader.ResourceLocation;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.BundleException;
import org.papoose.core.Papoose;
import org.papoose.core.spi.ArchiveStore;
import org.papoose.core.spi.Store;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.cert.Certificate;
import java.util.List;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Tests the nested jars of {@link ArchiveFileStore}. */
public class ArchiveFileStoreNestedJarTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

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

    @Test
    public void nestedJarIsNotWrittenOutsideTemporaryDirectory() throws Exception {
        File root = folder.getRoot();
        ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(2);
        Store store = new FileStore(root);
        Papoose framework = new Papoose(store, executor);
        store.start();
        try {
            byte[] bundle = bundleWithNestedJars("lib/inside.jar", "../outside/outside.jar");
            ByteArrayInputStream in = new ByteArrayInputStream(bundle);
            ArchiveStore archiveStore = store.allocateArchiveStore(framework, 1, in);

            // The path of the other entry resolves only if the temporary directory exists.
            ResourceLocation inside = archiveStore.registerClassPathElement("lib/inside.jar");
            boolean rejected = isRejected(archiveStore, "../outside/outside.jar");

            assertNotNull(inside);
            assertEquals(1, find(root, "inside.jar").size());
            assertTrue(find(root, "outside").isEmpty());
            assertTrue(rejected);
        } finally {
            store.stop();
            executor.shutdownNow();
        }
    }

    private static boolean isRejected(ArchiveStore archiveStore, String path) {
        try {
            archiveStore.registerClassPathElement(path);
            return false;
        } catch (BundleException be) {
            return true;
        }
    }

    private static List<Path> find(File root, String fileName) throws IOException {
        try (Stream<Path> paths = Files.walk(root.toPath())) {
            return paths.filter(path -> path.endsWith(fileName)).collect(Collectors.toList());
        }
    }

    private static byte[] bundleWithNestedJars(String... names) throws IOException {
        Manifest manifest = new Manifest();
        Attributes attributes = manifest.getMainAttributes();
        attributes.put(Attributes.Name.MANIFEST_VERSION, "1.0");
        attributes.putValue("Bundle-ManifestVersion", "2");
        attributes.putValue("Bundle-SymbolicName", "org.papoose.test.nested-jar");

        ByteArrayOutputStream nested = new ByteArrayOutputStream();
        new JarOutputStream(nested, manifest).close();
        byte[] content = nested.toByteArray();

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes, manifest)) {
            for (String name : names) {
                JarEntry entry = new JarEntry(name);
                out.putNextEntry(entry);
                out.write(content);
                out.closeEntry();
            }
        }
        return bytes.toByteArray();
    }
}
