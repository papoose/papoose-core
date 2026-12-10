// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.spi;

import java.security.CodeSource;
import java.security.PermissionCollection;
import java.security.ProtectionDomain;

import org.papoose.core.BundleGeneration;


/**
 *
 */
public interface ProtectionDomainFactory
{
    ProtectionDomain assignProtectionDomain(BundleGeneration bundle, CodeSource codesource, PermissionCollection permissions);
}
