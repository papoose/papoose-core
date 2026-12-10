// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.lang.ref.WeakReference;
import java.security.CodeSource;
import java.security.PermissionCollection;
import java.security.ProtectionDomain;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.logging.Logger;

import org.papoose.core.spi.ProtectionDomainFactory;


/**
 *
 */
public class DefaultProtectionDomainFactory implements ProtectionDomainFactory
{
    private final static String CLASS_NAME = DefaultProtectionDomainFactory.class.getName();
    private final static Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private final Map<CodeSource, WeakReference<ProtectionDomain>> domains = new WeakHashMap<CodeSource, WeakReference<ProtectionDomain>>();

    public ProtectionDomain assignProtectionDomain(BundleGeneration bundle, CodeSource codesource, PermissionCollection permissions)
    {
        assert bundle != null;
        assert codesource != null;

        synchronized (domains)
        {
            WeakReference<ProtectionDomain> reference = domains.get(codesource);
            if (reference != null)
            {
                ProtectionDomain pinned = reference.get();
                if (pinned != null)
                {
                    return pinned;
                }
            }

            ProtectionDomain protectionDomain = new InternalProtectionDomain(bundle, codesource, permissions);

            domains.put(codesource, new WeakReference<ProtectionDomain>(protectionDomain));

            return protectionDomain;
        }
    }

    private static class InternalProtectionDomain extends ProtectionDomain
    {
        private final BundleGeneration bundle;

        private InternalProtectionDomain(BundleGeneration bundle, CodeSource codesource, PermissionCollection permissions)
        {
            super(codesource, permissions);

            assert bundle != null;
            assert codesource != null;

            this.bundle = bundle;
        }
    }
}
