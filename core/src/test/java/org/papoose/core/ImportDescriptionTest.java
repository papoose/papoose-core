// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.junit.Assert;
import org.junit.Test;

import org.papoose.core.descriptions.ImportDescription;


/**
 *
 */
public class ImportDescriptionTest
{
    @Test
    public void testConstruction()
    {
        Set<String> packageNames = new HashSet<String>();
        Map<String, Object> attributes = new HashMap<String, Object>();

        try
        {
            new ImportDescription(null, attributes);
            Assert.fail("Should have caught the null package names list");
        }
        catch (AssertionError donothing)
        {
        }

        try
        {
            new ImportDescription(packageNames, null);
            Assert.fail("Should have caught the null attributes map");
        }
        catch (AssertionError donothing)
        {
        }

        packageNames.add("com.acme.detonator");
        new ImportDescription(packageNames, attributes);
    }
}
