// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.tck.core;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import org.junit.After;
import static org.junit.Assert.fail;
import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.launch.Framework;
import org.osgi.framework.launch.FrameworkFactory;

import org.papoose.core.PapooseFrameworkFactory;
import org.papoose.core.util.FileUtils;


/**
 * @version $Revision: $ $Date: $
 */
public class PapooseTest extends BaseTest
{
    @Test
    public void testNoSymbolicName()
    {
        try
        {
            framework.getBundleContext().installBundle("mvn:org.papoose.core.tck.bundles/no-symbolic-name");
            fail("Should have failed loading bundle with missing symbolic name");
        }
        catch (BundleException e)
        {
        }
    }

    @Test
    public void testBadActivationPolicy()
    {
        try
        {
            framework.getBundleContext().installBundle("mvn:org.papoose.core.tck.bundles/bad-activation-policy");
            fail("Should have failed loading bundle with bad activation policy");
        }
        catch (BundleException e)
        {
        }
    }
}
