// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.FixtureService;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.launch.Framework;
import org.papoose.core.PapooseConstants;
import org.papoose.core.PapooseFrameworkFactory;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.jar.Manifest;

/** Tests the check that the service object is an instance of each class that a bundle names. */
public class ServiceClassCheckTest {
    private static final String FIXTURE_SERVICE = FixtureService.class.getName();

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

    @Test(timeout = 60000)
    public void registerServiceChecksTheClassThatTheRegisteringBundleLoads() throws Exception {
        Manifest manifest = manifest("registrant");
        InputStream bundleJar = jar(manifest, FixtureService.class);
        Bundle registrant = context.installBundle("test:registrant", bundleJar);
        registrant.start();
        BundleContext registrantContext = registrant.getBundleContext();

        try {
            registrantContext.registerService(FIXTURE_SERVICE, new TestClassPathService(), null);
            fail("IllegalArgumentException expected");
        } catch (IllegalArgumentException expected) {
            // The bundle loads its own copy of the interface.
        }

        assertNull(registrantContext.getServiceReference(FIXTURE_SERVICE));
    }

    @Test(timeout = 60000)
    public void registerServiceRejectsAClassThatTheRegisteringBundleCannotLoad() throws Exception {
        Manifest manifest = manifest("registrant");
        InputStream bundleJar = jar(manifest);
        Bundle registrant = context.installBundle("test:registrant", bundleJar);
        registrant.start();
        BundleContext registrantContext = registrant.getBundleContext();

        try {
            registrantContext.registerService(FIXTURE_SERVICE, new TestClassPathService(), null);
            fail("IllegalArgumentException expected");
        } catch (IllegalArgumentException expected) {
            // The bundle has no copy of the interface and does not import its package.
        }

        assertNull(registrantContext.getServiceReference(FIXTURE_SERVICE));
    }

    /** A service object that implements the copy of the interface on the test class path. */
    private static final class TestClassPathService implements FixtureService {}
}
