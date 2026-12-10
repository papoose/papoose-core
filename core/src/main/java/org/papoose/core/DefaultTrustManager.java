// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.security.cert.Certificate;

import org.papoose.core.spi.TrustManager;

/**
 *
 */
public class DefaultTrustManager implements TrustManager
{
    public boolean trusted(Certificate certificate)
    {
        return true;
    }

    public boolean revoked(Certificate certificate)
    {
        return false;
    }
}
