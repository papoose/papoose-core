// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.mock;

import java.io.IOException;
import java.net.URL;
import java.net.URLConnection;

/** */
public interface MockURLStreamHandlerProvider {
    URLConnection openConnection(URL u) throws IOException;
}
