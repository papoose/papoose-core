// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.jarWithEntries;
import static org.papoose.framework.launch.TestBundles.jarWithEntry;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.packageAdmin;
import static org.papoose.framework.launch.TestBundles.read;
import static org.papoose.framework.launch.TestBundles.refreshAndWait;

import com.acme.fixture.Marker;
import com.acme.fixture.fragment.FragmentMarker;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.Version;
import org.osgi.framework.launch.Framework;
import org.osgi.service.packageadmin.PackageAdmin;
import org.osgi.service.packageadmin.RequiredBundle;

import java.io.InputStream;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

/** Tests the class space of a bundle that has a {@code Require-Bundle} header. */
public class RequireBundleWiringTest {
    private static final String FRAMEWORK_IMPORT = "org.osgi.framework;version=\"[1.5,2)\"";
    private static final String USES_FRAMEWORK = ";uses:=\"org.osgi.framework\"";
    private static final Map<String, String> NO_ENTRIES = Collections.emptyMap();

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
    public void requiringBundleGetsItsImportedPackages() throws Exception {
        Bundle exporter = installExporter("exporter", Marker.class);
        exporter.start();
        Bundle requirer = installRequirer("exporter");

        requirer.start();

        assertSame(BundleActivator.class, requirer.loadClass(BundleActivator.class.getName()));
    }

    @Test(timeout = 60000)
    public void requiringBundleGetsEachRequiredBundle() throws Exception {
        Bundle first = installExporter("first", Marker.class);
        first.start();
        Bundle second = installExporter("second", FragmentMarker.class);
        second.start();
        Bundle requirer = installRequirer("first,second");

        requirer.start();

        assertSame(
                first.loadClass(Marker.class.getName()),
                requirer.loadClass(Marker.class.getName()));
        assertSame(
                second.loadClass(FragmentMarker.class.getName()),
                requirer.loadClass(FragmentMarker.class.getName()));
    }

    /** A private requirement does not re-export the packages that it makes available. */
    @Test(timeout = 60000)
    public void requiringBundleGetsReExportOfBundleResolvedWithIt() throws Exception {
        Bundle exporter = installExporter("exporter", Marker.class);
        install("bridge", "exporter;visibility:=reexport", null, NO_ENTRIES);
        Bundle requirer = install("requirer", "bridge", null, NO_ENTRIES);

        requirer.start();

        String name = Marker.class.getName();
        assertSame(exporter.loadClass(name), requirer.loadClass(name));

        Bundle client = install("client", "requirer", null, NO_ENTRIES);
        client.start();
        assertThrows(ClassNotFoundException.class, () -> client.loadClass(name));
    }

    /**
     * Only the re-exported packages of a resolved bundle are visible through a second re-export.
     */
    @Test(timeout = 60000)
    public void requiringBundleGetsOnlyReExportsOfResolvedBundle() throws Exception {
        Bundle exporter = installExporter("exporter", Marker.class);
        installExporter("hidden", FragmentMarker.class);
        Bundle bridge = install("bridge", "exporter;visibility:=reexport,hidden", null, NO_ENTRIES);
        bridge.start();
        install("second", "exporter,bridge;visibility:=reexport", null, NO_ENTRIES);
        Bundle requirer = installRequirer("second");

        requirer.start();

        String name = Marker.class.getName();
        assertSame(exporter.loadClass(name), requirer.loadClass(name));
        String hidden = FragmentMarker.class.getName();
        assertThrows(ClassNotFoundException.class, () -> requirer.loadClass(hidden));
    }

    /** A bundle that resolves during a dynamic import can use the re-exports of the importer. */
    @Test(timeout = 60000)
    public void dynamicImportKeepsTheReExportsOfTheImporter() throws Exception {
        Bundle exporter = installExporter("exporter", Marker.class);
        Bundle importer = installDynamicImporter("exporter;visibility:=reexport");
        importer.start();
        String packageName = FragmentMarker.class.getPackage().getName();
        Bundle requirer =
                install("requirer", "importer", packageName, NO_ENTRIES, FragmentMarker.class);

        String importedName = FragmentMarker.class.getName();
        Class<?> imported = importer.loadClass(importedName);
        assertEquals(Bundle.RESOLVED, requirer.getState());
        assertSame(requirer.loadClass(importedName), imported);

        String name = Marker.class.getName();
        assertSame(exporter.loadClass(name), requirer.loadClass(name));
    }

    /** A refresh of a bundle that stops a re-export removes the package from its clients. */
    @Test(timeout = 60000)
    public void refreshRemovesReExportFromRequirer() throws Exception {
        installCycleMember("exporter", null, "test.resources");
        Bundle bridge = install("bridge", "exporter;visibility:=reexport", null, NO_ENTRIES);
        bridge.start();
        Bundle requirer = installRequirer("bridge");
        requirer.start();

        String resource = "test/resources/resource.txt";
        assertNotNull(requirer.getResource(resource));

        Manifest replacement = manifest("bridge", "1.1.0");
        Attributes attributes = replacement.getMainAttributes();
        attributes.putValue("Require-Bundle", "exporter");
        InputStream bundleJar = jar(replacement);
        bridge.update(bundleJar);
        PackageAdmin admin = packageAdmin(context);
        assertTrue(refreshAndWait(context, admin, new Bundle[] {bridge}));

        assertNotNull(bridge.getResource(resource));
        assertNull(requirer.getResource(resource));
    }

    /** A search through a cycle of re-exports visits each bundle once in depth-first order. */
    @Test(timeout = 60000)
    public void reExportCycleKeepsRequireBundleOrder() throws Exception {
        install("a", "b;visibility:=reexport", null, NO_ENTRIES);
        installCycleMember("b", "a;visibility:=reexport,c;visibility:=reexport", "test.resources");
        installCycleMember("c", null, "test.resources");
        installCycleMember("d", null, "test.resources");
        Bundle requirer = installRequirer("a,d");

        requirer.start();

        List<String> contents = readAll(requirer, "test/resources/resource.txt");
        assertEquals(Arrays.asList("c", "b", "d"), contents);
    }

    @Test(timeout = 60000)
    public void bundlesThatRequireEachOtherResolve() throws Exception {
        Bundle b =
                installCycleMember(
                        "b",
                        null,
                        "test.resources;mandatory:=\"version,attr\";version=\"1.0.0\";attr=\"foo\"");
        Bundle c = installCycleMember("c", "a", "test.resources");
        Bundle a =
                installCycleMember(
                        "a",
                        "c;visibility:=\"reexport\",b;visibility:=\"reexport\"",
                        "test.resources");
        Bundle i = installCycleMember("i", "a", null);

        b.start();
        c.start();
        a.start();
        i.start();

        assertEquals(Bundle.ACTIVE, i.getState());
    }

    @Test(timeout = 60000)
    public void bundleRequiresResolvedBundleWithTwoVersionsAndHostWithFragment() throws Exception {
        Manifest fragmentManifest = manifest("fragment");
        fragmentManifest.getMainAttributes().putValue("Fragment-Host", "host");
        fragmentManifest.getMainAttributes().putValue("Import-Package", FRAMEWORK_IMPORT);
        InputStream fragmentJar = jarWithEntry(fragmentManifest, "fragment.txt", "fragment");
        context.installBundle("test:fragment", fragmentJar);
        Bundle oldExporter = installVersionedExporter("1.0");
        oldExporter.start();
        Bundle newExporter = installVersionedExporter("1.1");
        newExporter.start();
        Manifest hostManifest = manifest("host");
        hostManifest
                .getMainAttributes()
                .putValue("Import-Package", FRAMEWORK_IMPORT + ",test.host");
        hostManifest.getMainAttributes().putValue("Export-Package", "test.host" + USES_FRAMEWORK);
        InputStream hostJar = jarWithEntry(hostManifest, "test/host/host.txt", "host");
        Bundle host = context.installBundle("test:host", hostJar);
        host.start();
        Manifest requirerManifest = manifest("requirer");
        Attributes requirerAttributes = requirerManifest.getMainAttributes();
        requirerAttributes.putValue("Require-Bundle", "exporter, host");
        requirerAttributes.putValue("Export-Package", "test.requirer" + USES_FRAMEWORK);
        requirerAttributes.putValue("Import-Package", FRAMEWORK_IMPORT + ",test.requirer");
        InputStream requirerJar =
                jarWithEntry(requirerManifest, "test/requirer/requirer.txt", "requirer");
        Bundle requirer = context.installBundle("test:requirer", requirerJar);

        requirer.start();

        assertEquals(Bundle.ACTIVE, requirer.getState());
    }

    @Test(timeout = 60000)
    public void requiringBundleGetsHighestVersionOfRequiredBundle() throws Exception {
        ServiceReference reference = context.getServiceReference(PackageAdmin.class.getName());
        PackageAdmin packageAdmin = (PackageAdmin) context.getService(reference);

        for (int i = 0; i < 8; i++) {
            String name = "r" + i;
            Bundle oldBundle = installRequired(name, "1.0.0");
            Bundle newBundle = installRequired(name, "1.1.0");
            assertTrue(packageAdmin.resolveBundles(new Bundle[] {oldBundle, newBundle}));
            Manifest manifest = manifest("q" + i);
            manifest.getMainAttributes().putValue("Require-Bundle", name);
            InputStream bundleJar = jar(manifest);
            Bundle requiring = context.installBundle("test:q" + i, bundleJar);
            assertTrue(packageAdmin.resolveBundles(new Bundle[] {requiring}));

            RequiredBundle[] requiredBundles = packageAdmin.getRequiredBundles(name);

            assertNotNull(requiredBundles);
            assertEquals(2, requiredBundles.length);
            for (RequiredBundle requiredBundle : requiredBundles) {
                if (new Version("1.1.0").equals(requiredBundle.getVersion())) {
                    assertArrayEquals(
                            new Bundle[] {requiring}, requiredBundle.getRequiringBundles());
                } else {
                    assertEquals(0, requiredBundle.getRequiringBundles().length);
                }
            }
        }
    }

    @Test(timeout = 60000)
    public void requiringBundleGetsUnresolvedRequiredBundle() throws Exception {
        Bundle exporter = installExporter("exporter", Marker.class);
        Bundle requirer = installRequirer("exporter");

        requirer.start();

        assertEquals(Bundle.RESOLVED, exporter.getState());
        assertSame(
                exporter.loadClass(Marker.class.getName()),
                requirer.loadClass(Marker.class.getName()));
    }

    @Test(timeout = 60000)
    public void requiringBundleGetsRequiredBundleQueuedByEarlierBundle() throws Exception {
        Bundle y = installExporter("y", Marker.class);
        Bundle x = install("x", "y", null, NO_ENTRIES);
        Bundle r = install("r", "x,y", null, NO_ENTRIES);

        r.start();

        Class<?> marker = y.loadClass(Marker.class.getName());
        assertSame(marker, x.loadClass(Marker.class.getName()));
        assertSame(marker, r.loadClass(Marker.class.getName()));
    }

    @Test(timeout = 60000)
    public void bundlesThatRequireEachOtherGetEachOther() throws Exception {
        Bundle a =
                install(
                        "a",
                        "c",
                        "test.resources",
                        Collections.singletonMap("test/resources/a.txt", "a"));
        Bundle c =
                install(
                        "c",
                        "a",
                        "test.resources",
                        Collections.singletonMap("test/resources/c.txt", "c"));

        c.start();

        assertNotNull(c.getResource("test/resources/a.txt"));
        assertNotNull(a.getResource("test/resources/c.txt"));
    }

    @Test(timeout = 60000)
    public void requiringBundleGetsSubstitutedPackageFromExporterOfRequiredBundle()
            throws Exception {
        Bundle x = installExporter("x", Marker.class);
        x.start();
        Manifest manifest = manifest("a");
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue("Export-Package", "com.acme.fixture;include:=Nothing");
        attributes.putValue("Import-Package", "com.acme.fixture");
        InputStream bundleJar = jar(manifest);
        Bundle a = context.installBundle("test:a", bundleJar);
        a.start();
        Bundle b = install("b", "a", null, NO_ENTRIES);

        Class<?> loaded = b.loadClass(Marker.class.getName());

        assertSame(x.loadClass(Marker.class.getName()), loaded);
        assertSame(a.loadClass(Marker.class.getName()), loaded);
    }

    @Test(timeout = 60000)
    public void requiringBundleGetsSubstitutedPackageOfRequiredBundleResolvedWithIt()
            throws Exception {
        Bundle x = installExporter("x", Marker.class);
        x.start();
        Manifest manifest = manifest("a");
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue("Export-Package", "com.acme.fixture;include:=Nothing");
        attributes.putValue("Import-Package", "com.acme.fixture");
        InputStream bundleJar = jar(manifest);
        Bundle a = context.installBundle("test:a", bundleJar);
        Bundle b = install("b", "a", null, NO_ENTRIES);

        b.start();

        assertEquals(Bundle.RESOLVED, a.getState());
        Class<?> loaded = b.loadClass(Marker.class.getName());
        assertSame(x.loadClass(Marker.class.getName()), loaded);
        assertSame(a.loadClass(Marker.class.getName()), loaded);
    }

    @Test(timeout = 60000)
    public void resourcesOfSplitPackageKeepRequireBundleOrder() throws Exception {
        Bundle first = installCycleMember("first", null, "test.resources");
        first.start();
        Bundle second = installCycleMember("second", null, "test.resources");
        second.start();
        Bundle requirer = installCycleMember("requirer", "second,first", "test.resources");

        List<String> contents = readAll(requirer, "test/resources/resource.txt");

        assertEquals(Arrays.asList("second", "first", "requirer"), contents);
    }

    @Test(timeout = 60000)
    public void resourceOfSplitPackageIsSearchedInEachRequiredBundle() throws Exception {
        Bundle first = install("first", null, "test.resources", NO_ENTRIES);
        first.start();
        Bundle second =
                install(
                        "second",
                        null,
                        "test.resources",
                        Collections.singletonMap("test/resources/second.txt", "second"));
        second.start();
        Bundle requirer = install("requirer", "first,second", null, NO_ENTRIES);

        assertNotNull(requirer.getResource("test/resources/second.txt"));
    }

    @Test(timeout = 60000)
    public void requiringBundleFindsOwnResourceOfSplitPackage() throws Exception {
        Bundle first = install("first", null, "test.resources", NO_ENTRIES);
        first.start();
        Bundle requirer =
                install(
                        "requirer",
                        "first",
                        "test.resources",
                        Collections.singletonMap("test/resources/own.txt", "own"));

        assertNotNull(requirer.getResource("test/resources/own.txt"));
    }

    @Test(timeout = 60000)
    public void requireCycleSearchEnds() throws Exception {
        Bundle a = install("a", "c", "com.acme.fixture", NO_ENTRIES, Marker.class);
        Bundle c = install("c", "a", "com.acme.fixture", NO_ENTRIES);

        c.start();

        assertSame(a.loadClass(Marker.class.getName()), c.loadClass(Marker.class.getName()));
        try {
            c.loadClass("com.acme.fixture.Missing");
            fail("Loaded a missing class");
        } catch (ClassNotFoundException expected) {
            // No bundle of the cycle has the class.
        }
        assertNull(c.getResource("com/acme/fixture/missing.txt"));
    }

    @Test(timeout = 60000)
    public void requireCycleSearchVisitsEachBundleOnce() throws Exception {
        Bundle a = installCycleMember("a", "b,c", "test.resources");
        installCycleMember("b", null, "test.resources");
        installCycleMember("c", "d", "test.resources");
        installCycleMember("d", "a", "test.resources");

        a.start();

        List<String> contents = readAll(a, "test/resources/resource.txt");
        assertEquals(Arrays.asList("b", "d", "c", "a"), contents);
    }

    @Test(timeout = 60000)
    public void optionalEntryWithoutCandidateKeepsLaterEntries() throws Exception {
        Bundle y = installExporter("y", Marker.class);
        Bundle r = install("r", "missing;resolution:=optional,y", null, NO_ENTRIES);

        r.start();

        assertSame(y.loadClass(Marker.class.getName()), r.loadClass(Marker.class.getName()));
    }

    @Test(timeout = 60000)
    public void optionalEntryWithoutCandidateKeepsLaterMandatoryEntry() throws Exception {
        Bundle r = install("r", "missing;resolution:=optional,alsoMissing", null, NO_ENTRIES);

        try {
            r.start();
            fail("Resolved a bundle without its mandatory required bundle");
        } catch (BundleException expected) {
            // The mandatory required bundle is missing.
        }
        assertEquals(Bundle.INSTALLED, r.getState());
    }

    @Test(timeout = 60000)
    public void optionalEntryThatCannotResolveKeepsLaterEntries() throws Exception {
        Manifest manifest = manifest("x");
        manifest.getMainAttributes().putValue("Import-Package", "test.missing");
        InputStream bundleJar = jar(manifest);
        Bundle x = context.installBundle("test:x", bundleJar);
        Bundle y = installExporter("y", Marker.class);
        Bundle r = install("r", "x;resolution:=optional,y", null, NO_ENTRIES);

        r.start();

        assertEquals(Bundle.INSTALLED, x.getState());
        assertSame(y.loadClass(Marker.class.getName()), r.loadClass(Marker.class.getName()));
    }

    @Test(timeout = 60000)
    public void requiringBundleGetsFragmentExportOfRequiredBundleResolvedWithIt() throws Exception {
        Manifest fragmentManifest = manifest("f");
        Attributes fragmentAttributes = fragmentManifest.getMainAttributes();
        fragmentAttributes.putValue("Fragment-Host", "h");
        String fragmentPackage = FragmentMarker.class.getPackage().getName();
        fragmentAttributes.putValue("Export-Package", fragmentPackage);
        InputStream fragmentJar = jar(fragmentManifest, FragmentMarker.class);
        context.installBundle("test:f", fragmentJar);
        Bundle h = install("h", null, null, NO_ENTRIES);
        Bundle r = install("r", "h", null, NO_ENTRIES);

        r.start();

        assertEquals(Bundle.RESOLVED, h.getState());
        assertSame(
                h.loadClass(FragmentMarker.class.getName()),
                r.loadClass(FragmentMarker.class.getName()));
    }

    @Test(timeout = 60000)
    public void classOfSplitPackageKeepsRequireBundleOrder() throws Exception {
        Bundle first = install("first", null, "com.acme.fixture", NO_ENTRIES, Marker.class);
        first.start();
        Bundle second = install("second", null, "com.acme.fixture", NO_ENTRIES, Marker.class);
        second.start();
        Bundle secondFirst = install("sf", "second,first", null, NO_ENTRIES);
        Bundle firstSecond = install("fs", "first,second", null, NO_ENTRIES);

        Class<?> fromSecondFirst = secondFirst.loadClass(Marker.class.getName());
        Class<?> fromFirstSecond = firstSecond.loadClass(Marker.class.getName());

        assertSame(second.loadClass(Marker.class.getName()), fromSecondFirst);
        assertSame(first.loadClass(Marker.class.getName()), fromFirstSecond);
    }

    @Test(timeout = 60000)
    public void classOfSplitPackageIsSearchedInEachRequiredBundle() throws Exception {
        Bundle first = install("first", null, "com.acme.fixture", NO_ENTRIES);
        first.start();
        Bundle second = install("second", null, "com.acme.fixture", NO_ENTRIES, Marker.class);
        second.start();
        Bundle requirer = install("requirer", "first,second", null, NO_ENTRIES);

        Class<?> loaded = requirer.loadClass(Marker.class.getName());

        assertSame(second.loadClass(Marker.class.getName()), loaded);
    }

    @Test(timeout = 60000)
    public void classLoadInRequireCycleTakesNoLockOfOtherClassLoader() throws Exception {
        String fragmentPackage = FragmentMarker.class.getPackage().getName();
        Bundle a = install("a", "c", "com.acme.fixture", NO_ENTRIES, Marker.class);
        Bundle c = install("c", "a", fragmentPackage, NO_ENTRIES, FragmentMarker.class);
        c.start();
        Class<?> marker = a.loadClass(Marker.class.getName());
        ClassLoader loaderOfA = marker.getClassLoader();
        ExecutorService executor = Executors.newSingleThreadExecutor();

        try {
            Future<Class<?>> load;
            Class<?> loaded;
            synchronized (loaderOfA) {
                load = executor.submit(() -> c.loadClass(Marker.class.getName()));
                loaded = load.get(10, TimeUnit.SECONDS);
            }

            assertSame(marker, loaded);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test(timeout = 60000)
    public void dynamicImportDoesNotResolveOptionalRequiredBundle() throws Exception {
        Bundle exporter = installExporter("exporter", Marker.class);
        Bundle importer = installDynamicImporter("x;resolution:=optional");
        importer.start();
        Bundle x = install("x", null, "test.x", NO_ENTRIES);

        Class<?> loaded = importer.loadClass(Marker.class.getName());

        assertSame(exporter.loadClass(Marker.class.getName()), loaded);
        assertEquals(Bundle.INSTALLED, x.getState());
    }

    private static List<String> readAll(Bundle bundle, String name) throws Exception {
        List<String> result = new ArrayList<>();
        Enumeration<?> urls = bundle.getResources(name);
        while (urls != null && urls.hasMoreElements()) {
            URL url = (URL) urls.nextElement();
            result.add(read(url));
        }

        return result;
    }

    private Bundle install(
            String symbolicName,
            String requires,
            String exports,
            Map<String, String> entries,
            Class<?>... classes)
            throws Exception {
        Manifest manifest = manifest(symbolicName);
        Attributes attributes = manifest.getMainAttributes();
        if (requires != null) {
            attributes.putValue("Require-Bundle", requires);
        }
        if (exports != null) {
            attributes.putValue("Export-Package", exports);
        }
        InputStream bundleJar = jarWithEntries(manifest, entries, classes);

        return context.installBundle("test:" + symbolicName, bundleJar);
    }

    private Bundle installDynamicImporter(String requires) throws Exception {
        Manifest manifest = manifest("importer");
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue("Require-Bundle", requires);
        attributes.putValue("DynamicImport-Package", "*");
        InputStream bundleJar = jar(manifest);

        return context.installBundle("test:importer", bundleJar);
    }

    private Bundle installRequired(String symbolicName, String version) throws Exception {
        Manifest manifest = manifest(symbolicName, version);
        manifest.getMainAttributes().putValue("Export-Package", "test." + symbolicName);
        InputStream bundleJar = jar(manifest);

        return context.installBundle("test:" + symbolicName + "-" + version, bundleJar);
    }

    private Bundle installVersionedExporter(String version) throws Exception {
        Manifest manifest = manifest("exporter", version);
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue("Import-Package", FRAMEWORK_IMPORT);
        attributes.putValue(
                "Export-Package", "test.exporter" + USES_FRAMEWORK + ";version=" + version);
        InputStream bundleJar = jarWithEntry(manifest, "test/exporter/exporter.txt", version);

        return context.installBundle("test:exporter-" + version, bundleJar);
    }

    private Bundle installCycleMember(String symbolicName, String requires, String exports)
            throws Exception {
        Manifest manifest = manifest(symbolicName);
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue("Import-Package", "org.osgi.framework");
        if (requires != null) {
            attributes.putValue("Require-Bundle", requires);
        }
        if (exports != null) {
            attributes.putValue("Export-Package", exports);
        }
        InputStream bundleJar = jarWithEntry(manifest, "test/resources/resource.txt", symbolicName);

        return context.installBundle("test:" + symbolicName, bundleJar);
    }

    private Bundle installExporter(String symbolicName, Class<?> exported) throws Exception {
        Manifest manifest = manifest(symbolicName);
        String packageName = exported.getPackage().getName();
        manifest.getMainAttributes().putValue("Export-Package", packageName);
        InputStream bundleJar = jar(manifest, exported);

        return context.installBundle("test:" + symbolicName, bundleJar);
    }

    private Bundle installRequirer(String requiredBundles) throws Exception {
        Manifest manifest = manifest("requirer");
        manifest.getMainAttributes().putValue("Require-Bundle", requiredBundles);
        manifest.getMainAttributes().putValue("Import-Package", "org.osgi.framework");
        InputStream bundleJar = jar(manifest);

        return context.installBundle("test:requirer", bundleJar);
    }
}
