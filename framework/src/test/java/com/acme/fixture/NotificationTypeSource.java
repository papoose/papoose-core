// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture;

import com.sun.nio.sctp.Notification;

import java.util.concurrent.Callable;

/** Gives an interface that only the boot class path has. The class does not implement it. */
public class NotificationTypeSource implements Callable<Class<?>> {
    @Override
    public Class<?> call() {
        return Notification.class;
    }
}
