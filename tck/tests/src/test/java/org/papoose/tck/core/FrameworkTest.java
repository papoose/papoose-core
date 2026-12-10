/**
 *
 * Copyright 2010 (C) The original author or authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.papoose.tck.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;

import org.junit.Before;
import org.junit.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceReference;


/**
 * @version $Revision: $ $Date: $
 */
public class FrameworkTest extends BaseTest
{
    protected BundleContext context;

    @Before
    public void provision() throws Exception
    {
        framework.start();
        context = framework.getBundleContext();

        context.installBundle("mvn:org.papoose.test.bundles/test-share/1.1.0").start();
        context.installBundle("mvn:org.papoose.core.tck.bundles/service-a/1.0.0").start();
        context.installBundle("mvn:org.papoose.core.tck.bundles/service-b/2.0.0").start();
        context.installBundle("mvn:org.papoose.core.tck.bundles/service-consumer/1.0.0").start();
        context.installBundle("mvn:org.papoose.test.bundles/test-bundle/1.1.0");
    }

    @Test
    public void testServices() throws Exception
    {
        Bundle bundleA = findBundle("org.papoose.core.tck.bundles.service-a");
        assertNotNull(bundleA);

        Bundle bundleB = findBundle("org.papoose.core.tck.bundles.service-b");
        assertNotNull(bundleB);

        Bundle consumer = findBundle("org.papoose.core.tck.bundles.service-consumer");
        assertNotNull(consumer);

        Bundle test = findBundle("org.papoose.test.bundles.test-bundle");
        assertNotNull(test);

        assertNull(test.getBundleContext());
        test.start();
        assertNotNull(test.getBundleContext());

        ServiceReference sreference = context.getBundle(0).getBundleContext().getServiceReference("com.acme.svc.Service");
        ServiceReference areference = bundleA.getBundleContext().getServiceReference("com.acme.svc.Service");
        ServiceReference breference = bundleB.getBundleContext().getServiceReference("com.acme.svc.Service");
        ServiceReference creference = consumer.getBundleContext().getServiceReference("com.acme.svc.Service");
        ServiceReference treference = test.getBundleContext().getServiceReference("com.acme.svc.Service");

        assertNotNull(sreference);
        assertNotNull(areference);
        assertNotNull(breference);
        assertNotNull(creference);
        assertNotNull(treference);

        assertEquals(areference, sreference);
        assertEquals(breference, creference);

        ServiceReference[] references = context.getBundle(0).getBundleContext().getAllServiceReferences("com.acme.svc.Service", null);

        assertEquals(2, references.length);

        references = context.getBundle(0).getBundleContext().getServiceReferences("com.acme.svc.Service", null);

        assertEquals(2, references.length);

        references = bundleA.getBundleContext().getServiceReferences("com.acme.svc.Service", null);

        assertEquals(1, references.length);

        references = bundleB.getBundleContext().getServiceReferences("com.acme.svc.Service", null);

        assertEquals(1, references.length);

        Object sservice = context.getService(sreference);
        Object aservice = bundleA.getBundleContext().getService(areference);
        Object bservice = bundleB.getBundleContext().getService(breference);
        Object cservice = consumer.getBundleContext().getService(creference);

        assertNotNull(sservice);
        assertNotNull(aservice);
        assertNotNull(bservice);
        assertNotNull(cservice);
        assertNotSame(aservice, bservice);
    }

    private Bundle findBundle(String name)
    {
        for (Bundle bundle : context.getBundles())
        {
            if (bundle.getSymbolicName().equals(name)) return bundle;
        }
        return null;
    }
}
