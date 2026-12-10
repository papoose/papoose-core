// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.util.logging.Level;
import java.util.logging.Logger;


/**
 * @version $Revision: $ $Date: $
 */
class NonDaemonThread implements Runnable
{
    private final static String CLASS_NAME = NonDaemonThread.class.getName();
    private final static Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private volatile boolean stop = false;

    public void stop()
    {
        stop = true;
    }

    public void run()
    {
        LOGGER.entering(CLASS_NAME, "run");

        while (!stop)
        {
            try
            {
                Thread.sleep(10);
            }
            catch (InterruptedException e)
            {
                LOGGER.log(Level.FINEST, "Non-daemon thread interrupted", e);
                stop = true;
                Thread.currentThread().interrupt();
            }
        }

        LOGGER.exiting(CLASS_NAME, "run");
    }
}
