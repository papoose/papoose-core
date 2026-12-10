// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.spi;

import java.security.CodeSource;
import java.security.PermissionCollection;
import java.security.ProtectionDomain;

import org.papoose.core.BundleGeneration;


/**
 * Supplies the protection domain for each class that a bundle class loader
 * defines.
 */
public interface ProtectionDomainFactory
{
    /**
     * Returns the protection domain for a class of a bundle. The bundle class
     * loader calls this method each time it defines a class. The class loader
     * then defines the class in the returned protection domain.
     *
     * @param bundle      the bundle generation that owns the class
     * @param codesource  the code source of the class
     * @param permissions the permissions that the class loader gives to the code source
     * @return the protection domain for the class
     */
    ProtectionDomain assignProtectionDomain(BundleGeneration bundle, CodeSource codesource, PermissionCollection permissions);
}
