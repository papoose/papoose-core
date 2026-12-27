// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.testcontent2.application;

import java.net.ContentHandler;
import java.net.URLConnection;

/**
 * A second stub handler for the MIME type of the handler in {@code testcontent}. The JDK naming
 * convention for content handlers requires the lowercase name.
 */
public class papoosetest extends ContentHandler {
    public Object getContent(URLConnection connection) {
        throw new UnsupportedOperationException();
    }
}
