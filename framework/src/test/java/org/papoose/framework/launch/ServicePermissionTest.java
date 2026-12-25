// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServicePermission;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.launch.Framework;
import org.osgi.service.permissionadmin.PermissionAdmin;
import org.osgi.service.permissionadmin.PermissionInfo;
import org.papoose.core.PapooseConstants;
import org.papoose.core.PapooseFrameworkFactory;

import java.io.InputStream;
import java.security.Permission;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

/** Tests the service permissions of the registration, the find and the use of services. */
public class ServicePermissionTest {
    private static final String BUNDLE_LOCATION = "test:user";
    private static final String RUNNABLE = Runnable.class.getName();
    private static final String CALLABLE = Callable.class.getName();
    private static final String SERVICE_PERMISSION = ServicePermission.class.getName();

    private Framework framework;
    private BundleContext context;
    private PermissionAdmin permissionAdmin;

    @Before
    public void setUp() throws Exception {
        Map<String, String> configuration = new HashMap<>();
        configuration.put(PapooseConstants.PAPOOSE_FRAMEWORK_STORE_TYPE, "MEMORY");
        configuration.put(PapooseConstants.PAPOOSE_BOOT_LEVEL_SERVICES, "permission-admin");
        configuration.put("permission-admin", "org.papoose.core.PermissionAdminImpl");

        framework = new PapooseFrameworkFactory().newFramework(configuration);
        framework.init();
        framework.start();

        context = framework.getBundleContext();
        ServiceReference reference = context.getServiceReference(PermissionAdmin.class.getName());
        permissionAdmin = (PermissionAdmin) context.getService(reference);
    }

    @After
    public void tearDown() throws Exception {
        System.setSecurityManager(null);
        framework.stop();
        framework.waitForStop(0);
    }

    @Test(timeout = 60000)
    public void getServiceNeedsGetPermissionForOnlyOneClassName() throws Exception {
        ServiceReference reference = registerRunnableAndCallable();
        Assume.assumeTrue(installSecurityManager(new ServicePermission(CALLABLE, "get")));

        Object service = context.getService(reference);

        assertNotNull(service);
    }

    @Test(timeout = 60000)
    public void getServiceAcceptsFilterPermissionOnRegisteringBundle() throws Exception {
        ServiceReference reference = registerRunnableAndCallable();
        Assume.assumeTrue(installSecurityManager(new ServicePermission("(id=0)", "get")));

        Object service = context.getService(reference);

        assertNotNull(service);
    }

    @Test(timeout = 60000)
    public void findReturnsServiceWhenCallerHasGetPermissionForOneClassName() throws Exception {
        registerRunnableAndCallable();
        Assume.assumeTrue(installSecurityManager(new ServicePermission(CALLABLE, "get")));

        ServiceReference reference = context.getServiceReference(RUNNABLE);
        ServiceReference[] references = context.getServiceReferences(RUNNABLE, null);

        assertNotNull(reference);
        assertNotNull(references);
        assertEquals(1, references.length);
    }

    @Test(timeout = 60000)
    public void findAcceptsFilterPermissionOnRegisteringBundle() throws Exception {
        registerRunnableAndCallable();
        Assume.assumeTrue(installSecurityManager(new ServicePermission("(id=0)", "get")));

        ServiceReference reference = context.getServiceReference(RUNNABLE);

        assertNotNull(reference);
    }

    @Test(timeout = 60000)
    public void getAllServiceReferencesReturnsServiceWhenCallerHasGetPermissionForOneClassName()
            throws Exception {
        registerRunnableAndCallable();
        Assume.assumeTrue(installSecurityManager(new ServicePermission(CALLABLE, "get")));

        ServiceReference[] references = context.getAllServiceReferences(RUNNABLE, null);

        assertNotNull(references);
        assertEquals(1, references.length);
    }

    @Test(timeout = 60000)
    public void findOmitsServiceWhenCallerHasNoGetPermission() throws Exception {
        context.registerService(RUNNABLE, new RunnableAndCallable(), null);
        ServiceRegistration callable =
                context.registerService(CALLABLE, new RunnableAndCallable(), null);
        ServiceReference expected = callable.getReference();
        Assume.assumeTrue(installSecurityManager(new ServicePermission(CALLABLE, "get")));

        ServiceReference reference = context.getServiceReference(RUNNABLE);
        ServiceReference[] references = context.getServiceReferences(RUNNABLE, null);
        ServiceReference[] allReferences = context.getAllServiceReferences(RUNNABLE, null);
        ServiceReference[] anyReferences = context.getServiceReferences(null, null);
        ServiceReference[] allAnyReferences = context.getAllServiceReferences(null, null);

        assertNull(reference);
        assertNull(references);
        assertNull(allReferences);
        assertArrayEquals(new ServiceReference[] {expected}, anyReferences);
        assertArrayEquals(new ServiceReference[] {expected}, allAnyReferences);
    }

    @Test(timeout = 60000)
    public void findReturnsServiceWhenBundleGetPermissionFilterNamesSigner() throws Exception {
        registerRunnableAndCallable();
        Bundle bundle = installAndStart();
        String filter = "(signer=CN=John Smith,O=ACME Inc,C=US)";
        permissionAdmin.setPermissions(
                BUNDLE_LOCATION,
                new PermissionInfo[] {
                    new PermissionInfo(SERVICE_PERMISSION, filter, ServicePermission.GET)
                });
        BundleContext bundleContext = bundle.getBundleContext();

        ServiceReference reference = bundleContext.getServiceReference(RUNNABLE);
        ServiceReference[] references = bundleContext.getServiceReferences(RUNNABLE, null);
        ServiceReference[] allReferences = bundleContext.getAllServiceReferences(RUNNABLE, null);

        assertNotNull(reference);
        assertNotNull(references);
        assertNotNull(allReferences);
    }

    @Test(timeout = 60000)
    public void registerWithoutRegisterPermissionThrowsSecurityException() throws Exception {
        Bundle bundle = installAndStart();
        permissionAdmin.setPermissions(BUNDLE_LOCATION, new PermissionInfo[0]);
        BundleContext bundleContext = bundle.getBundleContext();

        try {
            bundleContext.registerService(RUNNABLE, new RunnableAndCallable(), null);
            fail("registerService must throw a SecurityException without REGISTER");
        } catch (SecurityException expected) {
            assertNull(context.getServiceReference(RUNNABLE));
        }
    }

    @Test(timeout = 60000)
    public void registerUnderTwoNamesNeedsRegisterPermissionForEachName() throws Exception {
        Bundle bundle = installAndStart();
        permissionAdmin.setPermissions(
                BUNDLE_LOCATION,
                new PermissionInfo[] {
                    new PermissionInfo(SERVICE_PERMISSION, RUNNABLE, ServicePermission.REGISTER)
                });
        BundleContext bundleContext = bundle.getBundleContext();
        String[] classNames = {RUNNABLE, CALLABLE};

        try {
            bundleContext.registerService(classNames, new RunnableAndCallable(), null);
            fail("registerService must throw a SecurityException without REGISTER for Callable");
        } catch (SecurityException expected) {
            assertNull(context.getServiceReference(RUNNABLE));
        }
    }

    @Test(timeout = 60000)
    public void filterNameGivesNoRegisterPermission() throws Exception {
        Bundle bundle = installAndStart();
        String filter = "(objectClass=" + RUNNABLE + ")";
        permissionAdmin.setPermissions(
                BUNDLE_LOCATION,
                new PermissionInfo[] {
                    new PermissionInfo(SERVICE_PERMISSION, filter, ServicePermission.REGISTER)
                });
        BundleContext bundleContext = bundle.getBundleContext();

        try {
            bundleContext.registerService(RUNNABLE, new RunnableAndCallable(), null);
            fail("registerService must throw a SecurityException for a filter name");
        } catch (SecurityException expected) {
            assertNull(context.getServiceReference(RUNNABLE));
        }
    }

    @Test(timeout = 60000)
    public void servicesInUseHasServiceThatBundleUses() throws Exception {
        ServiceReference reference = registerRunnableAndCallable();
        Bundle bundle = installAndStart();
        BundleContext bundleContext = bundle.getBundleContext();
        bundleContext.getService(reference);

        ServiceReference[] inUse = bundle.getServicesInUse();

        assertArrayEquals(new ServiceReference[] {reference}, inUse);
    }

    @Test(timeout = 60000)
    public void servicesInUseIsNullWhenBundleUsesNoService() throws Exception {
        registerRunnableAndCallable();
        Bundle bundle = installAndStart();

        ServiceReference[] inUse = bundle.getServicesInUse();

        assertNull(inUse);
    }

    @Test(timeout = 60000)
    public void servicesInUseIsNullAfterUngetService() throws Exception {
        ServiceReference reference = registerRunnableAndCallable();
        Bundle bundle = installAndStart();
        BundleContext bundleContext = bundle.getBundleContext();
        bundleContext.getService(reference);
        bundleContext.ungetService(reference);

        ServiceReference[] inUse = bundle.getServicesInUse();

        assertNull(inUse);
    }

    @Test(timeout = 60000)
    public void servicesInUseHasOnlyServicesThatCallerCanGet() throws Exception {
        ServiceRegistration runnable =
                context.registerService(RUNNABLE, new RunnableAndCallable(), null);
        ServiceRegistration callable =
                context.registerService(CALLABLE, new RunnableAndCallable(), null);
        Bundle bundle = installAndStart();
        BundleContext bundleContext = bundle.getBundleContext();
        bundleContext.getService(runnable.getReference());
        bundleContext.getService(callable.getReference());
        Assume.assumeTrue(installSecurityManager(new ServicePermission(RUNNABLE, "get")));

        ServiceReference[] inUse = bundle.getServicesInUse();

        assertNotNull(inUse);
        assertEquals(1, inUse.length);
        assertEquals(runnable.getReference(), inUse[0]);
    }

    @Test(timeout = 60000)
    public void registeredServicesHasOnlyServicesThatBundleRegistered() throws Exception {
        registerRunnableAndCallable();
        Bundle bundle = installAndStart();
        BundleContext bundleContext = bundle.getBundleContext();
        String[] classNames = {RUNNABLE, CALLABLE};
        ServiceRegistration registration =
                bundleContext.registerService(classNames, new RunnableAndCallable(), null);

        ServiceReference[] registered = bundle.getRegisteredServices();

        assertArrayEquals(new ServiceReference[] {registration.getReference()}, registered);
    }

    @Test(timeout = 60000)
    public void registeredServicesIsNullWhenBundleRegisteredNoService() throws Exception {
        registerRunnableAndCallable();
        Bundle bundle = installAndStart();

        ServiceReference[] registered = bundle.getRegisteredServices();

        assertNull(registered);
    }

    @Test(timeout = 60000)
    public void registeredServicesIsNullAfterUnregister() throws Exception {
        Bundle bundle = installAndStart();
        BundleContext bundleContext = bundle.getBundleContext();
        ServiceRegistration registration =
                bundleContext.registerService(RUNNABLE, new RunnableAndCallable(), null);
        registration.unregister();

        ServiceReference[] registered = bundle.getRegisteredServices();

        assertNull(registered);
    }

    @Test(timeout = 60000)
    public void registeredServicesHasOnlyServicesThatCallerCanGet() throws Exception {
        Bundle bundle = installAndStart();
        BundleContext bundleContext = bundle.getBundleContext();
        ServiceRegistration runnable =
                bundleContext.registerService(RUNNABLE, new RunnableAndCallable(), null);
        bundleContext.registerService(CALLABLE, new RunnableAndCallable(), null);
        Assume.assumeTrue(installSecurityManager(new ServicePermission(RUNNABLE, "get")));

        ServiceReference[] registered = bundle.getRegisteredServices();

        assertNotNull(registered);
        assertEquals(1, registered.length);
        assertEquals(runnable.getReference(), registered[0]);
    }

    @Test(timeout = 60000)
    public void registeredServicesHasServiceWhenCallerHasGetPermissionForOneClassName()
            throws Exception {
        Bundle bundle = installAndStart();
        BundleContext bundleContext = bundle.getBundleContext();
        String[] classNames = {RUNNABLE, CALLABLE};
        bundleContext.registerService(classNames, new RunnableAndCallable(), null);
        Assume.assumeTrue(installSecurityManager(new ServicePermission(CALLABLE, "get")));

        ServiceReference[] registered = bundle.getRegisteredServices();

        assertNotNull(registered);
        assertEquals(1, registered.length);
    }

    @Test(timeout = 60000)
    public void registeredServicesIsNullWhenCallerCanGetNoService() throws Exception {
        Bundle bundle = installAndStart();
        BundleContext bundleContext = bundle.getBundleContext();
        bundleContext.registerService(RUNNABLE, new RunnableAndCallable(), null);
        Assume.assumeTrue(installSecurityManager(new ServicePermission(CALLABLE, "get")));

        ServiceReference[] registered = bundle.getRegisteredServices();

        assertNull(registered);
    }

    private ServiceReference registerRunnableAndCallable() {
        String[] classNames = {RUNNABLE, CALLABLE};
        ServiceRegistration registration =
                context.registerService(classNames, new RunnableAndCallable(), null);

        return registration.getReference();
    }

    private Bundle installAndStart() throws Exception {
        InputStream bundleJar = jar(manifest("org.papoose.test.user"));
        Bundle bundle = context.installBundle(BUNDLE_LOCATION, bundleJar);
        bundle.start();

        return bundle;
    }

    /**
     * Installs a security manager that refuses each service permission that none of the granted
     * permissions implies. The security manager grants all other permissions.
     *
     * @param granted the service permissions that the security manager grants
     * @return {@code false} if the Java runtime does not let a program install a security manager
     */
    private static boolean installSecurityManager(ServicePermission... granted) {
        try {
            System.setSecurityManager(new ServiceOnlySecurityManager(Arrays.asList(granted)));

            return true;
        } catch (UnsupportedOperationException e) {
            // The Java runtime does not let a program install a security manager.
            return false;
        }
    }

    /** A security manager that checks only service permissions. */
    private static final class ServiceOnlySecurityManager extends SecurityManager {
        private final List<ServicePermission> granted;

        private ServiceOnlySecurityManager(List<ServicePermission> granted) {
            this.granted = granted;
        }

        @Override
        public void checkPermission(Permission permission) {
            if (!(permission instanceof ServicePermission)) {
                return;
            }

            for (ServicePermission grant : granted) {
                if (grant.implies(permission)) {
                    return;
                }
            }

            throw new SecurityException("Service permission is not granted: " + permission);
        }

        @Override
        public void checkPermission(Permission permission, Object context) {
            checkPermission(permission);
        }
    }

    /** A service object that is both a {@link Runnable} and a {@link Callable}. */
    public static final class RunnableAndCallable implements Runnable, Callable<Object> {
        @Override
        public void run() {}

        @Override
        public Object call() {
            return null;
        }
    }
}
