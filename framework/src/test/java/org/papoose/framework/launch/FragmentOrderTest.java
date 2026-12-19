// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.jarWithEntry;
import static org.papoose.framework.launch.TestBundles.manifest;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.launch.Framework;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.jar.Manifest;

/** Tests the order in which a host bundle attaches and searches its fragment bundles. */
public class FragmentOrderTest {
    private static final String RESOURCE = "order.txt";
    private static final int FRAGMENTS = 6;

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Framework framework;
    private BundleContext context;

    /**
     * Starts a framework with a file store and the Package Admin service.
     *
     * @throws Exception if the framework does not start
     */
    @Before
    public void setUp() throws Exception {
        framework = TestBundles.startFrameworkWithServices(storage.getRoot());
        context = framework.getBundleContext();
    }

    /**
     * Stops the framework and waits until it is stopped.
     *
     * @throws Exception if the framework does not stop
     */
    @After
    public void tearDown() throws Exception {
        framework.stop();
        framework.waitForStop(0);
    }

    /**
     * Installs fragments before their host and checks that the host returns the resources of the
     * fragments in ascending bundle id order.
     *
     * @throws Exception if a bundle cannot be installed, started or read
     */
    @Test(timeout = 60000)
    public void hostSearchesFragmentsInAscendingBundleIdOrder() throws Exception {
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < FRAGMENTS; i++) {
            String name = "f" + i;
            installFragment(name);
            expected.add(name);
        }

        Manifest hostManifest = manifest("h");
        InputStream hostJar = jar(hostManifest);
        Bundle host = context.installBundle("test:host", hostJar);

        host.start();

        Enumeration<?> resources = host.getResources(RESOURCE);
        List<String> actual = new ArrayList<>();
        while (resources.hasMoreElements()) {
            URL url = (URL) resources.nextElement();
            String line = firstLine(url);
            actual.add(line);
        }

        assertEquals(expected, actual);
    }

    private void installFragment(String name) throws Exception {
        Manifest manifest = manifest("org.papoose.test." + name);
        manifest.getMainAttributes().putValue("Fragment-Host", "h");
        InputStream fragmentJar = jarWithEntry(manifest, RESOURCE, name);

        context.installBundle("test:" + name, fragmentJar);
    }

    private static String firstLine(URL url) throws IOException {
        InputStream in = url.openStream();
        InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8);
        try (BufferedReader lines = new BufferedReader(reader)) {
            return lines.readLine();
        }
    }
}
