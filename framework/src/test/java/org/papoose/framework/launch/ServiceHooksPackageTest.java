// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.hooks.service.EventHook;
import org.osgi.framework.launch.Framework;

import java.util.jar.Attributes;
import java.util.jar.Manifest;

/** Tests the export of the service hooks package by the system bundle. */
public class ServiceHooksPackageTest {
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
    public void bundleThatImportsTheServiceHooksPackageResolvesAndLoadsEventHook()
            throws Exception {
        Manifest manifest = manifest("test.hooks");
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue(
                "Import-Package", "org.osgi.framework.hooks.service;version=\"[1.0,2.0)\"");
        Bundle bundle = context.installBundle("test:hooks", jar(manifest));

        bundle.start();

        assertEquals(Bundle.ACTIVE, bundle.getState());
        Class<?> loaded = bundle.loadClass(EventHook.class.getName());
        assertSame(EventHook.class, loaded);
    }
}
