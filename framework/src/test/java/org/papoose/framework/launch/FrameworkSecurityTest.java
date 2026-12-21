// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;
import static org.papoose.framework.launch.TestBundles.newFramework;
import static org.papoose.framework.launch.TestBundles.stopAndWait;

import com.acme.fixture.Marker;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.launch.Framework;

import java.io.InputStream;
import java.security.AllPermission;
import java.security.CodeSource;
import java.security.Permission;
import java.security.PermissionCollection;
import java.security.Permissions;
import java.security.Policy;
import java.security.ProtectionDomain;
import java.util.Collections;
import java.util.Map;

/** Tests the security checks and the security manager of a framework. */
public class FrameworkSecurityTest {
    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    private Policy savedPolicy;

    @Before
    public void setUp() {
        savedPolicy = Policy.getPolicy();
        Policy.setPolicy(new AllPermissionPolicy());
    }

    @After
    public void tearDown() {
        System.setSecurityManager(null);
        Policy.setPolicy(savedPolicy);
    }

    @Test(timeout = 60000)
    public void initThrowsSecurityExceptionWithoutAllPermission() throws Exception {
        Framework framework = newFramework(storage.getRoot(), Collections.emptyMap());
        System.setSecurityManager(new NoAllPermissionSecurityManager());

        try {
            framework.init();
            fail("init must throw a SecurityException without AllPermission");
        } catch (SecurityException expected) {
            assertEquals(Bundle.INSTALLED, framework.getState());
        } finally {
            System.setSecurityManager(null);
        }
    }

    @Test(timeout = 60000)
    public void initInstallsSecurityManagerForOsgi() throws Exception {
        Framework framework = newFramework(storage.getRoot(), osgiSecurity());

        framework.init();
        try {
            assertNotNull(System.getSecurityManager());
        } finally {
            stopAndWait(framework);
        }
    }

    @Test(timeout = 60000)
    public void stopRemovesSecurityManager() throws Exception {
        Framework framework = newFramework(storage.getRoot(), osgiSecurity());
        framework.init();

        stopAndWait(framework);

        assertNull(System.getSecurityManager());
    }

    @Test(timeout = 60000)
    public void frameworkRunsUnderDefaultPolicy() throws Exception {
        Policy.setPolicy(savedPolicy);
        Framework framework = newFramework(storage.getRoot(), osgiSecurity());

        try {
            framework.start();
            BundleContext context = framework.getBundleContext();
            InputStream bundleJar = jar(manifest("secured"), Marker.class);
            Bundle bundle = context.installBundle("test:secured", bundleJar);
            assertNotNull(bundle.loadClass(Marker.class.getName()));
            assertEquals(Bundle.ACTIVE, framework.getState());
        } finally {
            stopAndWait(framework);
        }

        assertNull(System.getSecurityManager());
        assertSame(savedPolicy, Policy.getPolicy());
    }

    @Test(timeout = 60000)
    public void initThrowsSecurityExceptionWhenSecurityManagerIsInstalled() throws Exception {
        Framework framework = newFramework(storage.getRoot(), osgiSecurity());
        System.setSecurityManager(new PermissiveSecurityManager());
        try {
            framework.init();
            fail("init must throw a SecurityException when a security manager is installed");
        } catch (SecurityException expected) {
            assertEquals(Bundle.INSTALLED, framework.getState());
        } finally {
            System.setSecurityManager(null);
        }

        framework.init();
        stopAndWait(framework);
        System.setSecurityManager(new PermissiveSecurityManager());
        try {
            framework.start();
            fail("start must throw a SecurityException when a security manager is installed");
        } catch (SecurityException expected) {
            assertEquals(Bundle.RESOLVED, framework.getState());
        } finally {
            System.setSecurityManager(null);
        }
    }

    private static Map<String, String> osgiSecurity() {
        return Collections.singletonMap(
                Constants.FRAMEWORK_SECURITY, Constants.FRAMEWORK_SECURITY_OSGI);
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

    /** A security manager that permits each check. */
    private static class PermissiveSecurityManager extends SecurityManager {
        @Override
        public void checkPermission(Permission permission) {}

        @Override
        public void checkPermission(Permission permission, Object context) {}
    }

    /** A security manager that refuses only {@link AllPermission}. */
    private static final class NoAllPermissionSecurityManager extends PermissiveSecurityManager {
        @Override
        public void checkPermission(Permission permission) {
            if (permission instanceof AllPermission) {
                throw new SecurityException("AllPermission is refused");
            }
        }
    }
}
