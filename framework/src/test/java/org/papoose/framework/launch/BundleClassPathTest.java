// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.Marker;
import com.acme.fixture.base.Base;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.FrameworkListener;
import org.osgi.framework.launch.Framework;
import org.osgi.service.packageadmin.PackageAdmin;
import org.papoose.core.BundleClassLoader;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

/** Tests how the framework binds the entries of the Bundle-ClassPath header. */
public class BundleClassPathTest {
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
    public void missingClassPathEntryGivesOneInfoEvent() throws Exception {
        List<FrameworkEvent> events = new ArrayList<>();
        FrameworkListener listener =
                event -> {
                    synchronized (events) {
                        events.add(event);
                    }
                };
        context.addFrameworkListener(listener);

        Manifest bundleManifest = manifest("class.path");
        bundleManifest.getMainAttributes().putValue("Bundle-ClassPath", ".,missing.jar");
        InputStream bundleJar = jar(bundleManifest, Marker.class, Base.class);
        Bundle bundle = context.installBundle("test:class.path", bundleJar);

        bundle.start();
        bundle.loadClass(Marker.class.getName());
        bundle.loadClass(Base.class.getName());

        PackageAdmin packageAdmin = TestBundles.packageAdmin(context);

        assertTrue(TestBundles.refreshAndWait(context, packageAdmin, new Bundle[0]));

        List<FrameworkEvent> infoEvents = new ArrayList<>();
        synchronized (events) {
            for (FrameworkEvent event : events) {
                if (event.getType() == FrameworkEvent.INFO) {
                    infoEvents.add(event);
                }
            }
        }

        assertEquals(1, infoEvents.size());
        assertSame(bundle, infoEvents.get(0).getBundle());
        assertNotNull(infoEvents.get(0).getThrowable());
    }

    @Test(timeout = 60000)
    public void classIsLoadedFromDirectoryWithoutDirectoryEntry() throws Exception {
        Manifest bundleManifest = manifest("class.directory");
        bundleManifest.getMainAttributes().putValue("Bundle-ClassPath", "classes");
        InputStream bundleJar = jarWithClassUnder(bundleManifest, "classes/", Marker.class);
        Bundle bundle = context.installBundle("test:class.directory", bundleJar);

        Class<?> marker = bundle.loadClass(Marker.class.getName());

        assertTrue(marker.getClassLoader() instanceof BundleClassLoader);
    }

    @Test(timeout = 60000)
    public void classIsLoadedFromDirectoryWithTrailingSlash() throws Exception {
        Manifest bundleManifest = manifest("class.directory");
        bundleManifest.getMainAttributes().putValue("Bundle-ClassPath", "classes/");
        InputStream bundleJar = jarWithClassUnder(bundleManifest, "classes/", Marker.class);
        Bundle bundle = context.installBundle("test:class.directory", bundleJar);

        Class<?> marker = bundle.loadClass(Marker.class.getName());

        assertTrue(marker.getClassLoader() instanceof BundleClassLoader);
    }

    private static InputStream jarWithClassUnder(Manifest manifest, String prefix, Class<?> type)
            throws Exception {
        String path = type.getName().replace('.', '/') + ".class";
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(bytes, manifest)) {
            out.putNextEntry(new JarEntry(prefix + path));
            try (InputStream in =
                    BundleClassPathTest.class.getClassLoader().getResourceAsStream(path)) {
                byte[] buffer = new byte[4096];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    out.write(buffer, 0, count);
                }
            }
            out.closeEntry();
        }

        return new ByteArrayInputStream(bytes.toByteArray());
    }
}
