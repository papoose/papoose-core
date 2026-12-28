// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.Constants;
import org.osgi.framework.launch.Framework;
import org.osgi.framework.launch.FrameworkFactory;
import org.papoose.core.spi.Store;
import org.papoose.store.file.FileStore;
import org.papoose.store.memory.MemoryStore;

import java.io.File;
import java.security.AccessControlContext;
import java.security.AccessController;
import java.security.PrivilegedAction;
import java.util.Collections;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/** */
public class PapooseFrameworkFactory implements FrameworkFactory {
    private static final String CLASS_NAME = PapooseFrameworkFactory.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);

    @Override
    @SuppressWarnings("rawtypes")
    public Framework newFramework(Map configuration) {
        if (configuration == null) {
            configuration = Collections.EMPTY_MAP;
        }

        Properties properties = new Properties();

        //noinspection unchecked
        for (Map.Entry entry : (Set<Map.Entry>) configuration.entrySet()) {
            Object key = entry.getKey();
            Object value = entry.getValue();
            if (key instanceof String && value instanceof String) {
                properties.setProperty((String) key, (String) value);
            }
        }

        String storeTypeString =
                properties.getProperty(PapooseConstants.PAPOOSE_FRAMEWORK_STORE_TYPE, "FILE");

        Store store;
        if ("MEMORY".equalsIgnoreCase(storeTypeString)) {
            store = new MemoryStore();
        } else {
            String storageString = properties.getProperty(Constants.FRAMEWORK_STORAGE, ".");

            File file = new File(storageString).getAbsoluteFile();
            store = new FileStore(file);

            if (!"FILE".equals(storeTypeString)) {
                LOGGER.warning(
                        "Unable to parse "
                                + PapooseConstants.PAPOOSE_FRAMEWORK_STORE_TYPE
                                + ", using file store");
            }
        }

        String storageCleanString = properties.getProperty(Constants.FRAMEWORK_STORAGE_CLEAN, "");
        if (Constants.FRAMEWORK_STORAGE_CLEAN_ONFIRSTINIT.equalsIgnoreCase(storageCleanString)) {
            try {
                store.clear();
            } catch (PapooseException pe) {
                LOGGER.log(Level.WARNING, "Unable to clean framework storage", pe);
            }
        }

        String threadPoolSizeString =
                properties.getProperty(PapooseConstants.PAPOOSE_FRAMEWORK_THREADPOOL_SIZE, "5");
        int threadPoolSize;

        try {
            threadPoolSize = Integer.parseInt(threadPoolSizeString);
        } catch (NumberFormatException e) {
            LOGGER.warning(
                    "Unable to parse "
                            + PapooseConstants.PAPOOSE_FRAMEWORK_THREADPOOL_SIZE
                            + ", using default of 5");
            threadPoolSize = 5;
        }

        ThreadFactory threadFactory = threadFactory();
        ThreadPoolExecutor executorService =
                new ThreadPoolExecutor(
                        1,
                        threadPoolSize,
                        60,
                        TimeUnit.SECONDS,
                        new LinkedBlockingQueue<>(),
                        threadFactory);
        executorService.allowCoreThreadTimeOut(true);

        String frameworkName = properties.getProperty(PapooseConstants.PAPOOSE_FRAMEWORK_NAME);

        Papoose papoose;
        if (frameworkName != null) {
            papoose = new Papoose(frameworkName, store, executorService, properties);
        } else {
            papoose = new Papoose(store, executorService, properties);
        }

        Framework framework = new PapooseFramework(papoose);

        return framework;
    }

    /**
     * Creates the thread factory of the thread pool. Each thread inherits the access control
     * context of the code that calls this method. The code that submits a task does not change the
     * permissions of the thread.
     *
     * @return the thread factory
     */
    private static ThreadFactory threadFactory() {
        ThreadFactory delegate = Executors.defaultThreadFactory();
        AccessControlContext context = AccessController.getContext();

        return runnable -> {
            PrivilegedAction<Thread> create = () -> delegate.newThread(runnable);

            return AccessController.doPrivileged(create, context);
        };
    }
}
