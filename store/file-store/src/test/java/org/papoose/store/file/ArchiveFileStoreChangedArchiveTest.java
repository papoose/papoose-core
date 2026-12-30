// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.file;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import org.apache.xbean.classloader.ResourceHandle;
import org.apache.xbean.classloader.ResourceLocation;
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
import org.papoose.core.util.Util;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Collections;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Tests the reads of a signed archive whose files are changed in the storage directory. */
public class ArchiveFileStoreChangedArchiveTest {
    private static final String MANIFEST = "META-INF/MANIFEST.MF";
    private static final String ROOT_CLASS = "com/acme/root/RootType.class";
    private static final String NESTED_CLASS = "com/acme/nested/NestedType.class";
    private static final String LIBRARY = "lib/libacme.so";

    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private ScheduledThreadPoolExecutor executor;
    private Store store;
    private ArchiveStore archiveStore;

    @Before
    public void setUp() throws Exception {
        executor = new ScheduledThreadPoolExecutor(2);
        store = new FileStore(folder.getRoot());
        Papoose framework = new Papoose(store, executor);
        store.start();
        try (InputStream in =
                getClass().getClassLoader().getResourceAsStream("signed-classes.jar")) {
            archiveStore = store.allocateArchiveStore(framework, 1, in);
        }
    }

    @After
    public void tearDown() throws Exception {
        store.stop();
        executor.shutdownNow();
    }

    @Test
    public void unchangedEntriesAreReadable() throws Exception {
        ResourceLocation root = archiveStore.registerClassPathElement(".");
        ResourceLocation nested = archiveStore.registerClassPathElement("nested.jar");
        assertEquals(1, archiveStore.getSignerChains().size());

        String entry = text(archiveStore.getInputStreamForEntry(ROOT_CLASS));
        String rootClass = text(root.getResourceHandle(ROOT_CLASS).getInputStream());
        String nestedClass = text(nested.getResourceHandle(NESTED_CLASS).getInputStream());
        String directory = text(archiveStore.getInputStreamForEntry("com/acme/root/"));
        String directoryWithoutSlash = text(archiveStore.getInputStreamForEntry("com/acme/root"));

        assertTrue(entry.contains("original"));
        assertTrue(rootClass.contains("original"));
        assertTrue(nestedClass.contains("original"));
        assertEquals("", directory);
        assertEquals("", directoryWithoutSlash);
        assertNotNull(archiveStore.getCertificates());
    }

    @Test
    public void entryChangedAfterSignerCheckIsNotReadable() throws Exception {
        ResourceLocation root = archiveStore.registerClassPathElement(".");
        ResourceHandle handle = root.getResourceHandle(ROOT_CLASS);
        assertEquals(1, archiveStore.getSignerChains().size());

        change("archive.jar");

        assertNotReadable(() -> archiveStore.getInputStreamForEntry(ROOT_CLASS));
        assertNotReadable(handle::getInputStream);
    }

    @Test
    public void entryReadBeforeSignerCheckIsNotReadableAfterChange() throws Exception {
        archiveStore.getInputStreamForEntry(ROOT_CLASS).close();

        change("archive.jar");

        assertNotReadable(() -> archiveStore.getInputStreamForEntry(ROOT_CLASS));
        assertEquals(1, archiveStore.getSignerChains().size());
    }

    @Test
    public void archiveChangedBeforeSignerCheckIsReadableAndUnsigned() throws Exception {
        change("archive.jar");

        ResourceLocation nested = archiveStore.registerClassPathElement("nested.jar");
        String entry = text(archiveStore.getInputStreamForEntry(ROOT_CLASS));
        String nestedClass = text(nested.getResourceHandle(NESTED_CLASS).getInputStream());

        assertTrue(entry.contains("modified"));
        assertTrue(nestedClass.contains("modified"));
        assertTrue(archiveStore.getSignerChains().isEmpty());
        assertNull(archiveStore.getCertificates());
    }

    @Test
    public void nestedJarChangedAfterSignerCheckIsRejected() throws Exception {
        assertEquals(1, archiveStore.getSignerChains().size());

        change("archive.jar");

        try {
            archiveStore.registerClassPathElement("nested.jar");
            fail("The changed nested jar is registered");
        } catch (BundleException be) {
            assertTrue(be.getCause() instanceof IOException);
        }
    }

    @Test
    public void entryOfNestedJarChangedAfterCopyIsNotReadable() throws Exception {
        ResourceLocation nested = archiveStore.registerClassPathElement("nested.jar");
        ResourceHandle handle = nested.getResourceHandle(NESTED_CLASS);
        assertEquals(1, archiveStore.getSignerChains().size());

        change("nested.jar");

        assertNotReadable(handle::getInputStream);
    }

    @Test
    public void manifestsOfSignedArchiveAreAvailable() throws Exception {
        ResourceLocation root = archiveStore.registerClassPathElement(".");
        ResourceLocation nested = archiveStore.registerClassPathElement("nested.jar");
        assertEquals(1, archiveStore.getSignerChains().size());

        String symbolicName =
                root.getManifest().getMainAttributes().getValue("Bundle-SymbolicName");
        String nestedVersion =
                nested.getManifest().getMainAttributes().getValue("Manifest-Version");

        assertEquals("org.papoose.test.signed.classes", symbolicName);
        assertEquals("1.0", nestedVersion);
        assertNotNull(archiveStore.getInputStreamForEntry(MANIFEST));
    }

    @Test
    public void manifestOfNestedJarChangedAfterCopyIsRejected() throws Exception {
        ResourceLocation nested = archiveStore.registerClassPathElement("nested.jar");

        change("nested.jar", "Created-By", "Changed-By");

        try {
            nested.getManifest();
            fail("The changed manifest is available");
        } catch (IOException ioe) {
            // The archive store rejects the changed manifest.
        }
    }

    @Test
    public void nativeLibraryChangedAfterSignerCheckIsNotCopied() throws Exception {
        assumeTrue(LIBRARY.endsWith("/" + System.mapLibraryName("acme")));
        NativeCodeDescription description =
                new NativeCodeDescription(
                        Collections.singleton(LIBRARY), Collections.emptyMap(), 0);
        SortedSet<NativeCodeDescription> descriptions = new TreeSet<>();
        descriptions.add(description);
        archiveStore.assignNativeCodeDescriptions(descriptions);
        assertEquals(1, archiveStore.getSignerChains().size());

        change("archive.jar");

        assertNull(archiveStore.loadLibrary("acme"));
    }

    @Test
    public void unverifiedNativeLibraryIsRejected() throws Exception {
        String library = "META-INF/libacme.so";
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream in = archiveStore.getInputStreamForCodeSource();
                ZipInputStream source = new ZipInputStream(in);
                ZipOutputStream out = new ZipOutputStream(bytes)) {
            ZipEntry entry;
            while ((entry = source.getNextEntry()) != null) {
                out.putNextEntry(new ZipEntry(entry.getName()));
                byte[] content = Util.readAll(source);
                out.write(content);
            }
            out.putNextEntry(new ZipEntry(library));
            out.write(1);
        }
        ByteArrayInputStream in = new ByteArrayInputStream(bytes.toByteArray());
        Papoose framework = new Papoose(store, executor);
        ArchiveStore changed = store.allocateArchiveStore(framework, 2, in);
        NativeCodeDescription description =
                new NativeCodeDescription(
                        Collections.singleton(library), Collections.emptyMap(), 0);
        SortedSet<NativeCodeDescription> descriptions = new TreeSet<>();
        descriptions.add(description);

        try {
            changed.assignNativeCodeDescriptions(descriptions);
            fail("The unverified library is accepted");
        } catch (BundleException be) {
            assertEquals(BundleException.NATIVECODE_ERROR, be.getType());
        }
        assertEquals(1, changed.getSignerChains().size());
    }

    /** Changes the content of a file below the storage directory in place. */
    private void change(String fileName) throws IOException {
        change(fileName, "original", "modified");
    }

    /** Replaces a text in a file below the storage directory with a text of the same length. */
    private void change(String fileName, String from, String to) throws IOException {
        List<Path> files;
        try (Stream<Path> paths = Files.walk(folder.getRoot().toPath())) {
            files = paths.filter(path -> path.endsWith(fileName)).collect(Collectors.toList());
        }
        assertEquals(1, files.size());

        File file = files.get(0).toFile();
        byte[] content = Files.readAllBytes(file.toPath());
        String text = new String(content, StandardCharsets.ISO_8859_1);
        assertTrue(text.contains(from));
        String changed = text.replace(from, to);
        Files.write(
                file.toPath(),
                changed.getBytes(StandardCharsets.ISO_8859_1),
                StandardOpenOption.WRITE);
    }

    private static void assertNotReadable(StreamSource source) {
        try (InputStream in = source.open()) {
            String content = text(in);
            fail("The changed content is readable: " + content);
        } catch (IOException ioe) {
            // The archive store rejects the changed content.
        }
    }

    private static String text(InputStream stream) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = stream) {
            int value;
            while ((value = in.read()) != -1) {
                out.write(value);
            }
        }

        return new String(out.toByteArray(), StandardCharsets.ISO_8859_1);
    }

    /** Opens the stream that a test reads. */
    private interface StreamSource {
        InputStream open() throws IOException;
    }
}
