// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Assert;
import org.junit.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.Version;
import org.papoose.core.AutostartSetting;
import org.papoose.core.Papoose;
import org.papoose.core.descriptions.ExportDescription;
import org.papoose.core.descriptions.LazyActivationDescription;
import org.papoose.core.spi.ArchiveStore;
import org.papoose.core.spi.BundleStore;
import org.papoose.core.spi.Store;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.Dictionary;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.jar.Attributes;

/** */
public abstract class BaseStoreTest {
    protected final ManualClock clock = new ManualClock(Instant.parse("2026-01-01T00:00:00Z"));

    /**
     * Creates the store to test.
     *
     * @param clock the clock that the store uses
     * @return the new store
     */
    protected abstract Store createStore(Clock clock);

    @Test
    public void test() throws Exception {
        Store fileStore = createStore(clock);
        Papoose papoose =
                new Papoose(fileStore, new ScheduledThreadPoolExecutor(10), new Properties());

        papoose.start();

        File testBundle = new File("./target/bundle.jar");
        String location = testBundle.toURI().normalize().toString();

        BundleContext context = papoose.getSystemBundleContext();

        Bundle bundle = context.installBundle(location);

        Assert.assertEquals(1, bundle.getBundleId());

        Assert.assertEquals(location, bundle.getLocation());

        Assert.assertEquals(clock.millis(), bundle.getLastModified());

        Dictionary<?, ?> headers = bundle.getHeaders("en");
        Assert.assertEquals(
                "org.papoose.test.bundles.test-bundle", headers.get("Bundle-SymbOLicName"));

        headers = bundle.getHeaders("en");
        Assert.assertEquals("bundle_en", headers.get("L10N-Bundle"));

        headers = bundle.getHeaders();
        Assert.assertEquals("bundle_en", headers.get("L10N-Bundle"));

        headers = bundle.getHeaders(null);
        assertEquals("bundle_en", headers.get("L10N-Bundle"));

        headers = bundle.getHeaders("en_US");
        Assert.assertEquals("bundle_en", headers.get("L10N-Bundle"));

        headers = bundle.getHeaders("fr");
        Assert.assertEquals("bundle_fr", headers.get("L10N-Bundle"));

        headers = bundle.getHeaders("fr_FR");
        Assert.assertEquals("bundle_fr_FR", headers.get("L10N-Bundle"));

        headers = bundle.getHeaders("");
        Assert.assertEquals("%bundle", headers.get("L10N-Bundle"));

        headers = bundle.getHeaders("en");
        Assert.assertEquals("no translation for this entry", headers.get("L10N-NoTranslation"));

        bundle.start();

        long bundleId = bundle.getBundleId();

        papoose.stop();

        fileStore.removeBundleStore(bundleId);
    }

    @Test
    public void testStartAndStop() throws Exception {
        Store store = createStore(clock);
        store.start();
        store.start();
        store.start();

        store.stop();
        store.stop();
        store.stop();
    }

    @Test
    public void testSystemBundleStore() throws Exception {
        Store store = createStore(clock);

        store.start();

        List<BundleStore> list = store.loadBundleStores();
        assertTrue(list.isEmpty());

        BundleStore bundleStore = store.obtainSystemBundleStore();
        assertNotNull(bundleStore);
        assertEquals(0, bundleStore.getBundleId());
        assertEquals(Constants.SYSTEM_BUNDLE_LOCATION, bundleStore.getLocation());

        assertEquals(clock.millis(), bundleStore.getLastModified());
        clock.advance(Duration.ofMillis(10));
        bundleStore.markModified();
        assertEquals(clock.millis(), bundleStore.getLastModified());

        assertEquals(AutostartSetting.STOPPED, bundleStore.getAutostart());
        bundleStore.setAutoStart(AutostartSetting.EAGER);
        assertEquals(AutostartSetting.EAGER, bundleStore.getAutostart());

        store.stop();

        store = createStore(clock);

        store.start();

        list = store.loadBundleStores();
        assertTrue(list.isEmpty());

        bundleStore = store.obtainSystemBundleStore();

        assertEquals(AutostartSetting.STOPPED, bundleStore.getAutostart());

        store.stop();
    }

    @Test
    public void testSystemDataRoot() throws Exception {
        Store store = createStore(clock);

        store.start();

        BundleStore bundleStore = store.obtainSystemBundleStore();
        assertNotNull(bundleStore);

        File file = new File(bundleStore.getDataRoot(), "test.data");
        assertFalse(file.exists());

        OutputStream out = new FileOutputStream(file);
        out.write(1);
        out.write(2);
        out.write(3);
        out.close();
        assertTrue(file.exists());

        store.stop();

        store = createStore(clock);

        store.start();

        bundleStore = store.obtainSystemBundleStore();

        assertEquals(AutostartSetting.STOPPED, bundleStore.getAutostart());

        file = new File(bundleStore.getDataRoot(), "test.data");
        assertTrue(file.exists());

        InputStream in = new FileInputStream(file);
        assertEquals(1, in.read());
        assertEquals(2, in.read());
        assertEquals(3, in.read());
        in.close();

        assertTrue(file.exists());

        store.stop();

        store.clear();

        store = createStore(clock);

        store.start();

        assertFalse(file.exists());

        store.stop();
    }

    @Test
    public void testAllocateBundleStore() throws Exception {
        Store store = createStore(clock);

        store.start();

        try {
            store.allocateBundleStore(0, "Test");
            fail("Should not be able to allocate system bundle store using this method");
        } catch (BundleException e) {
            // The exception is the expected result.
        }

        try {
            store.allocateBundleStore(-1, "Test");
            fail("Should not be able to use invalid bundle id");
        } catch (BundleException e) {
            // The exception is the expected result.
        }

        try {
            store.allocateBundleStore(1, null);
            fail("Should not be able to use null location");
        } catch (BundleException e) {
            // The exception is the expected result.
        }

        BundleStore bundleStore = store.allocateBundleStore(1, "First Bundle");

        try {
            store.allocateBundleStore(1, "Another Try");
            fail("Should not be able to re-allocate bundle");
        } catch (BundleException e) {
            // The exception is the expected result.
        }

        assertNotNull(bundleStore);
        assertEquals(1, bundleStore.getBundleId());
        assertEquals("First Bundle", bundleStore.getLocation());

        assertEquals(clock.millis(), bundleStore.getLastModified());
        clock.advance(Duration.ofMillis(10));
        bundleStore.markModified();
        assertEquals(clock.millis(), bundleStore.getLastModified());

        assertEquals(AutostartSetting.STOPPED, bundleStore.getAutostart());
        bundleStore.setAutoStart(AutostartSetting.EAGER);
        assertEquals(AutostartSetting.EAGER, bundleStore.getAutostart());

        store.stop();
    }

    @Test
    public void testBundleStorePersistence() throws Exception {
        Store store = createStore(clock);

        store.start();

        BundleStore bundleStore = store.allocateBundleStore(1, "First Bundle");

        assertEquals(AutostartSetting.STOPPED, bundleStore.getAutostart());
        bundleStore.setAutoStart(AutostartSetting.EAGER);
        assertEquals(AutostartSetting.EAGER, bundleStore.getAutostart());

        store.stop();

        store = createStore(clock);

        store.start();

        List<BundleStore> list = store.loadBundleStores();
        assertFalse(list.isEmpty());
        assertEquals(1, list.size());

        bundleStore = list.get(0);

        assertEquals(1, bundleStore.getBundleId());
        assertEquals("First Bundle", bundleStore.getLocation());
        assertEquals(AutostartSetting.EAGER, bundleStore.getAutostart());

        store.stop();

        store.clear();

        store = createStore(clock);

        store.start();

        list = store.loadBundleStores();
        assertTrue(list.isEmpty());

        store.allocateBundleStore(1, "First Bundle");

        list = store.loadBundleStores();
        assertFalse(list.isEmpty());

        store.removeBundleStore(1);

        list = store.loadBundleStores();
        assertTrue(list.isEmpty());

        store.stop();
    }

    @Test
    public void testArchiveStore() throws Exception {
        Store store = createStore(clock);

        Papoose framework = new Papoose(store, new ScheduledThreadPoolExecutor(10));

        store.start();

        ArchiveStore archiveStore =
                store.allocateArchiveStore(
                        framework, 1, new FileInputStream(new File("./target/bundle.jar")));

        checkArchiveStore(archiveStore, framework);

        store.stop();
    }

    @Test
    public void testLoadArchiveStore() throws Exception {
        Store store = createStore(clock);

        Papoose framework = new Papoose(store, new ScheduledThreadPoolExecutor(10));

        store.start();

        ArchiveStore archiveStore =
                store.allocateArchiveStore(
                        framework, 1, new FileInputStream(new File("./target/bundle.jar")));

        checkArchiveStore(archiveStore, framework);

        store.stop();

        store = createStore(clock);

        store.start();

        checkArchiveStore(store.loadArchiveStore(framework, 1), framework);

        store.clear();

        try {
            store.loadArchiveStore(framework, 1);
            fail("The archive should no longer exist");
        } catch (BundleException e) {
            // The exception is the expected result.
        }

        store.stop();

        store = createStore(clock);

        store.start();

        try {
            store.loadArchiveStore(framework, 1);
            fail("The archive should no longer exist");
        } catch (BundleException e) {
            // The exception is the expected result.
        }

        store.stop();
    }

    @Test
    public void failedAllocateArchiveStoreKeepsOlderGenerationCurrent() throws Exception {
        Store store = createStore(clock);
        Papoose framework = new Papoose(store, new ScheduledThreadPoolExecutor(10));
        store.start();
        File bundleJar = new File("./target/bundle.jar");
        store.allocateArchiveStore(framework, 1, new FileInputStream(bundleJar));
        byte[] bytes = "not a jar".getBytes(StandardCharsets.UTF_8);

        try {
            store.allocateArchiveStore(framework, 1, new ByteArrayInputStream(bytes));
            fail("Bytes that are not a jar must not give an archive store");
        } catch (BundleException | RuntimeException expected) {
            // The archive is not valid.
        }

        ArchiveStore archiveStore =
                store.allocateArchiveStore(framework, 1, new FileInputStream(bundleJar));
        assertEquals(1, archiveStore.getGeneration());

        store.stop();
    }

    @Test
    public void removeArchiveStoreMakesOlderGenerationCurrent() throws Exception {
        Store store = createStore(clock);
        Papoose framework = new Papoose(store, new ScheduledThreadPoolExecutor(10));
        store.start();
        File bundleJar = new File("./target/bundle.jar");
        store.allocateArchiveStore(framework, 1, new FileInputStream(bundleJar));
        store.allocateArchiveStore(framework, 1, new FileInputStream(bundleJar));

        store.removeArchiveStore(1, 1);

        ArchiveStore archiveStore = store.loadArchiveStore(framework, 1);
        checkArchiveStore(archiveStore, framework);

        store.stop();
    }

    /**
     * Checks that an archive store holds the contents of the test bundle.
     *
     * @param archiveStore the archive store to check
     * @param framework the framework under test
     * @throws Exception if a check cannot run
     */
    protected void checkArchiveStore(ArchiveStore archiveStore, Papoose framework)
            throws Exception {
        assertNotNull(archiveStore);
        assertEquals(1, archiveStore.getBundleId());
        assertEquals(0, archiveStore.getGeneration());
        assertEquals("org.papoose.test.bundles.test-bundle", archiveStore.getBundleSymbolicName());
        assertEquals("com.acme.impl.Activator", archiveStore.getBundleActivatorClass());
        assertEquals(new Version(1, 1, 0), archiveStore.getBundleVersion());

        List<String> classPath = archiveStore.getBundleClassPath();
        assertNotNull(classPath);
        assertEquals(1, classPath.size());
        assertEquals(".", classPath.get(0));

        Attributes attributes = archiveStore.getAttributes();
        assertNotNull(attributes);

        assertNotNull(archiveStore.getBundleNativeCodeList());
        assertEquals(0, archiveStore.getBundleNativeCodeList().size());
        assertNotNull(archiveStore.getBundleRequiredExecutionEnvironment());
        assertEquals(0, archiveStore.getBundleRequiredExecutionEnvironment().size());
        assertNull(archiveStore.getBundleUpdateLocation());
        assertNull(archiveStore.getCertificates());
        assertEquals(framework.getFrameworkName(), archiveStore.getFrameworkName());
        assertNotNull(archiveStore.getDynamicDescriptions());
        assertEquals(0, archiveStore.getDynamicDescriptions().size());

        Map<String, Object> map = new HashMap<>();
        map.put("bundle-version", new Version(1, 1, 0));
        map.put("bundle-symbolic-name", "org.papoose.test.bundles.test-bundle");
        map.put("version", new Version(0, 0, 0));

        List<ExportDescription> exportDescriptions = archiveStore.getExportDescriptions();
        assertNotNull(exportDescriptions);
        assertEquals(1, exportDescriptions.size());
        assertEquals(
                new ExportDescription(Collections.singleton("com.acme.api"), map),
                exportDescriptions.get(0));

        assertNull(archiveStore.getFragmentDescription());
        assertEquals(
                new LazyActivationDescription(false), archiveStore.getLazyActivationDescription());
        assertNotNull(archiveStore.getRequireDescriptions());
        assertEquals(0, archiveStore.getRequireDescriptions().size());
        assertFalse(archiveStore.isLazyActivationPolicy());
        assertFalse(archiveStore.isSingleton());

        Enumeration<URL> entries = archiveStore.findEntries("com/acme/pvt", "*.class", false, true);
        int count = 0;
        while (entries.hasMoreElements()) {
            entries.nextElement();
            count++;
        }
        assertEquals(2, count);

        entries = archiveStore.findEntries("com", "*.class", false, true);
        count = 0;
        while (entries.hasMoreElements()) {
            entries.nextElement();
            count++;
        }
        assertEquals(6, count);

        entries = archiveStore.findEntries("/", "*.class", false, true);
        count = 0;
        while (entries.hasMoreElements()) {
            entries.nextElement();
            count++;
        }
        assertEquals(6, count);

        entries = archiveStore.findEntries("com/acme", "*", false, false);
        count = 0;
        while (entries.hasMoreElements()) {
            entries.nextElement();
            count++;
        }
        assertEquals(1, count);

        entries = archiveStore.findEntries("", "*", false, true);
        count = 0;
        while (entries.hasMoreElements()) {
            entries.nextElement();
            count++;
        }
        assertEquals(17, count);

        entries = archiveStore.findEntries("/", "*", true, true);
        count = 0;
        while (entries.hasMoreElements()) {
            entries.nextElement();
            count++;
        }
        assertEquals(30, count);

        entries = archiveStore.findEntries("com/acme", "*", true, true);
        count = 0;
        while (entries.hasMoreElements()) {
            entries.nextElement();
            count++;
        }
        assertEquals(13, count);

        assertTrue(
                compare(
                        new FileInputStream(new File("./target/bundle.jar")),
                        archiveStore.getInputStreamForCodeSource()));

        assertEquals(
                22,
                count(archiveStore.getInputStreamForResource(0, "com/acme/resource/camera.xml")));
        assertEquals(
                22, count(archiveStore.getInputStreamForEntry("com/acme/resource/camera.xml")));
    }

    /**
     * Compares two streams byte by byte.
     *
     * @param first the first stream
     * @param second the second stream
     * @return {@code true} if both streams hold the same bytes, {@code false} if the bytes differ
     *     or a read fails
     */
    protected boolean compare(InputStream first, InputStream second) {
        try {
            int i1;
            int i2;
            while (true) {
                i1 = first.read();
                i2 = second.read();

                if (i1 != i2) {
                    return false;
                }
                if (i1 < 0) {
                    return true;
                }
            }
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Counts the bytes of a stream.
     *
     * @param in the stream to read
     * @return the number of bytes read before the end of the stream or a read failure
     */
    protected int count(InputStream in) {
        int count = 0;

        try {
            while (in.read() >= 0) {
                count++;
            }
        } catch (IOException ignore) {
            // A read failure ends the count.
        }

        return count;
    }
}
