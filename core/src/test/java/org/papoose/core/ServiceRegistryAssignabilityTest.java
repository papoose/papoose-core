// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.junit.After;
import org.junit.Assert;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceFactory;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.papoose.core.mock.MockStore;

import java.lang.reflect.Field;
import java.security.AccessControlContext;
import java.security.AccessController;
import java.security.Permission;
import java.security.Permissions;
import java.security.Policy;
import java.security.PrivilegedAction;
import java.security.ProtectionDomain;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ScheduledThreadPoolExecutor;

/**
 * Tests {@link ServiceRegistry#isAssignableTo(long, Bundle, String)} for a class in a package that
 * the framework delegates to the parent class loader.
 */
public class ServiceRegistryAssignabilityTest {
    /** The parent class loader does not have this class. */
    private static final String MISSING_CLASS = "org.papoose.fixture.service.Missing";

    /** The parent class loader throws a {@link NoClassDefFoundError} for this class. */
    private static final String BROKEN_CLASS = "org.papoose.fixture.service.Broken";

    /** The parent class loader does not have this class. No test registers a service for it. */
    private static final String OTHER_CLASS = "org.papoose.fixture.service.Other";

    /**
     * The parent class loader has this class. It throws a {@link NoClassDefFoundError} for the
     * class while {@link BrokenClassLoader#flakyClassBroken} is {@code true}.
     */
    private static final String FLAKY_CLASS = "org.osgi.framework.SynchronousBundleListener";

    private BrokenClassLoader parent;
    private Papoose papoose;
    private BundleContext context;

    @Before
    public void setUp() throws Exception {
        ClassLoader original = Thread.currentThread().getContextClassLoader();
        parent = new BrokenClassLoader(original);
        papoose = createFramework(parent);
        papoose.start();
        setBootDelegationParent(papoose, parent);

        context = papoose.getSystemBundleContext();
    }

    @After
    public void tearDown() throws Exception {
        papoose.stop();
        papoose.waitForStop(0);
    }

    @Test
    public void referenceOfUnregisteredServiceIsNotAssignable() {
        ServiceFactory factory = new NullFactory();
        ServiceRegistration registration = context.registerService(MISSING_CLASS, factory, null);
        ServiceReference reference = registration.getReference();
        Bundle systemBundle = context.getBundle();

        registration.unregister();

        Assert.assertFalse(reference.isAssignableTo(systemBundle, MISSING_CLASS));
    }

    @Test
    public void referenceIsAssignableToRegistrantWhenTheParentCannotLinkTheClass() {
        ServiceFactory factory = new NullFactory();
        ServiceRegistration registration = context.registerService(BROKEN_CLASS, factory, null);
        ServiceReference reference = registration.getReference();
        Bundle systemBundle = context.getBundle();

        Assert.assertTrue(reference.isAssignableTo(systemBundle, BROKEN_CLASS));
    }

    @Test
    public void secondCheckOfAClassNameDoesNotAskTheParentAgain() {
        ServiceFactory factory = new NullFactory();
        ServiceRegistration registration = context.registerService(MISSING_CLASS, factory, null);
        ServiceReference reference = registration.getReference();
        Bundle systemBundle = context.getBundle();
        reference.isAssignableTo(systemBundle, MISSING_CLASS);
        int lookups = parent.lookups(MISSING_CLASS);

        reference.isAssignableTo(systemBundle, MISSING_CLASS);

        Assert.assertEquals(lookups, parent.lookups(MISSING_CLASS));
    }

    @Test
    public void parentIsAskedAgainAfterALinkageError() {
        parent.flakyClassBroken = true;
        ServiceFactory factory = new NullFactory();
        ServiceRegistration registration = context.registerService(FLAKY_CLASS, factory, null);
        ServiceReference reference = registration.getReference();
        Bundle systemBundle = context.getBundle();
        reference.isAssignableTo(systemBundle, FLAKY_CLASS);
        parent.flakyClassBroken = false;
        int lookups = parent.lookups(FLAKY_CLASS);

        reference.isAssignableTo(systemBundle, FLAKY_CLASS);

        Assert.assertEquals(lookups + 1, parent.lookups(FLAKY_CLASS));
    }

    @Test
    public void resultIsNotKeptForAClassNameThatTheServiceDoesNotHave() {
        ServiceFactory factory = new NullFactory();
        ServiceRegistration registration = context.registerService(MISSING_CLASS, factory, null);
        ServiceReference reference = registration.getReference();
        Bundle systemBundle = context.getBundle();

        reference.isAssignableTo(systemBundle, OTHER_CLASS);
        reference.isAssignableTo(systemBundle, OTHER_CLASS);

        Assert.assertEquals(2, parent.lookups(OTHER_CLASS));
    }

    @Test
    public void referenceIsAssignableToRegistrantWhenTheThreadHasNoContextClassLoader()
            throws Exception {
        Papoose other = createFramework(null);
        other.start();
        try {
            BundleContext otherContext = other.getSystemBundleContext();
            ServiceFactory factory = new NullFactory();
            ServiceRegistration registration =
                    otherContext.registerService(MISSING_CLASS, factory, null);
            ServiceReference reference = registration.getReference();
            Bundle systemBundle = otherContext.getBundle();

            Assert.assertTrue(reference.isAssignableTo(systemBundle, MISSING_CLASS));
        } finally {
            other.stop();
            other.waitForStop(0);
        }
    }

    @Test
    public void bundleLoadsAClassWhenTheThreadHasNoContextClassLoader() throws Exception {
        Papoose other = createFramework(null);
        other.start();
        try {
            BundleContext otherContext = other.getSystemBundleContext();
            Bundle systemBundle = otherContext.getBundle();

            Assert.assertSame(Object.class, systemBundle.loadClass(Object.class.getName()));
        } finally {
            other.stop();
            other.waitForStop(0);
        }
    }

    @Test
    public void systemBundleLoadsAnApiClassWhenTheThreadHasNoContextClassLoader() throws Exception {
        Papoose other = createFramework(null);
        other.start();
        try {
            BundleContext otherContext = other.getSystemBundleContext();
            Bundle systemBundle = otherContext.getBundle();
            String className = BundleActivator.class.getName();

            Assert.assertSame(BundleActivator.class, systemBundle.loadClass(className));
        } finally {
            other.stop();
            other.waitForStop(0);
        }
    }

    @Test
    public void lookupDoesNotReturnAServiceThatWasUnregisteredDuringTheSearch() {
        parent.flakyClassBroken = true;
        ServiceFactory factory = new NullFactory();
        ServiceRegistration registration = context.registerService(FLAKY_CLASS, factory, null);
        parent.flakyClassBroken = false;
        parent.onFlakyClassLookup = registration::unregister;

        ServiceReference found = context.getServiceReference(FLAKY_CLASS);

        Assert.assertNull(found);
    }

    @Test
    public void callerNeedsNoPermissionWhenTheThreadHasNoContextClassLoader() throws Exception {
        Papoose other = createFramework(null);
        other.start();
        Policy originalPolicy = Policy.getPolicy();
        try {
            BundleContext otherContext = other.getSystemBundleContext();
            ServiceFactory factory = new NullFactory();
            ServiceRegistration registration =
                    otherContext.registerService(MISSING_CLASS, factory, null);
            ServiceReference reference = registration.getReference();
            Bundle systemBundle = otherContext.getBundle();
            PrivilegedAction<Boolean> check =
                    () -> reference.isAssignableTo(systemBundle, OTHER_CLASS);
            ProtectionDomain noPermissions = new ProtectionDomain(null, new Permissions());
            AccessControlContext caller =
                    new AccessControlContext(new ProtectionDomain[] {noPermissions});
            Assume.assumeTrue(installSecurityManager());

            boolean assignable;
            try {
                Policy.setPolicy(new AllPermissionPolicy());
                assignable = AccessController.doPrivileged(check, caller);
            } finally {
                System.setSecurityManager(null);
            }

            Assert.assertTrue(assignable);
        } finally {
            Policy.setPolicy(originalPolicy);
            other.stop();
            other.waitForStop(0);
        }
    }

    /**
     * Installs a {@link GetClassLoaderSecurityManager}.
     *
     * @return {@code false} if the Java runtime does not let a program install a security manager
     */
    private static boolean installSecurityManager() {
        try {
            System.setSecurityManager(new GetClassLoaderSecurityManager());

            return true;
        } catch (UnsupportedOperationException e) {
            // The Java runtime does not let a program install a security manager.
            return false;
        }
    }

    /**
     * Creates a framework with a given parent class loader. The framework uses the context class
     * loader of the thread that creates it as the parent class loader.
     *
     * @param parent the context class loader, or {@code null} for no context class loader
     * @return the framework
     */
    /**
     * Sets the boot delegation parent of an initialized framework. The next initialization of the
     * framework replaces this class loader.
     *
     * @param framework the framework
     * @param bootDelegationParent the boot delegation parent
     * @throws ReflectiveOperationException if the framework has no boot delegation parent field
     */
    private static void setBootDelegationParent(Papoose framework, ClassLoader bootDelegationParent)
            throws ReflectiveOperationException {
        Field field = Papoose.class.getDeclaredField("bootDelegationParent");
        field.setAccessible(true);

        field.set(framework, bootDelegationParent);
    }

    private static Papoose createFramework(ClassLoader parent) {
        Thread thread = Thread.currentThread();
        ClassLoader original = thread.getContextClassLoader();

        thread.setContextClassLoader(parent);
        try {
            Properties properties = new Properties();
            properties.setProperty(
                    Constants.FRAMEWORK_BOOTDELEGATION, "org.papoose.fixture.*,org.osgi.*");
            properties.setProperty(
                    Constants.FRAMEWORK_BUNDLE_PARENT, Constants.FRAMEWORK_BUNDLE_PARENT_FRAMEWORK);

            return new Papoose(new MockStore(), new ScheduledThreadPoolExecutor(1), properties);
        } finally {
            thread.setContextClassLoader(original);
        }
    }

    /**
     * A class loader that throws a {@link NoClassDefFoundError} for {@link #BROKEN_CLASS}, and for
     * {@link #FLAKY_CLASS} while {@link #flakyClassBroken} is {@code true}. It counts the requests
     * for each class name.
     */
    private static class BrokenClassLoader extends ClassLoader {
        private final Map<String, Integer> lookups = new HashMap<>();
        private boolean flakyClassBroken;

        /** The class loader runs this task one time, at the next request for the flaky class. */
        private Runnable onFlakyClassLookup;

        BrokenClassLoader(ClassLoader parent) {
            super(parent);
        }

        synchronized int lookups(String name) {
            return lookups.getOrDefault(name, 0);
        }

        @Override
        protected synchronized Class<?> loadClass(String name, boolean resolve)
                throws ClassNotFoundException {
            lookups.merge(name, 1, Integer::sum);

            if (name.equals(BROKEN_CLASS)) {
                throw new NoClassDefFoundError(name);
            }

            if (name.equals(FLAKY_CLASS) && flakyClassBroken) {
                throw new NoClassDefFoundError(name);
            }

            if (name.equals(FLAKY_CLASS) && onFlakyClassLookup != null) {
                Runnable task = onFlakyClassLookup;
                onFlakyClassLookup = null;
                task.run();
            }

            return super.loadClass(name, resolve);
        }
    }

    /** A policy that gives all permissions to each protection domain that asks the policy. */
    private static class AllPermissionPolicy extends Policy {
        @Override
        public boolean implies(ProtectionDomain domain, Permission permission) {
            return true;
        }
    }

    /**
     * A security manager that checks only {@code RuntimePermission("getClassLoader")}. The check
     * uses the access control context of the caller.
     */
    private static class GetClassLoaderSecurityManager extends SecurityManager {
        private static final Permission GET_CLASS_LOADER = new RuntimePermission("getClassLoader");

        @Override
        public void checkPermission(Permission permission) {
            if (GET_CLASS_LOADER.equals(permission)) {
                AccessController.checkPermission(permission);
            }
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
