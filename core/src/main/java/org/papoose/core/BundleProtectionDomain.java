// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.security.CodeSource;
import java.security.PermissionCollection;
import java.security.Principal;
import java.security.ProtectionDomain;
import java.util.logging.Logger;


/**
 * Papoose protection domain used to support conditional admin service.
 */
public class BundleProtectionDomain extends ProtectionDomain
{
    private final static String CLASS_NAME = BundleProtectionDomain.class.getName();
    private final static Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private final BundleGeneration bundle;

    public BundleProtectionDomain(CodeSource codesource, PermissionCollection permissions, BundleGeneration bundle)
    {
        super(codesource, permissions);

        assert bundle != null;
        this.bundle = bundle;
    }

    public BundleProtectionDomain(CodeSource codesource, PermissionCollection permissions, ClassLoader classloader, Principal[] principals, BundleGeneration bundle)
    {
        super(codesource, permissions, classloader, principals);

        assert bundle != null;
        this.bundle = bundle;
    }
}
