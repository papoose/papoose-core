// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

/** The persistent autostart setting of a bundle. */
public enum AutostartSetting {
    /** The bundle is not persistently started. */
    STOPPED,
    /**
     * The bundle is persistently started without {@code START_ACTIVATION_POLICY}. The bundle is
     * activated when it starts, whatever its declared activation policy.
     */
    EAGER,
    /**
     * The bundle is persistently started with {@code START_ACTIVATION_POLICY}. The bundle starts
     * with its declared activation policy.
     */
    ACTIVATION_POLICY
}
