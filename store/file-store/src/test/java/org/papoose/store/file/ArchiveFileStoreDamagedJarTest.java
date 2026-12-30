// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.file;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.apache.xbean.classloader.ResourceHandle;
import org.apache.xbean.classloader.ResourceLocation;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.BundleException;
import org.papoose.core.Papoose;
import org.papoose.core.spi.ArchiveStore;
import org.papoose.core.spi.Store;
import org.papoose.core.util.Util;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Tests the nested JAR files of a signed archive that has damaged entries.
 *
 * <p>The nested JAR files of {@code signed-damaged-nested.jar} are:
 *
 * <ul>
 *   <li>{@code nested.jar}: {@code inner/broken.txt} has invalid compressed data. The checksum of
 *       {@code inner/checksum.txt} does not agree with its content. The other entries are intact.
 *   <li>{@code damaged-manifest.jar}: the manifest has invalid compressed data.
 *   <li>{@code preamble.jar}: a line of text comes before the first entry.
 *   <li>{@code text.jar}: the content is not a JAR file.
 * </ul>
 */
public class ArchiveFileStoreDamagedJarTest {
    private static final String BUNDLE = "signed-damaged-nested.jar";
    private static final String DATA = "inner/data.txt";
    private static final String CONTENT = "nested data";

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
        archiveStore = store.allocateArchiveStore(framework, 1, bundle());
        assertEquals(1, archiveStore.getSignerChains().size());
    }

    @After
    public void tearDown() throws Exception {
        store.stop();
        executor.shutdownNow();
    }

    @Test
    public void intactEntryOfJarWithDamagedEntriesIsReadable() throws Exception {
        ResourceLocation nested = archiveStore.registerClassPathElement("nested.jar");

        String content = text(nested.getResourceHandle(DATA).getInputStream());

        assertEquals(CONTENT, content);
        assertNotNull(nested.getManifest());
    }

    @Test
    public void damagedEntryIsNotReadable() throws Exception {
        ResourceLocation nested = archiveStore.registerClassPathElement("nested.jar");

        assertNotReadable(nested.getResourceHandle("inner/broken.txt"));
        assertNotReadable(nested.getResourceHandle("inner/checksum.txt"));
    }

    @Test
    public void damagedManifestIsNotReadable() throws Exception {
        ResourceLocation nested = archiveStore.registerClassPathElement("damaged-manifest.jar");

        String content = text(nested.getResourceHandle(DATA).getInputStream());

        assertEquals(CONTENT, content);
        try {
            nested.getManifest();
            fail("The damaged manifest is available");
        } catch (IOException ioe) {
            // The archive store rejects the damaged manifest.
        }
    }

    @Test
    public void entryOfJarWithPreambleIsReadable() throws Exception {
        ResourceLocation nested = archiveStore.registerClassPathElement("preamble.jar");

        String content = text(nested.getResourceHandle(DATA).getInputStream());

        assertEquals(CONTENT, content);
    }

    @Test
    public void rejectedNestedJarLeavesNoFile() throws Exception {
        List<Path> before = files();

        try {
            archiveStore.registerClassPathElement("text.jar");
            fail("The file that is not a jar is registered");
        } catch (BundleException be) {
            assertTrue(be.getCause() instanceof IOException);
        }

        assertEquals(before, files());
    }

    @Test
    public void contentThatIsNoJarLeavesNoFile() throws Exception {
        File file = new File(folder.getRoot(), "text.jar");

        try {
            ArchiveFileStore.writeNestedJar(file, "not a jar".getBytes(StandardCharsets.UTF_8));
            fail("The file that is not a jar is open");
        } catch (IOException ioe) {
            assertFalse(file.exists());
        }
    }

    @Test(timeout = 60000)
    public void nestedJarIsRegisteredWithoutDefaultTemporaryDirectory() throws Exception {
        File missing = new File(folder.getRoot(), "missing");
        File root = folder.newFolder();
        File output = folder.newFile();
        String java = new File(System.getProperty("java.home"), "bin/java").getPath();
        ProcessBuilder builder =
                new ProcessBuilder(
                        java,
                        "-Djava.io.tmpdir=" + missing,
                        "-cp",
                        System.getProperty("java.class.path"),
                        RegisterNestedJar.class.getName(),
                        root.getPath());
        builder.redirectErrorStream(true);
        builder.redirectOutput(output);

        int status = builder.start().waitFor();

        String log = new String(Files.readAllBytes(output.toPath()), StandardCharsets.UTF_8);
        assertEquals(log, 0, status);
        assertFalse(missing.exists());
    }

    /** Registers a nested JAR file of a signed archive in a separate process. */
    static final class RegisterNestedJar {
        private static final String CLASS = "com/acme/nested/NestedType.class";

        private RegisterNestedJar() {}

        /**
         * Registers the nested JAR file, and reads an entry of it.
         *
         * @param arguments the path of the storage directory
         * @throws Exception if the nested JAR file cannot be registered or read
         */
        public static void main(String[] arguments) throws Exception {
            ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(2);
            try {
                Store store = new FileStore(new File(arguments[0]));
                Papoose framework = new Papoose(store, executor);
                store.start();
                ArchiveStore archiveStore = store.allocateArchiveStore(framework, 1, signed());
                ResourceLocation nested = archiveStore.registerClassPathElement("nested.jar");
                if (archiveStore.getSignerChains().isEmpty()) {
                    throw new IllegalStateException("The archive is unsigned");
                }

                String content = text(nested.getResourceHandle(CLASS).getInputStream());
                if (!content.contains("original")) {
                    throw new IllegalStateException("Unexpected content " + content);
                }
            } finally {
                executor.shutdownNow();
            }
        }

        private static InputStream signed() {
            return RegisterNestedJar.class
                    .getClassLoader()
                    .getResourceAsStream("signed-classes.jar");
        }
    }

    private List<Path> files() throws IOException {
        try (Stream<Path> paths = Files.walk(folder.getRoot().toPath())) {
            return paths.filter(Files::isRegularFile).sorted().collect(Collectors.toList());
        }
    }

    private static InputStream bundle() {
        return ArchiveFileStoreDamagedJarTest.class.getClassLoader().getResourceAsStream(BUNDLE);
    }

    private static void assertNotReadable(ResourceHandle handle) {
        try (InputStream in = handle.getInputStream()) {
            String content = text(in);
            fail("The damaged content is readable: " + content);
        } catch (IOException ioe) {
            // The archive store rejects the damaged content.
        }
    }

    private static String text(InputStream stream) throws IOException {
        try (InputStream in = stream) {
            byte[] content = Util.readAll(in);

            return new String(content, StandardCharsets.ISO_8859_1);
        }
    }
}
