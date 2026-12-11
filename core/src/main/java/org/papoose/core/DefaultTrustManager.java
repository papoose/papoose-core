// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.papoose.core.spi.TrustManager;

import java.security.cert.Certificate;

/** */
public class DefaultTrustManager implements TrustManager {
    public boolean trusted(Certificate certificate) {
        return true;
    }

    public boolean revoked(Certificate certificate) {
        return false;
    }
}
