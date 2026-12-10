// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.util.Properties;
import java.util.concurrent.ScheduledThreadPoolExecutor;

import org.junit.Assert;
import org.junit.Test;

import org.papoose.core.filter.Parser;
import org.papoose.core.mock.MockResolver;
import org.papoose.core.mock.MockStore;


/**
 *
 */
public class PapooseTest
{
    @Test
    public void test() throws Exception
    {
        Papoose poo = new Papoose(new MockStore(), new ScheduledThreadPoolExecutor(10), new Properties());

        poo.start();

        try
        {
            poo.setParser(new Parser());
            Assert.fail("Should not allow parser to be set after framework starts");
        }
        catch (Exception e)
        {
        }

        try
        {
            poo.setResolver(new MockResolver());
            Assert.fail("Should not allow resolver to be set after framework starts");
        }
        catch (Exception e)
        {
        }

        poo.stop();
        poo.waitForStop(0);

        try
        {
            poo.setParser(new Parser());
        }
        catch (Exception e)
        {
            Assert.fail("Should allow parser to be set before framework starts: " + poo.getState());
        }

        try
        {
            poo.setResolver(new MockResolver());
        }
        catch (Exception e)
        {
            Assert.fail("Should allow resolver to be set before framework starts");
        }
    }
}
