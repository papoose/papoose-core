// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.filter;

import java.util.Dictionary;


/**
 *
 */
public interface Expr
{
    public boolean match(Dictionary<String, Object> dictionary);
}
