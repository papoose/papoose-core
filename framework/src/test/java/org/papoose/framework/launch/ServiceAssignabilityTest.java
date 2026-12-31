// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.Marker;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceFactory;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.launch.Framework;
import org.osgi.framework.launch.FrameworkFactory;
import org.osgi.service.packageadmin.PackageAdmin;
import org.papoose.core.PapooseConstants;
import org.papoose.core.PapooseFrameworkFactory;

import java.io.File;
import java.io.InputStream;
import java.security.Permission;
import java.util.HashMap;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

/**
 * Tests {@link ServiceReference#isAssignableTo(Bundle, String)} for a class in a package that the
 * framework delegates to the parent class loader.
 */
public class ServiceAssignabilityTest {
    /**
     * The framework of each test delegates each {@code org.papoose} and {@code org.osgi} package to
     * the framework class loader.
     */
    private static final String SERVICE_PACKAGE = "org.papoose.fixture.service";

    /** The parent class loader does not have this class. */
    private static final String SERVICE_CLASS = SERVICE_PACKAGE + ".SomeService";

    /** The parent class loader has this class. */
    private static final String PACKAGE_ADMIN_CLASS = PackageAdmin.class.getName();

    private static final String PACKAGE_ADMIN_PACKAGE = PackageAdmin.class.getPackage().getName();

    /** The framework does not delegate this package to the parent class loader. */
    private static final String MARKER_PACKAGE = Marker.class.getPackage().getName();

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    /** The storage of a second framework that one test starts. */
    @Rule public final TemporaryFolder otherStorage = new TemporaryFolder();

    private Framework framework;
    private BundleContext context;

    @Before
    public void setUp() throws Exception {
        Map<String, String> configuration = TestBundles.servicesConfiguration();
        configuration.put(Constants.FRAMEWORK_BOOTDELEGATION, "org.papoose.*,org.osgi.*");
        configuration.put(
                Constants.FRAMEWORK_BUNDLE_PARENT, Constants.FRAMEWORK_BUNDLE_PARENT_FRAMEWORK);
        framework = TestBundles.newFramework(storage.getRoot(), configuration);
        framework.init();
        framework.start();
        context = framework.getBundleContext();
    }

    @After
    public void tearDown() throws Exception {
        framework.stop();
        framework.waitForStop(0);
    }

    @Test(timeout = 60000)
    public void referenceIsNotAssignableWhenTheBundlesUseDifferentExporters() throws Exception {
        installExporter("exporter.one", SERVICE_PACKAGE, "1.0.0");
        installExporter("exporter.three", SERVICE_PACKAGE, "3.0.0");
        Bundle registrant = installImporter("registrant", SERVICE_PACKAGE, "[1.0.0,1.0.0]");
        Bundle getter = installImporter("getter", SERVICE_PACKAGE, "3.0.0");
        registrant.start();
        getter.start();
        ServiceReference reference = registerService(registrant, SERVICE_CLASS);
        BundleContext getterContext = getter.getBundleContext();

        assertFalse(reference.isAssignableTo(getter, SERVICE_CLASS));
        assertNull(getterContext.getServiceReference(SERVICE_CLASS));
    }

    @Test(timeout = 60000)
    public void referenceIsAssignableWhenTheParentClassLoaderHasTheClass() throws Exception {
        installExporter("exporter.one", PACKAGE_ADMIN_PACKAGE, "98.0.0");
        installExporter("exporter.two", PACKAGE_ADMIN_PACKAGE, "99.0.0");
        Bundle registrant = installImporter("registrant", PACKAGE_ADMIN_PACKAGE, "[98.0.0,98.0.0]");
        Bundle getter = installImporter("getter", PACKAGE_ADMIN_PACKAGE, "[99.0.0,99.0.0]");
        registrant.start();
        getter.start();
        ServiceReference reference = registerService(registrant, PACKAGE_ADMIN_CLASS);

        assertTrue(reference.isAssignableTo(getter, PACKAGE_ADMIN_CLASS));
    }

    @Test(timeout = 60000)
    public void serviceRegistrationDoesNotResolveAnInstalledBundle() throws Exception {
        installExporter("exporter.one", SERVICE_PACKAGE, "1.0.0");
        Bundle registrant = installImporter("registrant", SERVICE_PACKAGE, "[1.0.0,1.0.0]");
        Bundle bystander = installImporter("bystander", SERVICE_PACKAGE, "[1.0.0,1.0.0]");
        registrant.start();

        ServiceReference reference = registerService(registrant, SERVICE_CLASS);

        assertEquals(Bundle.INSTALLED, bystander.getState());
        assertFalse(reference.isAssignableTo(bystander, SERVICE_CLASS));
        assertEquals(Bundle.INSTALLED, bystander.getState());
    }

    @Test(timeout = 60000)
    public void referenceIsNotAssignableToAFragmentThatIsNotResolved() throws Exception {
        Manifest hostManifest = manifest("host");
        InputStream hostJar = jar(hostManifest);
        context.installBundle("test:host", hostJar);
        Manifest fragmentManifest = manifest("fragment");
        fragmentManifest.getMainAttributes().putValue("Fragment-Host", "host");
        InputStream fragmentJar = jar(fragmentManifest);
        Bundle fragment = context.installBundle("test:fragment", fragmentJar);
        Bundle registrant = installPlainBundle("registrant");
        registrant.start();
        ServiceReference reference = registerService(registrant, SERVICE_CLASS);

        assertFalse(reference.isAssignableTo(fragment, SERVICE_CLASS));
    }

    @Test(timeout = 60000)
    public void referenceIsNotAssignableWhenADynamicImportGivesADifferentExporter()
            throws Exception {
        installExporter("exporter.one", SERVICE_PACKAGE, "1.0.0");
        Bundle exporterThree = installExporter("exporter.three", SERVICE_PACKAGE, "3.0.0");
        Bundle registrant = installImporter("registrant", SERVICE_PACKAGE, "[1.0.0,1.0.0]");
        Manifest dynamicManifest = manifest("dynamic");
        dynamicManifest
                .getMainAttributes()
                .putValue("DynamicImport-Package", SERVICE_PACKAGE + ";version=\"3.0.0\"");
        InputStream dynamicJar = jar(dynamicManifest);
        Bundle dynamic = context.installBundle("test:dynamic", dynamicJar);
        registrant.start();
        dynamic.start();
        ServiceReference reference = registerService(registrant, SERVICE_CLASS);

        assertFalse(reference.isAssignableTo(dynamic, SERVICE_CLASS));
        assertEquals(Bundle.INSTALLED, exporterThree.getState());
    }

    @Test(timeout = 60000)
    public void referenceIsAssignableWhenARequiredBundleGivesThePackageOfTheRegistrant()
            throws Exception {
        Bundle exporterOne = installExporter("exporter.one", SERVICE_PACKAGE, "1.0.0");
        installExporter("exporter.three", SERVICE_PACKAGE, "3.0.0");
        Bundle registrant = installImporter("registrant", SERVICE_PACKAGE, "[1.0.0,1.0.0]");

        Manifest requesterManifest = manifest("requester");
        Attributes requesterAttributes = requesterManifest.getMainAttributes();
        requesterAttributes.putValue("Require-Bundle", "exporter.one");
        requesterAttributes.putValue(
                "DynamicImport-Package", SERVICE_PACKAGE + ";version=\"3.0.0\"");
        InputStream requesterJar = jar(requesterManifest);
        Bundle requester = context.installBundle("test:requester", requesterJar);

        registrant.start();
        requester.start();
        ServiceReference reference = registerService(registrant, SERVICE_CLASS);

        assertEquals(Bundle.RESOLVED, exporterOne.getState());
        assertTrue(reference.isAssignableTo(requester, SERVICE_CLASS));
    }

    @Test(timeout = 60000)
    public void isAssignableToDoesNotHoldTheRegistryLockWhileItLoadsAClass() throws Exception {
        Bundle registrant = installPlainBundle("registrant");
        Manifest requesterManifest = manifest("requester");
        InputStream requesterJar = jar(requesterManifest, Marker.class);
        Bundle requester = context.installBundle("test:requester", requesterJar);
        registrant.start();
        requester.start();
        String className = Marker.class.getName();
        Runnable lookup = () -> context.getServiceReference("no.such.Service");
        LoadProbe probe = new LoadProbe(MARKER_PACKAGE, lookup);
        Assume.assumeTrue(installSecurityManager(probe));

        try {
            // The requester bundle loads the class from its own jar.
            ServiceReference reference = registerService(registrant, className);
            reference.isAssignableTo(requester, className);
        } finally {
            System.setSecurityManager(null);
        }

        assertEquals(Boolean.TRUE, probe.completed);
    }

    @Test(timeout = 60000)
    public void isAssignableToDoesNotWireADynamicImport() throws Exception {
        Bundle exporter = installExporter("exporter.one", SERVICE_PACKAGE, "1.0.0");
        Bundle registrant = installPlainBundle("registrant");
        Manifest dynamicManifest = manifest("dynamic");
        dynamicManifest.getMainAttributes().putValue("DynamicImport-Package", "*");
        InputStream dynamicJar = jar(dynamicManifest);
        Bundle dynamic = context.installBundle("test:dynamic", dynamicJar);
        registrant.start();
        dynamic.start();
        ServiceReference reference = registerService(registrant, SERVICE_CLASS);

        assertTrue(reference.isAssignableTo(dynamic, SERVICE_CLASS));

        // A wire from the dynamic import to the exporter resolves the exporter.
        assertEquals(Bundle.INSTALLED, exporter.getState());
    }

    @Test(timeout = 60000)
    public void referenceIsAssignableToAnUninstalledBundleWithADynamicImport() throws Exception {
        Bundle registrant = installPlainBundle("registrant");
        Bundle dynamic = installDynamicImporter(context, "dynamic");
        registrant.start();
        dynamic.start();
        ServiceReference reference = registerService(registrant, SERVICE_CLASS);
        dynamic.uninstall();

        assertTrue(reference.isAssignableTo(dynamic, SERVICE_CLASS));
    }

    @Test(timeout = 60000)
    public void systemBundleServiceIsAssignableToABundleWithADynamicImport() throws Exception {
        Map<String, String> configuration = new HashMap<>();
        File otherRoot = otherStorage.getRoot();
        configuration.put(PapooseConstants.PAPOOSE_FRAMEWORK_STORE_TYPE, "FILE");
        configuration.put(Constants.FRAMEWORK_STORAGE, otherRoot.getAbsolutePath());
        configuration.put(Constants.FRAMEWORK_SYSTEMPACKAGES, MARKER_PACKAGE);
        FrameworkFactory factory = new PapooseFrameworkFactory();
        Framework other = factory.newFramework(configuration);
        other.init();
        other.start();

        try {
            BundleContext systemContext = other.getBundleContext();
            Bundle dynamic = installDynamicImporter(systemContext, "dynamic");
            dynamic.start();
            String className = Marker.class.getName();
            Marker service = new Marker();
            ServiceRegistration registration =
                    systemContext.registerService(className, service, null);
            ServiceReference reference = registration.getReference();

            assertTrue(reference.isAssignableTo(dynamic, className));
        } finally {
            other.stop();
            other.waitForStop(0);
        }
    }

    private static Bundle installDynamicImporter(BundleContext context, String symbolicName)
            throws Exception {
        Manifest manifest = manifest(symbolicName);
        manifest.getMainAttributes().putValue("DynamicImport-Package", "*");
        InputStream dynamicJar = jar(manifest);

        return context.installBundle("test:" + symbolicName, dynamicJar);
    }

    private ServiceReference registerService(Bundle registrant, String className) {
        BundleContext registrantContext = registrant.getBundleContext();
        ServiceFactory factory = new NullFactory();
        ServiceRegistration registration =
                registrantContext.registerService(className, factory, null);

        return registration.getReference();
    }

    /**
     * Installs a security manager.
     *
     * @param securityManager the security manager
     * @return {@code false} if the Java runtime does not let a program install a security manager
     */
    private static boolean installSecurityManager(SecurityManager securityManager) {
        try {
            System.setSecurityManager(securityManager);

            return true;
        } catch (UnsupportedOperationException e) {
            // The Java runtime does not let a program install a security manager.
            return false;
        }
    }

    private Bundle installPlainBundle(String symbolicName) throws Exception {
        Manifest manifest = manifest(symbolicName);
        InputStream plainJar = jar(manifest);

        return context.installBundle("test:" + symbolicName, plainJar);
    }

    private Bundle installExporter(String symbolicName, String packageName, String version)
            throws Exception {
        Manifest manifest = manifest(symbolicName);
        manifest.getMainAttributes()
                .putValue("Export-Package", packageName + ";version=" + version);
        InputStream exporterJar = jar(manifest);

        return context.installBundle("test:" + symbolicName, exporterJar);
    }

    private Bundle installImporter(String symbolicName, String packageName, String versionRange)
            throws Exception {
        Manifest manifest = manifest(symbolicName);
        manifest.getMainAttributes()
                .putValue("Import-Package", packageName + ";version=\"" + versionRange + "\"");
        InputStream importerJar = jar(manifest);

        return context.installBundle("test:" + symbolicName, importerJar);
    }

    /**
     * A security manager that permits each operation. When a bundle class loader starts to define
     * the first class of a given package, the security manager runs a task on a second thread and
     * waits 5 seconds for the task.
     */
    private static class LoadProbe extends SecurityManager {
        private static final long WAIT_MILLIS = 5000;

        private final String packageName;
        private final Runnable task;

        /** {@code true} if the task was complete at the end of the wait. */
        private volatile Boolean completed;

        LoadProbe(String packageName, Runnable task) {
            this.packageName = packageName;
            this.task = task;
        }

        @Override
        public void checkPermission(Permission permission) {}

        @Override
        public void checkPackageDefinition(String definedPackage) {
            if (!definedPackage.equals(packageName) || completed != null) {
                return;
            }

            Thread thread = new Thread(task);
            thread.start();
            try {
                thread.join(WAIT_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }

            completed = !thread.isAlive();
        }
    }

    /**
     * A service factory that gives no service. The framework does not check the class names of a
     * registration when the service is a service factory.
     */
    private static class NullFactory implements ServiceFactory {
        @Override
        public Object getService(Bundle bundle, ServiceRegistration registration) {
            return null;
        }

        @Override
        public void ungetService(Bundle bundle, ServiceRegistration registration, Object service) {}
    }
}
