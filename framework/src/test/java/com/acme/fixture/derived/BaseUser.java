// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.derived;

import com.acme.fixture.base.Base;

/** A class whose {@code run} method creates an instance of a class from another test bundle. */
public class BaseUser implements Runnable {
    @Override
    public void run() {
        new Base();
    }
}
