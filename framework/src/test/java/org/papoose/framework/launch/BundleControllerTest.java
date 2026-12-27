// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.acme.fixture.fragment.FragmentMarker;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleException;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServiceListener;
import org.osgi.framework.launch.Framework;
import org.papoose.core.PapooseConstants;
import org.papoose.core.PapooseFrameworkFactory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/** Tests the bundle controller of the framework. */
public class BundleControllerTest {
    private Framework framework;
    private BundleContext context;

    @Before
    public void setUp() throws Exception {
        Map<String, String> configuration = new HashMap<>();
        configuration.put(PapooseConstants.PAPOOSE_FRAMEWORK_STORE_TYPE, "MEMORY");

        framework = new PapooseFrameworkFactory().newFramework(configuration);
        framework.init();
        framework.start();

        context = framework.getBundleContext();
    }

    @After
    public void tearDown() throws Exception {
        framework.stop();
        framework.waitForStop(0);
    }

    @Test(timeout = 10000)
    public void activatorAddsServiceListenerInStart() throws Exception {
        Bundle bundle = context.installBundle("test:listener", activatorJar());

        bundle.start();

        assertEquals(Bundle.ACTIVE, bundle.getState());
    }

    @Test(timeout = 10000)
    public void unsignedBundleHasEmptySignerCertificates() throws Exception {
        Bundle bundle = context.installBundle("test:listener", activatorJar());

        Map<?, ?> signers = bundle.getSignerCertificates(Bundle.SIGNERS_ALL);

        assertTrue(signers.isEmpty());
    }

    @Test(timeout = 10000)
    public void stopOfFragmentThrowsBundleException() throws Exception {
        Manifest manifest = TestBundles.manifest("org.papoose.test.fragment");
        manifest.getMainAttributes().putValue("Fragment-Host", "org.papoose.test.host");
        InputStream fragmentJar = TestBundles.jar(manifest);
        Bundle fragment = context.installBundle("test:fragment", fragmentJar);

        try {
            fragment.stop();
            fail("The stop of a fragment must throw a BundleException");
        } catch (BundleException expected) {
            assertEquals(Bundle.INSTALLED, fragment.getState());
        }
    }

    @Test(timeout = 10000)
    public void loadClassOfAttachedFragmentThrowsClassNotFoundException() throws Exception {
        String className = FragmentMarker.class.getName();
        String classFile = className.replace('.', '/') + ".class";
        Manifest fragmentManifest = TestBundles.manifest("f");
        fragmentManifest.getMainAttributes().putValue("Fragment-Host", "h");
        InputStream fragmentJar = TestBundles.jar(fragmentManifest, FragmentMarker.class);
        Bundle fragment = context.installBundle("test:f", fragmentJar);
        InputStream hostJar = TestBundles.jar(TestBundles.manifest("h"));
        Bundle host = context.installBundle("test:h", hostJar);
        host.start();
        assertEquals(Bundle.RESOLVED, fragment.getState());

        try {
            fragment.loadClass(className);
            fail("A fragment must not load a class");
        } catch (ClassNotFoundException expected) {
            // A fragment has no class loader.
        }
        assertNull(fragment.getResource(classFile));
        assertNull(fragment.getResources(classFile));
        assertNotNull(host.loadClass(className));
    }

    @Test(timeout = 10000)
    public void getResourcesOfMissingResourceReturnsNull() throws Exception {
        InputStream resolvableJar = TestBundles.jar(TestBundles.manifest("resolvable"));
        Bundle resolvable = context.installBundle("test:resolvable", resolvableJar);
        resolvable.start();
        Manifest unresolvableManifest = TestBundles.manifest("unresolvable");
        unresolvableManifest.getMainAttributes().putValue("Import-Package", "com.acme.missing");
        InputStream unresolvableJar = TestBundles.jar(unresolvableManifest);
        Bundle unresolvable = context.installBundle("test:unresolvable", unresolvableJar);

        assertNull(resolvable.getResources("no/such/resource.txt"));
        assertNull(unresolvable.getResources("no/such/resource.txt"));
        assertEquals(Bundle.INSTALLED, unresolvable.getState());
    }

    /** Adds itself as a service listener when its bundle starts. */
    public static class ListenerActivator implements BundleActivator, ServiceListener {
        @Override
        public void start(BundleContext bundleContext) {
            bundleContext.addServiceListener(this);
        }

        @Override
        public void stop(BundleContext bundleContext) {}

        @Override
        public void serviceChanged(ServiceEvent event) {}
    }

    private static InputStream activatorJar() throws IOException {
        Manifest manifest = new Manifest();
        Attributes attributes = manifest.getMainAttributes();
        attributes.put(Attributes.Name.MANIFEST_VERSION, "1.0");
        attributes.putValue("Bundle-ManifestVersion", "2");
        attributes.putValue("Bundle-SymbolicName", "org.papoose.test.listener");
        attributes.putValue("Bundle-Version", "1.0.0");
        attributes.putValue("Bundle-Activator", ListenerActivator.class.getName());
        attributes.putValue("Import-Package", "org.osgi.framework");

        String classFile = ListenerActivator.class.getName().replace('.', '/') + ".class";
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes, manifest);
                InputStream in =
                        BundleControllerTest.class
                                .getClassLoader()
                                .getResourceAsStream(classFile)) {
            out.putNextEntry(new JarEntry(classFile));
            byte[] buffer = new byte[4096];
            int count;
            while ((count = in.read(buffer)) != -1) {
                out.write(buffer, 0, count);
            }
            out.closeEntry();
        }

        return new ByteArrayInputStream(bytes.toByteArray());
    }
}
