// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.papoose.framework.launch.TestBundles.jar;
import static org.papoose.framework.launch.TestBundles.manifest;

import com.acme.fixture.activator.RecordingActivator;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.SynchronousBundleListener;
import org.papoose.core.Papoose;
import org.papoose.core.util.SerialExecutor;
import org.papoose.store.memory.MemoryStore;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.jar.Attributes;
import java.util.jar.Manifest;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/** Tests service registration and bundle activation when the pool rejects an event. */
public class RejectedEventDeliveryTest {
    private static final String STARTED = RecordingActivator.STARTED + "rejected";
    private static final String STOPPED = RecordingActivator.STOPPED + "rejected";
    private final RejectedExecutionException rejection = new RejectedExecutionException();
    private boolean rejectNext;
    private final ThreadPoolExecutor pool =
            new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>()) {
                @Override
                public void execute(Runnable command) {
                    if (rejectNext) {
                        rejectNext = false;
                        throw rejection;
                    }
                    command.run();
                }
            };
    private final Logger logger = Logger.getLogger("org.papoose.core");
    private boolean logged;
    private RuntimeException logFailure;
    private final Handler handler =
            new Handler() {
                @Override
                public void publish(LogRecord record) {
                    if (record.getThrown() == rejection) {
                        logged = true;
                        if (logFailure != null) {
                            throw logFailure;
                        }
                    }
                }

                @Override
                public void flush() {}

                @Override
                public void close() {}
            };
    private Papoose framework;
    private BundleContext context;

    /** Starts the framework with a pool that runs tasks in the calling thread. */
    @Before
    public void setUp() throws Exception {
        logger.addHandler(handler);
        MemoryStore store = new MemoryStore();
        framework = new Papoose(store, pool);
        framework.start();
        context = framework.getSystemBundleContext();
    }

    /** Stops the framework and removes the records of the activator calls. */
    @After
    public void tearDown() throws Exception {
        try {
            rejectNext = false;
            framework.stop();
        } finally {
            pool.shutdownNow();
            logger.removeHandler(handler);
            System.clearProperty(STARTED);
            System.clearProperty(STOPPED);
        }
    }

    /** A rejected ERROR event does not prevent the caller from getting the registration. */
    @Test
    public void registrationReturnsWhenThePoolRejectsAnErrorEvent() {
        List<FrameworkEvent> first = new ArrayList<>();
        List<FrameworkEvent> second = new ArrayList<>();
        context.addFrameworkListener(first::add);
        context.addFrameworkListener(second::add);
        RuntimeException problem = new RuntimeException();
        context.addServiceListener(
                event -> {
                    if (event.getType() == ServiceEvent.REGISTERED) {
                        throw problem;
                    }
                });

        rejectNext = true;
        Runnable service = () -> {};
        ServiceRegistration registration =
                context.registerService(Runnable.class.getName(), service, null);

        assertTrue(logged);
        assertTrue(first.isEmpty());
        assertEquals(1, second.size());
        assertEquals(FrameworkEvent.ERROR, second.get(0).getType());
        assertSame(problem, second.get(0).getThrowable());
        assertEquals(
                registration.getReference(), context.getServiceReference(Runnable.class.getName()));

        registration.unregister();
        assertNull(context.getServiceReference(Runnable.class.getName()));
    }

    /** A failure in the log handler does not stop the tasks after a rejected delivery. */
    @Test
    public void queueContinuesWhenLoggingARejectionFails() {
        SerialExecutor queue = new SerialExecutor(pool);
        List<Integer> delivered = new ArrayList<>();
        logFailure = new IllegalStateException();
        Runnable first =
                () -> {
                    rejectNext = true;
                    queue.execute(() -> delivered.add(2));
                    queue.execute(() -> delivered.add(3));
                };

        assertSame(
                logFailure, assertThrows(IllegalStateException.class, () -> queue.execute(first)));
        queue.execute(() -> delivered.add(4));
        assertEquals(Arrays.asList(3, 4), delivered);
    }

    /** A rejected STARTED event leaves the bundle active and the other listeners get the event. */
    @Test
    public void bundleStaysActiveWhenThePoolRejectsAStartedEvent() throws Exception {
        Manifest manifest = manifest("rejected");
        Attributes attributes = manifest.getMainAttributes();
        attributes.putValue("Import-Package", "org.osgi.framework");
        attributes.putValue("Bundle-Activator", RecordingActivator.class.getName());
        InputStream bundleJar = jar(manifest, RecordingActivator.class);
        Bundle bundle = context.installBundle("test:rejected", bundleJar);
        List<Integer> first = new ArrayList<>();
        List<Integer> second = new ArrayList<>();
        context.addBundleListener(event -> first.add(event.getType()));
        context.addBundleListener(event -> second.add(event.getType()));
        SynchronousBundleListener listener =
                event -> {
                    if (event.getType() == BundleEvent.STARTING) {
                        rejectNext = true;
                    }
                };
        context.addBundleListener(listener);

        bundle.start();

        assertTrue(logged);
        assertTrue(Boolean.getBoolean(STARTED));
        assertEquals(Bundle.ACTIVE, bundle.getState());
        assertEquals(Integer.valueOf(BundleEvent.RESOLVED), first.get(first.size() - 1));
        assertEquals(Integer.valueOf(BundleEvent.STARTED), second.get(second.size() - 1));

        bundle.stop();
        assertEquals(Integer.valueOf(Bundle.ACTIVE), Integer.getInteger(STOPPED));
        assertEquals(Integer.valueOf(BundleEvent.STOPPED), first.get(first.size() - 1));
    }
}
