// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme;

import java.util.HashMap;
import java.util.Map;

import org.osgi.framework.Bundle;
import org.osgi.framework.ServiceFactory;
import org.osgi.framework.ServiceRegistration;


/**
 * @version $Revision: $ $Date: $
 */
public class ServiceServiceFactory implements ServiceFactory
{
    public final Map<String, Object> data = new HashMap<String, Object>();
    public final Map<Bundle, Tuple> tuples = new HashMap<Bundle, Tuple>();

    public Object getService(Bundle bundle, ServiceRegistration registration)
    {
        Service service = new Service()
        {
            public void hello(String message)
            {
                data.put("MESSAGE", message);
            }
        };

        data.put("GET", registration);

        tuples.put(bundle, new Tuple(bundle, registration, service));

        return service;
    }

    public void ungetService(Bundle bundle, ServiceRegistration registration, Object service)
    {
        data.put("UNGET", service);

        boolean test = false;
        Tuple tuple = tuples.remove(bundle);
        if (tuple != null)
        {
            test = (tuple.bundle == bundle);
            test = test && (tuple.registration == registration);
            test = test && (tuple.service == service);
        }
        data.put("TEST", test);
    }

    private static class Tuple
    {
        Bundle bundle;
        ServiceRegistration registration;
        Object service;

        private Tuple(Bundle bundle, ServiceRegistration registration, Object service)
        {
            this.bundle = bundle;
            this.registration = registration;
            this.service = service;
        }
    }
}
