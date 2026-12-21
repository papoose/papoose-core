// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.junit.After;
import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.papoose.core.filter.Parser;
import org.papoose.core.mock.MockArchiveStore;
import org.papoose.core.mock.MockResolver;
import org.papoose.core.mock.MockStore;
import org.papoose.core.spi.ArchiveStore;
import org.papoose.core.spi.TrustManager;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** */
public class PapooseTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private final ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1);

    @After
    public void shutdownExecutor() {
        executor.shutdownNow();
    }

    @Test
    public void test() throws Exception {
        Papoose poo =
                new Papoose(new MockStore(), new ScheduledThreadPoolExecutor(10), new Properties());

        poo.start();

        try {
            poo.setParser(new Parser());
            Assert.fail("Should not allow parser to be set after framework starts");
        } catch (Exception e) {
        }

        try {
            poo.setResolver(new MockResolver());
            Assert.fail("Should not allow resolver to be set after framework starts");
        } catch (Exception e) {
        }

        poo.stop();
        poo.waitForStop(0);

        try {
            poo.setParser(new Parser());
        } catch (Exception e) {
            Assert.fail("Should allow parser to be set before framework starts: " + poo.getState());
        }

        try {
            poo.setResolver(new MockResolver());
        } catch (Exception e) {
            Assert.fail("Should allow resolver to be set before framework starts");
        }
    }

    @Test
    public void executionEnvironmentHasDefaultValue() throws Exception {
        Papoose papoose = new Papoose(new MockStore(), executor, new Properties());

        String value = (String) papoose.getProperty(Constants.FRAMEWORK_EXECUTIONENVIRONMENT);

        List<String> environments = Arrays.asList(value.split(","));
        Assert.assertTrue(environments.contains("OSGi/Minimum-1.2"));
        Assert.assertTrue(environments.contains("J2SE-1.5"));
        Assert.assertTrue(environments.contains("JavaSE-1.8"));

        Properties properties = new Properties();
        properties.setProperty(Constants.FRAMEWORK_EXECUTIONENVIRONMENT, "J2SE-1.4");
        papoose = new Papoose(new MockStore(), executor, properties);

        Assert.assertEquals(
                "J2SE-1.4", papoose.getProperty(Constants.FRAMEWORK_EXECUTIONENVIRONMENT));
    }

    @Test
    public void windowSystemHasDefaultValue() throws Exception {
        Assert.assertEquals("win32", Papoose.windowSystem("Windows 10"));
        Assert.assertEquals("cocoa", Papoose.windowSystem("Mac OS X"));
        Assert.assertEquals("x11", Papoose.windowSystem("Linux"));

        Papoose papoose = new Papoose(new MockStore(), executor, new Properties());

        String osName = System.getProperty("os.name");
        Assert.assertEquals(
                Papoose.windowSystem(osName),
                papoose.getProperty(Constants.FRAMEWORK_WINDOWSYSTEM));

        Properties properties = new Properties();
        properties.setProperty(Constants.FRAMEWORK_WINDOWSYSTEM, "gtk");
        papoose = new Papoose(new MockStore(), executor, properties);

        Assert.assertEquals("gtk", papoose.getProperty(Constants.FRAMEWORK_WINDOWSYSTEM));
    }

    @Test
    public void initUsesTrustRepositories() throws Exception {
        File keyStore = KeyStoreTrustManagerTest.copyResource(folder.getRoot(), "trust.jks");
        Properties properties = new Properties();
        properties.setProperty(Constants.FRAMEWORK_TRUST_REPOSITORIES, keyStore.getPath());
        Papoose papoose = new Papoose(new MockStore(), executor, properties);

        papoose.init();
        try {
            TrustManager trustManager = papoose.getTrustManager();

            Assert.assertTrue(
                    trustManager.trusted(KeyStoreTrustManagerTest.certificate("trusted.cer")));
            Assert.assertFalse(
                    trustManager.trusted(KeyStoreTrustManagerTest.certificate("other.cer")));
        } finally {
            papoose.stop();
        }
    }

    @Test
    public void stopClosesArchiveStores() throws Exception {
        AtomicInteger closes = new AtomicInteger();
        MockStore store =
                new MockStore() {
                    @Override
                    public ArchiveStore allocateArchiveStore(
                            Papoose framework, long bundleId, InputStream inputStream) {
                        return new MockArchiveStore() {
                            @Override
                            public void close() {
                                closes.incrementAndGet();
                            }
                        };
                    }
                };
        Papoose papoose = new Papoose(store, executor, new Properties());
        papoose.init();
        BundleContext context = papoose.getSystemBundleContext();
        context.installBundle("test:closing", new ByteArrayInputStream(new byte[0]));

        papoose.stop();
        papoose.waitForStop(10000);

        Assert.assertEquals(1, closes.get());
    }

    @Test
    public void frameworkParentIsClassLoaderOfFrameworkClasses() throws Exception {
        Properties properties = new Properties();
        properties.setProperty(
                Constants.FRAMEWORK_BUNDLE_PARENT, Constants.FRAMEWORK_BUNDLE_PARENT_FRAMEWORK);
        Thread thread = Thread.currentThread();
        ClassLoader saved = thread.getContextClassLoader();
        ClassLoader context = new URLClassLoader(new URL[0], null);

        Papoose papoose;
        thread.setContextClassLoader(context);
        try {
            papoose = new Papoose(new MockStore(), executor, properties);
        } finally {
            thread.setContextClassLoader(saved);
        }

        papoose.init();
        try {
            Assert.assertSame(Papoose.class.getClassLoader(), papoose.getBootDelegationParent());
        } finally {
            papoose.stop();
        }
    }

    @Test
    public void stopTurnsOffLazyActivationBeforeStopTaskRuns() throws Exception {
        List<Runnable> tasks = new ArrayList<>();
        ExecutorService holding =
                new AbstractExecutorService() {
                    @Override
                    public void execute(Runnable command) {
                        tasks.add(command);
                    }

                    @Override
                    public void shutdown() {}

                    @Override
                    public List<Runnable> shutdownNow() {
                        return tasks;
                    }

                    @Override
                    public boolean isShutdown() {
                        return false;
                    }

                    @Override
                    public boolean isTerminated() {
                        return false;
                    }

                    @Override
                    public boolean awaitTermination(long timeout, TimeUnit unit) {
                        return false;
                    }
                };
        Papoose papoose = new Papoose(new MockStore(), holding, new Properties());
        papoose.start();

        papoose.stop();

        Assert.assertEquals(1, tasks.size());
        Assert.assertTrue(papoose.isShuttingDown());

        tasks.get(0).run();
    }
}
