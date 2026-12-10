// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.util.logging.Logger;
import java.security.ProtectionDomain;
import java.security.CodeSource;
import java.security.PermissionCollection;
import java.security.Principal;

import org.osgi.service.condpermadmin.ConditionalPermissionInfo;


/**
 * A protection domain for one bundle generation.
 *
 * <p>This class implements {@link PermissionChangeListener}.
 */
public class BundleProtectionDomain extends ProtectionDomain implements PermissionChangeListener
{
    private final static String CLASS_NAME = BundleProtectionDomain.class.getName();
    private final static Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private final BundleGeneration bundleGeneration;

    /**
     * Creates a protection domain for a bundle generation.
     *
     * @param bundleGeneration the bundle generation that the domain belongs to
     * @param codesource       the code source of the domain
     * @param permissions      the permissions of the domain
     */
    public BundleProtectionDomain(BundleGeneration bundleGeneration, CodeSource codesource, PermissionCollection permissions)
    {
        super(codesource, permissions);

        this.bundleGeneration = bundleGeneration;
    }

    /**
     * Creates a protection domain for a bundle generation, with a class loader
     * and principals.
     *
     * @param bundleGeneration the bundle generation that the domain belongs to
     * @param codesource       the code source of the domain
     * @param permissions      the permissions of the domain
     * @param classloader      the class loader of the domain
     * @param principals       the principals of the domain
     */
    public BundleProtectionDomain(BundleGeneration bundleGeneration, CodeSource codesource, PermissionCollection permissions, ClassLoader classloader, Principal[] principals)
    {
        super(codesource, permissions, classloader, principals);

        this.bundleGeneration = bundleGeneration;
    }

    public void added(ConditionalPermissionInfo info)
    {
        // TODO: Implement this method.
    }

    public void replaced(ConditionalPermissionInfo info)
    {
        // TODO: Implement this method.
    }

    public void removed(ConditionalPermissionInfo info)
    {
        // TODO: Implement this method.
    }
}
