// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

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
