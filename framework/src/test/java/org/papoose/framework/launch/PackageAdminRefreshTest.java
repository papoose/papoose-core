// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.osgi.framework.BundleContext;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.launch.Framework;
import org.osgi.service.packageadmin.PackageAdmin;
import org.papoose.core.PapooseConstants;
import org.papoose.core.PapooseFrameworkFactory;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Tests the package admin service of a framework instance. */
public class PackageAdminRefreshTest {
    @Test(timeout = 60000)
    public void testRefreshPackagesWithNullRefreshesAllBundles() throws Exception {
        Map<String, String> configuration = new HashMap<>();
        configuration.put(PapooseConstants.PAPOOSE_FRAMEWORK_STORE_TYPE, "MEMORY");
        configuration.put(PapooseConstants.PAPOOSE_BOOT_LEVEL_SERVICES, "package-admin");
        configuration.put("package-admin", "org.papoose.core.PackageAdminImpl");

        Framework framework = new PapooseFrameworkFactory().newFramework(configuration);
        framework.init();
        framework.start();

        try {
            BundleContext context = framework.getBundleContext();
            ServiceReference reference = context.getServiceReference(PackageAdmin.class.getName());
            assertNotNull(reference);

            PackageAdmin packageAdmin = (PackageAdmin) context.getService(reference);
            CountDownLatch refreshed = new CountDownLatch(1);
            context.addFrameworkListener(
                    event -> {
                        if (event.getType() == FrameworkEvent.PACKAGES_REFRESHED) {
                            refreshed.countDown();
                        }
                    });

            packageAdmin.refreshPackages(null);

            assertTrue(refreshed.await(30, TimeUnit.SECONDS));
        } finally {
            framework.stop();
            framework.waitForStop(0);
        }
    }
}
