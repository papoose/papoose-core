// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.file;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.BundleException;
import org.papoose.core.Papoose;
import org.papoose.core.descriptions.NativeCodeDescription;
import org.papoose.core.spi.ArchiveStore;
import org.papoose.core.spi.Store;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/** Tests the native code methods of {@link ArchiveFileStore}. */
public class ArchiveFileStoreNativeCodeTest {
    private static final String LIBRARY = System.mapLibraryName("acme");

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private ScheduledThreadPoolExecutor executor;
    private Store store;
    private Papoose framework;

    @Before
    public void setUp() throws Exception {
        executor = new ScheduledThreadPoolExecutor(2);
        store = new FileStore(folder.getRoot());
        framework = new Papoose(store, executor);
        store.start();
    }

    @After
    public void tearDown() throws Exception {
        store.stop();
        executor.shutdownNow();
    }

    @Test
    public void loadLibraryReturnsAbsolutePathOfExtractedLibrary() throws Exception {
        ArchiveStore archiveStore = singleEntryArchiveStore();
        SortedSet<NativeCodeDescription> descriptions = selected("lib/" + LIBRARY);
        archiveStore.assignNativeCodeDescriptions(descriptions);

        String path = archiveStore.loadLibrary("acme");

        File file = new File(path);
        assertTrue(file.isAbsolute());
        assertTrue(file.isFile());
        assertContent("content", file);
    }

    @Test
    public void loadLibraryReturnsNullWithoutSelectedClause() throws Exception {
        ArchiveStore archiveStore = singleEntryArchiveStore();

        assertNull(archiveStore.loadLibrary("acme"));
    }

    @Test
    public void loadLibraryReturnsNullForLibraryNotInSelectedClause() throws Exception {
        ArchiveStore archiveStore = singleEntryArchiveStore();
        SortedSet<NativeCodeDescription> descriptions = selected("lib/" + LIBRARY);
        archiveStore.assignNativeCodeDescriptions(descriptions);

        assertNull(archiveStore.loadLibrary("other"));
    }

    @Test
    public void loadLibraryUsesFirstPathWithSameFileName() throws Exception {
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("lib1/" + LIBRARY, "one");
        entries.put("lib2/" + LIBRARY, "two");
        entries.put("a/b/c/" + LIBRARY, "three");
        ArchiveStore archiveStore = archiveStore(entries);
        SortedSet<NativeCodeDescription> descriptions =
                selected("lib1/" + LIBRARY, "lib2/" + LIBRARY, "a/b/c/" + LIBRARY);
        archiveStore.assignNativeCodeDescriptions(descriptions);

        String path = archiveStore.loadLibrary("acme");

        File file = new File(path);
        assertContent("one", file);
    }

    @Test
    public void loadLibraryDoesNotWriteOutsideTemporaryDirectory() throws Exception {
        String inside = "lib/" + System.mapLibraryName("inside");
        String outside = "../outside/" + LIBRARY;
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put(inside, "inside");
        entries.put(outside, "outside");
        ArchiveStore archiveStore = archiveStore(entries);
        SortedSet<NativeCodeDescription> descriptions = selected(inside, outside);
        archiveStore.assignNativeCodeDescriptions(descriptions);

        // The path of the other entry resolves only if the temporary directory exists.
        String insidePath = archiveStore.loadLibrary("inside");
        String outsidePath = archiveStore.loadLibrary("acme");

        File insideFile = new File(insidePath);
        File tmp = insideFile.getParentFile().getParentFile();
        File outsideDirectory = new File(tmp.getParentFile(), "outside");
        assertContent("inside", insideFile);
        assertFalse(outsideDirectory.exists());
        assertNull(outsidePath);
    }

    @Test
    public void assignRejectsClauseWithMissingLibrary() throws Exception {
        ArchiveStore archiveStore = singleEntryArchiveStore();

        SortedSet<NativeCodeDescription> descriptions = selected("lib/missing.so");

        assertNativeCodeError(archiveStore, descriptions);
    }

    @Test
    public void assignAcceptsClauseWithAllLibraries() throws Exception {
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("lib/a.so", "a");
        entries.put("lib/b.so", "b");
        ArchiveStore archiveStore = archiveStore(entries);

        SortedSet<NativeCodeDescription> descriptions = selected("lib/a.so", "lib/b.so");

        archiveStore.assignNativeCodeDescriptions(descriptions);
    }

    @Test
    public void pathIsLocatedFromRootOfArchive() throws Exception {
        ArchiveStore archiveStore = singleEntryArchiveStore();

        SortedSet<NativeCodeDescription> relative = selected("lib/" + LIBRARY);
        SortedSet<NativeCodeDescription> absolute = selected("/lib/" + LIBRARY);
        SortedSet<NativeCodeDescription> fileNameOnly = selected(LIBRARY);

        archiveStore.assignNativeCodeDescriptions(relative);
        archiveStore.assignNativeCodeDescriptions(absolute);
        assertNativeCodeError(archiveStore, fileNameOnly);
    }

    private static void assertNativeCodeError(
            ArchiveStore archiveStore, SortedSet<NativeCodeDescription> descriptions) {
        try {
            archiveStore.assignNativeCodeDescriptions(descriptions);
            fail("The archive store accepted a clause with a missing library");
        } catch (BundleException be) {
            assertEquals(BundleException.NATIVECODE_ERROR, be.getType());
        }
    }

    private static void assertContent(String expected, File file) throws Exception {
        byte[] bytes = Files.readAllBytes(file.toPath());

        assertArrayEquals(expected.getBytes(StandardCharsets.UTF_8), bytes);
    }

    private static SortedSet<NativeCodeDescription> selected(String... paths) {
        Set<String> pathSet = new LinkedHashSet<>();
        Collections.addAll(pathSet, paths);
        Map<String, Object> parameters = Collections.emptyMap();
        NativeCodeDescription description = new NativeCodeDescription(pathSet, parameters, 0);

        SortedSet<NativeCodeDescription> result = new TreeSet<>();
        result.add(description);
        return result;
    }

    private ArchiveStore singleEntryArchiveStore() throws Exception {
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("lib/" + LIBRARY, "content");

        return archiveStore(entries);
    }

    private ArchiveStore archiveStore(Map<String, String> entries) throws Exception {
        Manifest manifest = new Manifest();
        Attributes attributes = manifest.getMainAttributes();
        attributes.put(Attributes.Name.MANIFEST_VERSION, "1.0");
        attributes.putValue("Bundle-ManifestVersion", "2");
        attributes.putValue("Bundle-SymbolicName", "org.papoose.test.native-code");

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes, manifest)) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                JarEntry jarEntry = new JarEntry(entry.getKey());
                byte[] content = entry.getValue().getBytes(StandardCharsets.UTF_8);
                out.putNextEntry(jarEntry);
                out.write(content);
                out.closeEntry();
            }
        }
        byte[] jar = bytes.toByteArray();
        ByteArrayInputStream in = new ByteArrayInputStream(jar);

        return store.allocateArchiveStore(framework, 1, in);
    }
}
