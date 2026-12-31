// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture;

import com.sun.nio.sctp.Association;
import com.sun.nio.sctp.Notification;

/** A service provider with an interface that only the boot class path has. */
public class BootNotification implements Runnable, Notification {
    @Override
    public void run() {}

    @Override
    public Association association() {
        return null;
    }
}
