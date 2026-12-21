// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Constants;
import org.osgi.framework.launch.Framework;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;

/** Tests the threads of the executor service that the framework factory creates. */
public class PapooseFrameworkFactoryThreadTest {
    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    @Test(timeout = 60000)
    public void idleExecutorReleasesCoreThread() throws Exception {
        String name = "org.papoose.factory.thread." + System.nanoTime();
        Map<String, String> configuration = new HashMap<>();
        configuration.put(PapooseConstants.PAPOOSE_FRAMEWORK_NAME, name);
        configuration.put(Constants.FRAMEWORK_STORAGE, storage.getRoot().getAbsolutePath());
        Framework framework = new PapooseFrameworkFactory().newFramework(configuration);
        framework.init();
        framework.stop();
        framework.waitForStop(10000);

        Papoose papoose = Papoose.getFramework(name);
        ExecutorService executorService = papoose.getExecutorService();

        assertTrue(((ThreadPoolExecutor) executorService).allowsCoreThreadTimeOut());
    }
}
