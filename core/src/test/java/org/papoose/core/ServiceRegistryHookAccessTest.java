// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.junit.After;
import org.junit.Assert;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.BundleContext;
import org.osgi.framework.hooks.service.EventHook;
import org.osgi.framework.hooks.service.FindHook;
import org.osgi.framework.hooks.service.ListenerHook;
import org.papoose.core.mock.MockStore;

import java.security.AccessControlContext;
import java.security.AccessControlException;
import java.security.AccessController;
import java.security.Permission;
import java.security.Permissions;
import java.security.Policy;
import java.security.PrivilegedAction;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ScheduledThreadPoolExecutor;

/** Tests the access control context of the calls of service hooks by the framework. */
public class ServiceRegistryHookAccessTest {
    private static final String RUNNABLE = Runnable.class.getName();
    private static final Permission HOOK_PERMISSION = new RuntimePermission("papoose.test.hook");

    private Papoose papoose;
    private BundleContext context;
    private Policy originalPolicy;
    private final List<Boolean> granted = new ArrayList<>();

    @Before
    public void setUp() throws Exception {
        papoose =
                new Papoose(new MockStore(), new ScheduledThreadPoolExecutor(1), new Properties());
        papoose.start();

        context = papoose.getSystemBundleContext();
        originalPolicy = Policy.getPolicy();
    }

    @After
    public void tearDown() throws Exception {
        System.setSecurityManager(null);
        Policy.setPolicy(originalPolicy);

        papoose.stop();
        papoose.waitForStop(0);
    }

    @Test
    public void eventHookRunsWithTheFrameworkAccessControlContext() {
        EventHook hook = (event, contexts) -> granted.add(hasHookPermission());
        context.registerService(EventHook.class.getName(), hook, null);

        runWithoutPermissions(() -> context.registerService(RUNNABLE, (Runnable) () -> {}, null));

        Assert.assertEquals(Collections.singletonList(true), granted);
    }

    @Test
    public void listenerHookRunsWithTheFrameworkAccessControlContext() {
        ListenerHook hook =
                new ListenerHook() {
                    @Override
                    public void added(Collection listeners) {
                        granted.add(hasHookPermission());
                    }

                    @Override
                    public void removed(Collection listeners) {
                        granted.add(hasHookPermission());
                    }
                };
        context.registerService(ListenerHook.class.getName(), hook, null);
        granted.clear();

        runWithoutPermissions(
                () -> {
                    context.addServiceListener(event -> {});
                    return null;
                });

        Assert.assertEquals(Collections.singletonList(true), granted);
    }

    @Test
    public void findHookRunsWithTheFrameworkAccessControlContext() {
        FindHook hook =
                (findContext, name, filter, allServices, references) ->
                        granted.add(hasHookPermission());
        context.registerService(FindHook.class.getName(), hook, null);

        runWithoutPermissions(() -> context.getServiceReference(RUNNABLE));

        Assert.assertEquals(Collections.singletonList(true), granted);
    }

    /**
     * Runs an action in an access control context that has no permissions, with a security manager
     * that checks only {@link #HOOK_PERMISSION}. Each other protection domain has all permissions.
     *
     * @param action the action
     */
    private void runWithoutPermissions(PrivilegedAction<?> action) {
        ProtectionDomain noPermissions = new ProtectionDomain(null, new Permissions());
        AccessControlContext caller =
                new AccessControlContext(new ProtectionDomain[] {noPermissions});
        Policy.setPolicy(new AllPermissionPolicy());
        Assume.assumeTrue(installSecurityManager());

        try {
            AccessController.doPrivileged(action, caller);
        } finally {
            System.setSecurityManager(null);
        }
    }

    private static boolean hasHookPermission() {
        try {
            AccessController.checkPermission(HOOK_PERMISSION);

            return true;
        } catch (AccessControlException e) {
            return false;
        }
    }

    /**
     * Installs a {@link HookPermissionSecurityManager}.
     *
     * @return {@code false} if the Java runtime does not let a program install a security manager
     */
    private static boolean installSecurityManager() {
        try {
            System.setSecurityManager(new HookPermissionSecurityManager());

            return true;
        } catch (UnsupportedOperationException e) {
            // The Java runtime does not let a program install a security manager.
            return false;
        }
    }

    /** A policy that gives all permissions to each protection domain that asks the policy. */
    private static class AllPermissionPolicy extends Policy {
        @Override
        public boolean implies(ProtectionDomain domain, Permission permission) {
            return true;
        }
    }

    /**
     * A security manager that checks only {@link #HOOK_PERMISSION}. The check uses the access
     * control context of the caller.
     */
    private static class HookPermissionSecurityManager extends SecurityManager {
        @Override
        public void checkPermission(Permission permission) {
            if (HOOK_PERMISSION.equals(permission)) {
                AccessController.checkPermission(permission);
            }
        }
    }
}
