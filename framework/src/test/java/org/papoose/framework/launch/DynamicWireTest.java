// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.Marker;
import com.acme.fixture.base.Base;
import com.acme.fixture.fragment.FragmentMarker;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.launch.Framework;
import org.papoose.core.BundleClassLoader;
import org.papoose.core.Wire;

import java.io.InputStream;
import java.util.Iterator;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

/** Tests the wires of a bundle class loader when a dynamic import adds a wire. */
public class DynamicWireTest {
    private static final String STATIC_PACKAGE = "com.acme.other";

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
    public void wiresCanBeReadWhileADynamicImportAddsAWire() throws Exception {
        String markerPackage = Marker.class.getPackage().getName();
        Manifest staticManifest = manifest("exporter.static");
        staticManifest.getMainAttributes().putValue("Export-Package", STATIC_PACKAGE);
        InputStream staticJar = jar(staticManifest);
        context.installBundle("test:exporter.static", staticJar);
        Manifest markerManifest = manifest("exporter.marker");
        markerManifest.getMainAttributes().putValue("Export-Package", markerPackage);
        InputStream markerJar = jar(markerManifest, Marker.class);
        context.installBundle("test:exporter.marker", markerJar);
        Manifest importerManifest = manifest("importer");
        Attributes importerAttributes = importerManifest.getMainAttributes();
        importerAttributes.putValue("Import-Package", STATIC_PACKAGE);
        importerAttributes.putValue("DynamicImport-Package", markerPackage);
        InputStream importerJar = jar(importerManifest, FragmentMarker.class);
        Bundle importer = context.installBundle("test:importer", importerJar);
        importer.start();
        Class<?> ownClass = importer.loadClass(FragmentMarker.class.getName());
        BundleClassLoader classLoader = (BundleClassLoader) ownClass.getClassLoader();
        Set<Wire> wires = classLoader.getWires();
        Iterator<Wire> iterator = wires.iterator();

        // The dynamic import adds a wire to the exporter of the class.
        importer.loadClass(Marker.class.getName());

        assertEquals(2, wires.size());
        assertNotNull(iterator.next());
    }

    @Test(timeout = 60000)
    public void dynamicImportResolvesAfterAttachedFragmentIsUninstalled() throws Exception {
        String markerPackage = Marker.class.getPackage().getName();
        Manifest exporterManifest = manifest("exporter.marker");
        exporterManifest.getMainAttributes().putValue("Export-Package", markerPackage);
        InputStream exporterJar = jar(exporterManifest, Marker.class);
        context.installBundle("test:exporter.marker", exporterJar);
        Manifest fragmentManifest = manifest("fragment");
        fragmentManifest.getMainAttributes().putValue("Fragment-Host", "host");
        InputStream fragmentJar = jar(fragmentManifest, FragmentMarker.class);
        Bundle fragment = context.installBundle("test:fragment", fragmentJar);
        Manifest hostManifest = manifest("host");
        hostManifest.getMainAttributes().putValue("DynamicImport-Package", markerPackage);
        InputStream hostJar = jar(hostManifest);
        Bundle host = context.installBundle("test:host", hostJar);
        host.start();
        fragment.uninstall();

        Class<?> marker = host.loadClass(Marker.class.getName());

        assertNotNull(marker);
    }

    @Test(timeout = 60000)
    public void furtherDynamicImportGetsThePackageFromTheExporterThatTheUsesConstraintImplies()
            throws Exception {
        String markerPackage = Marker.class.getPackage().getName();
        Bundle a1 = installExporter("a1", markerPackage, Marker.class);
        Bundle a2 = installExporter("a2", markerPackage, Marker.class);

        Manifest usesManifest = manifest("b");
        Attributes usesAttributes = usesManifest.getMainAttributes();
        usesAttributes.putValue("Export-Package", "com.acme.s;uses:=\"" + markerPackage + "\"");
        usesAttributes.putValue("Import-Package", markerPackage + ";bundle-symbolic-name=a2");
        InputStream usesJar = jar(usesManifest);
        Bundle b = context.installBundle("test:b", usesJar);

        Bundle x = installExporter("x", "com.acme.p;" + markerPackage);

        Manifest importerManifest = manifest("importer");
        importerManifest
                .getMainAttributes()
                .putValue("DynamicImport-Package", "com.acme.s,com.acme.p," + markerPackage);
        InputStream importerJar = jar(importerManifest);
        Bundle importer = context.installBundle("test:importer", importerJar);

        for (Bundle bundle : new Bundle[] {a1, a2, b, x, importer}) {
            bundle.start();
        }

        assertClassIsNotFound(importer, "com.acme.s.Missing");
        assertClassIsNotFound(importer, "com.acme.p.Missing");

        Class<?> marker = importer.loadClass(Marker.class.getName());

        assertSame(a2.loadClass(Marker.class.getName()), marker);
    }

    @Test(timeout = 60000)
    public void dynamicImportDoesNotWireToExporterThatConflictsWithImpliedPackage()
            throws Exception {
        String markerPackage = Marker.class.getPackage().getName();
        String basePackage = Base.class.getPackage().getName();
        Bundle a1 = installExporter("a1", markerPackage, Marker.class);
        Bundle a2 = installExporter("a2", markerPackage, Marker.class);
        Bundle x = installExporter("x", "com.acme.p;" + basePackage);
        Bundle y = installUsesExporter(basePackage, markerPackage);

        Manifest importerManifest = manifest("importer");
        Attributes importerAttributes = importerManifest.getMainAttributes();
        importerAttributes.putValue(
                "Import-Package", "com.acme.p," + markerPackage + ";bundle-symbolic-name=a1");
        importerAttributes.putValue(
                "DynamicImport-Package", basePackage + ";bundle-symbolic-name=y");
        InputStream importerJar = jar(importerManifest);
        Bundle importer = context.installBundle("test:importer", importerJar);

        for (Bundle bundle : new Bundle[] {a1, a2, x, y, importer}) {
            bundle.start();
        }

        assertClassIsNotFound(importer, Base.class.getName());
    }

    @Test(timeout = 60000)
    public void dynamicImportDoesNotWireToExporterThatConflictsWithPackageOfRequiredBundle()
            throws Exception {
        String markerPackage = Marker.class.getPackage().getName();
        String basePackage = Base.class.getPackage().getName();
        Bundle a1 = installExporter("a1", markerPackage, Marker.class);
        Bundle a2 = installExporter("a2", markerPackage, Marker.class);
        Bundle y = installUsesExporter(basePackage, markerPackage);

        Manifest importerManifest = manifest("importer");
        Attributes importerAttributes = importerManifest.getMainAttributes();
        importerAttributes.putValue("Require-Bundle", "a1");
        importerAttributes.putValue(
                "DynamicImport-Package", basePackage + ";bundle-symbolic-name=y");
        InputStream importerJar = jar(importerManifest);
        Bundle importer = context.installBundle("test:importer", importerJar);

        for (Bundle bundle : new Bundle[] {a1, a2, y, importer}) {
            bundle.start();
        }

        assertClassIsNotFound(importer, Base.class.getName());
    }

    @Test(timeout = 60000)
    public void dynamicImportWiresToExporterThatAgreesWithImportOfRequiredBundle()
            throws Exception {
        String markerPackage = Marker.class.getPackage().getName();
        String basePackage = Base.class.getPackage().getName();
        Bundle a2 = installExporter("a2", markerPackage, Marker.class);
        Bundle r = installSubstitutingExporter("r", markerPackage, "a2");
        Bundle y = installUsesExporter(basePackage, markerPackage);

        Bundle importer = installRequiringImporter("r", basePackage);

        for (Bundle bundle : new Bundle[] {a2, r, y, importer}) {
            bundle.start();
        }

        Class<?> base = importer.loadClass(Base.class.getName());

        assertSame(y.loadClass(Base.class.getName()), base);
    }

    @Test(timeout = 60000)
    public void dynamicImportDoesNotWireToPackageThatConflictsWithUsesOfImportOfRequiredBundle()
            throws Exception {
        String markerPackage = Marker.class.getPackage().getName();
        String basePackage = Base.class.getPackage().getName();
        Bundle c1 = installExporter("c1", basePackage, Base.class);
        Bundle c2 = installExporter("c2", basePackage, Base.class);

        Manifest usingManifest = manifest("a1");
        Attributes usingAttributes = usingManifest.getMainAttributes();
        usingAttributes.putValue(
                "Export-Package", markerPackage + ";uses:=\"" + basePackage + "\"");
        usingAttributes.putValue("Import-Package", basePackage + ";bundle-symbolic-name=c1");
        InputStream usingJar = jar(usingManifest, Marker.class);
        Bundle a1 = context.installBundle("test:a1", usingJar);

        Bundle r = installSubstitutingExporter("r", markerPackage, "a1");

        Bundle importer = installRequiringImporter("r", basePackage + ";bundle-symbolic-name=c2");

        for (Bundle bundle : new Bundle[] {c1, c2, a1, r, importer}) {
            bundle.start();
        }

        assertClassIsNotFound(importer, Base.class.getName());
    }

    @Test(timeout = 60000)
    public void dynamicImportWiresWhenUsedPackageIsSplitWithARequiredBundle() throws Exception {
        String markerPackage = Marker.class.getPackage().getName();
        String basePackage = Base.class.getPackage().getName();
        Bundle r = installExporter("r", markerPackage, Marker.class);

        Manifest hostManifest = manifest("h");
        Attributes hostAttributes = hostManifest.getMainAttributes();
        hostAttributes.putValue("Export-Package", markerPackage);
        hostAttributes.putValue("Require-Bundle", "r");
        hostAttributes.putValue("DynamicImport-Package", basePackage);
        InputStream hostJar = jar(hostManifest, Marker.class);
        Bundle h = context.installBundle("test:h", hostJar);

        Manifest usesManifest = manifest("e");
        Attributes usesAttributes = usesManifest.getMainAttributes();
        usesAttributes.putValue("Export-Package", basePackage + ";uses:=\"" + markerPackage + "\"");
        usesAttributes.putValue("Import-Package", markerPackage + ";bundle-symbolic-name=h");
        InputStream usesJar = jar(usesManifest, Base.class);
        Bundle e = context.installBundle("test:e", usesJar);

        for (Bundle bundle : new Bundle[] {r, h, e}) {
            bundle.start();
        }

        Class<?> base = h.loadClass(Base.class.getName());

        assertSame(e.loadClass(Base.class.getName()), base);
    }

    @Test(timeout = 60000)
    public void dynamicImportDoesNotWireToExporterThatConflictsWithImportFromOwnExport()
            throws Exception {
        String markerPackage = Marker.class.getPackage().getName();
        String basePackage = Base.class.getPackage().getName();

        Manifest hostManifest = manifest("h");
        Attributes hostAttributes = hostManifest.getMainAttributes();
        hostAttributes.putValue("Export-Package", markerPackage);
        hostAttributes.putValue("Import-Package", markerPackage);
        hostAttributes.putValue("DynamicImport-Package", basePackage);
        InputStream hostJar = jar(hostManifest, Marker.class);
        Bundle h = context.installBundle("test:h", hostJar);
        // No other bundle exports the package, so the import gets the export of the bundle.
        h.start();

        Bundle a2 = installExporter("a2", markerPackage, Marker.class);
        Bundle y = installUsesExporter(basePackage, markerPackage);
        a2.start();
        y.start();

        assertClassIsNotFound(h, Base.class.getName());
    }

    /**
     * Installs a bundle that exports a package and imports the same package from another bundle.
     */
    private Bundle installSubstitutingExporter(String name, String exported, String source)
            throws Exception {
        Manifest substitutingManifest = manifest(name);
        Attributes substitutingAttributes = substitutingManifest.getMainAttributes();
        substitutingAttributes.putValue("Export-Package", exported);
        substitutingAttributes.putValue(
                "Import-Package", exported + ";bundle-symbolic-name=" + source);
        InputStream substitutingJar = jar(substitutingManifest);

        return context.installBundle("test:" + name, substitutingJar);
    }

    /**
     * Installs the bundle {@code importer}. It requires a bundle and imports a package dynamically.
     */
    private Bundle installRequiringImporter(String required, String dynamic) throws Exception {
        Manifest importerManifest = manifest("importer");
        Attributes importerAttributes = importerManifest.getMainAttributes();
        importerAttributes.putValue("Require-Bundle", required);
        importerAttributes.putValue("DynamicImport-Package", dynamic);
        InputStream importerJar = jar(importerManifest);

        return context.installBundle("test:importer", importerJar);
    }

    /**
     * Installs the bundle {@code y}. It exports a package that uses a second package, and imports
     * the second package from the bundle {@code a2}.
     */
    private Bundle installUsesExporter(String exported, String used) throws Exception {
        Manifest usesManifest = manifest("y");
        Attributes usesAttributes = usesManifest.getMainAttributes();
        usesAttributes.putValue("Export-Package", exported + ";uses:=\"" + used + "\"");
        usesAttributes.putValue("Import-Package", used + ";bundle-symbolic-name=a2");
        InputStream usesJar = jar(usesManifest, Base.class);

        return context.installBundle("test:y", usesJar);
    }

    private Bundle installExporter(String name, String exports, Class<?>... classes)
            throws Exception {
        Manifest exporterManifest = manifest(name);
        exporterManifest.getMainAttributes().putValue("Export-Package", exports);
        InputStream exporterJar = jar(exporterManifest, classes);

        return context.installBundle("test:" + name, exporterJar);
    }

    private static void assertClassIsNotFound(Bundle bundle, String className) {
        try {
            bundle.loadClass(className);
            fail("The bundle loaded " + className);
        } catch (ClassNotFoundException expected) {
            // The bundle has no class with this name.
        }
    }
}
