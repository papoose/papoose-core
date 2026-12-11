// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.papoose.core.protocols.codesource.CodesourceUrlConnection;
import org.papoose.core.protocols.entry.EntryUrlConnection;
import org.papoose.core.protocols.resource.ResourceUrlConnection;

import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLConnection;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Miscellaneous URL utility methods. For internal use within the framework and the URL Handlers
 * Service.
 *
 * <p>This class is not in the usual utils package because it needs package level access to the
 * framework's package protected methods.
 */
public class UrlUtils {
    private static final String CLASS_NAME = UrlUtils.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);

    /**
     * Generate a code source URL used when loading classes from a particular Bundle. We could have
     * used the Bundle location but we cannot guarantee that the location will be a valid URL.
     *
     * <p>This URL can be used to access the JAR that was loaded.
     *
     * <p><code>codesource://bundle:generation@framework/file</code>
     *
     * @param frameworkName the name of the particular framework instance
     * @param bundleId the id of the Bundle
     * @param path the path inside the resource
     * @param generation the generation of the the Bundle
     * @return a URL that represents a particular Bundle's code source.
     */
    public static URL generateCodeSourceUrl(
            String frameworkName, long bundleId, String path, int generation) {
        if (path.length() == 0 || path.charAt(0) != '/') {
            path = "/" + path;
        }

        URL result = null;
        try {
            result =
                    new URL(
                            "codesource://"
                                    + bundleId
                                    + ":"
                                    + generation
                                    + "@"
                                    + frameworkName
                                    + path);
        } catch (MalformedURLException mue) {
            LOGGER.log(
                    Level.WARNING,
                    "Unable to generate bundle code source URL codesource://"
                            + bundleId
                            + ":"
                            + generation
                            + "@"
                            + frameworkName
                            + path,
                    mue);
        }
        return result;
    }

    /**
     * Generate a URL that references a resource within a ResourceHandle inside a Bundle.
     *
     * <p><code>entry://bundle:generation@framework/file</code>
     *
     * @param frameworkName the name of the particular framework instance
     * @param bundleId the id of the Bundle
     * @param path the path inside the resource
     * @param generation the generation of the the Bundle
     * @return a URL that can be used to reference within a resource inside a particular Bundle
     * @see org.apache.xbean.classloader.ResourceHandle
     */
    public static URL generateEntryUrl(
            String frameworkName, long bundleId, String path, int generation) {
        if (path.length() == 0 || path.charAt(0) != '/') {
            path = "/" + path;
        }

        URL result = null;
        try {
            result = new URL("entry://" + bundleId + ":" + generation + "@" + frameworkName + path);
        } catch (MalformedURLException mue) {
            LOGGER.log(Level.WARNING, "Unable to generate bundle resource URL", mue);
        }
        return result;
    }

    /**
     * Generate a URL that references a resource within a ResourceHandle inside a Bundle.
     *
     * <p><code>resource://bundle:generation@framework:location/file</code>
     *
     * @param frameworkName the name of the particular framework instance
     * @param bundleId the id of the Bundle
     * @param path the path inside the resource
     * @param generation the generation of the the Bundle
     * @param location the location of the <code>ResourceHandle</code> within the Bundle
     * @return a URL that can be used to reference within a resource inside a particular Bundle
     * @see org.apache.xbean.classloader.ResourceHandle
     */
    public static URL generateResourceUrl(
            String frameworkName, long bundleId, String path, int generation, int location) {
        if (path.length() == 0 || path.charAt(0) != '/') {
            path = "/" + path;
        }

        URL result = null;
        try {
            result =
                    new URL(
                            "resource://"
                                    + bundleId
                                    + ":"
                                    + generation
                                    + "@"
                                    + frameworkName
                                    + ":"
                                    + location
                                    + path);
        } catch (MalformedURLException mue) {
            LOGGER.log(Level.WARNING, "Unable to generate bundle resource URL", mue);
        }
        return result;
    }

    /**
     * Creates a connection for a {@code codesource} URL. The method reads the framework name from
     * the URL host. The URL user info holds the bundle ID and the generation, separated by a colon.
     *
     * @param url the {@code codesource} URL
     * @return a connection for the URL
     * @throws IOException if the framework is not available, or if the user info does not hold a
     *     non-negative bundle ID and a non-negative generation. The method throws a {@code
     *     MalformedURLException} in these cases.
     */
    public static URLConnection allocateCodesourceConnection(URL url) throws IOException {
        try {
            Papoose framework = Papoose.getFramework(url.getHost());

            if (framework == null) {
                throw new MalformedURLException("Invalid format");
            }

            String userInfo = url.getUserInfo();

            if (userInfo == null) {
                throw new MalformedURLException("Invalid format");
            }

            String[] parts = userInfo.trim().split(":");

            if (parts.length != 2) {
                throw new MalformedURLException("Invalid format");
            }

            long bundleId = Long.parseLong(parts[0]);

            if (bundleId < 0) {
                throw new MalformedURLException("Invalid format");
            }

            int generation = Integer.parseInt(parts[1]);

            if (generation < 0) {
                throw new MalformedURLException("Invalid format");
            }

            return new CodesourceUrlConnection(
                    url, framework.getBundleManager(), bundleId, generation);
        } catch (NumberFormatException nfe) {
            LOGGER.log(Level.WARNING, "Unable to allocate code source URL connection", nfe);
        }

        throw new MalformedURLException("Invalid format");
    }

    /**
     * Creates a connection for a {@code entry} URL. The method reads the framework name from the
     * URL host. The URL user info holds the bundle ID and the generation, separated by a colon.
     *
     * @param url the {@code entry} URL
     * @return a connection for the URL
     * @throws IOException if the framework is not available, or if the user info does not hold a
     *     non-negative bundle ID and a non-negative generation. The method throws a {@code
     *     MalformedURLException} in these cases.
     */
    public static URLConnection allocatEntryConnection(URL url) throws IOException {
        try {
            Papoose framework = Papoose.getFramework(url.getHost());

            if (framework == null) {
                throw new MalformedURLException("Invalid format");
            }

            String userInfo = url.getUserInfo();

            if (userInfo == null) {
                throw new MalformedURLException("Invalid format");
            }

            String[] parts = userInfo.trim().split(":");

            if (parts.length != 2) {
                throw new MalformedURLException("Invalid format");
            }

            long bundleId = Long.parseLong(parts[0]);

            if (bundleId < 0) {
                throw new MalformedURLException("Invalid format");
            }

            int generation = Integer.parseInt(parts[1]);

            if (generation < 0) {
                throw new MalformedURLException("Invalid format");
            }

            return new EntryUrlConnection(url, framework.getBundleManager(), bundleId, generation);
        } catch (NumberFormatException nfe) {
            LOGGER.log(Level.WARNING, "Unable to allocate bundle entry URL connection", nfe);
        }

        throw new MalformedURLException("Invalid format");
    }

    /**
     * Creates a connection for a {@code resource} URL. The method reads the framework name from the
     * URL host. The URL user info holds the bundle ID and the generation, separated by a colon. The
     * URL port holds the location of the resource handle in the bundle.
     *
     * @param url the {@code resource} URL
     * @return a connection for the URL
     * @throws IOException if the framework is not available, or if the user info does not hold a
     *     non-negative bundle ID and a non-negative generation. The method throws a {@code
     *     MalformedURLException} in these cases.
     */
    public static URLConnection allocateResourceConnection(URL url) throws IOException {
        try {
            Papoose framework = Papoose.getFramework(url.getHost());

            if (framework == null) {
                throw new MalformedURLException("Invalid format");
            }

            String userInfo = url.getUserInfo();

            if (userInfo == null) {
                throw new MalformedURLException("Invalid format");
            }

            String[] parts = userInfo.trim().split(":");

            if (parts.length != 2) {
                throw new MalformedURLException("Invalid format");
            }

            long bundleId = Long.parseLong(parts[0]);

            if (bundleId < 0) {
                throw new MalformedURLException("Invalid format");
            }

            int generation = Integer.parseInt(parts[1]);

            if (generation < 0) {
                throw new MalformedURLException("Invalid format");
            }

            int location = url.getPort();

            return new ResourceUrlConnection(
                    url, framework.getBundleManager(), bundleId, generation, location);
        } catch (NumberFormatException nfe) {
            LOGGER.log(Level.WARNING, "Unable to allocate bundle resource URL connection", nfe);
        }

        throw new MalformedURLException("Invalid format");
    }

    private UrlUtils() {}
}
