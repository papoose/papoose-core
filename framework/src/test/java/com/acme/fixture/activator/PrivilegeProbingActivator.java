// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.activator;

import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;

import java.security.AccessController;

/**
 * A bundle activator that records whether the code on the stack has the runtime permission {@link
 * #PROBE} when the class initializes and when the framework creates the activator. A field is
 * {@code null} until the step that sets it runs.
 */
public class PrivilegeProbingActivator implements BundleActivator {
    /** The name of the runtime permission that this class checks. */
    public static final String PROBE = "fixture.probe";

    /** Whether the stack had the permission when the class initialized. */
    public static volatile Boolean staticInitializerPrivileged;

    /** Whether the stack had the permission when the framework created the activator. */
    public static volatile Boolean constructorPrivileged;

    static {
        staticInitializerPrivileged = hasProbePermission();
    }

    /** Creates the activator and records whether the stack has the permission. */
    public PrivilegeProbingActivator() {
        constructorPrivileged = hasProbePermission();
    }

    @Override
    public void start(BundleContext context) {}

    @Override
    public void stop(BundleContext context) {}

    private static boolean hasProbePermission() {
        try {
            AccessController.checkPermission(new RuntimePermission(PROBE));

            return true;
        } catch (SecurityException e) {
            return false;
        }
    }
}
