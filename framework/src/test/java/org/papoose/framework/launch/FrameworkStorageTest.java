// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.framework.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;
import static org.papoose.framework.launch.TestBundles.newFramework;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.launch.Framework;

import java.io.File;
import java.util.Collections;
import java.util.Map;

/** Tests the initialization of a framework with a storage area that the framework cannot use. */
public class FrameworkStorageTest {
    @Rule public final TemporaryFolder storage = new TemporaryFolder();

    @Test(timeout = 60000)
    public void initFailsWhenStorageIsAFile() throws Exception {
        File file = storage.newFile("storage");

        Framework framework = newFramework(file, Collections.emptyMap());

        assertEquals(Bundle.INSTALLED, framework.getState());
        assertInitFails(framework);
    }

    @Test(timeout = 60000)
    public void initFailsWhenStorageCannotBeCreated() throws Exception {
        File file = storage.newFile("file");
        File below = new File(file, "storage");

        assertInitFails(newFramework(below, Collections.emptyMap()));

        Map<String, String> clean =
                Collections.singletonMap(
                        Constants.FRAMEWORK_STORAGE_CLEAN,
                        Constants.FRAMEWORK_STORAGE_CLEAN_ONFIRSTINIT);
        assertInitFails(newFramework(below, clean));
    }

    private static void assertInitFails(Framework framework) {
        try {
            framework.init();
            fail("init must fail when the framework cannot use the storage area");
        } catch (BundleException expected) {
            assertEquals(Bundle.INSTALLED, framework.getState());
        }
    }
}
