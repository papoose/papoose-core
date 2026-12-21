// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.jarWithEntry;
import static org.papoose.framework.launch.TestBundles.manifest;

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
import org.osgi.framework.ServiceReference;
import org.osgi.framework.Version;
import org.osgi.framework.launch.Framework;
import org.osgi.service.packageadmin.PackageAdmin;
import org.osgi.service.packageadmin.RequiredBundle;

import java.io.InputStream;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

/** Tests the class space of a bundle that has a {@code Require-Bundle} header. */
public class RequireBundleWiringTest {
    private static final String FRAMEWORK_IMPORT = "org.osgi.framework;version=\"[1.5,2)\"";
    private static final String USES_FRAMEWORK = ";uses:=\"org.osgi.framework\"";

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
