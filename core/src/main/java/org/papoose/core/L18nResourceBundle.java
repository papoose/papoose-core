// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.io.IOException;
import java.io.InputStream;
import java.util.PropertyResourceBundle;
import java.util.ResourceBundle;


/**
 * An extension to <code>PropertyResourceBundle</code> to expose the
 * <code>setParent</code> method.
 */
public class L18nResourceBundle extends PropertyResourceBundle
{
    /**
     * Creates a resource bundle from a stream of properties.
     *
     * @param stream the stream that holds the properties
     * @throws IOException if this constructor cannot read the stream
     */
    public L18nResourceBundle(InputStream stream) throws IOException
    {
        super(stream);
    }

    /**
     * Expose the protected method.
     *
     * @param parent this bundle's parent bundle.
     */
    @Override
    public void setParent(ResourceBundle parent)
    {
        super.setParent(parent);
    }
}
