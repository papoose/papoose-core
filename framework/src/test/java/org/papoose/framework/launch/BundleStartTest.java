// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.Marker;
import com.acme.fixture.activator.ThreadedLoadStartActivator;
import com.acme.fixture.base.Base;
import com.acme.fixture.derived.BaseUser;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.BundleException;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.SynchronousBundleListener;
import org.osgi.framework.launch.Framework;
import org.osgi.service.startlevel.StartLevel;

import java.io.InputStream;
import java.util.Arrays;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

/** Tests the start options and the lazy activation of bundles. */
public class BundleStartTest {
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
}
