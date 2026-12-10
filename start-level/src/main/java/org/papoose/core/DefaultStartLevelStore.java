// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Date;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;

import org.papoose.core.spi.StartLevelStore;


/**
 *
 */
public class DefaultStartLevelStore implements StartLevelStore
{
    private final static String CLASS_NAME = DefaultStartLevelStore.class.getName();
    private final static Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private final static String INITIAL_START_LEVEL = "initial";
    private final static String BUNDLE_START_LEVEL = "bundle";
    private final Properties properties = new Properties();
    private volatile File file;

    public void start(Papoose framework)
    {
        BundleContext bundleContext = framework.getSystemBundleContext();
        file = bundleContext.getDataFile("start-level.properties");

        if (file.exists())
        {
            load();
        }
        else
        {
            properties.put(INITIAL_START_LEVEL, "1");
            save();
        }
    }

    public void stop()
    {
        file = null;
    }

    public int getBundleStartLevel(Bundle bundle)
    {
        try
        {
            return Integer.valueOf(properties.getProperty(BUNDLE_START_LEVEL + "." + bundle.getBundleId()));
        }
        catch (NumberFormatException e)
        {
            return Integer.valueOf(properties.getProperty(INITIAL_START_LEVEL));
        }
    }

    public void setBundleStartLevel(Bundle bundle, int bundleStartLevel)
    {
        properties.put(BUNDLE_START_LEVEL + "." + bundle.getBundleId(), Integer.toString(bundleStartLevel));
        save();
    }

    public void clearBundleStartLevel(Bundle bundle)
    {
        properties.remove(BUNDLE_START_LEVEL + "." + bundle.getBundleId());
        save();
    }

    public int getInitialBundleStartLevel()
    {
        return Integer.valueOf(properties.getProperty(INITIAL_START_LEVEL));
    }

    public void setInitialBundleStartLevel(int initialBundleStartLevel)
    {
        properties.put(INITIAL_START_LEVEL, Integer.toString(initialBundleStartLevel));
        save();
    }

    private void load()
    {
        try
        {
            load(properties, new FileInputStream(file), file);
        }
        catch (FileNotFoundException fnfe)
        {
            LOGGER.log(Level.SEVERE, "Error loading " + file, fnfe);
            throw new FatalError("Error loading " + file, fnfe);
        }
    }

    /**
     * Load start level properties from a stream and close the stream.
     *
     * @param properties  the properties to load into
     * @param inputStream the stream to load from
     * @param file        the file of the stream, for error messages
     */
    static void load(Properties properties, InputStream inputStream, File file)
    {
        try (InputStream in = inputStream)
        {
            properties.load(in);
        }
        catch (IOException ioe)
        {
            LOGGER.log(Level.SEVERE, "Error loading " + file, ioe);
            throw new FatalError("Error loading " + file, ioe);
        }
    }

    private void save()
    {
        try
        {
            save(properties, new FileOutputStream(file), file);
        }
        catch (FileNotFoundException fnfe)
        {
            LOGGER.log(Level.SEVERE, "Error saving " + file, fnfe);
            throw new FatalError("Error saving " + file, fnfe);
        }
    }

    /**
     * Save start level properties to a stream and close the stream.
     *
     * @param properties   the properties to save
     * @param outputStream the stream to save to
     * @param file         the file of the stream, for error messages
     */
    static void save(Properties properties, OutputStream outputStream, File file)
    {
        try (OutputStream out = outputStream)
        {
            properties.store(out, "Start level properties saved at " + new Date());
        }
        catch (IOException ioe)
        {
            LOGGER.log(Level.SEVERE, "Error saving " + file, ioe);
            throw new FatalError("Error saving " + file, ioe);
        }
    }
}
