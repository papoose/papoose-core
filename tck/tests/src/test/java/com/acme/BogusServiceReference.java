// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme;

import org.osgi.framework.Bundle;
import org.osgi.framework.ServiceReference;


/**
 * @version $Revision: $ $Date: $
 */
public class BogusServiceReference implements ServiceReference
{
    public Object getProperty(String key)
    {
        throw new UnsupportedOperationException();
    }

    public String[] getPropertyKeys()
    {
        throw new UnsupportedOperationException();
    }

    public Bundle getBundle()
    {
        throw new UnsupportedOperationException();
    }

    public Bundle[] getUsingBundles()
    {
        throw new UnsupportedOperationException();
    }

    public boolean isAssignableTo(Bundle bundle, String className)
    {
        throw new UnsupportedOperationException();
    }

    public int compareTo(Object reference)
    {
        throw new UnsupportedOperationException();
    }
}
