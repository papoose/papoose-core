// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.permission;

import org.osgi.framework.BundleEvent;
import org.osgi.framework.SynchronousBundleListener;

import java.security.AccessController;

/**
 * A synchronous bundle listener that records whether the code on the stack has the runtime
 * permission {@link #PROBE} when the listener receives an event.
 */
public class ProbingBundleListener implements SynchronousBundleListener {
    /** The name of the runtime permission that this class checks. */
    public static final String PROBE = "fixture.probe";

    /**
     * Whether the stack had the permission when the listener received the last event. The value is
     * {@code null} until the listener receives an event.
     */
    public static volatile Boolean probePermitted;

    @Override
    public void bundleChanged(BundleEvent event) {
        try {
            AccessController.checkPermission(new RuntimePermission(PROBE));

            probePermitted = true;
        } catch (SecurityException e) {
            probePermitted = false;
        }
    }
}
