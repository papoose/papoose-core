// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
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
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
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
    private static final Map<String, Set<UrlStreamHandlerHolder>> urlHandlers =
            new ConcurrentHashMap<>();
    private static final Map<String, Set<ContentHandlerHolder>> contentHandlers =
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

        BundleContext systemBundleContext = framework.getSystemBundleContext();

        try {
            systemBundleContext.addServiceListener(
                    new ServiceListener() {
                        public void serviceChanged(ServiceEvent serviceEvent) {
                            ServiceReference reference = serviceEvent.getServiceReference();

                            URLStreamHandlerService service =
                                    (URLStreamHandlerService)
                                            URLStreamHandlerServiceImpl.this
                                                    .framework
                                                    .getSystemBundleContext()
                                                    .getService(reference);
                            UrlStreamHandlerHolder holder =
                                    new UrlStreamHandlerHolder(
                                            service,
                                            (Integer)
                                                    reference.getProperty(
                                                            Constants.SERVICE_RANKING));

                            String protocol =
                                    (String)
                                            serviceEvent
                                                    .getServiceReference()
                                                    .getProperty(URLConstants.URL_HANDLER_PROTOCOL);
                            Set<UrlStreamHandlerHolder> holders =
                                    getUrlStreamHandlerHolders(protocol);

                            if (serviceEvent.getType() == ServiceEvent.UNREGISTERING) {
                                holders.remove(holder);
                            } else {
                                holders.add(holder);
                            }
                        }
                    },
                    "(&(objectClass="
                            + URLStreamHandlerService.class.getName()
                            + ")("
                            + URLConstants.URL_HANDLER_PROTOCOL
                            + "=*))");

            systemBundleContext.addServiceListener(
                    new ServiceListener() {
                        public void serviceChanged(ServiceEvent serviceEvent) {
                            ServiceReference reference = serviceEvent.getServiceReference();

                            ContentHandler handler =
                                    (ContentHandler)
                                            URLStreamHandlerServiceImpl.this
                                                    .framework
                                                    .getSystemBundleContext()
                                                    .getService(reference);
                            ContentHandlerHolder holder =
                                    new ContentHandlerHolder(
                                            handler,
                                            (Integer)
                                                    reference.getProperty(
                                                            Constants.SERVICE_RANKING));

                            String mimetype =
                                    (String)
                                            reference.getProperty(
                                                    URLConstants.URL_CONTENT_MIMETYPE);
                            Set<ContentHandlerHolder> holders = getContentHandlerHolders(mimetype);

                            if (serviceEvent.getType() == ServiceEvent.UNREGISTERING) {
                                holders.remove(holder);
                            } else {
                                holders.add(holder);
                            }
                        }
                    },
                    "(&(objectClass="
                            + ContentHandler.class.getName()
                            + ")("
                            + URLConstants.URL_CONTENT_MIMETYPE
                            + "=*))");
        } catch (InvalidSyntaxException ise) {
            throw new FatalError("Ugh, no idea why this failed");
        }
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
     * <p>This method returns the service of the first holder in the holder set for the protocol.
     *
     * @param protocol the URL protocol
     * @return the URL stream handler service for the protocol
     */
    protected URLStreamHandlerService lookupUrlStreamHandler(String protocol) {
        Set<UrlStreamHandlerHolder> handlerSet = getUrlStreamHandlerHolders(protocol);

        URLStreamHandlerService handler = handlerSet.iterator().next().getService();

        return handler;
    }

    /**
     * Returns the set of URL stream handler holders for a protocol.
     *
     * <p>If no set exists for the protocol, this method creates a new set. The new set holds one
     * holder with the not-found URL stream handler.
     *
     * @param protocol the URL protocol
     * @return the set of URL stream handler holders for the protocol
     */
    protected Set<UrlStreamHandlerHolder> getUrlStreamHandlerHolders(String protocol) {
        synchronized (urlHandlers) {
            Set<UrlStreamHandlerHolder> handlerSet = urlHandlers.get(protocol);
            if (handlerSet == null) {
                urlHandlers.put(
                        protocol, handlerSet = Collections.synchronizedSet(new TreeSet<>()));
                handlerSet.add(new UrlStreamHandlerHolder(URL_STREAM_HANDLER_NOT_FOUND));
            }

            return handlerSet;
        }
    }

    /**
     * Returns the content handler for a MIME type.
     *
     * <p>This method returns the handler of the first holder in the holder set for the MIME type.
     *
     * @param mimetype the MIME type
     * @return the content handler for the MIME type
     */
    protected ContentHandler lookupContentHandler(String mimetype) {
        Set<ContentHandlerHolder> handlerSet = getContentHandlerHolders(mimetype);

        ContentHandler handler = handlerSet.iterator().next().getHandler();

        return handler;
    }

    /**
     * Returns the set of content handler holders for a MIME type.
     *
     * <p>If no set exists for the MIME type, this method creates a new set. The new set holds one
     * holder with the not-found content handler.
     *
     * @param mimetype the MIME type
     * @return the set of content handler holders for the MIME type
     */
    protected Set<ContentHandlerHolder> getContentHandlerHolders(String mimetype) {
        synchronized (contentHandlers) {
            Set<ContentHandlerHolder> handlerSet = contentHandlers.get(mimetype);
            if (handlerSet == null) {
                contentHandlers.put(
                        mimetype, handlerSet = Collections.synchronizedSet(new TreeSet<>()));
                handlerSet.add(new ContentHandlerHolder(CONTENT_HANDLER_NOT_FOUND));
            }

            return handlerSet;
        }
    }
}
