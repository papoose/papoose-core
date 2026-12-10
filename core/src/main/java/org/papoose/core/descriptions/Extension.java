// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.descriptions;

/**
 * The values of the {@code extension} parameter of the {@code Fragment-Host} header.
 */
public enum Extension
{
    /**
     * The fragment is a framework extension.
     */
    FRAMEWORK,
    /**
     * The fragment is a boot class path extension.
     */
    BOOTCLASSPATH
}
