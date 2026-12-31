// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.jarWithEntries;
import static org.papoose.framework.launch.TestBundles.jarWithEntry;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.BootNotification;
import com.acme.fixture.Marker;
import com.acme.fixture.NotificationTypeSource;
import com.acme.fixture.PanelSource;
import com.sun.nio.sctp.Notification;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.launch.Framework;

import java.io.InputStream;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.util.Collections;
import java.util.Iterator;
import java.util.Map;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.concurrent.Callable;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

/** Tests the order in which a bundle class loader searches for a class or a resource. */
public class ClassSearchOrderTest {
    private static final String MARKER_PACKAGE = Marker.class.getPackage().getName();

    /** An interface on the boot class path that the system bundle does not export. */
    private static final String HIDDEN_BOOT_INTERFACE = "sun.misc.SignalHandler";

    /** The package of {@link #HIDDEN_BOOT_INTERFACE}. */
    private static final String HIDDEN_BOOT_PACKAGE = "sun.misc";

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Framework framework;
    private BundleContext context;

    @Before
    public void setUp() throws Exception {
        framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        context = framework.getBundleContext();
    }

    @After
    public void tearDown() throws Exception {
        framework.stop();
        framework.waitForStop(0);
    }

    @Test(timeout = 60000)
    public void classThatTheExportFilterExcludesIsNotLoadedFromTheImporter() throws Exception {
        Manifest exporterManifest = manifest("exporter");
        exporterManifest
                .getMainAttributes()
                .putValue("Export-Package", MARKER_PACKAGE + ";exclude:=Marker");
        InputStream exporterJar = jar(exporterManifest, Marker.class);
        Bundle exporter = context.installBundle("test:exporter", exporterJar);

        Manifest importerManifest = manifest("importer");
        importerManifest.getMainAttributes().putValue("Import-Package", MARKER_PACKAGE);
        InputStream importerJar = jar(importerManifest, Marker.class);
        Bundle importer = context.installBundle("test:importer", importerJar);

        exporter.start();
        importer.start();

        assertClassIsNotFound(importer, Marker.class.getName());
    }

    @Test(timeout = 60000)
    public void packageOfRequiredBundleIsNotImportedDynamically() throws Exception {
        Manifest requiredManifest = manifest("b");
        requiredManifest.getMainAttributes().putValue("Export-Package", MARKER_PACKAGE);
        InputStream requiredJar = jar(requiredManifest);
        Bundle required = context.installBundle("test:b", requiredJar);

        Manifest exporterManifest = manifest("a");
        exporterManifest.getMainAttributes().putValue("Export-Package", MARKER_PACKAGE);
        InputStream exporterJar = jar(exporterManifest, Marker.class);
        Bundle exporter = context.installBundle("test:a", exporterJar);

        Manifest importerManifest = manifest("importer");
        Attributes importerAttributes = importerManifest.getMainAttributes();
        importerAttributes.putValue("Require-Bundle", "b");
        importerAttributes.putValue(
                "DynamicImport-Package", MARKER_PACKAGE + ";bundle-symbolic-name=a");
        InputStream importerJar = jar(importerManifest);
        Bundle importer = context.installBundle("test:importer", importerJar);

        required.start();
        exporter.start();
        importer.start();

        assertClassIsNotFound(importer, Marker.class.getName());
    }

    @Test(timeout = 60000)
    public void resourceOfDynamicImportIsFound() throws Exception {
        String path = MARKER_PACKAGE.replace('.', '/') + "/data.txt";

        Manifest exporterManifest = manifest("exporter");
        exporterManifest.getMainAttributes().putValue("Export-Package", MARKER_PACKAGE);
        InputStream exporterJar = jarWithEntry(exporterManifest, path, "data");
        Bundle exporter = context.installBundle("test:exporter", exporterJar);

        Manifest importerManifest = manifest("importer");
        importerManifest.getMainAttributes().putValue("DynamicImport-Package", MARKER_PACKAGE);
        InputStream importerJar = jar(importerManifest);
        Bundle importer = context.installBundle("test:importer", importerJar);

        exporter.start();
        importer.start();

        URL resource = importer.getResource(path);

        assertNotNull(resource);
        assertEquals("data", TestBundles.read(resource));
    }

    @Test(timeout = 60000)
    public void bootClassPathCodeGetsNoHiddenBootClassThroughABundleClassLoader() throws Exception {
        Class<?> hidden = Class.forName(HIDDEN_BOOT_INTERFACE);

        Manifest bundleManifest = manifest("plain");
        InputStream bundleJar = jar(bundleManifest, Marker.class);
        Bundle bundle = context.installBundle("test:plain", bundleJar);

        try {
            newProxy(bundle, hidden);
            fail("The bundle class loader gave " + HIDDEN_BOOT_INTERFACE);
        } catch (IllegalArgumentException expected) {
            // The interface is not visible from the bundle class loader.
        }
    }

    @Test(timeout = 60000)
    public void bundleClassDoesNotGetAHiddenBootClassThatBootClassPathCodeAskedFor()
            throws Exception {
        Manifest bundleManifest = manifest("plain");
        InputStream bundleJar = jar(bundleManifest, Marker.class, NotificationTypeSource.class);
        Bundle bundle = context.installBundle("test:plain", bundleJar);

        try {
            newProxy(bundle, Notification.class);
        } catch (IllegalArgumentException refused) {
            // The test examines the bundle class, not the result of the proxy request.
        }

        Class<?> sourceClass = bundle.loadClass(NotificationTypeSource.class.getName());
        Callable<?> source = (Callable<?>) sourceClass.newInstance();

        try {
            source.call();
            fail("The bundle class got an interface that the bundle does not import");
        } catch (NoClassDefFoundError expected) {
            // The interface is not visible from the bundle class loader.
        }
    }

    @Test(timeout = 60000)
    public void bootClassPathCodeGetsNoBootClassFromAnImportedPackage() throws Exception {
        installExporterOfHiddenPackage();

        assertProxyIsRefused("Import-Package", HIDDEN_BOOT_PACKAGE);
    }

    @Test(timeout = 60000)
    public void bootClassPathCodeGetsNoBootClassFromAPackageOfARequiredBundle() throws Exception {
        installExporterOfHiddenPackage();

        assertProxyIsRefused("Require-Bundle", "exporter");
    }

    @Test(timeout = 60000)
    public void bootClassPathCodeGetsNoBootClassFromAnExportedPackage() throws Exception {
        assertProxyIsRefused("Export-Package", HIDDEN_BOOT_PACKAGE);
    }

    @Test(timeout = 60000)
    public void bundleClassDoesNotLinkToAHiddenBootClassWhenBootClassPathCodeLoadsIt()
            throws Exception {
        String providerName = BootNotification.class.getName();
        Map<String, String> entries =
                Collections.singletonMap("META-INF/services/java.lang.Runnable", providerName);

        Manifest bundleManifest = manifest("provider");
        InputStream bundleJar =
                jarWithEntries(bundleManifest, entries, Marker.class, BootNotification.class);
        Bundle bundle = context.installBundle("test:provider", bundleJar);

        Class<?> marker = bundle.loadClass(Marker.class.getName());
        ClassLoader classLoader = marker.getClassLoader();
        Iterator<Runnable> providers = ServiceLoader.load(Runnable.class, classLoader).iterator();

        try {
            providers.next();
            fail("The bundle class got an interface that the bundle does not import");
        } catch (NoClassDefFoundError expected) {
            // The interface is not visible from the bundle class loader.
        }
    }

    @Test(timeout = 60000)
    public void bundleClassDoesNotLinkToHiddenBootClassesWhenBootClassPathCodeLinksIt()
            throws Exception {
        String providerName = PanelSource.class.getName();
        Map<String, String> entries =
                Collections.singletonMap(
                        "META-INF/services/java.util.concurrent.Callable", providerName);

        Manifest bundleManifest = manifest("provider");
        InputStream bundleJar =
                jarWithEntries(bundleManifest, entries, Marker.class, PanelSource.class);
        Bundle bundle = context.installBundle("test:provider", bundleJar);

        Class<?> marker = bundle.loadClass(Marker.class.getName());
        ClassLoader classLoader = marker.getClassLoader();
        Iterator<Callable> providers = ServiceLoader.load(Callable.class, classLoader).iterator();

        try {
            providers.next();
            fail("The bundle class linked to classes that the bundle does not import");
        } catch (NoClassDefFoundError | ServiceConfigurationError expected) {
            // The classes are not visible from the bundle class loader.
        }
    }

    private void installExporterOfHiddenPackage() throws Exception {
        Manifest exporterManifest = manifest("exporter");
        exporterManifest.getMainAttributes().putValue("Export-Package", HIDDEN_BOOT_PACKAGE);
        InputStream exporterJar = jar(exporterManifest);

        context.installBundle("test:exporter", exporterJar);
    }

    private void assertProxyIsRefused(String header, String value) throws Exception {
        Class<?> hidden = Class.forName(HIDDEN_BOOT_INTERFACE);

        Manifest bundleManifest = manifest("wired");
        bundleManifest.getMainAttributes().putValue(header, value);
        InputStream bundleJar = jar(bundleManifest, Marker.class);
        Bundle bundle = context.installBundle("test:wired", bundleJar);

        try {
            newProxy(bundle, hidden);
            fail("The bundle class loader gave " + HIDDEN_BOOT_INTERFACE);
        } catch (IllegalArgumentException expected) {
            // The interface is not visible from the bundle class loader.
        }
    }

    /** Lets code on the boot class path load an interface through the class loader of a bundle. */
    private static Object newProxy(Bundle bundle, Class<?> type) throws Exception {
        Class<?> marker = bundle.loadClass(Marker.class.getName());
        ClassLoader classLoader = marker.getClassLoader();
        Class<?>[] interfaces = {type};
        InvocationHandler handler = (proxy, method, arguments) -> null;

        return Proxy.newProxyInstance(classLoader, interfaces, handler);
    }

    private static void assertClassIsNotFound(Bundle bundle, String className) {
        try {
            bundle.loadClass(className);
            fail("The bundle loaded " + className);
        } catch (ClassNotFoundException expected) {
            // The search ends without a class.
        }
    }
}
