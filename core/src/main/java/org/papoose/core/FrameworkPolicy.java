// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.security.AllPermission;
import java.security.CodeSource;
import java.security.Permission;
import java.security.PermissionCollection;
import java.security.Permissions;
import java.security.Policy;
import java.security.ProtectionDomain;

/**
 * The policy that the framework installs with its security manager. The policy grants {@link
 * AllPermission} to each protection domain whose class loader is not a {@link BundleClassLoader}.
 * For the other protection domains, the policy uses the policy that was installed before.
 */
final class FrameworkPolicy extends Policy {
    private final Policy previous;

    /**
     * Creates a policy.
     *
     * @param previous the policy that was installed before, not {@code null}
     */
    FrameworkPolicy(Policy previous) {
        this.previous = previous;
    }

    /**
     * Returns the policy that was installed before this policy.
     *
     * @return the previous policy
     */
    Policy getPrevious() {
        return previous;
    }

    @Override
    public PermissionCollection getPermissions(CodeSource codesource) {
        return previous.getPermissions(codesource);
    }

    @Override
    public PermissionCollection getPermissions(ProtectionDomain domain) {
        if (isBundleDomain(domain)) {
            return previous.getPermissions(domain);
        }

        Permissions permissions = new Permissions();
        permissions.add(new AllPermission());

        return permissions;
    }

    @Override
    public boolean implies(ProtectionDomain domain, Permission permission) {
        return !isBundleDomain(domain) || previous.implies(domain, permission);
    }

    @Override
    public void refresh() {
        previous.refresh();
    }

    private static boolean isBundleDomain(ProtectionDomain domain) {
        return domain.getClassLoader() instanceof BundleClassLoader;
    }
}
