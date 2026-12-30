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

import java.io.File;
import java.security.AccessControlContext;
import java.security.AccessController;
import java.security.PrivilegedAction;
import java.security.PrivilegedActionException;
import java.security.PrivilegedExceptionAction;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Dictionary;
import java.util.List;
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
     * Runs a privileged exception action. If a security manager is installed, this method runs the
     * action inside {@link AccessController#doPrivileged(PrivilegedExceptionAction,
     * AccessControlContext)} with the given context. Otherwise, this method runs the action
     * directly.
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
            return action.run();
        } else {
            try {
                return AccessController.doPrivileged(action, context);
            } catch (PrivilegedActionException e) {
                throw e.getException();
            }
        }
    }

    /**
     * Returns the signer certificates of an archive that a byte array holds. The rules of {@link
     * #getSignerChains(byte[])} give the signers.
     *
     * @param archive the content of the archive
     * @param trustManager the trust manager that decides which certificates are trusted or revoked
     * @return the certificates of the trusted signer chains, or {@code null} if no trusted signer
     *     signs the archive
     */
    public static Certificate[] getCertificates(byte[] archive, TrustManager trustManager) {
        List<List<X509Certificate>> chains = getSignerChains(archive);

        List<List<X509Certificate>> trusted = getTrustedChains(chains, trustManager);

        return flatten(trusted);
    }

    /**
     * Returns the signer certificates of a JAR file. The rules of {@link #getSignerChains(File)}
     * give the signers.
     *
     * @param archive the JAR file
     * @param trustManager the trust manager that decides which certificates are trusted or revoked
     * @return the certificates of the trusted signer chains, or {@code null} if no trusted signer
     *     signs the archive
     */
    public static Certificate[] getCertificates(JarFile archive, TrustManager trustManager) {
        List<List<X509Certificate>> chains = getSignerChains(new File(archive.getName()));

        List<List<X509Certificate>> trusted = getTrustedChains(chains, trustManager);

        return flatten(trusted);
    }

    /**
     * Returns the certificate chains of the signers of an archive file. This method does not check
     * the trust of the chains. See {@link #getSignerChains(byte[])} for the rules.
     *
     * @param archive the archive file
     * @return the signer chains, signer certificate first. The list is empty if the archive is
     *     unsigned.
     */
    public static List<List<X509Certificate>> getSignerChains(File archive) {
        JarDigests digests = new JarDigests();

        return getSignerChains(archive, digests);
    }

    /**
     * Returns the certificate chains of the signers of an archive file, and records the digests of
     * the verified entries. The rules of {@link #getSignerChains(File)} give the signers.
     *
     * @param archive the archive file
     * @param digests an instance without entries. If the archive is signed, it receives each entry
     *     that the signers sign, and the name of the manifest. If the archive is unsigned, its
     *     content is not specified.
     * @return the signer chains, signer certificate first. The list is empty if the archive is
     *     unsigned.
     */
    public static List<List<X509Certificate>> getSignerChains(File archive, JarDigests digests) {
        return SignedJarVerifier.getSignerChains(archive, digests);
    }

    /**
     * Returns the certificate chains of the signers of an archive that a byte array holds. This
     * method does not check the trust of the chains. The resources are the entries of the archive
     * in stream order. An entry with a name that ends with {@code /} and without content is a
     * directory and not a resource.
     *
     * <p>The archive is signed only if all of these conditions are true:
     *
     * <ul>
     *   <li>{@code META-INF/MANIFEST.MF} is the first resource. The case of its name is ignored. A
     *       further resource with such a name is not a manifest, and the rules for other resources
     *       apply to it.
     *   <li>The signature resources come before all other resources. A signature resource is a
     *       resource directly in {@code META-INF/} with the extension {@code .SF}, {@code .RSA} or
     *       {@code .DSA}.
     *   <li>No two resources have the same name.
     *   <li>The local headers and the central directory give the same resources. The content of the
     *       manifest, of the signature resources and of each resource with a digest is the same.
     *   <li>The archive has one or more {@code .SF} resources, and each one has one {@code .RSA} or
     *       {@code .DSA} resource with the same base name.
     *   <li>Each {@code .RSA} or {@code .DSA} resource is a valid PKCS#7 signature of its {@code
     *       .SF} resource, with one signer.
     *   <li>Each {@code .SF} resource has one or more {@code *-Digest-Manifest} main attributes,
     *       and each one is the digest of the whole manifest. The name sections of the {@code .SF}
     *       resource are ignored.
     *   <li>Each resource outside {@code META-INF/} and each resource in a sub directory of {@code
     *       META-INF/} has a digest in the manifest that agrees with its content. A resource
     *       directly in {@code META-INF/} can have a name that ends with {@code /}.
     *   <li>Each other resource directly in {@code META-INF/} that has a digest in the manifest
     *       agrees with that digest.
     * </ul>
     *
     * <p>If the archive is signed, each {@code .SF} resource gives one signer, and each signer
     * signs all resources.
     *
     * @param archive the content of the archive
     * @return the signer chains, signer certificate first. The list is empty if the archive is
     *     unsigned.
     */
    public static List<List<X509Certificate>> getSignerChains(byte[] archive) {
        JarDigests digests = new JarDigests();

        return getSignerChains(archive, digests);
    }

    /**
     * Returns the certificate chains of the signers of an archive that a byte array holds, and
     * records the digests of the verified entries. The rules of {@link #getSignerChains(byte[])}
     * give the signers.
     *
     * @param archive the content of the archive
     * @param digests an instance without entries. If the archive is signed, it receives each entry
     *     that the signers sign, and the name of the manifest. If the archive is unsigned, its
     *     content is not specified.
     * @return the signer chains, signer certificate first. The list is empty if the archive is
     *     unsigned.
     */
    public static List<List<X509Certificate>> getSignerChains(byte[] archive, JarDigests digests) {
        return SignedJarVerifier.getSignerChains(archive, digests);
    }

    /**
     * Returns the signer chains that a trust manager trusts. A chain is trusted if the trust
     * manager trusts the last certificate of the chain. The other certificates of the chain must
     * not be revoked and must be inside their validity periods.
     *
     * @param chains the signer chains, signer certificate first
     * @param trustManager the trust manager that decides which certificates are trusted or revoked
     * @return a new list of the trusted chains, in the order of {@code chains}
     */
    public static List<List<X509Certificate>> getTrustedChains(
            List<List<X509Certificate>> chains, TrustManager trustManager) {
        List<List<X509Certificate>> result = new ArrayList<>();

        for (List<X509Certificate> chain : chains) {
            Certificate[] certificates = chain.toArray(new Certificate[0]);
            List<List<Certificate>> rootChains = getRootChains(certificates, trustManager);
            if (!rootChains.isEmpty()) {
                result.add(chain);
            }
        }

        return result;
    }

    /**
     * Returns the certificates of a list of chains in one array.
     *
     * @param chains the certificate chains
     * @return the certificates of all chains, chain by chain, or {@code null} if the list is empty
     */
    public static Certificate[] flatten(List<List<X509Certificate>> chains) {
        if (chains.isEmpty()) {
            return null;
        }

        List<Certificate> result = new ArrayList<>();
        for (List<X509Certificate> chain : chains) {
            result.addAll(chain);
        }

        return result.toArray(new Certificate[0]);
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
