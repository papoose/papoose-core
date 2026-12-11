// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.impl;

import com.acme.svc.Service;

import org.osgi.framework.BundleActivator;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.papoose.test.bundles.share.Share;

import java.util.Dictionary;
import java.util.Hashtable;

/** */
public class Activator implements BundleActivator {
    private volatile ServiceRegistration registration;

    @Override
    public void start(final BundleContext context) throws Exception {
        ServiceReference shareReference = context.getServiceReference(Share.class.getName());
        final Share share = (Share) context.getService(shareReference);

        Dictionary<String, Object> properties = new Hashtable<>();
        properties.put("SERVICE", "A");
        properties.put(Constants.SERVICE_RANKING, Integer.MAX_VALUE);

        registration =
                context.registerService(
                        Service.class.getName(),
                        new Service() {
                            public void hello(String message) {
                                share.put("MSG", message);
                            }

                            @Override
                            public String toString() {
                                return "A service";
                            }
                        },
                        properties);
    }

    @Override
    public void stop(BundleContext context) throws Exception {
        registration.unregister();
    }
}
