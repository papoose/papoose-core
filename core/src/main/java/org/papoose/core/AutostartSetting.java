// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

/**
 * The persistent autostart setting of a bundle.
 */
public enum AutostartSetting
{
    /** The bundle is not persistently started. */
    STOPPED,
    /** The bundle is persistently started, and its activation policy is not lazy. */
    EAGER,
    /** The bundle is persistently started, and its activation policy is lazy. */
    ACTIVATION_POLICY
}
