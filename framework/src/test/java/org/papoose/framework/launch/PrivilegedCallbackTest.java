// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.Marker;
import com.acme.fixture.activator.PrivilegeProbingActivator;
import com.acme.fixture.base.Base;
import com.acme.fixture.derived.Derived;
import com.acme.fixture.permission.ProbingBundleListener;

import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleListener;
import org.osgi.framework.ServiceFactory;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.launch.Framework;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.AccessControlContext;
import java.security.AccessController;
import java.security.AllPermission;
import java.security.CodeSource;
import java.security.Permission;
import java.security.PermissionCollection;
import java.security.Permissions;
import java.security.Policy;
import java.security.PrivilegedAction;
import java.security.PrivilegedExceptionAction;
import java.security.ProtectionDomain;
import java.util.Collections;
import java.util.Enumeration;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/**
 * Tests the stack on which the framework calls bundle code. The framework calls a service factory
 * and a bundle listener in a privileged region with the context of the framework, and loads classes
 * and creates a bundle activator on the current stack.
 */
public class PrivilegedCallbackTest {
    private static final String FRAMEWORK_PACKAGE = "org.osgi.framework";

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Policy savedPolicy;
    private Framework framework;
    private BundleContext context;
    private AccessControlContext restricted;
    private Framework restrictedFramework;

    @Before
    public void setUp() throws Exception {
        savedPolicy = Policy.getPolicy();
        Policy.setPolicy(new AllPermissionPolicy());
        framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        context = framework.getBundleContext();

        ProtectionDomain caller = new ProtectionDomain(null, new NoProbePermission());
        restricted = new AccessControlContext(new ProtectionDomain[] {caller});
    }

    @After
    public void tearDown() throws Exception {
        System.setSecurityManager(null);
        Policy.setPolicy(savedPolicy);
        TestBundles.stopAndWait(framework);
        if (restrictedFramework != null) {
            TestBundles.stopAndWait(restrictedFramework);
        }
    }

    @Test(timeout = 60000)
    public void listenerCallbackHasPermissionOfReceiverAndFramework() throws Exception {
        ProbingBundleListener.probePermitted = null;
        context.addBundleListener(new ProbingBundleListener());
        Assume.assumeTrue(installSecurityManager(new SecurityManager()));

        PrivilegedExceptionAction<Bundle> install = () -> installTrigger(context);
        AccessController.doPrivileged(install, restricted);

        assertEquals(Boolean.TRUE, ProbingBundleListener.probePermitted);
    }

    @Test(timeout = 60000)
    public void listenerCallbackIsLimitedByPermissionsOfReceivingBundle() throws Exception {
        String permissions = "(java.util.PropertyPermission \"a\" \"read\")\n";
        InputStream receiverJar = jarWithPermissions(listenerManifest("receiver"), permissions);
        Bundle receiver = context.installBundle("test:receiver", receiverJar);
        receiver.start();
        Class<?> type = receiver.loadClass(ProbingBundleListener.class.getName());
        BundleListener listener = (BundleListener) type.getDeclaredConstructor().newInstance();
        receiver.getBundleContext().addBundleListener(listener);
        Assume.assumeTrue(installSecurityManager(new SecurityManager()));

        installTrigger(context);

        assertEquals(Boolean.FALSE, type.getField("probePermitted").get(null));
    }

    @Test(timeout = 60000)
    public void listenerCallbackIsLimitedByContextOfFramework() throws Exception {
        PrivilegedExceptionAction<Framework> create =
                () -> TestBundles.startFrameworkWithServices(storage.newFolder());
        restrictedFramework = AccessController.doPrivileged(create, restricted);
        BundleContext restrictedContext = restrictedFramework.getBundleContext();
        ProbingBundleListener.probePermitted = null;
        restrictedContext.addBundleListener(new ProbingBundleListener());
        Assume.assumeTrue(installSecurityManager(new SecurityManager()));

        installTrigger(restrictedContext);

        assertEquals(Boolean.FALSE, ProbingBundleListener.probePermitted);
    }

    @Test(timeout = 60000)
    public void serviceFactoryGetServiceDoesNotUsePermissionsOfCaller() throws Exception {
        ProbingFactory factory = new ProbingFactory();
        ServiceRegistration registration =
                context.registerService(Object.class.getName(), factory, null);
        ServiceReference reference = registration.getReference();
        Assume.assumeTrue(installSecurityManager(new SecurityManager()));

        PrivilegedAction<Object> getService = () -> context.getService(reference);
        Object service = AccessController.doPrivileged(getService, restricted);

        assertNotNull(service);
    }

    @Test(timeout = 60000)
    public void serviceFactoryUngetServiceDoesNotUsePermissionsOfCaller() throws Exception {
        ProbingFactory factory = new ProbingFactory();
        ServiceRegistration registration =
                context.registerService(Object.class.getName(), factory, null);
        ServiceReference reference = registration.getReference();
        context.getService(reference);
        Assume.assumeTrue(installSecurityManager(new SecurityManager()));

        PrivilegedAction<Boolean> ungetService = () -> context.ungetService(reference);
        AccessController.doPrivileged(ungetService, restricted);

        assertTrue(factory.released);
    }

    @Test(timeout = 60000)
    public void superclassLoadDoesNotRunInPrivilegedRegion() throws Exception {
        Manifest baseManifest = lazyManifest("base");
        baseManifest
                .getMainAttributes()
                .putValue("Export-Package", Base.class.getPackage().getName());
        InputStream baseJar = jar(baseManifest, Base.class, PrivilegeProbingActivator.class);
        Bundle base = context.installBundle("test:base", baseJar);
        Manifest derivedManifest = manifest("derived");
        derivedManifest
                .getMainAttributes()
                .putValue("Import-Package", Base.class.getPackage().getName());
        InputStream derivedJar = jar(derivedManifest, Derived.class);
        Bundle derived = context.installBundle("test:derived", derivedJar);
        base.start(Bundle.START_ACTIVATION_POLICY);

        PrivilegedExceptionAction<Class<?>> load = () -> derived.loadClass(Derived.class.getName());
        AccessController.doPrivileged(load, restricted);

        assertEquals(Bundle.ACTIVE, base.getState());
        assertFalse(probe(base, "staticInitializerPrivileged"));
        assertFalse(probe(base, "constructorPrivileged"));
    }

    @Test(timeout = 60000)
    public void lazyActivationCreatesActivatorWithPermissionsOfCaller() throws Exception {
        InputStream lazyJar =
                jar(lazyManifest("lazy"), Marker.class, PrivilegeProbingActivator.class);
        Bundle lazy = context.installBundle("test:lazy", lazyJar);
        lazy.start(Bundle.START_ACTIVATION_POLICY);

        PrivilegedExceptionAction<Class<?>> load = () -> lazy.loadClass(Marker.class.getName());
        AccessController.doPrivileged(load, restricted);

        assertEquals(Bundle.ACTIVE, lazy.getState());
        assertFalse(probe(lazy, "constructorPrivileged"));
    }

    /**
     * Creates the manifest of a bundle with the lazy activation policy and the activator {@link
     * PrivilegeProbingActivator}.
     *
     * @param symbolicName the value of the Bundle-SymbolicName header
     * @return the manifest
     */
    private static Manifest lazyManifest(String symbolicName) {
        Manifest manifest = manifest(symbolicName);
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue("Bundle-ActivationPolicy", "lazy");
        attributes.putValue("Bundle-Activator", PrivilegeProbingActivator.class.getName());
        attributes.putValue("Import-Package", FRAMEWORK_PACKAGE);

        return manifest;
    }

    /**
     * Creates the manifest of a bundle that imports the package of the framework API.
     *
     * @param symbolicName the value of the Bundle-SymbolicName header
     * @return the manifest
     */
    private static Manifest listenerManifest(String symbolicName) {
        Manifest manifest = manifest(symbolicName);
        manifest.getMainAttributes().putValue("Import-Package", FRAMEWORK_PACKAGE);

        return manifest;
    }

    /**
     * Installs a bundle. The install sends a bundle event to the bundle listeners.
     *
     * @param target the bundle context that installs the bundle
     * @return the installed bundle
     */
    private static Bundle installTrigger(BundleContext target) throws Exception {
        InputStream triggerJar = jar(manifest("trigger"), Marker.class);

        return target.installBundle("test:trigger", triggerJar);
    }

    /**
     * Creates a jar with a manifest, the local permissions {@code OSGI-INF/permissions.perm} and
     * the class file of {@link ProbingBundleListener}.
     *
     * @param manifest the manifest of the jar
     * @param permissions the content of the local permissions file
     * @return a stream of the jar bytes
     */
    private static InputStream jarWithPermissions(Manifest manifest, String permissions)
            throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes, manifest)) {
            out.putNextEntry(new JarEntry("OSGI-INF/permissions.perm"));
            out.write(permissions.getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
            String path = ProbingBundleListener.class.getName().replace('.', '/') + ".class";
            out.putNextEntry(new JarEntry(path));
            ClassLoader loader = PrivilegedCallbackTest.class.getClassLoader();
            try (InputStream in = loader.getResourceAsStream(path)) {
                byte[] buffer = new byte[4096];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    out.write(buffer, 0, count);
                }
            }
            out.closeEntry();
        }

        return new ByteArrayInputStream(bytes.toByteArray());
    }

    /**
     * Returns a field of the class {@link PrivilegeProbingActivator} that a bundle loads.
     *
     * @param bundle the bundle that loads the class
     * @param name the name of the static field
     * @return the value of the field
     */
    private static Boolean probe(Bundle bundle, String name) throws Exception {
        Class<?> type = bundle.loadClass(PrivilegeProbingActivator.class.getName());

        return (Boolean) type.getField(name).get(null);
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

    /**
     * A service factory that checks the runtime permission {@link PrivilegeProbingActivator#PROBE}
     * when it gets and ungets a service.
     */
    private static final class ProbingFactory implements ServiceFactory {
        private volatile boolean released;

        @Override
        public Object getService(Bundle bundle, ServiceRegistration registration) {
            AccessController.checkPermission(
                    new RuntimePermission(PrivilegeProbingActivator.PROBE));

            return new Object();
        }

        @Override
        public void ungetService(Bundle bundle, ServiceRegistration registration, Object service) {
            AccessController.checkPermission(
                    new RuntimePermission(PrivilegeProbingActivator.PROBE));

            released = true;
        }
    }

    /** A policy that grants all permissions to all code. */
    private static final class AllPermissionPolicy extends Policy {
        @Override
        public PermissionCollection getPermissions(CodeSource codeSource) {
            Permissions permissions = new Permissions();
            permissions.add(new AllPermission());

            return permissions;
        }

        @Override
        public boolean implies(ProtectionDomain domain, Permission permission) {
            return true;
        }
    }

    /**
     * A permission collection that implies each permission, except the runtime permission {@link
     * PrivilegeProbingActivator#PROBE}.
     */
    private static final class NoProbePermission extends PermissionCollection {
        private static final long serialVersionUID = 1L;

        private final RuntimePermission probe =
                new RuntimePermission(PrivilegeProbingActivator.PROBE);

        @Override
        public void add(Permission permission) {
            throw new SecurityException("The collection is read-only");
        }

        @Override
        public boolean implies(Permission permission) {
            return !probe.equals(permission);
        }

        @Override
        public Enumeration<Permission> elements() {
            return Collections.emptyEnumeration();
        }
    }
}
