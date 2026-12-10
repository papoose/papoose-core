// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.spi;

import java.security.cert.Certificate;

/**
 * Decides which signer certificates the framework trusts and which signer
 * certificates are revoked.
 */
public interface TrustManager
{
    /**
     * Returns whether the framework trusts a certificate. The framework keeps
     * a signer certificate chain only if this method returns true for the
     * last certificate of that chain.
     *
     * @param certificate the certificate to check
     * @return true if the certificate is trusted, false otherwise
     */
    boolean trusted(Certificate certificate);

    /**
     * Returns whether a certificate is revoked. The framework calls this
     * method when it checks the signer certificate chains of an archive.
     *
     * @param certificate the certificate to check
     * @return true if the certificate is revoked, false otherwise
     */
    boolean revoked(Certificate certificate);
}
