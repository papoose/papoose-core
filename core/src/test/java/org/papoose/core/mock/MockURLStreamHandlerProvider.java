// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.mock;

import java.net.URLConnection;
import java.net.URL;
import java.io.IOException;

/**
 *
 */
public interface MockURLStreamHandlerProvider
{
    URLConnection openConnection(URL u) throws IOException;
}
