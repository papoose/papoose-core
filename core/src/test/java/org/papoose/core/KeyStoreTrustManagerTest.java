// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.InputStream;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;

/** Tests the trust manager that reads trusted certificates from key stores. */
public class KeyStoreTrustManagerTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void trustsOnlyCertificatesInKeyStore() throws Exception {
        File keyStore = copy("trust.jks");
        KeyStoreTrustManager trustManager = new KeyStoreTrustManager(keyStore.getAbsolutePath());

        assertTrue(trustManager.trusted(certificate("trusted.cer")));
        assertFalse(trustManager.trusted(certificate("other.cer")));
        assertFalse(trustManager.revoked(certificate("trusted.cer")));
    }

    @Test
    public void keyStoreFileIsNotChanged() throws Exception {
        File keyStore = copy("trust.jks");
        assertTrue(keyStore.setReadOnly());
        byte[] before = Files.readAllBytes(keyStore.toPath());

        KeyStoreTrustManager trustManager = new KeyStoreTrustManager(keyStore.getAbsolutePath());
        trustManager.trusted(certificate("trusted.cer"));
        trustManager.trusted(certificate("other.cer"));

        assertArrayEquals(before, Files.readAllBytes(keyStore.toPath()));
    }

    /**
     * Copies a test resource into a new file.
     *
     * @param directory the directory of the new file
     * @param name the name of the resource
     * @return the new file
     * @throws Exception if the copy fails
     */
    static File copyResource(File directory, String name) throws Exception {
        File result = new File(directory, name);
        try (InputStream in = resource(name).openStream()) {
            Files.copy(in, result.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }

        return result;
    }

    /**
     * Reads an X.509 certificate from a test resource.
     *
     * @param name the name of the resource
     * @return the certificate
     * @throws Exception if the certificate cannot be read
     */
    static Certificate certificate(String name) throws Exception {
        CertificateFactory factory = CertificateFactory.getInstance("X.509");
        try (InputStream in = resource(name).openStream()) {
            return factory.generateCertificate(in);
        }
    }

    private File copy(String name) throws Exception {
        return copyResource(folder.getRoot(), name);
    }

    private static URL resource(String name) {
        return KeyStoreTrustManagerTest.class.getClassLoader().getResource(name);
    }
}
