// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

/**
 * Strategy that encapsulates value String styling algorithms
 * according to Spring conventions.
 *
 * @author Keith Donald
 */
public interface ValueStyler
{
    /**
     * Style the given value, returning a String representation.
     *
     * @param value the Object value to style
     * @return the styled String
     */
    String style(Object value);
}