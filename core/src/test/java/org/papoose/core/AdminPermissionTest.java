// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.papoose.core.mock.MockArchiveStore;
import org.papoose.core.mock.MockBundleStore;
import org.papoose.core.mock.MockStore;

import java.security.BasicPermission;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Tests {@link AdminPermission#implies}. */
public class AdminPermissionTest {
    private ExecutorService executorService;
    private Papoose framework;

    @Before
    public void setUp() {
        executorService =
                new ThreadPoolExecutor(5, 5, 60, TimeUnit.SECONDS, new PriorityBlockingQueue<>());
        framework = new Papoose(new MockStore(), executorService, new Properties());
    }

    @After
    public void tearDown() {
        executorService.shutdownNow();
    }

    @Test
    public void permissionWithAllActionsImpliesOneAction() {
        assertTrue(
                new AdminPermission("*", "*")
                        .implies(new AdminPermission("*", AdminPermission.EXECUTE)));
    }

    @Test
    public void permissionDoesNotImplyAnActionThatItLacks() {
        assertFalse(
                new AdminPermission("*", AdminPermission.EXECUTE)
                        .implies(new AdminPermission("*", AdminPermission.LIFECYCLE)));
    }

    @Test
    public void permissionDoesNotImplyAPermissionOfAnotherType() {
        assertFalse(new AdminPermission().implies(new BasicPermission("x") {}));
    }

    @Test
    public void filterPermissionDoesNotImplyTheWildcardPermission() {
        assertFalse(new AdminPermission("(id=1)", "*").implies(new AdminPermission("*", "*")));
    }

    @Test
    public void wildcardPermissionImpliesTheWildcardPermission() {
        assertTrue(new AdminPermission("*", "*").implies(new AdminPermission("*", "*")));
    }

    @Test
    public void filterPermissionImpliesTheBundleThatItMatches() {
        BundleController bundle = bundle(1);

        assertTrue(
                new AdminPermission("(id=1)", "*")
                        .implies(new AdminPermission(bundle, AdminPermission.EXECUTE)));
    }

    @Test
    public void filterPermissionDoesNotImplyABundleThatItDoesNotMatch() {
        BundleController bundle = bundle(2);

        assertFalse(
                new AdminPermission("(id=1)", "*")
                        .implies(new AdminPermission(bundle, AdminPermission.EXECUTE)));
    }

    @Test
    public void wildcardPermissionImpliesAnyBundle() {
        BundleController bundle = bundle(2);

        assertTrue(
                new AdminPermission("*", "*")
                        .implies(new AdminPermission(bundle, AdminPermission.EXECUTE)));
    }

    @Test
    public void filterPermissionDoesNotImplyABundleForAnActionThatItLacks() {
        BundleController bundle = bundle(1);

        assertFalse(
                new AdminPermission("(id=1)", AdminPermission.EXECUTE)
                        .implies(new AdminPermission(bundle, AdminPermission.LIFECYCLE)));
    }

    @Test
    public void permissionMadeWithABundleImpliesNothing() {
        BundleController bundle = bundle(1);
        AdminPermission permission = new AdminPermission(bundle, AdminPermission.EXECUTE);

        assertFalse(permission.implies(new AdminPermission(bundle, AdminPermission.EXECUTE)));
        assertFalse(permission.implies(new AdminPermission("*", AdminPermission.EXECUTE)));
    }

    @Test
    public void permissionWithAFilterOtherThanTheWildcardIsImpliedByNoPermission() {
        AdminPermission permission = new AdminPermission("(id=1)", "*");

        assertFalse(permission.implies(permission));
        assertFalse(new AdminPermission("*", "*").implies(permission));
    }

    @Test
    public void eachActionIsReportedWithTheActionsThatItImplies() {
        String[] actions = {
            AdminPermission.CLASS,
            AdminPermission.EXECUTE,
            AdminPermission.EXTENSIONLIFECYCLE,
            AdminPermission.LIFECYCLE,
            AdminPermission.LISTENER,
            AdminPermission.METADATA,
            AdminPermission.RESOLVE,
            AdminPermission.RESOURCE,
            AdminPermission.STARTLEVEL
        };

        for (String action : actions) {
            String expected = action;
            if (AdminPermission.CLASS.equals(action) || AdminPermission.EXECUTE.equals(action)) {
                expected = action + "," + AdminPermission.RESOLVE;
            } else if (AdminPermission.RESOURCE.equals(action)) {
                expected = AdminPermission.RESOLVE + "," + action;
            }

            assertEquals(expected, new AdminPermission("*", action).getActions());
        }
    }

    @Test
    public void classExecuteAndResourceImplyResolve() {
        AdminPermission resolve = new AdminPermission("*", AdminPermission.RESOLVE);

        assertTrue(new AdminPermission("*", AdminPermission.CLASS).implies(resolve));
        assertTrue(new AdminPermission("*", AdminPermission.EXECUTE).implies(resolve));
        assertTrue(new AdminPermission("*", AdminPermission.RESOURCE).implies(resolve));
    }

    @Test
    public void allActionsAreReportedInCanonicalOrder() {
        assertEquals(
                "class,execute,extensionLifecycle,lifecycle,listener,metadata,resolve,resource,"
                        + "startlevel",
                new AdminPermission("*", "*").getActions());
    }

    @Test
    public void eachActionImpliesOnlyItselfAndTheActionsThatItImplies() {
        String[] actions = {
            AdminPermission.CLASS,
            AdminPermission.EXECUTE,
            AdminPermission.EXTENSIONLIFECYCLE,
            AdminPermission.LIFECYCLE,
            AdminPermission.LISTENER,
            AdminPermission.METADATA,
            AdminPermission.RESOLVE,
            AdminPermission.RESOURCE,
            AdminPermission.STARTLEVEL
        };

        for (String granted : actions) {
            boolean grantsResolve =
                    AdminPermission.CLASS.equals(granted)
                            || AdminPermission.EXECUTE.equals(granted)
                            || AdminPermission.RESOURCE.equals(granted);

            for (String requested : actions) {
                boolean implied =
                        granted.equals(requested)
                                || (grantsResolve && AdminPermission.RESOLVE.equals(requested));

                assertEquals(
                        granted + " implies " + requested,
                        implied,
                        new AdminPermission("*", granted)
                                .implies(new AdminPermission("*", requested)));
            }
        }
    }

    private BundleController bundle(long id) {
        BundleController bundle =
                new BundleController(framework, new MockBundleStore(id, "mock:location"));
        bundle.setCurrentGeneration(new BundleGeneration(bundle, new MockArchiveStore()));
        return bundle;
    }
}
