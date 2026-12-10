// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

import java.util.Dictionary;


/**
 * A filter expression that the framework matches against a dictionary of properties.
 */
public interface Expr
{
    /**
     * Returns whether the dictionary matches this expression.
     *
     * @param dictionary the properties to match against this expression
     * @return {@code true} if the dictionary matches this expression
     */
    public boolean match(Dictionary<String, Object> dictionary);
}
