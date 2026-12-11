// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.service.url.URLStreamHandlerService;

/** */
class UrlStreamHandlerHolder implements Comparable<UrlStreamHandlerHolder> {
    private final URLStreamHandlerService service;
    private final Integer rank;

    UrlStreamHandlerHolder(URLStreamHandlerService service) {
        this(service, Integer.MIN_VALUE);
    }

    UrlStreamHandlerHolder(URLStreamHandlerService service, int rank) {
        assert service != null;

        this.service = service;
        this.rank = rank;
    }

    public URLStreamHandlerService getService() {
        return service;
    }

    public int compareTo(UrlStreamHandlerHolder holder) {
        if (service instanceof URLStreamHandlerNotFound) {
            return -1;
        }
        return rank.compareTo(holder.rank);
    }
}
