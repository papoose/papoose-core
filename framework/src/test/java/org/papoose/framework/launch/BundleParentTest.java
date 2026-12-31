// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.newFramework;
import static org.papoose.framework.launch.TestBundles.stopAndWait;

import com.acme.fixture.Marker;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.Constants;
import org.osgi.framework.launch.Framework;

import java.io.InputStream;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.jar.Manifest;

/**
 * Tests the parent class loader that the {@code org.osgi.framework.bundle.parent} property sets.
 */
public class BundleParentTest {
    private static final String BUNDLE_CLASS = Bundle.class.getName();

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    @Test(timeout = 60000)
    public void defaultParentHidesFrameworkClassesWithWildcardDelegation() throws Exception {
        String[] parents = {
            null, Constants.FRAMEWORK_BUNDLE_PARENT_BOOT, Constants.FRAMEWORK_BUNDLE_PARENT_EXT
        };
        for (String parent : parents) {
            Framework framework = launch(parent, "*");
            try {
                Bundle bundle = install(framework, null);

                assertNotLoaded(bundle, BUNDLE_CLASS);
            } finally {
                stopAndWait(framework);
            }
        }
    }

    @Test(timeout = 60000)
    public void appAndFrameworkParentsGiveFrameworkClassesWithWildcardDelegation()
            throws Exception {
        String[] parents = {
            Constants.FRAMEWORK_BUNDLE_PARENT_APP, Constants.FRAMEWORK_BUNDLE_PARENT_FRAMEWORK
        };
        for (String parent : parents) {
            Framework framework = launch(parent, "*");
            try {
                Bundle bundle = install(framework, null);

                assertSame(Bundle.class, bundle.loadClass(BUNDLE_CLASS));
            } finally {
                stopAndWait(framework);
            }
        }
    }

    @Test(timeout = 60000)
    public void packageOutsideBootDelegationNeedsWire() throws Exception {
        Framework framework = launch(Constants.FRAMEWORK_BUNDLE_PARENT_FRAMEWORK, null);
        try {
            Bundle plain = install(framework, null);
            Bundle importer = install(framework, "org.osgi.framework");

            assertNotLoaded(plain, BUNDLE_CLASS);
            assertSame(Bundle.class, importer.loadClass(BUNDLE_CLASS));
        } finally {
            stopAndWait(framework);
        }
    }

    @Test(timeout = 60000)
    public void bootClassPathCodeDoesNotGetAClassOfTheParentThroughABundleClassLoader()
            throws Exception {
        String[] parents = {
            Constants.FRAMEWORK_BUNDLE_PARENT_APP, Constants.FRAMEWORK_BUNDLE_PARENT_FRAMEWORK
        };
        for (String parent : parents) {
            Framework framework = launch(parent, null);
            try {
                Manifest manifest = manifest("plain");
                InputStream jar = jar(manifest, Marker.class);
                Bundle bundle = framework.getBundleContext().installBundle("test:plain", jar);

                Class<?> marker = bundle.loadClass(Marker.class.getName());
                ClassLoader classLoader = marker.getClassLoader();

                Class<?>[] interfaces = {BundleActivator.class};
                InvocationHandler handler = (proxy, method, arguments) -> null;

                try {
                    Proxy.newProxyInstance(classLoader, interfaces, handler);
                    fail("The bundle class loader gave " + BundleActivator.class.getName());
                } catch (IllegalArgumentException expected) {
                    // The interface is not visible from the bundle class loader.
                }
            } finally {
                stopAndWait(framework);
            }
        }
    }

    private Framework launch(String parent, String bootDelegation) throws Exception {
        Map<String, String> configuration = new HashMap<>();
        if (parent != null) {
            configuration.put(Constants.FRAMEWORK_BUNDLE_PARENT, parent);
        }
        if (bootDelegation != null) {
            configuration.put(Constants.FRAMEWORK_BOOTDELEGATION, bootDelegation);
        }
        Framework framework = newFramework(storage.newFolder(), configuration);
        framework.init();
        framework.start();

        return framework;
    }

    private static Bundle install(Framework framework, String imports) throws Exception {
        String symbolicName = imports == null ? "plain" : "importer";
        Manifest manifest = manifest(symbolicName);
        if (imports != null) {
            manifest.getMainAttributes().putValue(Constants.IMPORT_PACKAGE, imports);
        }

        return framework.getBundleContext().installBundle("test:" + symbolicName, jar(manifest));
    }

    private static void assertNotLoaded(Bundle bundle, String className) {
        try {
            bundle.loadClass(className);
            fail("The bundle must not load " + className);
        } catch (ClassNotFoundException expected) {
            // The class is not visible to the bundle.
        }
    }
}
