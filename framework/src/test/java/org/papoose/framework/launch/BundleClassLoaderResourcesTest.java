// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.Marker;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.launch.Framework;

import java.io.InputStream;
import java.net.URL;
import java.util.Enumeration;

/** Tests the resources that the class loader of a bundle finds. */
public class BundleClassLoaderResourcesTest {
    private static final String LAUNCHER_RESOURCE =
            Test.class.getName().replace('.', '/') + ".class";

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
    public void getResourcesDoesNotFindLauncherResourcesWithoutWire() throws Exception {
        ClassLoader classLoader = bundleClassLoader();

        assertNotNull(getClass().getClassLoader().getResource(LAUNCHER_RESOURCE));
        Enumeration<URL> resources = classLoader.getResources(LAUNCHER_RESOURCE);

        assertFalse(resources.hasMoreElements());
    }

    private ClassLoader bundleClassLoader() throws Exception {
        InputStream bundleJar = jar(manifest("holder"), Marker.class);
        Bundle bundle = context.installBundle("test:holder", bundleJar);
        Class<?> marker = bundle.loadClass(Marker.class.getName());

        return marker.getClassLoader();
    }
}
