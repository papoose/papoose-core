// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.svc;

/** */
public interface Service {
    /**
     * Receives a message from a client of the service.
     *
     * @param message the message text
     */
    void hello(String message);
}
