// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.descriptions;

/**
 * The visibility of the exports of a required bundle.
 *
 *
 */
public enum Visibility
{
    /**
     * Do not re-export the wired bundle's exports
     */
    PRIVATE,

    /**
     * Re-export the wired bundle's exports
     */
    REEXPORT
}
