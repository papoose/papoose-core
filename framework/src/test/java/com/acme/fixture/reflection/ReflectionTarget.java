// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.reflection;

import java.io.Serializable;

/** A class whose members a {@link ReflectionCaller} calls by reflection. */
public class ReflectionTarget implements Serializable {
    private static final long serialVersionUID = 1L;

    /**
     * Returns this object.
     *
     * @return this object
     */
    public ReflectionTarget self() {
        return this;
    }

    /**
     * Returns a constant.
     *
     * @return the text {@code static}
     */
    public static String constant() {
        return "static";
    }
}
