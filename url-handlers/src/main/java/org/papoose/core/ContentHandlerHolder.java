// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.net.ContentHandler;

/** */
class ContentHandlerHolder implements Comparable<ContentHandlerHolder> {
    private final ContentHandler handler;
    private final Integer rank;

    ContentHandlerHolder(ContentHandler handler) {
        this(handler, Integer.MIN_VALUE);
    }

    ContentHandlerHolder(ContentHandler handler, int rank) {
        this.handler = handler;
        this.rank = rank;
    }

    public ContentHandler getHandler() {
        return handler;
    }

    public int compareTo(ContentHandlerHolder holder) {
        if (handler instanceof ContentHandlerNotFound) {
            return -1;
        }
        return rank.compareTo(holder.rank);
    }
}
