// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.descriptions;

/**
 * The resolution of a package import or a required bundle.
 */
public enum Resolution
{
    /**
     * The dependency is mandatory.
     */
    MANDATORY,
    /**
     * The dependency is optional.
     */
    OPTIONAL
}
