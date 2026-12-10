// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.spi;

import java.security.cert.Certificate;

/**
 *
 */
public interface TrustManager
{
    boolean trusted(Certificate certificate);

    boolean revoked(Certificate certificate);
}
