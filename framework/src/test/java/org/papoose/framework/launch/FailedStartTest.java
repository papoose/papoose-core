// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.Marker;
import com.acme.fixture.activator.ServiceThrowingStartActivator;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.BundleException;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServiceFactory;
import org.osgi.framework.ServiceListener;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.SynchronousBundleListener;
import org.osgi.framework.launch.Framework;

import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

/** Tests that a failed activator start releases the services and the listeners of the bundle. */
public class FailedStartTest {
    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private final List<Bundle> released = new CopyOnWriteArrayList<>();
    private final AtomicInteger calls = new AtomicInteger();
    private Framework framework;
    private BundleContext context;
    private Bundle bundle;

    @Before
    public void setUp() throws Exception {
        framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        context = framework.getBundleContext();
        context.registerService(Runnable.class.getName(), new RunnableFactory(), null);

        Manifest manifest = manifest("failing");
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue("Bundle-ActivationPolicy", "lazy");
        attributes.putValue("Bundle-Activator", ServiceThrowingStartActivator.class.getName());
        attributes.putValue("Import-Package", "org.osgi.framework");
        InputStream bundleJar = jar(manifest, Marker.class, ServiceThrowingStartActivator.class);
        bundle = context.installBundle("test:failing", bundleJar);
    }

    @After
    public void tearDown() throws Exception {
        TestBundles.stopAndWait(framework);
    }

    @Test(timeout = 60000)
    public void failedStartReleasesServicesAndListeners() throws Exception {
        BundleEvents events = BundleEvents.record(context, bundle);

        startAndExpectFailure();

        assertReleased();
        assertEquals(Arrays.asList("STARTING", "STOPPING", "STOPPED"), events.get());
    }

    @Test(timeout = 60000)
    public void failedLazyActivationReleasesServicesAndListeners() throws Exception {
        bundle.start(Bundle.START_ACTIVATION_POLICY);

        bundle.loadClass(Marker.class.getName());

        assertReleased();
    }

    @Test(timeout = 60000)
    public void failedStartUnregistersServicesInStoppingState() throws Exception {
        List<Integer> states = new CopyOnWriteArrayList<>();
        ServiceListener listener =
                event -> {
                    if (event.getType() == ServiceEvent.UNREGISTERING) {
                        states.add(bundle.getState());
                    }
                };
        context.addServiceListener(listener, "(objectClass=" + Callable.class.getName() + ")");

        startAndExpectFailure();

        assertEquals(Arrays.asList(Bundle.STOPPING, Bundle.STOPPING), states);
    }

    @Test(timeout = 60000)
    public void failureOfOneReleaseStepDoesNotPreventOtherSteps() throws Exception {
        ServiceListener listener =
                event -> {
                    if (event.getType() == ServiceEvent.REGISTERED) {
                        context.getService(event.getServiceReference());
                    }
                };
        context.addServiceListener(listener, "(objectClass=" + Callable.class.getName() + ")");

        Throwable cause = startAndExpectFailure();

        assertReleased();
        assertEquals(1, cause.getSuppressed().length);
        assertTrue(cause.getSuppressed()[0] instanceof InternalError);
    }

    @Test(timeout = 60000)
    public void failureOfStoppingEventDoesNotPreventRelease() throws Exception {
        listenerContext();
        Manifest manifest = manifest("installed");
        InputStream bundleJar = jar(manifest);
        SynchronousBundleListener listener =
                event -> {
                    if (event.getType() == BundleEvent.STOPPING) {
                        install(bundleJar);
                    }
                };
        context.addBundleListener(listener);

        startAndExpectFailure();

        assertReleased();
    }

    @Test(timeout = 60000)
    public void uninstallDuringFailedStartKeepsBundleUninstalled() throws Exception {
        ServiceListener listener =
                event -> {
                    if (event.getType() == ServiceEvent.UNREGISTERING
                            && bundle.getState() != Bundle.UNINSTALLED) {
                        uninstall();
                    }
                };
        listenerContext()
                .addServiceListener(listener, "(objectClass=" + Callable.class.getName() + ")");
        BundleEventLog events = BundleEventLog.record(context);

        startAndExpectFailure();

        assertEquals(Bundle.UNINSTALLED, bundle.getState());
        assertNull(context.getBundle(bundle.getBundleId()));
        assertEquals(
                Arrays.asList(
                        "RESOLVED failing",
                        "STARTING failing",
                        "STOPPING failing",
                        "UNINSTALLED failing"),
                events.get());
    }

    @Test(timeout = 60000)
    public void stopCompletesIfReleaseOfServiceFails() throws Exception {
        Manifest manifest = manifest("active");
        InputStream bundleJar = jar(manifest);
        Bundle active = context.installBundle("test:active", bundleJar);
        active.start();
        BundleContext activeContext = active.getBundleContext();
        ThrowingFactory ownFactory = new ThrowingFactory();
        ThrowingFactory usedFactory = new ThrowingFactory();
        activeContext.registerService(Callable.class.getName(), ownFactory, null);
        activeContext.addServiceListener(event -> calls.incrementAndGet());
        ServiceReference callable = context.getServiceReference(Callable.class.getName());
        context.getService(callable);
        for (int i = 0; i < 2; i++) {
            ServiceRegistration used =
                    context.registerService(Comparable.class.getName(), usedFactory, null);
            activeContext.getService(used.getReference());
        }

        try {
            active.stop();
            fail("The stop of the bundle must throw a BundleException");
        } catch (BundleException expected) {
            assertTrue(expected.getCause() instanceof InternalError);
        }

        assertEquals(Bundle.RESOLVED, active.getState());
        assertEquals(1, ownFactory.releases.get());
        assertEquals(2, usedFactory.releases.get());
        calls.set(0);
        context.registerService(Object.class.getName(), new Object(), null);
        assertEquals(0, calls.get());
    }

    /**
     * Installs and starts a bundle that is after the tested bundle in the order of bundle id.
     *
     * @return the bundle context of the new bundle
     */
    private BundleContext listenerContext() throws Exception {
        Manifest manifest = manifest("listener");
        InputStream listenerJar = jar(manifest);
        Bundle listenerBundle = context.installBundle("test:listener", listenerJar);
        listenerBundle.start();

        return listenerBundle.getBundleContext();
    }

    private void install(InputStream bundleJar) {
        try {
            context.installBundle("test:installed", bundleJar);
        } catch (BundleException be) {
            throw new AssertionError(be);
        }
    }

    private void uninstall() {
        try {
            bundle.uninstall();
        } catch (BundleException be) {
            throw new AssertionError(be);
        }
    }

    /**
     * Starts the bundle and asserts that the start fails.
     *
     * @return the cause of the exception of the start
     */
    private Throwable startAndExpectFailure() {
        try {
            bundle.start();
        } catch (BundleException expected) {
            return expected.getCause();
        }

        throw new AssertionError("The start of the bundle must throw a BundleException");
    }

    /**
     * Asserts that the bundle is resolved, has no service, uses no service and has no listener. The
     * method registers a service and installs a bundle to cause a service event and a bundle event.
     */
    private void assertReleased() throws Exception {
        assertEquals(Bundle.RESOLVED, bundle.getState());
        assertNull(context.getServiceReference(Callable.class.getName()));
        assertNull(bundle.getRegisteredServices());
        assertNull(bundle.getServicesInUse());
        assertTrue(released.contains(bundle));

        calls.set(0);
        context.registerService(Object.class.getName(), new Object(), null);
        Manifest otherManifest = manifest("other");
        InputStream otherJar = jar(otherManifest);
        context.installBundle("test:other", otherJar);
        assertEquals(0, calls.get());
    }

    /** A service factory that records each bundle that releases its service. */
    private class RunnableFactory implements ServiceFactory {
        @Override
        public Object getService(Bundle user, ServiceRegistration registration) {
            return (Runnable) calls::incrementAndGet;
        }

        @Override
        public void ungetService(Bundle user, ServiceRegistration registration, Object service) {
            released.add(user);
        }
    }

    /** A service object for the service classes {@link Callable} and {@link Comparable}. */
    private static class CallableString implements Callable<String>, Comparable<String> {
        @Override
        public String call() {
            return "service";
        }

        @Override
        public int compareTo(String other) {
            return call().compareTo(other);
        }
    }

    /** A service factory that fails when a bundle releases its service. */
    private static class ThrowingFactory implements ServiceFactory {
        private final AtomicInteger releases = new AtomicInteger();

        @Override
        public Object getService(Bundle user, ServiceRegistration registration) {
            return new CallableString();
        }

        @Override
        public void ungetService(Bundle user, ServiceRegistration registration, Object service) {
            releases.incrementAndGet();

            throw new InternalError("The service factory fails");
        }
    }
}
