// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.startIgnoringFailure;

import com.acme.fixture.Marker;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.launch.Framework;
import org.papoose.core.PapooseConstants;
import org.papoose.core.PapooseFrameworkFactory;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.jar.Manifest;

/** Tests how the framework resolves bundles with the manifest headers of section 3.5. */
public class ResolvingMetadataTest {
    private static final String USED_PACKAGE = Marker.class.getPackage().getName();
    private static final String MISSING_PACKAGE = "com.acme.missing";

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
    public void onlyOneSingletonWithTheSameNameResolves() throws Exception {
        Bundle first = install("test:x1", manifest("x;singleton:=true", "1.0.0"));
        Bundle second = install("test:x2", manifest("x;singleton:=true", "2.0.0"));
        Bundle third = install("test:x3", manifest("x;singleton:=false", "3.0.0"));

        startIgnoringFailure(first);
        startIgnoringFailure(second);
        startIgnoringFailure(third);

        assertEquals(Bundle.ACTIVE, first.getState());
        assertEquals(Bundle.INSTALLED, second.getState());
        assertEquals(Bundle.ACTIVE, third.getState());
    }

    @Test(timeout = 60000)
    public void importerDoesNotResolveAgainstBlockedSingleton() throws Exception {
        Bundle first = install("test:x1", manifest("x;singleton:=true", "1.0.0"));
        Manifest blocked = manifest("x;singleton:=true", "2.0.0");
        blocked.getMainAttributes().putValue("Export-Package", "com.acme.p;version=2.0.0");
        Bundle second = install("test:x2", blocked);
        first.start();
        Bundle importer = installImporter("h", "com.acme.p;version=\"[2,3)\"");

        startIgnoringFailure(importer);

        assertEquals(Bundle.INSTALLED, importer.getState());
        assertEquals(Bundle.INSTALLED, second.getState());
    }

    @Test(timeout = 60000)
    public void startThrowsBundleExceptionWhenResolveFails() throws Exception {
        Manifest manifest = manifest("org.papoose.test.importer");
        manifest.getMainAttributes().putValue("Import-Package", MISSING_PACKAGE);
        Bundle importer = install("test:importer", manifest);

        assertStartFails(importer);
    }

    @Test(timeout = 60000)
    public void explicitMandatoryImportWithoutExporterFailsStart() throws Exception {
        Manifest manifest = manifest("org.papoose.test.importer");
        manifest.getMainAttributes()
                .putValue("Import-Package", MISSING_PACKAGE + ";resolution:=\"mandatory\"");
        Bundle importer = install("test:importer", manifest);

        assertStartFails(importer);

        Manifest exporter = manifest("org.papoose.test.exporter");
        exporter.getMainAttributes().putValue("Export-Package", MISSING_PACKAGE);
        install("test:exporter", exporter);
        importer.start();

        assertEquals(Bundle.ACTIVE, importer.getState());
    }

    @Test(timeout = 60000)
    public void mandatoryImportOfBootDelegatedPackageWithoutExporterFailsStart() throws Exception {
        Map<String, String> configuration = new HashMap<>();
        configuration.put(PapooseConstants.PAPOOSE_FRAMEWORK_STORE_TYPE, "MEMORY");
        configuration.put(Constants.FRAMEWORK_BOOTDELEGATION, "com.acme.boot.*");
        Framework bootDelegating = new PapooseFrameworkFactory().newFramework(configuration);
        bootDelegating.init();
        bootDelegating.start();

        try {
            Manifest manifest = manifest("org.papoose.test.importer");
            manifest.getMainAttributes().putValue("Import-Package", "com.acme.boot.api");
            BundleContext bootContext = bootDelegating.getBundleContext();
            Bundle importer = bootContext.installBundle("test:importer", jar(manifest));

            assertStartFails(importer);
        } finally {
            bootDelegating.stop();
            bootDelegating.waitForStop(0);
        }
    }

    @Test(timeout = 60000)
    public void importAttributesMustMatchExportAttributes() throws Exception {
        Manifest exporter = manifest("org.papoose.test.exporter");
        exporter.getMainAttributes()
                .putValue("Export-Package", "com.acme.m;company=\"ACME\";security=false");
        install("test:exporter", exporter);
        Bundle subset = installImporter("i1", "com.acme.m;company=ACME");
        Bundle extra = installImporter("i2", "com.acme.m;company=ACME;region=EU");
        Bundle different = installImporter("i3", "com.acme.m;company=OTHER");

        startIgnoringFailure(subset);
        startIgnoringFailure(extra);
        startIgnoringFailure(different);

        assertEquals(Bundle.ACTIVE, subset.getState());
        assertEquals(Bundle.INSTALLED, extra.getState());
        assertEquals(Bundle.INSTALLED, different.getState());
    }

    @Test(timeout = 60000)
    public void usesConstraintSelectsExporterOfUsedPackage() throws Exception {
        Bundle first = installUsedPackageExporter("a1");
        Bundle second = installUsedPackageExporter("a2");
        Bundle user = installUsesExporter();
        Bundle importer = installImporter("c", "com.acme.s," + USED_PACKAGE);

        first.start();
        second.start();
        user.start();
        importer.start();

        assertSame(second.loadClass(Marker.class.getName()), loadMarker(importer));
    }

    @Test(timeout = 60000)
    public void usesConstraintAppliesTransitively() throws Exception {
        Bundle first = installUsedPackageExporter("a1");
        Bundle second = installUsedPackageExporter("a2");
        Manifest manifest = manifest("e");
        manifest.getMainAttributes()
                .putValue(
                        "Export-Package",
                        "com.acme.s;uses:=\""
                                + USED_PACKAGE
                                + "\",com.acme.l;uses:=\"com.acme.s\","
                                + "com.acme.t;uses:=\"com.acme.l\"");
        manifest.getMainAttributes()
                .putValue("Import-Package", USED_PACKAGE + ";bundle-symbolic-name=a2");
        Bundle user = install("test:e", manifest);
        Bundle importer = installImporter("f", "com.acme.t," + USED_PACKAGE);

        first.start();
        second.start();
        user.start();
        importer.start();

        assertSame(second.loadClass(Marker.class.getName()), loadMarker(importer));
    }

    @Test(timeout = 60000)
    public void usesConstraintAppliesWhenExporterResolvesInTheSamePass() throws Exception {
        installUsedPackageExporter("a1");
        Bundle second = installUsedPackageExporter("a2");
        installUsesExporter();
        Bundle importer = installImporter("c", "com.acme.s," + USED_PACKAGE);

        importer.start();

        assertSame(second.loadClass(Marker.class.getName()), loadMarker(importer));
    }

    @Test(timeout = 60000)
    public void mandatoryAttributesMustBeDeclaredAndMatch() throws Exception {
        Manifest exporter = manifest("org.papoose.test.exporter");
        exporter.getMainAttributes()
                .putValue(
                        "Export-Package",
                        "com.acme.m;mandatory:=\"version,myattribute\";version=\"1.0.0\";"
                                + "myattribute=\"foo\"");
        install("test:exporter", exporter);
        Bundle matching = installImporter("i1", "com.acme.m;version=\"1.0.0\";myattribute=\"foo\"");
        Bundle undeclared = installImporter("i2", "com.acme.m;myattribute=\"foo\"");
        Bundle different =
                installImporter("i3", "com.acme.m;version=\"1.0.0\";myattribute=\"abc\"");

        startIgnoringFailure(matching);
        startIgnoringFailure(undeclared);
        startIgnoringFailure(different);

        assertEquals(Bundle.ACTIVE, matching.getState());
        assertEquals(Bundle.INSTALLED, undeclared.getState());
        assertEquals(Bundle.INSTALLED, different.getState());
    }

    @Test(timeout = 60000)
    public void usesConstraintConflictsWithOwnExportOfImporter() throws Exception {
        installUsedPackageExporter("a2");
        installUsesExporter();
        Manifest manifest = manifest("g");
        manifest.getMainAttributes().putValue("Export-Package", USED_PACKAGE);
        manifest.getMainAttributes().putValue("Import-Package", "com.acme.s");
        Bundle importer = install("test:g", manifest);

        startIgnoringFailure(importer);

        assertEquals(Bundle.INSTALLED, importer.getState());
    }

    @Test(timeout = 60000)
    public void usesConstraintAppliesToPackageThatFragmentOfExporterExports() throws Exception {
        Bundle used = installUsedPackageExporter("a2");
        Manifest hostManifest = manifest("hf");
        hostManifest
                .getMainAttributes()
                .putValue("Export-Package", "com.acme.s;uses:=\"" + USED_PACKAGE + "\"");
        Bundle host = install("test:hf", hostManifest);
        Manifest fragmentManifest = manifest("hf.fragment");
        fragmentManifest.getMainAttributes().putValue("Fragment-Host", "hf");
        fragmentManifest.getMainAttributes().putValue("Export-Package", USED_PACKAGE);
        context.installBundle("test:hf.fragment", jar(fragmentManifest, Marker.class));
        host.start();
        Bundle importer =
                installImporter("k", "com.acme.s," + USED_PACKAGE + ";bundle-symbolic-name=a2");

        startIgnoringFailure(importer);

        assertNotSame(loadMarker(used), loadMarker(host));
        assertEquals(Bundle.INSTALLED, importer.getState());
    }

    @Test(timeout = 60000)
    public void mandatoryVersionMatchesSpecificationVersion() throws Exception {
        Manifest exporter = manifest("org.papoose.test.exporter");
        exporter.getMainAttributes()
                .putValue("Export-Package", "com.acme.m;mandatory:=version;version=\"1.0.0\"");
        install("test:exporter", exporter);
        Bundle importer = installImporter("i1", "com.acme.m;specification-version=\"1.0.0\"");

        startIgnoringFailure(importer);

        assertEquals(Bundle.ACTIVE, importer.getState());
    }

    @Test(timeout = 60000)
    public void dynamicImportWithMatchingAttributesLoadsClass() throws Exception {
        Manifest exporterManifest = manifest("org.papoose.test.exporter");
        exporterManifest
                .getMainAttributes()
                .putValue(
                        "Export-Package",
                        USED_PACKAGE
                                + ";mandatory:=\"version,myattribute\";version=\"1.0.0\";"
                                + "myattribute=\"foo\"");
        Bundle exporter =
                context.installBundle("test:exporter", jar(exporterManifest, Marker.class));
        Bundle matching = installDynamicImporter("d1", "foo");
        Bundle different = installDynamicImporter("d2", "abc");
        exporter.start();
        matching.start();
        different.start();

        assertSame(exporter.loadClass(Marker.class.getName()), loadMarker(matching));
        try {
            loadMarker(different);
            fail("The class of a package with other attribute values was loaded");
        } catch (ClassNotFoundException expected) {
            // The dynamic import does not match the export.
        }
    }

    @Test(timeout = 60000)
    public void dynamicImportWithSpecificationVersionLoadsClass() throws Exception {
        Manifest exporterManifest = manifest("exporter");
        exporterManifest
                .getMainAttributes()
                .putValue("Export-Package", USED_PACKAGE + ";version=\"1.0.0\"");
        InputStream exporterJar = jar(exporterManifest, Marker.class);
        Bundle exporter = context.installBundle("test:exporter", exporterJar);

        Manifest importerManifest = manifest("importer");
        importerManifest
                .getMainAttributes()
                .putValue(
                        "DynamicImport-Package",
                        USED_PACKAGE + ";version=\"1.0.0\";specification-version=\"1.0.0\"");
        Bundle importer = install("test:importer", importerManifest);

        exporter.start();
        importer.start();

        Class<?> marker = loadMarker(importer);

        assertSame(exporter.loadClass(Marker.class.getName()), marker);
    }

    private Bundle installDynamicImporter(String name, String attribute) throws Exception {
        Manifest manifest = manifest(name);
        manifest.getMainAttributes()
                .putValue(
                        "DynamicImport-Package",
                        USED_PACKAGE + ";version=\"1.0.0\";myattribute=\"" + attribute + "\"");

        return install("test:" + name, manifest);
    }

    private Bundle installUsedPackageExporter(String name) throws Exception {
        Manifest manifest = manifest(name);
        manifest.getMainAttributes().putValue("Export-Package", USED_PACKAGE);

        return context.installBundle("test:" + name, jar(manifest, Marker.class));
    }

    private Bundle installUsesExporter() throws Exception {
        Manifest manifest = manifest("b");
        manifest.getMainAttributes()
                .putValue("Export-Package", "com.acme.s;uses:=\"" + USED_PACKAGE + "\"");
        manifest.getMainAttributes()
                .putValue("Import-Package", USED_PACKAGE + ";bundle-symbolic-name=a2");

        return install("test:b", manifest);
    }

    private Bundle installImporter(String name, String imports) throws Exception {
        Manifest manifest = manifest(name);
        manifest.getMainAttributes().putValue("Import-Package", imports);

        return install("test:" + name, manifest);
    }

    private Bundle install(String location, Manifest manifest) throws Exception {
        return context.installBundle(location, jar(manifest));
    }

    private static Class<?> loadMarker(Bundle bundle) throws ClassNotFoundException {
        return bundle.loadClass(Marker.class.getName());
    }

    private static void assertStartFails(Bundle bundle) {
        try {
            bundle.start();
            fail("The start of a bundle that cannot resolve did not throw");
        } catch (BundleException expected) {
            assertEquals(Bundle.INSTALLED, bundle.getState());
        }
    }
}
