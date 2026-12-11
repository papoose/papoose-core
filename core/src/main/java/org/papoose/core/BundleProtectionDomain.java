// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.security.CodeSource;
import java.security.PermissionCollection;
import java.security.Principal;
import java.security.ProtectionDomain;
import java.util.logging.Logger;

/** Papoose protection domain used to support conditional admin service. */
public class BundleProtectionDomain extends ProtectionDomain {
    private static final String CLASS_NAME = BundleProtectionDomain.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private final BundleGeneration bundle;

    /**
     * Creates a protection domain for a bundle generation.
     *
     * @param codesource the code source of the domain
     * @param permissions the permissions of the domain
     * @param bundle the bundle generation of the domain
     */
    public BundleProtectionDomain(
            CodeSource codesource, PermissionCollection permissions, BundleGeneration bundle) {
        super(codesource, permissions);

        assert bundle != null;
        this.bundle = bundle;
    }

    /**
     * Creates a protection domain for a bundle generation, with a class loader and principals.
     *
     * @param codesource the code source of the domain
     * @param permissions the permissions of the domain
     * @param classloader the class loader of the domain
     * @param principals the principals of the domain
     * @param bundle the bundle generation of the domain
     */
    public BundleProtectionDomain(
            CodeSource codesource,
            PermissionCollection permissions,
            ClassLoader classloader,
            Principal[] principals,
            BundleGeneration bundle) {
        super(codesource, permissions, classloader, principals);

        assert bundle != null;
        this.bundle = bundle;
    }
}
