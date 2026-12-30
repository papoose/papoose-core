// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.Marker;
import com.acme.fixture.activator.RecordingActivator;
import com.acme.fixture.activator.RunnableStartActivator;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.BundleException;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.SynchronousBundleListener;
import org.osgi.framework.launch.Framework;
import org.osgi.service.startlevel.StartLevel;

import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

/** Tests the calls on a bundle that the thread makes while it activates the same bundle. */
public class NestedActivationTest {
    private static final String STARTED = RecordingActivator.STARTED + "nested";
    private static final String STOPPED = RecordingActivator.STOPPED + "nested";

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private final AtomicReference<Exception> failure = new AtomicReference<>();
    private Framework framework;
    private BundleContext context;
    private Bundle bundle;

    @Before
    public void setUp() throws Exception {
        System.clearProperty(STARTED);
        System.clearProperty(STOPPED);

        framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        context = framework.getBundleContext();

        Manifest manifest = manifest("nested");
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue("Bundle-ActivationPolicy", "lazy");
        attributes.putValue("Bundle-Activator", RunnableStartActivator.class.getName());
        attributes.putValue("Import-Package", "org.osgi.framework");
        InputStream bundleJar = jar(manifest, Marker.class, RunnableStartActivator.class);
        bundle = context.installBundle("test:nested", bundleJar);
    }

    @After
    public void tearDown() throws Exception {
        TestBundles.stopAndWait(framework);

        System.clearProperty(STARTED);
        System.clearProperty(STOPPED);
    }

    @Test(timeout = 30000)
    public void startInStartingEventIsRejected() throws Exception {
        callInStartingEvent(() -> bundle.start());

        bundle.start(Bundle.START_TRANSIENT);

        assertRejected();
        assertOneStartAndOneStop();
        assertFalse(isPersistentlyStarted());
    }

    @Test(timeout = 30000)
    public void lazyStartInStartingEventIsRejected() throws Exception {
        callInStartingEvent(() -> bundle.start(Bundle.START_ACTIVATION_POLICY));

        bundle.start(Bundle.START_TRANSIENT);

        assertRejected();
        assertOneStartAndOneStop();
        assertFalse(isPersistentlyStarted());
    }

    @Test(timeout = 30000)
    public void startInStartingEventOfLazyActivationIsRejected() throws Exception {
        bundle.start(Bundle.START_TRANSIENT | Bundle.START_ACTIVATION_POLICY);
        callInStartingEvent(() -> bundle.start());

        bundle.loadClass(Marker.class.getName());

        assertRejected();
        assertOneStartAndOneStop();
        assertFalse(isPersistentlyStarted());
    }

    @Test(timeout = 30000)
    public void classLoadInStartingEventOfWaitingBundleGivesOneActivator() throws Exception {
        bundle.start(Bundle.START_ACTIVATION_POLICY);
        callInStartingEvent(() -> bundle.loadClass(Marker.class.getName()));

        bundle.start();

        assertNull(failure.get());
        assertOneStartAndOneStop();
    }

    @Test(timeout = 30000)
    public void classLoadOfOtherThreadInStartingEventWaitsForActivation() throws Exception {
        bundle.start(Bundle.START_ACTIVATION_POLICY);
        FutureTask<Integer> load =
                new FutureTask<>(
                        () -> {
                            bundle.loadClass(Marker.class.getName());

                            return bundle.getState();
                        });
        Thread loader = new Thread(load);
        callInStartingEvent(
                () -> {
                    loader.start();
                    while (loader.getState() != Thread.State.TIMED_WAITING
                            && loader.getState() != Thread.State.TERMINATED) {
                        Thread.sleep(10);
                    }
                });

        bundle.start();

        assertNull(failure.get());
        assertEquals(Bundle.ACTIVE, load.get().intValue());
        assertOneStartAndOneStop();
    }

    @Test(timeout = 30000)
    public void uninstallInStartingEventEndsActivation() throws Exception {
        BundleContext listenerContext = startListenerBundle();
        callInEvent(BundleEvent.STARTING, listenerContext, () -> bundle.uninstall());

        activateThroughClassLoader();

        assertNull(failure.get());
        assertEquals(Bundle.UNINSTALLED, bundle.getState());
        assertNull(System.getProperty(STARTED));
    }

    @Test(timeout = 30000)
    public void updateInStartingEventOfClassLoaderActivationIsRejected() throws Exception {
        Manifest updatedManifest = manifest("updated");
        InputStream updatedJar = jar(updatedManifest);
        callInStartingEvent(() -> bundle.update(updatedJar));

        activateThroughClassLoader();

        assertRejected();
        assertEquals("nested", bundle.getSymbolicName());
        assertOneStartAndOneStop();
    }

    @Test(timeout = 30000)
    public void updateInActivatorStartOfClassLoaderActivationIsRejected() throws Exception {
        Manifest updatedManifest = manifest("updated");
        ClosingStream updatedJar = new ClosingStream(jar(updatedManifest));
        callInActivatorStart(() -> bundle.update(updatedJar));

        activateThroughClassLoader();

        assertRejected();
        assertTrue(updatedJar.closed);
        assertEquals("nested", bundle.getSymbolicName());
        assertOneStartAndOneStop();
    }

    @Test(timeout = 30000)
    public void stopInActivatorStartOfClassLoaderActivationIsRejected() throws Exception {
        callInActivatorStart(() -> bundle.stop());

        activateThroughClassLoader();

        assertRejected();
        assertTrue(isPersistentlyStarted());
        assertOneStartAndOneStop();
    }

    @Test(timeout = 30000)
    public void stopInActivatorStartIsRejected() throws Exception {
        callInActivatorStart(() -> bundle.stop());

        bundle.start();

        assertRejected();
        assertTrue(isPersistentlyStarted());
        assertOneStartAndOneStop();
    }

    @Test(timeout = 30000)
    public void stopInActivatorStartOfLazyActivationIsRejected() throws Exception {
        callInActivatorStart(() -> bundle.stop());
        bundle.start(Bundle.START_ACTIVATION_POLICY);

        bundle.loadClass(Marker.class.getName());

        assertRejected();
        assertTrue(isPersistentlyStarted());
        assertOneStartAndOneStop();
    }

    @Test(timeout = 30000)
    public void updateInActivatorStartIsRejected() throws Exception {
        Manifest updatedManifest = manifest("updated");
        ClosingStream updatedJar = new ClosingStream(jar(updatedManifest));
        callInActivatorStart(() -> bundle.update(updatedJar));

        bundle.start();

        assertRejected();
        assertTrue(updatedJar.closed);
        assertEquals("nested", bundle.getSymbolicName());
        assertOneStartAndOneStop();
    }

    @Test(timeout = 30000)
    public void updateInActivatorStartOfLazyActivationIsRejected() throws Exception {
        Manifest updatedManifest = manifest("updated");
        ClosingStream updatedJar = new ClosingStream(jar(updatedManifest));
        callInActivatorStart(() -> bundle.update(updatedJar));
        bundle.start(Bundle.START_ACTIVATION_POLICY);

        bundle.loadClass(Marker.class.getName());

        assertRejected();
        assertTrue(updatedJar.closed);
        assertEquals("nested", bundle.getSymbolicName());
        assertOneStartAndOneStop();
    }

    @Test(timeout = 30000)
    public void uninstallInActivatorStartEndsStart() throws Exception {
        CountDownLatch error = expectErrorEvent();
        callInActivatorStart(() -> bundle.uninstall());
        BundleEvents events = BundleEvents.record(context, bundle);

        try {
            bundle.start();
            fail("The start of an uninstalled bundle must throw a BundleException");
        } catch (BundleException expected) {
            assertUninstalledInActivatorStart();
        }

        assertTrue(error.await(10, TimeUnit.SECONDS));
        assertEquals(Collections.singletonList("STARTING"), events.get());
    }

    @Test(timeout = 30000)
    public void callAfterUninstallInActivatorStartThrowsIllegalStateException() throws Exception {
        callInActivatorStart(
                () -> {
                    bundle.uninstall();
                    bundle.stop();
                });

        TestBundles.startIgnoringFailure(bundle);

        assertTrue(failure.get() instanceof IllegalStateException);
        assertEquals(Bundle.UNINSTALLED, bundle.getState());
    }

    @Test(timeout = 30000)
    public void uninstallInActivatorStartOfLazyActivationEndsActivation() throws Exception {
        callInActivatorStart(() -> bundle.uninstall());
        bundle.start(Bundle.START_ACTIVATION_POLICY);

        bundle.loadClass(Marker.class.getName());

        assertUninstalledInActivatorStart();
    }

    @Test(timeout = 30000)
    public void uninstallInActivatorStartOfClassLoaderActivationEndsActivation() throws Exception {
        callInActivatorStart(() -> bundle.uninstall());

        activateThroughClassLoader();

        assertUninstalledInActivatorStart();
    }

    @Test(timeout = 30000)
    public void stopInStartedEventStopsBundle() throws Exception {
        callInEvent(BundleEvent.STARTED, context, () -> bundle.stop());

        bundle.start();

        assertNull(failure.get());
        assertEquals(Bundle.RESOLVED, bundle.getState());
        assertEquals("1", System.getProperty(STOPPED));
        assertFalse(isPersistentlyStarted());
    }

    @Test(timeout = 30000)
    public void repeatedStopInStartedEventIsAccepted() throws Exception {
        callInEvent(
                BundleEvent.STARTED,
                context,
                () -> {
                    bundle.stop();
                    bundle.stop();
                });

        bundle.start();

        assertNull(failure.get());
        assertEquals(Bundle.RESOLVED, bundle.getState());
        assertEquals("1", System.getProperty(STOPPED));
    }

    @Test(timeout = 30000)
    public void stopInStoppedEventOfFailedStartIsAccepted() throws Exception {
        failActivatorStart();
        callInEvent(BundleEvent.STOPPED, context, () -> bundle.stop());

        TestBundles.startIgnoringFailure(bundle);

        assertNull(failure.get());
        assertEquals(Bundle.RESOLVED, bundle.getState());
        assertFalse(isPersistentlyStarted());
    }

    @Test(timeout = 30000)
    public void uninstallInStoppingEventOfFailedStartKeepsBundleUninstalled() throws Exception {
        assertUninstallInEventOfFailedStart(BundleEvent.STOPPING);
    }

    @Test(timeout = 30000)
    public void uninstallInStoppedEventOfFailedStartKeepsBundleUninstalled() throws Exception {
        assertUninstallInEventOfFailedStart(BundleEvent.STOPPED);
    }

    @Test(timeout = 30000)
    public void uninstallInResolvedEventOfStartIsRejected() throws Exception {
        callInEvent(BundleEvent.RESOLVED, context, () -> bundle.uninstall());

        bundle.start();

        assertRejected();
        assertOneStartAndOneStop();
    }

    @Test(timeout = 30000)
    public void stopInResolvedEventOfStartIsRejected() throws Exception {
        callInEvent(BundleEvent.RESOLVED, context, () -> bundle.stop());

        bundle.start();

        assertRejected();
        assertTrue(isPersistentlyStarted());
        assertOneStartAndOneStop();
    }

    @Test(timeout = 30000)
    public void uninstallInActivatorStartKeepsArchiveUntilNextLaunch() throws Exception {
        long bundleId = bundle.getBundleId();
        File bundleRoot = new File(storage.getRoot(), "papoose/bundles/" + bundleId);
        callInActivatorStart(() -> bundle.uninstall());

        TestBundles.startIgnoringFailure(bundle);

        assertUninstalledInActivatorStart();
        assertTrue(bundleRoot.exists());

        TestBundles.stopAndWait(framework);
        framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        context = framework.getBundleContext();

        assertNull(context.getBundle(bundleId));
        assertFalse(bundleRoot.exists());
    }

    @Test(timeout = 30000)
    public void uninstallDuringClassLoadWithoutActivationIsRejected() throws Exception {
        callInEvent(BundleEvent.RESOLVED, context, () -> bundle.uninstall());

        bundle.loadClass(Marker.class.getName());

        assertRejected();
        assertEquals(Bundle.RESOLVED, bundle.getState());
    }

    @Test(timeout = 30000)
    public void updateDuringClassLoadWithoutActivationIsRejected() throws Exception {
        Manifest updatedManifest = manifest("updated");
        ClosingStream updatedJar = new ClosingStream(jar(updatedManifest));
        callInEvent(BundleEvent.RESOLVED, context, () -> bundle.update(updatedJar));

        bundle.loadClass(Marker.class.getName());

        assertRejected();
        assertTrue(updatedJar.closed);
        assertEquals("nested", bundle.getSymbolicName());
    }

    @Test(timeout = 30000)
    public void updateOfOtherThreadWaitsForActivation() throws Exception {
        Manifest updatedManifest = manifest("updated");
        InputStream updatedJar = jar(updatedManifest);
        FutureTask<String> update =
                new FutureTask<>(
                        () -> {
                            bundle.update(updatedJar);

                            return System.getProperty(STOPPED);
                        });
        Thread updater = new Thread(update);
        callInActivatorStart(
                () -> {
                    updater.start();
                    while (updater.getState() != Thread.State.WAITING
                            && updater.getState() != Thread.State.TERMINATED) {
                        Thread.sleep(10);
                    }
                    bundle.stop();
                });

        bundle.start();

        assertRejected();
        assertEquals("1", update.get());
        assertEquals("updated", bundle.getSymbolicName());
    }

    /** Starts the bundle with its lazy policy and loads a class directly with its class loader. */
    private void activateThroughClassLoader() throws Exception {
        Class<?> activator = bundle.loadClass(RunnableStartActivator.class.getName());
        ClassLoader classLoader = activator.getClassLoader();
        bundle.start(Bundle.START_ACTIVATION_POLICY);

        classLoader.loadClass(Marker.class.getName());
    }

    private void assertUninstallInEventOfFailedStart(int type) throws Exception {
        failActivatorStart();
        BundleContext listenerContext = startListenerBundle();
        callInEvent(type, listenerContext, () -> bundle.uninstall());

        TestBundles.startIgnoringFailure(bundle);

        assertUninstalledInActivatorStart();
    }

    /**
     * Registers a service that throws an exception in the {@code start} method of the activator.
     */
    private void failActivatorStart() {
        Runnable service =
                () -> {
                    throw new IllegalArgumentException("The start method of the activator fails");
                };

        context.registerService(Runnable.class.getName(), service, null);
    }

    /** Asserts that the bundle is uninstalled and that its activator got one {@code start} call. */
    private void assertUninstalledInActivatorStart() {
        assertNull(failure.get());
        assertEquals(Bundle.UNINSTALLED, bundle.getState());
        assertNull(context.getBundle(bundle.getBundleId()));
        assertEquals("1", System.getProperty(STARTED));
        assertNull(System.getProperty(STOPPED));
    }

    /**
     * Listens for a framework {@code ERROR} event of the bundle.
     *
     * @return the latch that the event releases
     */
    private CountDownLatch expectErrorEvent() {
        CountDownLatch error = new CountDownLatch(1);
        context.addFrameworkListener(
                event -> {
                    if (event.getType() == FrameworkEvent.ERROR && event.getBundle() == bundle) {
                        error.countDown();
                    }
                });

        return error;
    }

    /**
     * Installs and starts a bundle that is after the tested bundle in the order of bundle id.
     *
     * @return the bundle context of the new bundle
     */
    private BundleContext startListenerBundle() throws Exception {
        Manifest listenerManifest = manifest("listener");
        InputStream listenerJar = jar(listenerManifest);
        Bundle listenerBundle = context.installBundle("test:listener", listenerJar);
        listenerBundle.start();

        return listenerBundle.getBundleContext();
    }

    /** Asserts that the nested call threw a {@link BundleException} of a state change. */
    private void assertRejected() {
        Exception exception = failure.get();

        assertTrue(String.valueOf(exception), exception instanceof BundleException);
        assertEquals(BundleException.STATECHANGE_ERROR, ((BundleException) exception).getType());
    }

    /** Asserts that the bundle is active, stops it, and asserts the calls of its activator. */
    private void assertOneStartAndOneStop() throws Exception {
        assertEquals(Bundle.ACTIVE, bundle.getState());
        assertEquals("1", System.getProperty(STARTED));
        assertNull(System.getProperty(STOPPED));

        bundle.stop(Bundle.STOP_TRANSIENT);

        assertEquals(Bundle.RESOLVED, bundle.getState());
        assertEquals("1", System.getProperty(STARTED));
        assertEquals("1", System.getProperty(STOPPED));
    }

    private boolean isPersistentlyStarted() {
        ServiceReference reference = context.getServiceReference(StartLevel.class.getName());
        StartLevel startLevel = (StartLevel) context.getService(reference);

        return startLevel.isBundlePersistentlyStarted(bundle);
    }

    /**
     * Runs a call in the {@code start} method of the activator and records its exception.
     *
     * @param call the call to run
     */
    private void callInActivatorStart(Call call) {
        Runnable service = () -> record(call);

        context.registerService(Runnable.class.getName(), service, null);
    }

    private void callInStartingEvent(Call call) {
        callInEvent(BundleEvent.STARTING, context, call);
    }

    /**
     * Runs a call at the first event of one type of the bundle and records its exception.
     *
     * @param type the type of the event
     * @param listenerContext the bundle context that gets the listener
     * @param call the call to run
     */
    private void callInEvent(int type, BundleContext listenerContext, Call call) {
        SynchronousBundleListener listener =
                new SynchronousBundleListener() {
                    @Override
                    public void bundleChanged(BundleEvent event) {
                        if (event.getType() == type && event.getBundle() == bundle) {
                            listenerContext.removeBundleListener(this);
                            record(call);
                        }
                    }
                };

        listenerContext.addBundleListener(listener);
    }

    private void record(Call call) {
        try {
            call.run();
        } catch (Exception e) {
            failure.set(e);
        }
    }

    /** A call that the activation of the bundle runs. */
    private interface Call {
        void run() throws Exception;
    }

    /** An input stream that records its close. */
    private static class ClosingStream extends FilterInputStream {
        private boolean closed;

        ClosingStream(InputStream in) {
            super(in);
        }

        @Override
        public void close() throws IOException {
            closed = true;
            super.close();
        }
    }
}
