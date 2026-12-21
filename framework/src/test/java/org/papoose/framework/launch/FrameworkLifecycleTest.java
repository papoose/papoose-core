// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.newFramework;
import static org.papoose.framework.launch.TestBundles.servicesConfiguration;
import static org.papoose.framework.launch.TestBundles.stopAndWait;

import com.acme.fixture.Marker;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.launch.Framework;
import org.osgi.service.startlevel.StartLevel;
import org.papoose.core.Papoose;
import org.papoose.core.PapooseConstants;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** Tests the lifecycle of a framework object: init, start, stop and a new init after a stop. */
public class FrameworkLifecycleTest {
    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private final List<Framework> frameworks = new ArrayList<>();

    @After
    public void tearDown() throws Exception {
        for (Framework framework : frameworks) {
            stopAndWait(framework);
        }
    }

    @Test(timeout = 60000)
    public void initAfterStopHasContextServicesAndInstalledBundles() throws Exception {
        Framework framework = create(servicesConfiguration());
        framework.init();
        framework.start();
        Bundle bundle = install(framework, "a");
        bundle.start();
        long bundleId = bundle.getBundleId();
        stopAndWait(framework);

        framework.init();

        BundleContext context = framework.getBundleContext();
        assertNotNull(context);
        assertEquals(Bundle.STARTING, framework.getState());
        ServiceReference reference = context.getServiceReference(StartLevel.class.getName());
        assertNotNull(reference);
        StartLevel startLevel = (StartLevel) context.getService(reference);
        assertEquals(0, startLevel.getStartLevel());
        assertEquals(Bundle.INSTALLED, context.getBundle(bundleId).getState());
    }

    @Test(timeout = 60000)
    public void initAfterStopGivesNewBundleContext() throws Exception {
        Framework framework = create(Collections.emptyMap());
        framework.init();
        BundleContext first = framework.getBundleContext();
        stopAndWait(framework);

        assertNull(framework.getBundleContext());

        framework.init();

        BundleContext second = framework.getBundleContext();
        assertNotNull(second);
        assertNotSame(first, second);
        assertEquals(0, second.getBundles()[0].getBundleId());
    }

    @Test(timeout = 60000)
    public void stopBeforeInitDoesNothing() throws Exception {
        Framework framework = create(Collections.emptyMap());

        framework.stop();
        framework.update();

        FrameworkEvent event = framework.waitForStop(1000);
        assertEquals(FrameworkEvent.STOPPED, event.getType());
        assertNull(framework.getBundleContext());
        assertEquals(Bundle.INSTALLED, framework.getState());
    }

    @Test(timeout = 60000)
    public void bundlesAreInstalledAfterNewInit() throws Exception {
        Framework framework = create(Collections.emptyMap());
        framework.init();
        framework.start();
        Bundle started = install(framework, "started");
        Bundle other = install(framework, "other");
        started.start();
        long startedId = started.getBundleId();
        long otherId = other.getBundleId();
        stopAndWait(framework);

        framework.init();

        BundleContext context = framework.getBundleContext();
        assertEquals(Bundle.INSTALLED, context.getBundle(startedId).getState());
        assertEquals(Bundle.INSTALLED, context.getBundle(otherId).getState());
    }

    @Test(timeout = 60000)
    public void startInitializesFramework() throws Exception {
        Framework framework = create(Collections.emptyMap());

        framework.start();

        assertEquals(Bundle.ACTIVE, framework.getState());
        assertNotNull(framework.getBundleContext());

        stopAndWait(framework);
        framework.start();

        assertEquals(Bundle.ACTIVE, framework.getState());
    }

    @Test(timeout = 60000)
    public void launcherServiceIsGoneAfterStopAndNewInit() throws Exception {
        Framework framework = create(Collections.emptyMap());
        framework.init();
        Runnable service = () -> {};
        framework.getBundleContext().registerService(Runnable.class.getName(), service, null);
        stopAndWait(framework);

        framework.init();

        BundleContext context = framework.getBundleContext();
        assertNull(context.getServiceReference(Runnable.class.getName()));
        context.registerService(Runnable.class.getName(), service, null);
        assertNotNull(context.getServiceReference(Runnable.class.getName()));
    }

    @Test(timeout = 60000)
    public void frameworkRunsAgainAfterEachStop() throws Exception {
        Framework framework = create(Collections.emptyMap());

        framework.start();
        assertEquals(Bundle.ACTIVE, framework.getState());
        assertStopped(framework);

        framework.init();
        assertEquals(Bundle.STARTING, framework.getState());
        assertStopped(framework);

        framework.init();
        assertEquals(Bundle.STARTING, framework.getState());
        framework.start();
        assertEquals(Bundle.ACTIVE, framework.getState());
        Bundle bundle = install(framework, "last");
        bundle.start();
        assertEquals(Bundle.ACTIVE, bundle.getState());
        assertStopped(framework);
    }

    @Test(timeout = 60000)
    public void stopStopsEachBootLevelService() throws Exception {
        RecordingBootService.reset();
        Map<String, String> configuration = new HashMap<>();
        configuration.put(PapooseConstants.PAPOOSE_BOOT_LEVEL_SERVICES, "first,second");
        configuration.put("first", RecordingBootService.First.class.getName());
        configuration.put("second", RecordingBootService.Second.class.getName());
        Framework framework = create(configuration);
        framework.init();

        stopAndWait(framework);

        assertEquals(1, RecordingBootService.First.STOPS.get());
        assertEquals(1, RecordingBootService.Second.STOPS.get());

        framework.init();

        assertEquals(2, RecordingBootService.First.STARTS.get());
        assertEquals(2, RecordingBootService.Second.STARTS.get());
    }

    @Test(timeout = 60000)
    public void startFiresStartedEventWhenBeginningStartLevelIsReached() throws Exception {
        Map<String, String> configuration = servicesConfiguration();
        configuration.put(Constants.FRAMEWORK_BEGINNING_STARTLEVEL, "3");
        Framework framework = create(configuration);
        framework.init();
        BundleContext context = framework.getBundleContext();
        ServiceReference reference = context.getServiceReference(StartLevel.class.getName());
        StartLevel startLevel = (StartLevel) context.getService(reference);
        AtomicInteger level = new AtomicInteger(-1);
        AtomicLong bundleId = new AtomicLong(-1);
        CountDownLatch started = new CountDownLatch(1);
        context.addFrameworkListener(
                event -> {
                    if (event.getType() == FrameworkEvent.STARTED) {
                        level.set(startLevel.getStartLevel());
                        bundleId.set(event.getBundle().getBundleId());
                        started.countDown();
                    }
                });

        framework.start();

        assertTrue(started.await(30, TimeUnit.SECONDS));
        assertEquals(3, level.get());
        assertEquals(0, bundleId.get());
    }

    @Test(timeout = 60000)
    public void startFiresStartedEventWithoutStartLevelService() throws Exception {
        Framework framework = create(Collections.emptyMap());
        framework.init();
        AtomicInteger state = new AtomicInteger(-1);
        AtomicLong bundleId = new AtomicLong(-1);
        CountDownLatch started = new CountDownLatch(1);
        framework
                .getBundleContext()
                .addFrameworkListener(
                        event -> {
                            if (event.getType() == FrameworkEvent.STARTED) {
                                state.set(framework.getState());
                                bundleId.set(event.getBundle().getBundleId());
                                started.countDown();
                            }
                        });

        framework.start();

        assertTrue(started.await(30, TimeUnit.SECONDS));
        assertEquals(Bundle.ACTIVE, state.get());
        assertEquals(0, bundleId.get());
    }

    @Test(timeout = 60000)
    public void startDoesNotFireStartLevelChangedEvent() throws Exception {
        Framework framework = create(servicesConfiguration());
        framework.init();
        List<Integer> types = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch started = new CountDownLatch(1);
        framework
                .getBundleContext()
                .addFrameworkListener(
                        event -> {
                            types.add(event.getType());
                            if (event.getType() == FrameworkEvent.STARTED) {
                                started.countDown();
                            }
                        });

        framework.start();

        assertTrue(started.await(30, TimeUnit.SECONDS));
        assertFalse(types.contains(FrameworkEvent.STARTLEVEL_CHANGED));
    }

    @Test(timeout = 60000)
    public void stopEndsNonDaemonThread() throws Exception {
        String name = "org.papoose.lifecycle." + System.nanoTime();
        Map<String, String> configuration = new HashMap<>();
        configuration.put(PapooseConstants.PAPOOSE_FRAMEWORK_NAME, name);
        Framework framework = create(configuration);
        framework.init();
        framework.start();

        stopAndWait(framework);

        String threadName = "Daemon thread for " + name;
        long deadline = System.currentTimeMillis() + 5000;
        while (hasLiveThread(threadName) && System.currentTimeMillis() < deadline) {
            Thread.sleep(10);
        }
        assertFalse(hasLiveThread(threadName));
    }

    private Framework create(Map<String, String> configuration) throws Exception {
        Framework framework = newFramework(storage.newFolder(), configuration);
        frameworks.add(framework);

        return framework;
    }

    private static Bundle install(Framework framework, String symbolicName) throws Exception {
        BundleContext context = framework.getBundleContext();

        return context.installBundle(
                "test:" + symbolicName, jar(manifest(symbolicName), Marker.class));
    }

    private static void assertStopped(Framework framework) throws Exception {
        FrameworkEvent event = stopAndWait(framework);

        assertEquals(FrameworkEvent.STOPPED, event.getType());
        assertNull(framework.getBundleContext());
        assertEquals(Bundle.RESOLVED, framework.getState());
    }

    private static boolean hasLiveThread(String name) {
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (name.equals(thread.getName()) && thread.isAlive()) {
                return true;
            }
        }

        return false;
    }

    /** Boot level services that count the calls of their start and stop methods. */
    public static final class RecordingBootService {
        private RecordingBootService() {}

        static void reset() {
            First.STARTS.set(0);
            First.STOPS.set(0);
            Second.STARTS.set(0);
            Second.STOPS.set(0);
        }

        /** The first boot level service. */
        public static final class First {
            static final AtomicInteger STARTS = new AtomicInteger();
            static final AtomicInteger STOPS = new AtomicInteger();

            /**
             * Counts a start.
             *
             * @param framework the framework
             */
            public void start(Papoose framework) {
                STARTS.incrementAndGet();
            }

            /** Counts a stop. */
            public void stop() {
                STOPS.incrementAndGet();
            }
        }

        /** The second boot level service. */
        public static final class Second {
            static final AtomicInteger STARTS = new AtomicInteger();
            static final AtomicInteger STOPS = new AtomicInteger();

            /**
             * Counts a start.
             *
             * @param framework the framework
             */
            public void start(Papoose framework) {
                STARTS.incrementAndGet();
            }

            /** Counts a stop. */
            public void stop() {
                STOPS.incrementAndGet();
            }
        }
    }
}
