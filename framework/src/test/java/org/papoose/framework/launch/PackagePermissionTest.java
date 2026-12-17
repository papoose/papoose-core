// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.startIgnoringFailure;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.PackagePermission;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServicePermission;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.launch.Framework;
import org.osgi.service.packageadmin.ExportedPackage;
import org.osgi.service.packageadmin.PackageAdmin;
import org.osgi.service.permissionadmin.PermissionAdmin;
import org.osgi.service.permissionadmin.PermissionInfo;
import org.papoose.core.PapooseConstants;
import org.papoose.core.PapooseFrameworkFactory;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PropertyPermission;
import java.util.jar.Manifest;

/** Tests that the package permissions of the Permission Admin service control the wires. */
public class PackagePermissionTest {
    private static final String EXPORTER_LOCATION = "test:exporter";
    private static final String IMPORTER_LOCATION = "test:importer";
    private static final String SHARED_PACKAGE = "com.acme.shared";
    private static final String PACKAGE_PERMISSION = PackagePermission.class.getName();

    private Framework framework;
    private BundleContext context;
    private PermissionAdmin permissionAdmin;

    @Before
    public void setUp() throws Exception {
        Map<String, String> configuration = new HashMap<>();
        configuration.put(PapooseConstants.PAPOOSE_FRAMEWORK_STORE_TYPE, "MEMORY");
        configuration.put(
                PapooseConstants.PAPOOSE_BOOT_LEVEL_SERVICES, "permission-admin,package-admin");
        configuration.put("permission-admin", "org.papoose.core.PermissionAdminImpl");
        configuration.put("package-admin", "org.papoose.core.PackageAdminImpl");

        framework = new PapooseFrameworkFactory().newFramework(configuration);
        framework.init();
        framework.start();

        context = framework.getBundleContext();
        ServiceReference reference = context.getServiceReference(PermissionAdmin.class.getName());
        permissionAdmin = (PermissionAdmin) context.getService(reference);
    }

    @After
    public void tearDown() throws Exception {
        framework.stop();
        framework.waitForStop(0);
    }

    @Test(timeout = 60000)
    public void importerWithoutPermissionsResolves() throws Exception {
        context.installBundle(EXPORTER_LOCATION, exporterJar());
        Bundle importer = context.installBundle(IMPORTER_LOCATION, importerJar());

        startIgnoringFailure(importer);

        assertEquals(Bundle.ACTIVE, importer.getState());
    }

    @Test(timeout = 60000)
    public void importerWithImportPermissionResolves() throws Exception {
        context.installBundle(EXPORTER_LOCATION, exporterJar());
        Bundle importer = context.installBundle(IMPORTER_LOCATION, importerJar());
        permissionAdmin.setPermissions(
                IMPORTER_LOCATION, permissions(SHARED_PACKAGE, PackagePermission.IMPORT));

        startIgnoringFailure(importer);

        assertEquals(Bundle.ACTIVE, importer.getState());
    }

    @Test(timeout = 60000)
    public void importerWithoutImportPermissionDoesNotResolve() throws Exception {
        context.installBundle(EXPORTER_LOCATION, exporterJar());
        Bundle importer = context.installBundle(IMPORTER_LOCATION, importerJar());
        permissionAdmin.setPermissions(
                IMPORTER_LOCATION, permissions("com.acme.other", PackagePermission.IMPORT));

        startIgnoringFailure(importer);

        assertEquals(Bundle.INSTALLED, importer.getState());
    }

    @Test(timeout = 60000)
    public void defaultPermissionsApplyToBundleWithoutPermissions() throws Exception {
        context.installBundle(EXPORTER_LOCATION, exporterJar());
        permissionAdmin.setPermissions(EXPORTER_LOCATION, allPermission());
        permissionAdmin.setDefaultPermissions(
                new PermissionInfo[] {
                    new PermissionInfo(PropertyPermission.class.getName(), "java.home", "read")
                });
        Bundle importer = context.installBundle(IMPORTER_LOCATION, importerJar());

        startIgnoringFailure(importer);

        assertEquals(Bundle.INSTALLED, importer.getState());
    }

    @Test(timeout = 60000)
    public void exporterWithoutExportPermissionIsNotWired() throws Exception {
        Bundle exporter = context.installBundle(EXPORTER_LOCATION, exporterJar());
        Bundle importer = context.installBundle(IMPORTER_LOCATION, importerJar());
        permissionAdmin.setPermissions(
                EXPORTER_LOCATION, permissions("com.acme.other", PackagePermission.EXPORTONLY));

        startIgnoringFailure(importer);

        assertEquals(Bundle.INSTALLED, importer.getState());
        assertFalse(exporter.hasPermission(new PropertyPermission("x", "read")));
    }

    @Test(timeout = 60000)
    public void exporterThatImportsItsPackageNeedsOnlyExportPermission() throws Exception {
        Manifest manifest = manifest("org.papoose.test.exporter");
        manifest.getMainAttributes().putValue("Export-Package", SHARED_PACKAGE);
        manifest.getMainAttributes().putValue("Import-Package", SHARED_PACKAGE);
        Bundle exporter = context.installBundle(EXPORTER_LOCATION, jar(manifest));
        permissionAdmin.setPermissions(
                EXPORTER_LOCATION, permissions(SHARED_PACKAGE, PackagePermission.EXPORTONLY));

        startIgnoringFailure(exporter);

        assertEquals(Bundle.ACTIVE, exporter.getState());
    }

    @Test(timeout = 60000)
    public void filterImportPermissionOnExporterNameAllowsWire() throws Exception {
        context.installBundle(EXPORTER_LOCATION, exporterJar());
        Bundle importer = context.installBundle(IMPORTER_LOCATION, importerJar());
        permissionAdmin.setPermissions(
                IMPORTER_LOCATION,
                permissions("(name=org.papoose.test.exporter)", PackagePermission.IMPORT));

        startIgnoringFailure(importer);

        assertEquals(Bundle.ACTIVE, importer.getState());
    }

    @Test(timeout = 60000)
    public void defaultPermissionsDoNotRestrictSystemBundle() throws Exception {
        permissionAdmin.setDefaultPermissions(permissions("*", PackagePermission.IMPORT));
        Manifest manifest = manifest("org.papoose.test.importer");
        manifest.getMainAttributes().putValue("Import-Package", "org.osgi.framework");
        Bundle importer = context.installBundle(IMPORTER_LOCATION, jar(manifest));

        startIgnoringFailure(importer);

        assertEquals(Bundle.ACTIVE, importer.getState());
    }

    @Test(timeout = 60000)
    public void exportWithoutExportPermissionIsNotListedByPackageAdmin() throws Exception {
        Bundle exporter = context.installBundle(EXPORTER_LOCATION, exporterJar());
        permissionAdmin.setPermissions(
                EXPORTER_LOCATION, permissions("com.acme.other", PackagePermission.EXPORTONLY));
        exporter.start();
        ServiceReference reference = context.getServiceReference(PackageAdmin.class.getName());
        PackageAdmin packageAdmin = (PackageAdmin) context.getService(reference);

        ExportedPackage[] exports = packageAdmin.getExportedPackages(exporter);

        assertNull(exports);
    }

    @Test(timeout = 60000)
    public void exportWithoutExportPermissionIsNotListedByPackageName() throws Exception {
        Bundle exporter = context.installBundle(EXPORTER_LOCATION, exporterJar());
        permissionAdmin.setPermissions(
                EXPORTER_LOCATION, permissions("com.acme.other", PackagePermission.EXPORTONLY));
        exporter.start();
        ServiceReference reference = context.getServiceReference(PackageAdmin.class.getName());
        PackageAdmin packageAdmin = (PackageAdmin) context.getService(reference);

        ExportedPackage[] exports = packageAdmin.getExportedPackages(SHARED_PACKAGE);
        ExportedPackage export = packageAdmin.getExportedPackage(SHARED_PACKAGE);

        assertNull(exports);
        assertNull(export);
    }

    @Test(timeout = 60000)
    public void exportsOfBundleAreListedWhenAnImporterIsNotResolved() throws Exception {
        Bundle exporter = context.installBundle(EXPORTER_LOCATION, exporterJar());
        Bundle importer = context.installBundle(IMPORTER_LOCATION, importerJar());
        permissionAdmin.setPermissions(
                IMPORTER_LOCATION, permissions("com.acme.other", PackagePermission.IMPORT));
        exporter.start();
        startIgnoringFailure(importer);
        ServiceReference reference = context.getServiceReference(PackageAdmin.class.getName());
        PackageAdmin packageAdmin = (PackageAdmin) context.getService(reference);

        ExportedPackage[] exports = packageAdmin.getExportedPackages(exporter);

        assertEquals(Bundle.INSTALLED, importer.getState());
        assertEquals(1, exports.length);
        assertEquals(0, exports[0].getImportingBundles().length);
    }

    @Test(timeout = 60000)
    public void listenerWithFilterServicePermissionGetsServiceEvent() throws Exception {
        Bundle listener = context.installBundle(IMPORTER_LOCATION, jar(manifest("listener")));
        listener.start();
        String filter = "(&(objectClass=" + Runnable.class.getName() + ")(id=0))";
        permissionAdmin.setPermissions(
                IMPORTER_LOCATION,
                new PermissionInfo[] {
                    new PermissionInfo(
                            ServicePermission.class.getName(), filter, ServicePermission.GET)
                });
        List<ServiceEvent> events = new ArrayList<>();
        BundleContext listenerContext = listener.getBundleContext();
        listenerContext.addServiceListener(events::add);

        context.registerService(Runnable.class.getName(), (Runnable) () -> {}, null);

        assertEquals(1, events.size());
        assertEquals(ServiceEvent.REGISTERED, events.get(0).getType());
    }

    @Test(timeout = 60000)
    public void listenerWithFilterServicePermissionGetsUnregisteringEvent() throws Exception {
        Manifest manifest = manifest("listener");
        InputStream listenerJar = jar(manifest);
        Bundle listener = context.installBundle(IMPORTER_LOCATION, listenerJar);
        listener.start();
        String filter = "(&(objectClass=" + Runnable.class.getName() + ")(id=0))";
        PermissionInfo permission =
                new PermissionInfo(
                        ServicePermission.class.getName(), filter, ServicePermission.GET);
        permissionAdmin.setPermissions(IMPORTER_LOCATION, new PermissionInfo[] {permission});
        List<ServiceEvent> events = new ArrayList<>();
        BundleContext listenerContext = listener.getBundleContext();
        listenerContext.addServiceListener(events::add);
        Runnable service = () -> {};
        ServiceRegistration registration =
                context.registerService(Runnable.class.getName(), service, null);
        ServiceReference reference = registration.getReference();

        registration.unregister();

        assertEquals(2, events.size());
        assertEquals(ServiceEvent.UNREGISTERING, events.get(1).getType());
        assertNull(reference.getBundle());
    }

    @Test(timeout = 60000)
    public void hasPermissionIsFalseForObjectThatIsNotPermission() throws Exception {
        Bundle exporter = context.installBundle(EXPORTER_LOCATION, exporterJar());

        assertFalse(exporter.hasPermission("not a permission"));
    }

    private static PermissionInfo[] permissions(String packageName, String actions) {
        return new PermissionInfo[] {new PermissionInfo(PACKAGE_PERMISSION, packageName, actions)};
    }

    private static PermissionInfo[] allPermission() {
        return new PermissionInfo[] {new PermissionInfo("(java.security.AllPermission)")};
    }

    private static InputStream exporterJar() throws IOException {
        Manifest manifest = manifest("org.papoose.test.exporter");
        manifest.getMainAttributes().putValue("Export-Package", SHARED_PACKAGE);

        return jar(manifest);
    }

    private static InputStream importerJar() throws IOException {
        Manifest manifest = manifest("org.papoose.test.importer");
        manifest.getMainAttributes().putValue("Import-Package", SHARED_PACKAGE);

        return jar(manifest);
    }
}
