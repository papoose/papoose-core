// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.testcontent.application;

import java.net.ContentHandler;
import java.net.URLConnection;


/**
 * A stub handler that ContentHandlerFactoryImplTest finds by package prefix.
 * The JDK naming convention for content handlers requires the lowercase name.
 */
public class papoosetest extends ContentHandler
{
    public Object getContent(URLConnection connection)
    {
        throw new UnsupportedOperationException();
    }
}
