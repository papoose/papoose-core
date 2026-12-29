// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.Marker;
import com.acme.fixture.activator.RecordingActivator;
import com.acme.fixture.activator.RestartingStartActivator;
import com.acme.fixture.activator.StartingStartActivator;
import com.acme.fixture.activator.ThreadedLoadStartActivator;
import com.acme.fixture.activator.ThrowingStartActivator;
import com.acme.fixture.base.Base;
import com.acme.fixture.derived.BaseUser;
import com.acme.fixture.derived.Derived;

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

import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

/** Tests the start options and the lazy activation of bundles. */
public class BundleStartTest {
    private static final String BASE_PACKAGE = Base.class.getPackage().getName();

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Framework framework;
    private BundleContext context;
    private StartLevel startLevel;

    @Before
    public void setUp() throws Exception {
        framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        context = framework.getBundleContext();

        ServiceReference reference = context.getServiceReference(StartLevel.class.getName());
        assertNotNull(reference);
        startLevel = (StartLevel) context.getService(reference);
    }

    @After
    public void tearDown() throws Exception {
        framework.stop();
        framework.waitForStop(0);
    }

    @Test(timeout = 60000)
    public void startWithoutPolicyOptionActivatesLazyBundle() throws Exception {
        Bundle bundle = installLazy("lazy");
        BundleEvents events = BundleEvents.record(context, bundle);

        bundle.start();

        assertEquals(Bundle.ACTIVE, bundle.getState());
        assertEquals(Arrays.asList("STARTING", "STARTED"), events.get());
    }

    @Test(timeout = 60000)
    public void startWithPolicyOptionRecordsDeclaredActivationForEagerBundle() throws Exception {
        Manifest manifest = manifest("eager");
        InputStream bundleJar = jar(manifest);
        Bundle bundle = context.installBundle("test:eager", bundleJar);

        bundle.start(Bundle.START_ACTIVATION_POLICY);

        assertEquals(Bundle.ACTIVE, bundle.getState());
        assertTrue(startLevel.isBundleActivationPolicyUsed(bundle));
    }

    @Test(timeout = 60000)
    public void transientStartWithPolicyOptionDoesNotChangeAutostart() throws Exception {
        Bundle bundle = installLazy("lazy");

        bundle.start(Bundle.START_TRANSIENT | Bundle.START_ACTIVATION_POLICY);

        assertEquals(Bundle.STARTING, bundle.getState());
        assertFalse(startLevel.isBundlePersistentlyStarted(bundle));
    }

    @Test(timeout = 60000)
    public void transientStartOfLazyBundleActivatesEagerly() throws Exception {
        Bundle bundle = installLazy("lazy");

        bundle.start(Bundle.START_TRANSIENT);

        assertEquals(Bundle.ACTIVE, bundle.getState());
        assertFalse(startLevel.isBundlePersistentlyStarted(bundle));
    }

    @Test(timeout = 60000)
    public void stopOfBundleThatWaitsForLazyActivationFiresStoppingAndStopped() throws Exception {
        Bundle bundle = installLazy("lazy");
        bundle.start(Bundle.START_ACTIVATION_POLICY);
        assertEquals(Bundle.STARTING, bundle.getState());
        BundleEvents events = BundleEvents.record(context, bundle);

        bundle.stop();

        assertEquals(Bundle.RESOLVED, bundle.getState());
        assertEquals(Arrays.asList("STOPPING", "STOPPED"), events.get());
    }

    @Test(timeout = 60000)
    public void classLoadActivatesBundleThatWaitsForLazyActivation() throws Exception {
        Bundle bundle = installLazy("lazy");
        bundle.start(Bundle.START_ACTIVATION_POLICY);
        BundleEvents events = BundleEvents.record(context, bundle);

        bundle.loadClass(Marker.class.getName());

        assertEquals(Bundle.ACTIVE, bundle.getState());
        assertEquals(Arrays.asList("STARTING", "STARTED"), events.get());
    }

    @Test(timeout = 60000)
    public void loadOfLoadedClassActivatesBundleAfterSecondLazyStart() throws Exception {
        Bundle bundle = installLazy("lazy");
        bundle.start(Bundle.START_ACTIVATION_POLICY);
        bundle.stop();
        bundle.loadClass(Marker.class.getName());
        assertEquals(Bundle.RESOLVED, bundle.getState());
        BundleEvents events = BundleEvents.record(context, bundle);

        bundle.start(Bundle.START_ACTIVATION_POLICY);
        bundle.loadClass(Marker.class.getName());

        assertEquals(Bundle.ACTIVE, bundle.getState());
        assertEquals(Arrays.asList("LAZY_ACTIVATION", "STARTING", "STARTED"), events.get());
    }

    @Test(timeout = 60000)
    public void activatorOfLazyBundleCanWaitForClassLoadOfOtherThread() throws Exception {
        Manifest manifest = manifest("lazy");
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue("Bundle-ActivationPolicy", "lazy");
        attributes.putValue("Bundle-Activator", ThreadedLoadStartActivator.class.getName());
        attributes.putValue("Import-Package", "org.osgi.framework");
        InputStream bundleJar = jar(manifest, Marker.class, ThreadedLoadStartActivator.class);
        Bundle bundle = context.installBundle("test:lazy", bundleJar);
        bundle.start(Bundle.START_ACTIVATION_POLICY);

        bundle.loadClass(Marker.class.getName());

        assertEquals(Bundle.ACTIVE, bundle.getState());
    }

    @Test(timeout = 60000)
    public void startingListenerOfLazyBundleCanWaitForClassLoadOfOtherThread() throws Exception {
        Bundle bundle = installLazy("lazy");
        bundle.start(Bundle.START_ACTIVATION_POLICY);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        AtomicReference<Object> loaded = new AtomicReference<>();
        SynchronousBundleListener listener =
                event -> {
                    if (event.getType() == BundleEvent.STARTING) {
                        loaded.set(loadOnOtherThread(executor, bundle));
                    }
                };
        context.addBundleListener(listener);

        try {
            Class<?> marker = bundle.loadClass(Marker.class.getName());

            assertEquals(marker, loaded.get());
            assertEquals(Bundle.ACTIVE, bundle.getState());
        } finally {
            context.removeBundleListener(listener);
            executor.shutdownNow();
        }
    }

    @Test(timeout = 60000)
    public void otherThreadCanLoadClassOfBundleWhoseCodeActivatesLazyBundle() throws Exception {
        String basePackage = Base.class.getPackage().getName();
        Manifest baseManifest = manifest("base");
        Attributes baseAttributes = baseManifest.getMainAttributes();
        baseAttributes.putValue("Bundle-ActivationPolicy", "lazy");
        baseAttributes.putValue("Export-Package", basePackage);
        InputStream baseJar = jar(baseManifest, Base.class);
        Bundle base = context.installBundle("test:base", baseJar);
        Manifest userManifest = manifest("user");
        userManifest.getMainAttributes().putValue("Import-Package", basePackage);
        InputStream userJar = jar(userManifest, BaseUser.class, Marker.class);
        Bundle user = context.installBundle("test:user", userJar);
        Class<?> userClass = user.loadClass(BaseUser.class.getName());
        Runnable baseUser = (Runnable) userClass.newInstance();
        base.start(Bundle.START_ACTIVATION_POLICY);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        AtomicReference<Object> loaded = new AtomicReference<>();
        SynchronousBundleListener listener =
                event -> {
                    if (event.getType() == BundleEvent.STARTING) {
                        loaded.set(loadOnOtherThread(executor, user));
                    }
                };
        context.addBundleListener(listener);

        try {
            baseUser.run();

            assertEquals(user.loadClass(Marker.class.getName()), loaded.get());
            assertEquals(Bundle.ACTIVE, base.getState());
        } finally {
            context.removeBundleListener(listener);
            executor.shutdownNow();
        }
    }

    @Test(timeout = 60000)
    public void loadThatWaitsForDefinitionOfTriggerClassActivatesLazyBundle() throws Exception {
        Manifest baseManifest = manifest("base");
        Attributes baseAttributes = baseManifest.getMainAttributes();
        baseAttributes.putValue("Bundle-ActivationPolicy", "lazy");
        baseAttributes.putValue("Export-Package", BASE_PACKAGE);
        InputStream baseJar = jar(baseManifest, Base.class, Marker.class);
        Bundle base = context.installBundle("test:base", baseJar);
        Manifest derivedManifest = manifest("derived");
        Attributes derivedAttributes = derivedManifest.getMainAttributes();
        derivedAttributes.putValue("Bundle-ActivationPolicy", "lazy");
        derivedAttributes.putValue("Import-Package", BASE_PACKAGE);
        InputStream derivedJar = jar(derivedManifest, Derived.class);
        Bundle derived = context.installBundle("test:derived", derivedJar);
        ClassLoader baseLoader = base.loadClass(Marker.class.getName()).getClassLoader();
        base.start(Bundle.START_ACTIVATION_POLICY);
        derived.start(Bundle.START_ACTIVATION_POLICY);
        String className = Derived.class.getName();
        FutureTask<Class<?>> firstLoad = new FutureTask<>(() -> derived.loadClass(className));
        FutureTask<Integer> secondLoad =
                new FutureTask<>(
                        () -> {
                            derived.loadClass(className);
                            return derived.getState();
                        });
        Thread first = new Thread(firstLoad, "first load");
        Thread second = new Thread(secondLoad, "second load");
        AtomicReference<Object> stateAfterSecondLoad = new AtomicReference<>();
        // The first load activates the base bundle before the derived bundle.
        SynchronousBundleListener listener =
                event -> {
                    if (event.getType() == BundleEvent.STARTING && event.getBundle() == base) {
                        stateAfterSecondLoad.set(resultOf(secondLoad));
                    }
                };
        context.addBundleListener(listener);

        try {
            synchronized (baseLoader) {
                // The first load defines the base class while it defines the derived class.
                first.start();
                awaitBlockedBy(first, Thread.currentThread());
                second.start();
                awaitBlockedBy(second, first);
            }
            firstLoad.get(10, TimeUnit.SECONDS);

            assertEquals(Bundle.ACTIVE, stateAfterSecondLoad.get());
        } finally {
            context.removeBundleListener(listener);
        }
    }

    @Test(timeout = 60000)
    public void startWithPolicyOptionWaitsForClassLoadOfLazyBundleWithDirective() throws Exception {
        Bundle bundle = installLazy("lazy", "lazy;include:=\"com.acme.fixture\"");
        BundleEvents events = BundleEvents.record(context, bundle);

        bundle.start(Bundle.START_ACTIVATION_POLICY);

        assertEquals(Bundle.STARTING, bundle.getState());
        assertEquals(Collections.singletonList("LAZY_ACTIVATION"), events.get());
    }

    @Test(timeout = 60000)
    public void classOutsideIncludedPackagesDoesNotActivateLazyBundle() throws Exception {
        Bundle bundle = installLazy("lazy", "lazy;include:=\"" + BASE_PACKAGE + "\"");
        bundle.start(Bundle.START_ACTIVATION_POLICY);
        BundleEvents events = BundleEvents.record(context, bundle);

        bundle.loadClass(Marker.class.getName());

        assertEquals(Bundle.STARTING, bundle.getState());
        assertEquals(Collections.emptyList(), events.get());
    }

    @Test(timeout = 60000)
    public void classInIncludedPackageActivatesLazyBundle() throws Exception {
        Bundle bundle = installLazy("lazy", "lazy;include:=\"" + BASE_PACKAGE + "\"");
        bundle.start(Bundle.START_ACTIVATION_POLICY);
        BundleEvents events = BundleEvents.record(context, bundle);

        bundle.loadClass(Base.class.getName());

        assertEquals(Bundle.ACTIVE, bundle.getState());
        assertEquals(Arrays.asList("STARTING", "STARTED"), events.get());
    }

    @Test(timeout = 60000)
    public void classInExcludedPackageDoesNotActivateLazyBundle() throws Exception {
        Bundle bundle = installLazy("lazy", "lazy;exclude:=\"" + BASE_PACKAGE + "\"");
        bundle.start(Bundle.START_ACTIVATION_POLICY);
        BundleEvents events = BundleEvents.record(context, bundle);

        bundle.loadClass(Base.class.getName());

        assertEquals(Bundle.STARTING, bundle.getState());
        assertEquals(Collections.emptyList(), events.get());
    }

    @Test(timeout = 60000)
    public void repeatedLoadOfClassInExcludedPackageDoesNotActivateLazyBundle() throws Exception {
        Bundle bundle = installLazy("lazy", "lazy;exclude:=\"" + BASE_PACKAGE + "\"");
        bundle.start(Bundle.START_ACTIVATION_POLICY);

        bundle.loadClass(Base.class.getName());
        bundle.loadClass(Base.class.getName());

        assertEquals(Bundle.STARTING, bundle.getState());
    }

    @Test(timeout = 60000)
    public void classOutsideExcludedPackagesActivatesLazyBundle() throws Exception {
        Bundle bundle = installLazy("lazy", "lazy;exclude:=\"" + BASE_PACKAGE + "\"");
        bundle.start(Bundle.START_ACTIVATION_POLICY);
        BundleEvents events = BundleEvents.record(context, bundle);

        bundle.loadClass(Marker.class.getName());

        assertEquals(Bundle.ACTIVE, bundle.getState());
        assertEquals(Arrays.asList("STARTING", "STARTED"), events.get());
    }

    @Test(timeout = 60000)
    public void stopAfterFailedLazyActivationDoesNotCallActivatorStop() throws Exception {
        Bundle bundle = installWithThrowingStartActivator("failing");
        String stopped = RecordingActivator.STOPPED + "failing";
        System.clearProperty(stopped);

        try {
            bundle.start(Bundle.START_ACTIVATION_POLICY);
            Class<?> marker = bundle.loadClass(Marker.class.getName());
            assertEquals(Marker.class.getName(), marker.getName());
            assertEquals(Bundle.RESOLVED, bundle.getState());

            bundle.start(Bundle.START_ACTIVATION_POLICY);
            assertEquals(Bundle.STARTING, bundle.getState());
            bundle.stop();

            assertNull(System.getProperty(stopped));
        } finally {
            System.clearProperty(stopped);
        }
    }

    @Test(timeout = 60000)
    public void stopAfterFailedEagerStartDoesNotCallActivatorStop() throws Exception {
        Bundle bundle = installWithThrowingStartActivator("failing");
        String stopped = RecordingActivator.STOPPED + "failing";
        System.clearProperty(stopped);

        try {
            try {
                bundle.start();
                fail("The start of the bundle must throw a BundleException");
            } catch (BundleException expected) {
                assertEquals(Bundle.RESOLVED, bundle.getState());
            }

            bundle.start(Bundle.START_ACTIVATION_POLICY);
            assertEquals(Bundle.STARTING, bundle.getState());
            bundle.stop();

            assertNull(System.getProperty(stopped));
        } finally {
            System.clearProperty(stopped);
        }
    }

    @Test(timeout = 60000)
    public void failedLazyActivationFiresFrameworkErrorEvent() throws Exception {
        Bundle bundle = installWithThrowingStartActivator("failing");
        bundle.start(Bundle.START_ACTIVATION_POLICY);
        AtomicReference<FrameworkEvent> error = new AtomicReference<>();
        CountDownLatch fired = new CountDownLatch(1);
        context.addFrameworkListener(
                event -> {
                    if (event.getType() == FrameworkEvent.ERROR && event.getBundle() == bundle) {
                        error.compareAndSet(null, event);
                        fired.countDown();
                    }
                });

        Class<?> marker = bundle.loadClass(Marker.class.getName());

        assertEquals(Marker.class.getName(), marker.getName());
        assertTrue(fired.await(30, TimeUnit.SECONDS));
        assertTrue(error.get().getThrowable() instanceof BundleException);
    }

    @Test(timeout = 60000)
    public void classLoadAfterFailedLazyActivationDoesNotActivateBundleAgain() throws Exception {
        Bundle bundle = installWithThrowingStartActivator("failing");
        bundle.start(Bundle.START_ACTIVATION_POLICY);
        bundle.loadClass(Marker.class.getName());
        assertEquals(Bundle.RESOLVED, bundle.getState());
        BundleEvents events = BundleEvents.record(context, bundle);

        Class<?> activator = bundle.loadClass(ThrowingStartActivator.class.getName());
        Class<?> marker = bundle.loadClass(Marker.class.getName());

        assertEquals(ThrowingStartActivator.class.getName(), activator.getName());
        assertEquals(Marker.class.getName(), marker.getName());
        assertEquals(Bundle.RESOLVED, bundle.getState());
        assertEquals(Collections.emptyList(), events.get());
    }

    @Test(timeout = 60000)
    public void repeatedStartOfBundleThatWaitsForLazyActivationIsAccepted() throws Exception {
        Bundle bundle = installLazy("lazy");
        BundleEvents events = BundleEvents.record(context, bundle);

        bundle.start(Bundle.START_ACTIVATION_POLICY);
        bundle.start(Bundle.START_ACTIVATION_POLICY);

        assertEquals(Bundle.STARTING, bundle.getState());
        assertEquals(Collections.singletonList("LAZY_ACTIVATION"), events.get());

        bundle.start();

        assertEquals(Bundle.ACTIVE, bundle.getState());
        assertEquals(Arrays.asList("LAZY_ACTIVATION", "STARTING", "STARTED"), events.get());
    }

    @Test(timeout = 60000)
    public void startAfterInterruptedStartActivatesBundle() throws Exception {
        Bundle bundle = installLazy("interrupted");
        BundleEvents events = BundleEvents.record(context, bundle);
        SynchronousBundleListener listener =
                event -> {
                    if (event.getType() == BundleEvent.RESOLVED) {
                        Thread.currentThread().interrupt();
                    }
                };
        context.addBundleListener(listener);

        try {
            bundle.start();
            fail("The start of the bundle must throw a BundleException");
        } catch (BundleException expected) {
            assertEquals(Bundle.RESOLVED, bundle.getState());
            assertTrue(expected.getCause() instanceof InterruptedException);
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
            context.removeBundleListener(listener);
        }

        assertTrue(startLevel.isBundlePersistentlyStarted(bundle));
        assertEquals(Collections.emptyList(), events.get());

        bundle.start();

        assertEquals(Bundle.ACTIVE, bundle.getState());
    }

    @Test(timeout = 60000)
    public void startOfInterruptedThreadKeepsBundleInstalled() throws Exception {
        Bundle bundle = installLazy("interrupted");
        Thread.currentThread().interrupt();

        try {
            bundle.start();
            fail("The start of the bundle must throw a BundleException");
        } catch (BundleException expected) {
            assertEquals(Bundle.INSTALLED, bundle.getState());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }

        assertFalse(startLevel.isBundlePersistentlyStarted(bundle));
    }

    @Test(timeout = 60000)
    public void interruptInStartingEventDoesNotEndStart() throws Exception {
        Bundle bundle = installLazy("interrupted");
        SynchronousBundleListener listener =
                event -> {
                    if (event.getType() == BundleEvent.STARTING) {
                        Thread.currentThread().interrupt();
                    }
                };
        context.addBundleListener(listener);

        try {
            bundle.start();

            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
            context.removeBundleListener(listener);
        }

        assertEquals(Bundle.ACTIVE, bundle.getState());
    }

    @Test(timeout = 60000)
    public void startInActivatorStartIsRejected() throws Exception {
        Bundle bundle = installWithActivator("starting", StartingStartActivator.class);
        String started = RecordingActivator.STARTED + "starting";
        String stopped = RecordingActivator.STOPPED + "starting";
        System.clearProperty(started);
        System.clearProperty(stopped);

        try {
            Throwable failure = null;

            try {
                bundle.start(Bundle.START_TRANSIENT);
            } catch (BundleException be) {
                failure = be.getCause();
            }

            assertEquals(Bundle.RESOLVED, bundle.getState());
            assertEquals("1", System.getProperty(started));
            assertNull(System.getProperty(stopped));
            assertTrue(failure instanceof BundleException);
            assertFalse(startLevel.isBundlePersistentlyStarted(bundle));
        } finally {
            System.clearProperty(started);
            System.clearProperty(stopped);
        }
    }

    @Test(timeout = 60000)
    public void eagerStartSucceedsIfActivatorCatchesRejectedStart() throws Exception {
        assertOneActivatorAfterRejectedStarts(bundle -> bundle.start(Bundle.START_TRANSIENT));
    }

    @Test(timeout = 60000)
    public void eagerStartOfWaitingBundleSucceedsIfActivatorCatchesRejectedStart()
            throws Exception {
        assertOneActivatorAfterRejectedStarts(
                bundle -> {
                    bundle.start(Bundle.START_TRANSIENT | Bundle.START_ACTIVATION_POLICY);
                    bundle.start(Bundle.START_TRANSIENT);
                });
    }

    @Test(timeout = 60000)
    public void lazyActivationSucceedsIfActivatorCatchesRejectedStart() throws Exception {
        assertOneActivatorAfterRejectedStarts(
                bundle -> {
                    bundle.start(Bundle.START_TRANSIENT | Bundle.START_ACTIVATION_POLICY);
                    bundle.loadClass(Marker.class.getName());
                });
    }

    @Test(timeout = 60000)
    public void startOfActiveBundleKeepsAutostartSetting() throws Exception {
        Manifest manifest = manifest("eager");
        InputStream bundleJar = jar(manifest);
        Bundle bundle = context.installBundle("test:eager", bundleJar);
        bundle.start(Bundle.START_TRANSIENT);

        bundle.start();

        assertEquals(Bundle.ACTIVE, bundle.getState());
        assertFalse(startLevel.isBundlePersistentlyStarted(bundle));
    }

    @Test(timeout = 60000)
    public void startOfFragmentThrowsBundleException() throws Exception {
        Bundle fragment = installFragment();

        try {
            fragment.start();
            fail("The start of a fragment bundle must throw a BundleException");
        } catch (BundleException expected) {
            assertNotEquals(Bundle.ACTIVE, fragment.getState());
        }
    }

    @Test(timeout = 60000)
    public void stopOfFragmentThrowsBundleException() throws Exception {
        Bundle fragment = installFragment();

        try {
            fragment.stop();
            fail("The stop of a fragment bundle must throw a BundleException");
        } catch (BundleException expected) {
            assertNotEquals(Bundle.UNINSTALLED, fragment.getState());
        }
    }

    /**
     * Loads {@link Marker} from a bundle on a different thread.
     *
     * @param executor the executor of the other thread
     * @param bundle the bundle that has the class
     * @return the class, or the exception if the load fails or takes more than 5 seconds
     */
    private static Object loadOnOtherThread(ExecutorService executor, Bundle bundle) {
        String className = Marker.class.getName();
        Future<Class<?>> load = executor.submit(() -> bundle.loadClass(className));
        try {
            return load.get(5, TimeUnit.SECONDS);
        } catch (InterruptedException | ExecutionException | TimeoutException e) {
            return e;
        }
    }

    /**
     * Installs a lazy bundle with a {@link RestartingStartActivator}, activates it and stops it.
     * The method asserts that the framework rejects both starts in the {@code start} method of the
     * activator, and that it calls one activator. It also asserts that the autostart setting does
     * not change.
     *
     * @param activation the transient activation of the bundle
     */
    private void assertOneActivatorAfterRejectedStarts(Activation activation) throws Exception {
        Bundle bundle = installWithActivator("restarting", RestartingStartActivator.class);
        String started = RecordingActivator.STARTED + "restarting";
        String stopped = RecordingActivator.STOPPED + "restarting";
        String rejected = RestartingStartActivator.REJECTED + "restarting";
        System.clearProperty(started);
        System.clearProperty(stopped);
        System.clearProperty(rejected);

        try {
            activation.activate(bundle);

            assertEquals(Bundle.ACTIVE, bundle.getState());
            assertEquals("1", System.getProperty(started));
            assertEquals("2", System.getProperty(rejected));
            assertFalse(startLevel.isBundlePersistentlyStarted(bundle));

            bundle.stop();

            assertEquals(Bundle.RESOLVED, bundle.getState());
            assertEquals("1", System.getProperty(stopped));
        } finally {
            System.clearProperty(started);
            System.clearProperty(stopped);
            System.clearProperty(rejected);
        }
    }

    private static Object resultOf(Future<?> future) {
        try {
            return future.get(5, TimeUnit.SECONDS);
        } catch (InterruptedException | ExecutionException | TimeoutException e) {
            return e;
        }
    }

    private static void awaitBlockedBy(Thread blocked, Thread owner) throws Exception {
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            ThreadInfo info = threads.getThreadInfo(blocked.getId());
            if (info != null
                    && info.getThreadState() == Thread.State.BLOCKED
                    && info.getLockOwnerId() == owner.getId()) {
                return;
            }
            Thread.sleep(10);
        }

        fail(blocked.getName() + " does not wait for " + owner.getName());
    }

    private Bundle installFragment() throws Exception {
        Manifest hostManifest = manifest("host");
        InputStream hostJar = jar(hostManifest);
        context.installBundle("test:host", hostJar);

        Manifest manifest = manifest("fragment");
        manifest.getMainAttributes().putValue("Fragment-Host", "host");
        InputStream fragmentJar = jar(manifest);

        return context.installBundle("test:fragment", fragmentJar);
    }

    private Bundle installLazy(String symbolicName) throws Exception {
        Manifest manifest = manifest(symbolicName);
        manifest.getMainAttributes().putValue("Bundle-ActivationPolicy", "lazy");
        InputStream bundleJar = jar(manifest, Marker.class);

        return context.installBundle("test:" + symbolicName, bundleJar);
    }

    private Bundle installLazy(String symbolicName, String policy) throws Exception {
        Manifest manifest = manifest(symbolicName);
        manifest.getMainAttributes().putValue("Bundle-ActivationPolicy", policy);
        InputStream bundleJar = jar(manifest, Marker.class, Base.class);

        return context.installBundle("test:" + symbolicName, bundleJar);
    }

    private Bundle installWithThrowingStartActivator(String symbolicName) throws Exception {
        return installWithActivator(symbolicName, ThrowingStartActivator.class);
    }

    private Bundle installWithActivator(String symbolicName, Class<?> activator) throws Exception {
        Manifest manifest = manifest(symbolicName);
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue("Bundle-ActivationPolicy", "lazy");
        attributes.putValue("Bundle-Activator", activator.getName());
        attributes.putValue("Import-Package", "org.osgi.framework");
        InputStream bundleJar = jar(manifest, Marker.class, activator);

        return context.installBundle("test:" + symbolicName, bundleJar);
    }

    /** An operation that activates a bundle. */
    private interface Activation {
        void activate(Bundle bundle) throws Exception;
    }
}
