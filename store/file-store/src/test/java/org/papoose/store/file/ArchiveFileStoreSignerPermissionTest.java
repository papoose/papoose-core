// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.store.file;

import static org.junit.Assert.assertEquals;
import static org.junit.Assume.assumeTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.papoose.core.Papoose;
import org.papoose.core.spi.ArchiveStore;
import org.papoose.core.spi.Store;

import java.io.InputStream;
import java.security.AccessControlContext;
import java.security.AccessController;
import java.security.Permission;
import java.security.Permissions;
import java.security.Policy;
import java.security.PrivilegedAction;
import java.security.ProtectionDomain;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.concurrent.ScheduledThreadPoolExecutor;

/** Tests that a caller without file permissions can read the signers of an archive. */
public class ArchiveFileStoreSignerPermissionTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void callerWithoutFilePermissionGetsSignerChains() throws Exception {
        assumeTrue("a security manager is installed", System.getSecurityManager() == null);

        ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(2);
        Store store = new FileStore(folder.getRoot());
        Papoose framework = new Papoose(store, executor);
        store.start();
        try {
            ArchiveStore archiveStore;
            try (InputStream in =
                    getClass().getClassLoader().getResourceAsStream("signed-nested.jar")) {
                archiveStore = store.allocateArchiveStore(framework, 1, in);
            }

            List<List<X509Certificate>> chains = signerChainsWithoutPermissions(archiveStore);

            assertEquals(1, chains.size());
        } finally {
            store.stop();
            executor.shutdownNow();
        }
    }

    private static List<List<X509Certificate>> signerChainsWithoutPermissions(ArchiveStore store) {
        ProtectionDomain domain = new ProtectionDomain(null, new Permissions());
        AccessControlContext context = new AccessControlContext(new ProtectionDomain[] {domain});
        PrivilegedAction<List<List<X509Certificate>>> action = store::getSignerChains;

        Policy savedPolicy = Policy.getPolicy();
        Policy.setPolicy(new CodePolicy(domain));
        System.setSecurityManager(new SecurityManager());
        try {
            return AccessController.doPrivileged(action, context);
        } finally {
            System.setSecurityManager(null);
            Policy.setPolicy(savedPolicy);
        }
    }

    /** Gives all permissions to each protection domain except one. */
    private static final class CodePolicy extends Policy {
        private final ProtectionDomain restricted;

        private CodePolicy(ProtectionDomain restricted) {
            this.restricted = restricted;
        }

        @Override
        public boolean implies(ProtectionDomain domain, Permission permission) {
            return domain != restricted;
        }
    }
}
