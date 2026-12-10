// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import java.util.jar.Attributes;

/**
 * Needed to override <code>containsKey()</code>
 */
public class AttributesWrapper extends Attributes
{
    /**
     * Creates a wrapper that holds a copy of the given attributes.
     *
     * @param attributes the attributes to copy
     */
    public AttributesWrapper(Attributes attributes)
    {
        super(attributes);
    }

    @Override
    public boolean containsKey(Object name)
    {
        return super.containsKey(new Name((String) name));
    }
}
