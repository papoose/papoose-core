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
 *
 */
public class BundleProtectionDomain extends ProtectionDomain implements PermissionChangeListener
{
    private final static String CLASS_NAME = BundleProtectionDomain.class.getName();
    private final static Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private final BundleGeneration bundleGeneration;

    public BundleProtectionDomain(BundleGeneration bundleGeneration, CodeSource codesource, PermissionCollection permissions)
    {
        super(codesource, permissions);

        this.bundleGeneration = bundleGeneration;
    }

    public BundleProtectionDomain(BundleGeneration bundleGeneration, CodeSource codesource, PermissionCollection permissions, ClassLoader classloader, Principal[] principals)
    {
        super(codesource, permissions, classloader, principals);

        this.bundleGeneration = bundleGeneration;
    }

    public void added(ConditionalPermissionInfo info)
    {
        //Todo: change body of implemented methods use File | Settings | File Templates.
    }

    public void replaced(ConditionalPermissionInfo info)
    {
        //Todo: change body of implemented methods use File | Settings | File Templates.
    }

    public void removed(ConditionalPermissionInfo info)
    {
        //Todo: change body of implemented methods use File | Settings | File Templates.
    }
}
