// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.papoose.core.mock.MockArchiveStore;
import org.papoose.core.mock.MockBundleStore;
import org.papoose.core.mock.MockStore;

import java.net.URL;
import java.security.CodeSource;
import java.security.Permissions;
import java.security.ProtectionDomain;
import java.security.cert.Certificate;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Tests the cache of protection domains of the default protection domain factory. */
public class DefaultProtectionDomainFactoryTest {
    private ExecutorService executorService;
    private Papoose framework;

    @Before
    public void setUp() {
        executorService =
                new ThreadPoolExecutor(1, 1, 60, TimeUnit.SECONDS, new PriorityBlockingQueue<>());
        framework = new Papoose(new MockStore(), executorService, new Properties());
    }

    @After
    public void tearDown() {
        executorService.shutdownNow();
    }

    @Test
    public void generationDoesNotGetDomainOfOtherGenerationWithSameCodeSource() throws Exception {
        DefaultProtectionDomainFactory factory = new DefaultProtectionDomainFactory();
        BundleGeneration first = generation();
        BundleGeneration second = generation();
        URL url = new URL("file:/bundle.jar");
        CodeSource codeSource = new CodeSource(url, (Certificate[]) null);

        ProtectionDomain firstDomain =
                factory.assignProtectionDomain(first, codeSource, new Permissions());
        ProtectionDomain secondDomain =
                factory.assignProtectionDomain(second, codeSource, new Permissions());
        ProtectionDomain secondDomainAgain =
                factory.assignProtectionDomain(second, codeSource, new Permissions());

        assertNotSame(firstDomain, secondDomain);
        assertSame(secondDomain, secondDomainAgain);
    }

    private BundleGeneration generation() {
        BundleController controller =
                new BundleController(framework, new MockBundleStore(1, "mock:1"));

        return new BundleGeneration(controller, new MockArchiveStore());
    }
}
