// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.newFramework;
import static org.papoose.framework.launch.TestBundles.stopAndWait;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.launch.Framework;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.List;
import java.util.jar.Manifest;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Tests the launch of a framework whose store holds a bundle that the framework rejects. */
public class StoredBundleLoadTest {
    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    @Test(timeout = 60000)
    public void launchSkipsFragmentWithBundleActivator() throws Exception {
        Manifest rejected = fragmentManifest("h");
        rejected.getMainAttributes().putValue("Bundle-Activator", "com.acme.Activator");

        assertLaunchSkips(rejected);
    }

    @Test(timeout = 60000)
    public void launchSkipsFrameworkExtensionOfOtherBundle() throws Exception {
        assertLaunchSkips(fragmentManifest("other;extension:=framework"));
    }

    @Test(timeout = 60000)
    public void launchSkipsFragmentWithMalformedHost() throws Exception {
        assertLaunchSkips(fragmentManifest("h other"));
    }

    @Test(timeout = 60000)
    public void launchLoadsOneBundleForEachLocation() throws Exception {
        Manifest rejected = fragmentManifest("h");
        rejected.getMainAttributes().putValue("Bundle-Activator", "com.acme.Activator");

        long storedId;
        Framework framework = launch();
        try {
            InputStream fragmentJar = jar(fragmentManifest("h"));
            Bundle stored = framework.getBundleContext().installBundle("test:f", fragmentJar);
            storedId = stored.getBundleId();
        } finally {
            stopAndWait(framework);
        }

        replaceArchive(storedId, rejected);

        framework = launch();
        try {
            InputStream replacementJar = jar(manifest("f", "2.0.0"));
            framework.getBundleContext().installBundle("test:f", replacementJar);
        } finally {
            stopAndWait(framework);
        }

        replaceArchive(storedId, fragmentManifest("h"));

        framework = launch();
        try {
            int count = 0;
            for (Bundle bundle : framework.getBundleContext().getBundles()) {
                if ("test:f".equals(bundle.getLocation())) {
                    count++;
                }
            }
            assertEquals(1, count);
        } finally {
            stopAndWait(framework);
        }
    }

    private void assertLaunchSkips(Manifest rejected) throws Exception {
        long fragmentId;
        Framework framework = launch();
        try {
            BundleContext context = framework.getBundleContext();
            InputStream fragmentJar = jar(fragmentManifest("h"));
            fragmentId = context.installBundle("test:f", fragmentJar).getBundleId();
            InputStream bundleJar = jar(manifest("b"));
            context.installBundle("test:b", bundleJar);
        } finally {
            stopAndWait(framework);
        }

        replaceArchive(fragmentId, rejected);

        framework = launch();
        try {
            assertEquals(Bundle.ACTIVE, framework.getState());
            assertNull(find(framework, "test:f"));
            assertNotNull(find(framework, "test:b"));
        } finally {
            stopAndWait(framework);
        }

        replaceArchive(fragmentId, fragmentManifest("h"));

        framework = launch();
        try {
            Bundle fragment = find(framework, "test:f");
            assertNotNull(fragment);
            assertEquals(fragmentId, fragment.getBundleId());
        } finally {
            stopAndWait(framework);
        }
    }

    private Framework launch() throws Exception {
        Framework framework = newFramework(storage.getRoot(), Collections.emptyMap());
        framework.start();

        return framework;
    }

    private void replaceArchive(long bundleId, Manifest manifest) throws Exception {
        String directory = File.separator + bundleId + File.separator;
        List<Path> archives;
        try (Stream<Path> files = Files.walk(storage.getRoot().toPath())) {
            archives =
                    files.filter(file -> file.endsWith("archive.jar"))
                            .filter(file -> file.toString().contains(directory))
                            .collect(Collectors.toList());
        }
        assertEquals(1, archives.size());

        InputStream archive = jar(manifest);
        Files.copy(archive, archives.get(0), StandardCopyOption.REPLACE_EXISTING);
    }

    private static Bundle find(Framework framework, String location) {
        for (Bundle bundle : framework.getBundleContext().getBundles()) {
            if (location.equals(bundle.getLocation())) {
                return bundle;
            }
        }

        return null;
    }

    private static Manifest fragmentManifest(String host) {
        Manifest manifest = manifest("f");
        manifest.getMainAttributes().putValue("Fragment-Host", host);

        return manifest;
    }
}
