// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.Filter;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServiceListener;
import org.osgi.framework.ServiceReference;
import org.osgi.service.url.URLConstants;
import org.osgi.service.url.URLStreamHandlerService;

import java.io.IOException;
import java.net.ContentHandler;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLConnection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Manages URL stream handler services and content handler services for a framework.
 *
 * <p>The {@link #start(Papoose)} method sets a URL stream handler factory and a content handler
 * factory in the JVM.
 */
public class URLStreamHandlerServiceImpl {
    private static final String CLASS_NAME = URLStreamHandlerServiceImpl.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private static final URLStreamHandlerService URL_STREAM_HANDLER_NOT_FOUND =
            new URLStreamHandlerNotFound();
    private static final ContentHandler CONTENT_HANDLER_NOT_FOUND = new ContentHandlerNotFound();
    private static final Map<ServiceReference, URLStreamHandlerService> urlHandlers =
            new ConcurrentHashMap<>();
    private static final Map<ServiceReference, ContentHandler> contentHandlers =
            new ConcurrentHashMap<>();
    private Papoose framework;

    /**
     * Starts the URL handler support for a framework.
     *
     * <p>This method sets a {@code URLStreamHandlerFactoryImpl} as the URL stream handler factory
     * of the JVM. It sets a {@code ContentHandlerFactoryImpl} as the content handler factory of the
     * JVM. If the JVM already has a factory, this method tests that factory with a URL of the
     * sentinel test protocol.
     *
     * <p>This method adds two service listeners to the system bundle context. One listener tracks
     * URL stream handler services. The other listener tracks content handler services.
     *
     * @param framework the framework that the support belongs to
     * @throws FatalError if the test of a factory fails, or if the system bundle context rejects a
     *     listener filter
     */
    public void start(Papoose framework) {
        this.framework = framework;

        try {
            URL.setURLStreamHandlerFactory(new URLStreamHandlerFactoryImpl(this));

            LOGGER.fine("URL stream handler factory registered");
        } catch (Error e) {
            LOGGER.fine("URL stream handler factory already registered, testing factory");

            try {
                new URL(SentinelURLStreamHandler.TEST_PROTOCOL, "localhost", "");

                LOGGER.fine("Registered URL stream handler factory belongs to this service");
            } catch (MalformedURLException mue) {
                throw new FatalError("Unable to register URL stream handler factory");
            }
        }

        try {
            URLConnection.setContentHandlerFactory(new ContentHandlerFactoryImpl(this));

            LOGGER.fine("Content handler factory registered");
        } catch (Error e) {
            LOGGER.fine("Content handler factory already registered, testing factory");

            try {
                URL url = new URL(SentinelURLStreamHandler.TEST_PROTOCOL, "localhost", "");
                url.getContent();

                LOGGER.fine("Registered content handler factory belongs to this service");
            } catch (MalformedURLException mue) {
                throw new FatalError("Unable to register content handler factory");
            } catch (IOException ioe) {
                throw new FatalError("Unable to register content handler factory");
            }
        }

        try {
            track(framework.getSystemBundleContext());
        } catch (InvalidSyntaxException ise) {
            throw new FatalError("Ugh, no idea why this failed");
        }
    }

    /**
     * Adds the two service listeners that track URL stream handler services and content handler
     * services.
     *
     * <p>The listeners get each matching service from {@code context} and keep it until the service
     * is unregistered or no longer matches the listener filter. The tracked services are shared by
     * all instances of this class.
     *
     * @param context the bundle context that the listeners use
     * @throws InvalidSyntaxException if the context rejects a listener filter
     */
    void track(BundleContext context) throws InvalidSyntaxException {
        String urlFilter =
                "(&(objectClass="
                        + URLStreamHandlerService.class.getName()
                        + ")("
                        + URLConstants.URL_HANDLER_PROTOCOL
                        + "=*))";
        String contentFilter =
                "(&(objectClass="
                        + ContentHandler.class.getName()
                        + ")("
                        + URLConstants.URL_CONTENT_MIMETYPE
                        + "=*))";

        Tracker<URLStreamHandlerService> urlTracker =
                new Tracker<>(context, URLStreamHandlerService.class, urlHandlers, urlFilter);
        Tracker<ContentHandler> contentTracker =
                new Tracker<>(context, ContentHandler.class, contentHandlers, contentFilter);

        context.addServiceListener(urlTracker, urlFilter);
        context.addServiceListener(contentTracker, contentFilter);
    }

    /**
     * Stops the URL handler support.
     *
     * <p>This method clears the reference to the framework. It does not remove the factories or the
     * service listeners.
     */
    public void stop() {
        framework = null;
    }

    /**
     * Returns the URL stream handler service for a protocol.
     *
     * <p>Of the tracked services whose {@code url.handler.protocol} property names the protocol,
     * this method returns the service with the highest service ranking. If two services have the
     * same ranking, it returns the service with the lowest service ID. The property can be a {@code
     * String} or a {@code String[]}. This method reads the properties at each call.
     *
     * @param protocol the URL protocol
     * @return the URL stream handler service for the protocol, or a handler that throws {@code
     *     MalformedURLException} or {@code IllegalStateException} if no service matches
     */
    protected URLStreamHandlerService lookupUrlStreamHandler(String protocol) {
        return lookup(
                urlHandlers,
                URLConstants.URL_HANDLER_PROTOCOL,
                protocol,
                URL_STREAM_HANDLER_NOT_FOUND);
    }

    /**
     * Returns the content handler for a MIME type.
     *
     * <p>Of the tracked services whose {@code url.content.mimetype} property names the MIME type,
     * this method returns the service with the highest service ranking. If two services have the
     * same ranking, it returns the service with the lowest service ID. The property can be a {@code
     * String} or a {@code String[]}. This method reads the properties at each call.
     *
     * @param mimetype the MIME type
     * @return the content handler for the MIME type, or a handler that returns the input stream of
     *     the connection if no service matches
     */
    protected ContentHandler lookupContentHandler(String mimetype) {
        return lookup(
                contentHandlers,
                URLConstants.URL_CONTENT_MIMETYPE,
                mimetype,
                CONTENT_HANDLER_NOT_FOUND);
    }

    private static <S> S lookup(
            Map<ServiceReference, S> services, String key, String value, S notFound) {
        ServiceReference best = null;
        S result = notFound;
        for (Map.Entry<ServiceReference, S> entry : services.entrySet()) {
            ServiceReference reference = entry.getKey();
            Object names = reference.getProperty(key);

            if (names(names, value) && (best == null || ranksBefore(reference, best))) {
                best = reference;
                result = entry.getValue();
            }
        }

        return result;
    }

    private static boolean names(Object property, String value) {
        if (property instanceof String) {
            return value.equals(property);
        }

        if (property instanceof String[]) {
            for (String name : (String[]) property) {
                if (value.equals(name)) {
                    return true;
                }
            }
        }

        return false;
    }

    private static boolean ranksBefore(ServiceReference reference, ServiceReference other) {
        int ranking = ranking(reference);
        int otherRanking = ranking(other);
        if (ranking != otherRanking) {
            return ranking > otherRanking;
        }

        long id = (Long) reference.getProperty(Constants.SERVICE_ID);
        long otherId = (Long) other.getProperty(Constants.SERVICE_ID);
        return id < otherId;
    }

    private static int ranking(ServiceReference reference) {
        Object ranking = reference.getProperty(Constants.SERVICE_RANKING);
        return ranking instanceof Integer ? (Integer) ranking : 0;
    }

    /**
     * A service listener that keeps the services of one type in a map.
     *
     * @param <S> the service type
     */
    private static final class Tracker<S> implements ServiceListener {
        private final BundleContext context;
        private final Class<S> type;
        private final Map<ServiceReference, S> services;
        private final Filter filter;

        Tracker(
                BundleContext context,
                Class<S> type,
                Map<ServiceReference, S> services,
                String filter)
                throws InvalidSyntaxException {
            this.context = context;
            this.type = type;
            this.services = services;
            this.filter = context.createFilter(filter);
        }

        /**
         * Updates the map for a service event. A service that is registered and matches the filter
         * goes into the map if it is an instance of the service type. An unregistering service, or
         * a service that does not match the filter, goes out of the map.
         *
         * @param event the service event
         */
        public void serviceChanged(ServiceEvent event) {
            ServiceReference reference = event.getServiceReference();

            switch (event.getType()) {
                case ServiceEvent.REGISTERED:
                case ServiceEvent.MODIFIED:
                case ServiceEvent.MODIFIED_ENDMATCH:
                    update(reference);
                    break;
                case ServiceEvent.UNREGISTERING:
                    remove(reference);
                    break;
                default:
                    break;
            }
        }

        // A different thread can change or unregister the service during the update. The update
        // repeats until the state of the service is the same before and after it.
        private void update(ServiceReference reference) {
            boolean matched;
            boolean matches = matches(reference);

            do {
                matched = matches;
                if (matched) {
                    add(reference);
                } else {
                    remove(reference);
                }
                matches = matches(reference);
            } while (matches != matched);
        }

        // A reference of an unregistered service has no bundle.
        private boolean matches(ServiceReference reference) {
            return reference.getBundle() != null && filter.match(reference);
        }

        private void add(ServiceReference reference) {
            if (services.containsKey(reference)) {
                return;
            }

            Object service = context.getService(reference);
            if (!type.isInstance(service)) {
                if (service != null) {
                    context.ungetService(reference);
                }
                return;
            }

            if (services.putIfAbsent(reference, type.cast(service)) != null) {
                context.ungetService(reference);
            }
        }

        private void remove(ServiceReference reference) {
            if (services.remove(reference) != null) {
                context.ungetService(reference);
            }
        }
    }
}
