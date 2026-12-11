// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import org.osgi.framework.AdminPermission;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.BundleListener;
import org.osgi.framework.Filter;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.FrameworkListener;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServicePermission;
import org.osgi.framework.ServiceReference;
import org.papoose.core.ServiceListenerWithFilter;
import org.papoose.core.spi.TrustManager;

import java.security.AccessControlContext;
import java.security.AccessController;
import java.security.CodeSigner;
import java.security.PrivilegedAction;
import java.security.PrivilegedActionException;
import java.security.PrivilegedExceptionAction;
import java.security.cert.CertPath;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Dictionary;
import java.util.Enumeration;
import java.util.Iterator;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Static methods for permission checks, listener calls with an access control context, and archive
 * signer certificates.
 */
public class SecurityUtils {
    private static final String CLASS_NAME = SecurityUtils.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);

    /**
     * Checks the {@link AdminPermission} for a bundle and an action. If no security manager is
     * installed, this method does nothing.
     *
     * @param bundle the bundle that the permission applies to
     * @param action the action of the permission
     * @throws SecurityException if the security manager denies the permission
     */
    public static void checkAdminPermission(Bundle bundle, String action) throws SecurityException {
        SecurityManager sm = System.getSecurityManager();
        if (sm != null) {
            LOGGER.finest("Found security manager");

            sm.checkPermission(new AdminPermission(bundle, action));
        }
    }

    /**
     * Checks the {@link ServicePermission} for a service name and an action. If no security manager
     * is installed, this method does nothing.
     *
     * @param name the service name of the permission
     * @param action the action of the permission
     * @throws SecurityException if the security manager denies the permission
     */
    public static void checkServicePermission(String name, String action) throws SecurityException {
        SecurityManager sm = System.getSecurityManager();
        if (sm != null) {
            LOGGER.finest("Found security manager");

            sm.checkPermission(new ServicePermission(name, action));
        }
    }

    /**
     * Sends a bundle event to a bundle listener. If a security manager is installed, this method
     * calls the listener inside {@link AccessController#doPrivileged(PrivilegedAction,
     * AccessControlContext)} with the given context. Otherwise, this method calls the listener
     * directly.
     *
     * @param listener the listener that receives the event
     * @param event the bundle event
     * @param context the access control context for the call
     */
    public static void bundleChanged(
            final BundleListener listener, final BundleEvent event, AccessControlContext context) {
        if (System.getSecurityManager() == null) {
            listener.bundleChanged(event);
        } else {
            AccessController.doPrivileged(
                    (PrivilegedAction<Void>)
                            () -> {
                                listener.bundleChanged(event);
                                return null;
                            },
                    context);
        }
    }

    /**
     * Sends a framework event to a framework listener. If a security manager is installed, this
     * method calls the listener inside {@link AccessController#doPrivileged(PrivilegedAction,
     * AccessControlContext)} with the given context. Otherwise, this method calls the listener
     * directly.
     *
     * @param listener the listener that receives the event
     * @param event the framework event
     * @param context the access control context for the call
     */
    public static void frameworkEvent(
            final FrameworkListener listener,
            final FrameworkEvent event,
            AccessControlContext context) {
        if (System.getSecurityManager() == null) {
            listener.frameworkEvent(event);
        } else {
            AccessController.doPrivileged(
                    (PrivilegedAction<Void>)
                            () -> {
                                listener.frameworkEvent(event);
                                return null;
                            },
                    context);
        }
    }

    /**
     * Sends a service event to a service listener if the filter of the listener matches the service
     * reference of the event. If a security manager is installed, this method calls the listener
     * inside {@link AccessController#doPrivileged(PrivilegedAction, AccessControlContext)} with the
     * given context. Otherwise, this method calls the listener directly.
     *
     * @param listener the listener that receives the event
     * @param event the service event
     * @param context the access control context for the call
     */
    public static void serviceEvent(
            final ServiceListenerWithFilter listener,
            final ServiceEvent event,
            AccessControlContext context) {
        if (listener.getFilter().match(event.getServiceReference())) {
            if (System.getSecurityManager() == null) {
                listener.serviceChanged(event);
            } else {
                AccessController.doPrivileged(
                        (PrivilegedAction<Void>)
                                () -> {
                                    listener.serviceChanged(event);
                                    return null;
                                },
                        context);
            }
        }
    }

    /**
     * Sends a modified service event to a service listener. If the filter of the listener matches
     * the service reference, the listener receives a {@link ServiceEvent#MODIFIED} event. If the
     * filter matches only the old properties, the listener receives a {@link
     * ServiceEvent#MODIFIED_ENDMATCH} event. Otherwise, the listener receives no event.
     *
     * @param listener the listener that receives the event
     * @param reference the reference of the modified service
     * @param old the service properties before the modification
     * @param context the access control context for the call
     */
    public static void modifiedServiceEvent(
            final ServiceListenerWithFilter listener,
            final ServiceReference reference,
            Dictionary<String, Object> old,
            AccessControlContext context) {
        Filter filter = listener.getFilter();

        if (filter.match(reference)) {
            modifiedServiceEvent(
                    listener, new ServiceEvent(ServiceEvent.MODIFIED, reference), context);
        } else if (filter.match(old) && !filter.match(reference)) {
            modifiedServiceEvent(
                    listener, new ServiceEvent(ServiceEvent.MODIFIED_ENDMATCH, reference), context);
        }
    }

    /**
     * Sends a service event to a service listener. This method does not check the filter of the
     * listener. If a security manager is installed, this method calls the listener inside {@link
     * AccessController#doPrivileged(PrivilegedAction, AccessControlContext)} with the given
     * context. Otherwise, this method calls the listener directly.
     *
     * @param listener the listener that receives the event
     * @param event the service event
     * @param context the access control context for the call
     */
    public static void modifiedServiceEvent(
            final ServiceListenerWithFilter listener,
            final ServiceEvent event,
            AccessControlContext context) {
        if (System.getSecurityManager() == null) {
            listener.serviceChanged(event);
        } else {
            AccessController.doPrivileged(
                    (PrivilegedAction<Void>)
                            () -> {
                                listener.serviceChanged(event);
                                return null;
                            },
                    context);
        }
    }

    /**
     * Runs a privileged exception action. If no security manager is installed, this method runs the
     * action inside {@link AccessController#doPrivileged(PrivilegedExceptionAction,
     * AccessControlContext)} with the given context. If a security manager is installed, this
     * method runs the action directly.
     *
     * @param <T> the result type of the action
     * @param action the action to run
     * @param context the access control context for the call
     * @return the result of the action
     * @throws Exception the exception that the action throws
     */
    public static <T> T doPrivilegedExceptionAction(
            PrivilegedExceptionAction<T> action, AccessControlContext context) throws Exception {
        if (System.getSecurityManager() == null) {
            try {
                return AccessController.doPrivileged(action, context);
            } catch (PrivilegedActionException e) {
                throw e.getException();
            }
        } else {
            return action.run();
        }
    }

    /**
     * Returns the signer certificates of an archive that a byte array holds.
     *
     * @param archive the content of the archive
     * @param trustManager the trust manager that decides which certificates are trusted or revoked
     * @return the signer certificates, or {@code null}
     */
    public static Certificate[] getCertificates(byte[] archive, TrustManager trustManager) {
        return null; // todo
    }

    /**
     * Returns the certificates of the trusted signer chains that sign each entry of a JAR file.
     * This method ignores directories and entries in {@code META-INF}.
     *
     * <p>A chain is trusted if the trust manager trusts the last certificate of the chain. The
     * other certificates of the chain must not be revoked and must be inside their validity
     * periods.
     *
     * @param archive the JAR file
     * @param trustManager the trust manager that decides which certificates are trusted or revoked
     * @return the certificates of the trusted chains that all entries share, or {@code null} if an
     *     entry has no certificates or if the entries share no trusted chain
     */
    public static Certificate[] getCertificates(JarFile archive, TrustManager trustManager) {
        int numberOfChainsEncountered = 0;

        // This is tricky: jdk1.3 doesn't say anything about what is happening
        // if a bad sig is detected on an entry - later jdk's do say that they
        // will throw a security Exception. The below should cater for both
        // behaviors.
        List<List<Certificate>> certificateChains = new ArrayList<>();

        Enumeration<JarEntry> enumeration = archive.entries();
        JarEntry entry;
        while (enumeration.hasMoreElements()) {
            entry = enumeration.nextElement();

            if (entry.isDirectory() || entry.getName().startsWith("META-INF")) {
                continue;
            }

            Certificate[] certificates = entry.getCertificates();

            // Workaround stupid bug in the sun jdk 1.5.x - getCertificates()
            // returns null there even if there are valid certificates.
            // This is a regression bug that has been fixed in 1.6.
            //
            // We use reflection to see whether we have a SignerCertPath
            // for the entry (available >= 1.5) and if so check whether
            // there are valid certificates - don't try this at home.
            if (certificates == null) {
                try {
                    CodeSigner[] signers = entry.getCodeSigners();

                    if (signers != null) {
                        List<Certificate> certificateList = new ArrayList<>();

                        for (CodeSigner signer : signers) {
                            CertPath path = signer.getSignerCertPath();

                            certificateList.addAll(path.getCertificates());
                        }

                        certificates =
                                certificateList.toArray(new Certificate[certificateList.size()]);
                    }
                } catch (RuntimeException e) {
                    LOGGER.log(Level.WARNING, "Unable to obtain certificates", e);
                }
            }

            if (certificates == null || certificates.length == 0) {
                return null;
            }

            List<List<Certificate>> chains = getRootChains(certificates, trustManager);

            if (certificateChains.isEmpty()) {
                certificateChains.addAll(chains);
                numberOfChainsEncountered = certificateChains.size();
            } else {
                for (Iterator<List<Certificate>> iter2 = certificateChains.iterator();
                        iter2.hasNext(); ) {
                    X509Certificate cert = (X509Certificate) iter2.next().get(0);
                    boolean found = false;
                    for (List<Certificate> chain : chains) {
                        X509Certificate cert2 = (X509Certificate) ((List) chain).get(0);

                        if (cert.getSubjectDN().equals(cert2.getSubjectDN())
                                && cert.equals(cert2)) {
                            found = true;
                            break;
                        }
                    }

                    if (!found) {
                        iter2.remove();
                    }
                }
            }

            if (certificateChains.isEmpty()) {
                if (numberOfChainsEncountered > 0) {
                    LOGGER.warning("Bad signers for " + archive.getName());
                }

                return null;
            }
        }

        List<Certificate> result = new ArrayList<>();

        for (List<Certificate> chain : certificateChains) {
            result.addAll(chain);
        }

        return result.toArray(new Certificate[result.size()]);
    }

    private static List<List<Certificate>> getRootChains(
            Certificate[] certificates, TrustManager trustManager) {
        List<List<Certificate>> chains = new ArrayList<>();
        List<Certificate> chain = new ArrayList<>();

        boolean revoked = false;

        for (int i = 0; i < certificates.length - 1; i++) {
            X509Certificate certificate = (X509Certificate) certificates[i];

            if (!revoked && trustManager.revoked(certificate)) {
                revoked = true;
            } else if (!revoked) {
                try {
                    certificate.checkValidity();

                    chain.add(certificate);
                } catch (CertificateException e) {
                    LOGGER.log(Level.FINEST, "Certificate is invalid " + certificate, e);

                    revoked = true;
                }
            }

            if (!((X509Certificate) certificates[i + 1])
                    .getSubjectDN()
                    .equals(certificate.getIssuerDN())) {
                if (!revoked && trustManager.trusted(certificate)) {
                    chains.add(chain);
                }

                revoked = false;

                if (!chain.isEmpty()) {
                    chain = new ArrayList<>();
                }
            }
        }

        if (!revoked) {
            chain.add(certificates[certificates.length - 1]);

            if (trustManager.trusted(certificates[certificates.length - 1])) {
                chains.add(chain);
            }
        }

        return chains;
    }

    private SecurityUtils() {}
}
