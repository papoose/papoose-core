// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.newFramework;
import static org.papoose.framework.launch.TestBundles.servicesConfiguration;
import static org.papoose.framework.launch.TestBundles.stopAndWait;

import com.acme.fixture.permission.CallRunner;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.launch.Framework;
import org.osgi.service.permissionadmin.PermissionAdmin;
import org.osgi.service.permissionadmin.PermissionInfo;
import org.papoose.core.PapooseConstants;

import java.io.InputStream;
import java.net.URL;
import java.security.AllPermission;
import java.security.CodeSource;
import java.security.Permission;
import java.security.PermissionCollection;
import java.security.Permissions;
import java.security.Policy;
import java.security.ProtectionDomain;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.Function;

/**
 * Tests the admin permission that each bundle has for its own resources, metadata, classes and
 * context. The framework has a security manager and the Permission Admin service.
 */
public class ImplicitAdminPermissionTest {
    private static final String RUNNER_PATH =
            CallRunner.class.getName().replace('.', '/') + ".class";

    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Policy savedPolicy;
    private Framework framework;
    private BundleContext context;
    private PermissionAdmin permissionAdmin;

    @Before
    public void setUp() throws Exception {
        savedPolicy = Policy.getPolicy();
        Policy.setPolicy(new AllPermissionPolicy());

        Map<String, String> configuration = servicesConfiguration();
        configuration.put(Constants.FRAMEWORK_SECURITY, Constants.FRAMEWORK_SECURITY_OSGI);
        String services = configuration.get(PapooseConstants.PAPOOSE_BOOT_LEVEL_SERVICES);
        configuration.put(
                PapooseConstants.PAPOOSE_BOOT_LEVEL_SERVICES, services + ",permission-admin");
        configuration.put("permission-admin", "org.papoose.core.PermissionAdminImpl");
        configuration.put(
                PapooseConstants.PAPOOSE_FRAMEWORK_NAME,
                "org.papoose.implicit.permission." + System.nanoTime());
        framework = newFramework(storage.getRoot(), configuration);
        framework.init();
        framework.start();

        context = framework.getBundleContext();
        ServiceReference permissionReference =
                context.getServiceReference(PermissionAdmin.class.getName());
        permissionAdmin = (PermissionAdmin) context.getService(permissionReference);
    }

    @After
    public void tearDown() throws Exception {
        try {
            stopAndWait(framework);
        } finally {
            System.setSecurityManager(null);
            Policy.setPolicy(savedPolicy);
        }
    }

    @Test(timeout = 60000)
    public void bundleWithoutPermissionsAccessesItsOwnResourcesAndContext() throws Exception {
        InputStream otherJar = jar(manifest("other"), CallRunner.class);
        Bundle other = context.installBundle("test:other", otherJar);
        InputStream callerJar = jar(manifest("caller"), CallRunner.class);
        Bundle caller = context.installBundle("test:caller", callerJar);
        Function<Callable<?>, Exception> runner = restrictedRunner(caller);

        URL[] urls = new URL[3];

        Exception resource = runner.apply(() -> urls[0] = caller.getResource(RUNNER_PATH));
        Exception entry = runner.apply(() -> urls[1] = caller.getEntry(RUNNER_PATH));
        Exception headers = runner.apply(caller::getHeaders);
        Exception location = runner.apply(caller::getLocation);
        Exception loadClass = runner.apply(() -> caller.loadClass(CallRunner.class.getName()));
        Exception bundleContext = runner.apply(caller::getBundleContext);
        Exception otherLocation = runner.apply(other::getLocation);
        Exception otherResource = runner.apply(() -> urls[2] = other.getResource(RUNNER_PATH));

        assertNull(resource);
        assertNotNull(urls[0]);
        assertNull(entry);
        assertNotNull(urls[1]);
        assertNull(headers);
        assertNull(location);
        assertNull(loadClass);
        assertNull(bundleContext);
        assertTrue(otherLocation instanceof SecurityException);
        assertNull(otherResource);
        assertNull(urls[2]);
    }

    /**
     * Loads the class {@link CallRunner} from a caller bundle and then gives the caller bundle no
     * permissions.
     *
     * @param caller the caller bundle, which has the class {@link CallRunner}
     * @return the runner that runs a call with the permissions of the caller bundle
     */
    @SuppressWarnings("unchecked")
    private Function<Callable<?>, Exception> restrictedRunner(Bundle caller) throws Exception {
        Class<?> runnerClass = caller.loadClass(CallRunner.class.getName());
        Function<Callable<?>, Exception> runner =
                (Function<Callable<?>, Exception>) runnerClass.newInstance();

        permissionAdmin.setPermissions(caller.getLocation(), new PermissionInfo[0]);

        return runner;
    }

    /** A policy that grants all permissions to all code. */
    private static final class AllPermissionPolicy extends Policy {
        @Override
        public PermissionCollection getPermissions(CodeSource codeSource) {
            Permissions permissions = new Permissions();
            permissions.add(new AllPermission());

            return permissions;
        }

        @Override
        public boolean implies(ProtectionDomain domain, Permission permission) {
            return true;
        }
    }
}
