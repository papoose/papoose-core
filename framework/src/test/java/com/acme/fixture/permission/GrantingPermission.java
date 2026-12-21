// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture.permission;

import java.security.BasicPermission;

/** A permission class that a test bundle exports. The name {@code *} implies each name. */
public final class GrantingPermission extends BasicPermission {
    private static final long serialVersionUID = 1L;

    /**
     * Creates a permission.
     *
     * @param name the name of the permission
     * @param actions not used
     */
    public GrantingPermission(String name, String actions) {
        super(name);
    }
}
