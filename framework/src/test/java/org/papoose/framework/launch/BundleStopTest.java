// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.activator.RecordingActivator;
import com.acme.fixture.activator.RestartingStopActivator;
import com.acme.fixture.activator.RunnableStopActivator;
import com.acme.fixture.activator.ServiceUsingActivator;
import com.acme.fixture.activator.StartingStopActivator;
import com.acme.fixture.activator.ThrowingStopActivator;
import com.acme.fixture.activator.UninstallingStopActivator;
import com.acme.fixture.activator.UpdatingStopActivator;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.ServiceFactory;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.launch.Framework;
import org.osgi.service.startlevel.StartLevel;

import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicReference;
import java.util.jar.Manifest;

/** Tests the stop of bundles through the Start Level service. */
public class BundleStopTest {
    @Rule public final TemporaryFolder storage = new TemporaryFolder();
    @Rule public final TemporaryFolder updates = new TemporaryFolder();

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
    public void stopThrowsBundleExceptionWhenActivatorStopFails() throws Exception {
        Bundle bundle = installWithActivator("throwing", ThrowingStopActivator.class);
        bundle.start();

        try {
            bundle.stop();
            fail("A failure of BundleActivator.stop must give a BundleException");
        } catch (BundleException expected) {
            assertEquals(Bundle.RESOLVED, bundle.getState());
        }
    }

    @Test(timeout = 60000)
    public void stopAfterFailedStopDoesNotCallActivatorStopAgain() throws Exception {
        Manifest manifest = manifest("throwing");
        manifest.getMainAttributes().putValue("Bundle-ActivationPolicy", "lazy");
        Bundle bundle = installWithActivator(manifest, ThrowingStopActivator.class);
        String stopped = RecordingActivator.STOPPED + "throwing";
        System.clearProperty(stopped);

        try {
            bundle.start();

            try {
                bundle.stop();
                fail("A failure of BundleActivator.stop must give a BundleException");
            } catch (BundleException expected) {
                assertEquals("1", System.getProperty(stopped));
            }

            bundle.start(Bundle.START_ACTIVATION_POLICY);
            assertEquals(Bundle.STARTING, bundle.getState());
            bundle.stop();

            assertEquals(Bundle.RESOLVED, bundle.getState());
            assertEquals("1", System.getProperty(stopped));
        } finally {
            System.clearProperty(stopped);
        }
    }

    @Test(timeout = 60000)
    public void startInActivatorStopIsRejected() throws Exception {
        Bundle bundle = installWithActivator("starting", StartingStopActivator.class);
        String started = RecordingActivator.STARTED + "starting";
        String stopped = RecordingActivator.STOPPED + "starting";
        StartLevel startLevel = startLevel();
        System.clearProperty(started);
        System.clearProperty(stopped);

        try {
            for (int cycle = 1; cycle <= 2; cycle++) {
                String calls = Integer.toString(cycle);
                Throwable failure = null;
                bundle.start();

                try {
                    bundle.stop();
                } catch (BundleException be) {
                    failure = be.getCause();
                }

                assertEquals(Bundle.RESOLVED, bundle.getState());
                assertEquals(calls, System.getProperty(started));
                assertEquals(calls, System.getProperty(stopped));
                assertTrue(failure instanceof BundleException);
                assertFalse(startLevel.isBundlePersistentlyStarted(bundle));
            }
        } finally {
            System.clearProperty(started);
            System.clearProperty(stopped);
        }
    }

    @Test(timeout = 60000)
    public void restartInActivatorStopDoesNotKeepActivator() throws Exception {
        Manifest manifest = manifest("restarting");
        manifest.getMainAttributes().putValue("Bundle-ActivationPolicy", "lazy");
        Bundle bundle = installWithActivator(manifest, RestartingStopActivator.class);
        String stopped = RecordingActivator.STOPPED + "restarting";
        System.clearProperty(stopped);

        try {
            bundle.start();
            bundle.stop();
            assertEquals(Bundle.RESOLVED, bundle.getState());
            assertEquals("1", System.getProperty(stopped));

            bundle.start(Bundle.START_ACTIVATION_POLICY);
            assertEquals(Bundle.STARTING, bundle.getState());
            bundle.stop();

            assertEquals(Bundle.RESOLVED, bundle.getState());
            assertEquals("1", System.getProperty(stopped));
        } finally {
            System.clearProperty(stopped);
        }
    }

    @Test(timeout = 60000)
    public void updateInActivatorStopIsRejected() throws Exception {
        Manifest updatedManifest = manifest("updated");
        updatedManifest
                .getMainAttributes()
                .putValue("Bundle-Activator", RecordingActivator.class.getName());
        updatedManifest.getMainAttributes().putValue("Import-Package", "org.osgi.framework");
        File updatedJar = new File(updates.getRoot(), "updated.jar");
        try (InputStream in = jar(updatedManifest, RecordingActivator.class)) {
            Files.copy(in, updatedJar.toPath());
        }

        Manifest manifest = manifest("updating");
        String updateLocation = updatedJar.toURI().toString();
        manifest.getMainAttributes().putValue("Bundle-UpdateLocation", updateLocation);
        Bundle bundle = installWithActivator(manifest, UpdatingStopActivator.class);
        String updatingStopped = RecordingActivator.STOPPED + "updating";
        String updatedStarted = RecordingActivator.STARTED + "updated";
        System.clearProperty(updatingStopped);
        System.clearProperty(updatedStarted);

        try {
            Throwable failure = null;
            bundle.start();

            try {
                bundle.stop();
            } catch (BundleException be) {
                failure = be.getCause();
            }

            assertTrue(failure instanceof BundleException);
            assertEquals("updating", bundle.getSymbolicName());
            assertEquals(Bundle.RESOLVED, bundle.getState());

            bundle.start();
            assertEquals(Bundle.ACTIVE, bundle.getState());
            bundle.stop();

            assertEquals(Bundle.RESOLVED, bundle.getState());
            assertNull(System.getProperty(updatedStarted));
        } finally {
            System.clearProperty(updatingStopped);
            System.clearProperty(updatedStarted);
        }
    }

    @Test(timeout = 60000)
    public void stopSucceedsIfActivatorCatchesRejectedUpdate() throws Exception {
        Bundle bundle = installWithActivator("catching", RunnableStopActivator.class);
        Manifest updatedManifest = manifest("updated");
        ClosingStream stream = new ClosingStream(jar(updatedManifest));
        AtomicReference<Exception> failure = new AtomicReference<>();
        Runnable update =
                () -> {
                    try {
                        bundle.update(stream);
                    } catch (BundleException be) {
                        failure.set(be);
                    }
                };
        context.registerService(Runnable.class.getName(), update, null);
        bundle.start();
        BundleEvents events = BundleEvents.record(context, bundle);

        bundle.stop(Bundle.STOP_TRANSIENT);

        assertNotNull(failure.get());
        assertTrue(stream.closed);
        assertEquals("catching", bundle.getSymbolicName());
        assertEquals(Bundle.RESOLVED, bundle.getState());
        assertEquals(Arrays.asList("STOPPING", "STOPPED"), events.get());
        assertTrue(startLevel().isBundlePersistentlyStarted(bundle));
    }

    @Test(timeout = 60000)
    public void updateWaitsForStopOfOtherThread() throws Exception {
        Bundle bundle = installWithActivator("waiting", RunnableStopActivator.class);
        Manifest updatedManifest = manifest("updated");
        InputStream updatedJar = jar(updatedManifest);
        CountDownLatch stopping = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Runnable block =
                () -> {
                    stopping.countDown();
                    try {
                        release.await();
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                    }
                };
        context.registerService(Runnable.class.getName(), block, null);
        bundle.start();
        FutureTask<Void> update =
                new FutureTask<>(
                        () -> {
                            bundle.update(updatedJar);
                            return null;
                        });
        Thread updater = new Thread(update);

        try {
            startLevel().setBundleStartLevel(bundle, 100);
            stopping.await();
            updater.start();

            while (updater.getState() == Thread.State.NEW
                    || updater.getState() == Thread.State.RUNNABLE) {
                Thread.sleep(10);
            }
        } finally {
            release.countDown();
        }

        update.get();
        assertEquals("updated", bundle.getSymbolicName());
    }

    @Test(timeout = 60000)
    public void stopReleasesServicesThatBundleUses() throws Exception {
        List<Bundle> released = new CopyOnWriteArrayList<>();
        RunnableFactory factory = new RunnableFactory(released);
        context.registerService(Runnable.class.getName(), factory, null);
        Bundle bundle = installWithActivator("user", ServiceUsingActivator.class);
        bundle.start();

        bundle.stop();

        assertTrue(released.contains(bundle));
    }

    @Test(timeout = 60000)
    public void stopThrowsBundleExceptionWhenActivatorUninstallsBundle() throws Exception {
        Bundle bundle = installWithActivator("uninstalling", UninstallingStopActivator.class);
        bundle.start();

        try {
            bundle.stop();
            fail("An uninstall during BundleActivator.stop must give a BundleException");
        } catch (BundleException expected) {
            assertEquals(Bundle.UNINSTALLED, bundle.getState());
        }
    }

    private StartLevel startLevel() {
        ServiceReference reference = context.getServiceReference(StartLevel.class.getName());

        return (StartLevel) context.getService(reference);
    }

    private Bundle installWithActivator(String symbolicName, Class<?> activator) throws Exception {
        Manifest manifest = manifest(symbolicName);

        return installWithActivator(manifest, activator);
    }

    private Bundle installWithActivator(Manifest manifest, Class<?> activator) throws Exception {
        manifest.getMainAttributes().putValue("Bundle-Activator", activator.getName());
        manifest.getMainAttributes().putValue("Import-Package", "org.osgi.framework");
        InputStream bundleJar = jar(manifest, activator);

        return context.installBundle("test:" + activator.getSimpleName(), bundleJar);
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

    /** A service factory that records each bundle that releases its service. */
    private static class RunnableFactory implements ServiceFactory {
        private final List<Bundle> released;

        RunnableFactory(List<Bundle> released) {
            this.released = released;
        }

        @Override
        public Object getService(Bundle bundle, ServiceRegistration registration) {
            return (Runnable) () -> {};
        }

        @Override
        public void ungetService(Bundle bundle, ServiceRegistration registration, Object service) {
            released.add(bundle);
        }
    }
}
