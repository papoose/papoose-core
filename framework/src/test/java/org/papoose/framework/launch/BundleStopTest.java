// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.activator.ServiceUsingActivator;
import com.acme.fixture.activator.ThrowingStopActivator;
import com.acme.fixture.activator.UninstallingStopActivator;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.ServiceFactory;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.launch.Framework;

import java.io.InputStream;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.jar.Manifest;

/** Tests the stop of bundles through the Start Level service. */
public class BundleStopTest {
    @Rule public final TemporaryFolder storage = new TemporaryFolder();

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

    private Bundle installWithActivator(String symbolicName, Class<?> activator) throws Exception {
        Manifest manifest = manifest(symbolicName);
        manifest.getMainAttributes().putValue("Bundle-Activator", activator.getName());
        manifest.getMainAttributes().putValue("Import-Package", "org.osgi.framework");
        InputStream bundleJar = jar(manifest, activator);

        return context.installBundle("test:" + symbolicName, bundleJar);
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
