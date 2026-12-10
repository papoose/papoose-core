// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.tck.core;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import org.junit.After;
import org.junit.Before;
import org.osgi.framework.Constants;
import org.osgi.framework.launch.Framework;
import org.osgi.framework.launch.FrameworkFactory;

import org.papoose.core.PapooseFrameworkFactory;
import org.papoose.core.util.FileUtils;


/**
 * @version $Revision: $ $Date: $
 */
public abstract class BaseTest
{
    protected Framework framework;
    protected String root;

    @Before
    public void before() throws Exception
    {
        root = "target/papoose_" + new Random().nextInt();

        Map<String, String> configuration = new HashMap<String, String>();
        configuration.put(Constants.FRAMEWORK_STORAGE, root);

        FrameworkFactory factory = new PapooseFrameworkFactory();
        framework = factory.newFramework(configuration);

        framework.init();
    }

    @After
    public void after() throws Exception
    {
        framework.stop();
        framework = null;

        FileUtils.delete(new File(root));

        root = null;
    }
}
