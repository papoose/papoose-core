// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.papoose.core.spi.TrustManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * A trust manager that trusts the certificates of a list of JKS key stores. The {@code
 * org.osgi.framework.trust.repositories} framework property gives the list. The trust manager reads
 * each key store one time, when it is created, and keeps only the certificates. It never writes a
 * key store and never reads a key.
 */
public class KeyStoreTrustManager implements TrustManager {
    private static final Logger LOGGER = Logger.getLogger(KeyStoreTrustManager.class.getName());
    private final Set<Certificate> certificates;

    /**
     * Reads the certificates of the key stores in a list of file paths. A key store that cannot be
     * read gives a log warning, and the trust manager does not use it.
     *
     * @param repositories the paths of the key store files, separated by {@link File#pathSeparator}
     */
    public KeyStoreTrustManager(String repositories) {
        Set<Certificate> result = new HashSet<>();

        for (String entry : repositories.split(File.pathSeparator)) {
            String path = entry.trim();
            if (path.isEmpty()) {
                continue;
            }

            try (InputStream in = new FileInputStream(path)) {
                KeyStore keyStore = KeyStore.getInstance("JKS");
                keyStore.load(in, null);

                Enumeration<String> aliases = keyStore.aliases();
                while (aliases.hasMoreElements()) {
                    String alias = aliases.nextElement();
                    Certificate certificate = keyStore.getCertificate(alias);
                    if (certificate != null) {
                        result.add(certificate);
                    }
                }
            } catch (IOException | GeneralSecurityException e) {
                LOGGER.log(Level.WARNING, "Unable to read trust repository " + path, e);
            }
        }

        this.certificates = Collections.unmodifiableSet(result);
    }

    /**
     * Returns whether a key store of this trust manager holds a certificate.
     *
     * @param certificate the certificate to check
     * @return {@code true} if a key store holds the certificate
     */
    @Override
    public boolean trusted(Certificate certificate) {
        return certificates.contains(certificate);
    }

    /**
     * Returns {@code false}. This trust manager has no revocation list.
     *
     * @param certificate the certificate to check
     * @return {@code false}
     */
    @Override
    public boolean revoked(Certificate certificate) {
        return false;
    }
}
