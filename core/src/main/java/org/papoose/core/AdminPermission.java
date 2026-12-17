// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.Bundle;
import org.osgi.framework.Constants;
import org.osgi.framework.Filter;
import org.osgi.framework.InvalidSyntaxException;

import java.security.AccessController;
import java.security.BasicPermission;
import java.security.Permission;
import java.security.PermissionCollection;
import java.security.PrivilegedAction;
import java.util.Dictionary;
import java.util.Hashtable;

/**
 * Indicates the caller's authority to perform specific privileged administrative operations on or
 * to get sensitive information about a bundle. The actions for this permission are:
 *
 * <pre>
 *  Action               Methods
 *  class                Bundle.loadClass
 *  execute              Bundle.start
 *                       Bundle.stop
 *                       StartLevel.setBundleStartLevel
 *  extensionLifecycle   BundleContext.installBundle for extension bundles
 *                       Bundle.update for extension bundles
 *                       Bundle.uninstall for extension bundles
 *  lifecycle            BundleContext.installBundle
 *                       Bundle.update
 *                       Bundle.uninstall
 *  listener             BundleContext.addBundleListener for SynchronousBundleListener
 *                       BundleContext.removeBundleListener for SynchronousBundleListener
 *  metadata             Bundle.getHeaders
 *                       Bundle.getLocation
 *  resolve              PackageAdmin.refreshPackages
 *                       PackageAdmin.resolveBundles
 *  resource             Bundle.getResource
 *                       Bundle.getResources
 *                       Bundle.getEntry
 *                       Bundle.getEntryPaths
 *                       Bundle.findEntries
 *                       Bundle resource/entry URL creation
 *  startlevel           StartLevel.setStartLevel
 *                       StartLevel.setInitialBundleStartLevel
 * </pre>
 *
 * <p>The special action "*" will represent all actions.
 *
 * <p>The name of this permission is a filter expression. The filter gives access to the following
 * parameters:
 *
 * <ul>
 *   <li>signer - A Distinguished Name chain used to sign a bundle. Wildcards in a DN are not
 *       matched according to the filter string rules, but according to the rules defined for a DN
 *       chain.
 *   <li>location - The location of a bundle.
 *   <li>id - The bundle ID of the designated bundle.
 *   <li>name - The symbolic name of a bundle.
 * </ul>
 */
public final class AdminPermission extends BasicPermission {
    /**
     * The {@code class} action. It covers {@code Bundle.loadClass}. It implies the {@code resolve}
     * action.
     */
    public static final String CLASS = "class";

    /**
     * The {@code execute} action. It covers {@code Bundle.start}, {@code Bundle.stop} and {@code
     * StartLevel.setBundleStartLevel}. It implies the {@code resolve} action.
     */
    public static final String EXECUTE = "execute";

    /**
     * The {@code extensionLifecycle} action. It covers install, update and uninstall of extension
     * bundles.
     */
    public static final String EXTENSIONLIFECYCLE = "extensionLifecycle";

    /**
     * The {@code lifecycle} action. It covers {@code BundleContext.installBundle}, {@code
     * Bundle.update} and {@code Bundle.uninstall}.
     */
    public static final String LIFECYCLE = "lifecycle";

    /**
     * The {@code listener} action. It covers the addition and removal of a {@code
     * SynchronousBundleListener}.
     */
    public static final String LISTENER = "listener";

    /**
     * The {@code metadata} action. It covers {@code Bundle.getHeaders} and {@code
     * Bundle.getLocation}.
     */
    public static final String METADATA = "metadata";

    /**
     * The {@code resolve} action. It covers {@code PackageAdmin.refreshPackages} and {@code
     * PackageAdmin.resolveBundles}.
     */
    public static final String RESOLVE = "resolve";

    /**
     * The {@code resource} action. It covers the resource and entry methods of {@code Bundle}. It
     * implies the {@code resolve} action.
     */
    public static final String RESOURCE = "resource";

    /**
     * The {@code startlevel} action. It covers {@code StartLevel.setStartLevel} and {@code
     * StartLevel.setInitialBundleStartLevel}.
     */
    public static final String STARTLEVEL = "startlevel";

    private static final int CLASS_BIT = 0x01;
    private static final int EXECUTE_BIT = 0x02;
    private static final int EXTENSIONLIFECYCLE_BIT = 0x04;
    private static final int LIFECYCLE_BIT = 0x08;
    private static final int LISTENER_BIT = 0x10;
    private static final int METADATA_BIT = 0x20;
    private static final int RESOLVE_BIT = 0x40;
    private static final int RESOURCE_BIT = 0x80;
    private static final int STARTLEVEL_BIT = 0x100;
    private static final int ALL_BIT = 0x1FF;

    /** The bit mask of the actions that this permission grants. */
    private final short actions;

    /**
     * The object that this permission matches against. The filter constructor stores the filter
     * that the name gives. The bundle constructor stores a dictionary of the bundle's signer, id,
     * location and name.
     */
    private final Object target;

    /** Creates a permission with the filter {@code (id=*)} and all actions. */
    public AdminPermission() {
        this("(id=*)", "*");
    }

    /**
     * Create a new AdminPermission.
     *
     * <p>This constructor must only be used to create a permission that is going to be checked.
     *
     * <p>Examples:
     *
     * <pre>
     * (signer=\*,o=ACME,c=US)
     * (&amp;(signer=\*,o=ACME,c=US)(name=com.acme.*)(location=http://www.acme.com/bundles/*))
     * (id&gt;=1)
     * </pre>
     *
     * <p>When a signer key is used within the filter expression the signer value must escape the
     * special filter chars ('*', '(', ')').
     *
     * <p>Null arguments are equivalent to "*".
     *
     * @param filter A filter expression that can use signer, location, id, and name keys. A value
     *     of &quot;*&quot; or <code>null</code> matches all bundle.
     * @param actions <code>class</code>, <code>execute</code>, <code>extensionLifecycle</code>,
     *     <code>lifecycle</code>, <code>listener</code>, <code>metadata</code>, <code>resolve
     *     </code>, <code>resource</code>, or <code>startlevel</code>. A value of "*" or <code>null
     *     </code> indicates all actions
     */
    public AdminPermission(String filter, String actions) {
        super(filter == null ? "(id=*)" : ("*".equals(filter) ? "(id=*)" : filter));

        this.actions = convertActions(actions);

        Object temp;
        try {
            temp = FrameworkUtil.createFilter(getName());
        } catch (InvalidSyntaxException e) {
            temp = DefaultFilter.FALSE;
        }
        this.target = temp;
    }

    /**
     * Creates a new <code>AdminPermission</code> object to be used by the code that must check a
     * <code>Permission</code> object.
     *
     * @param bundle A bundle
     * @param actions <code>class</code>, <code>execute</code>, <code>extensionLifecycle</code>,
     *     <code>lifecycle</code>, <code>listener</code>, <code>metadata</code>, <code>resolve
     *     </code>, <code>resource</code>, <code>startlevel</code>
     * @since 1.3
     */
    public AdminPermission(Bundle bundle, String actions) {
        super("(id=" + bundle.getBundleId() + ")");

        this.actions = convertActions(actions);

        final Dictionary<String, Object> dictionary = new Hashtable<>();
        this.target = dictionary;

        PrivilegedAction<Void> putSignerAndLocation =
                () -> {
                    Object signer = obtainSigner(bundle);
                    String location = obtainLocation(bundle);
                    dictionary.put("signer", signer);
                    dictionary.put("location", location);
                    return null;
                };
        if (System.getSecurityManager() != null) {
            AccessController.doPrivileged(putSignerAndLocation);
        } else {
            putSignerAndLocation.run();
        }
        dictionary.put("id", bundle.getBundleId());
        String symbolicName = bundle.getSymbolicName();
        if (symbolicName != null) {
            dictionary.put("name", symbolicName);
        }
    }

    private static Object obtainSigner(Bundle bundle) {
        return new Object(); // TODO: Implement this method.
    }

    /**
     * Returns the location of the bundle. When a security manager is installed, the {@code
     * getLocation} method of a {@code BundleController} or of the Papoose framework creates an
     * {@code AdminPermission} for the bundle. This method does not call {@code getLocation} for
     * these bundles.
     */
    private static String obtainLocation(Bundle bundle) {
        if (bundle instanceof BundleController) {
            return ((BundleController) bundle).getBundleStore().getLocation();
        }
        if (bundle.getBundleId() == 0) {
            return Constants.SYSTEM_BUNDLE_LOCATION;
        }

        return bundle.getLocation();
    }

    private static short convertActions(String actions) {
        if (actions == null) {
            return ALL_BIT;
        }
        if ("*".equals(actions)) {
            return ALL_BIT;
        }

        short result = 0;

        String[] tokens = actions.split(",");

        for (String token : tokens) {
            token = token.trim();

            if (CLASS.equals(token)) {
                result |= CLASS_BIT | RESOLVE_BIT;
            } else if (EXECUTE.equals(token)) {
                result |= EXECUTE_BIT | RESOLVE_BIT;
            } else if (EXTENSIONLIFECYCLE.equals(token)) {
                result |= EXTENSIONLIFECYCLE_BIT;
            } else if (LIFECYCLE.equals(token)) {
                result |= LIFECYCLE_BIT;
            } else if (LISTENER.equals(token)) {
                result |= LISTENER_BIT;
            } else if (METADATA.equals(token)) {
                result |= METADATA_BIT;
            } else if (RESOLVE.equals(token)) {
                result |= RESOLVE_BIT;
            } else if (RESOURCE.equals(token)) {
                result |= RESOURCE_BIT | RESOLVE_BIT;
            } else if (STARTLEVEL.equals(token)) {
                result |= STARTLEVEL_BIT;
            }
        }

        return result;
    }

    /**
     * Determines the equality of two <code>AdminPermission</code> objects.
     *
     * @param obj The object being compared for equality with this object.
     * @return <code>true</code> if <code>obj</code> is equivalent to this <code>AdminPermission
     *     </code>; <code>false</code> otherwise.
     */
    @Override
    public boolean equals(Object obj) {
        if (obj == this) {
            return true;
        }

        if (!(obj instanceof AdminPermission)) {
            return false;
        }

        AdminPermission that = (AdminPermission) obj;

        return this.target.equals(that.target) && (this.actions ^ that.actions) == 0;
    }

    /**
     * Returns the hash code value for this object.
     *
     * @return Hash code value for this object.
     */
    @Override
    public int hashCode() {
        int result = (int) actions;
        result = 31 * result + target.hashCode();
        return result;
    }

    /**
     * Returns the canonical string representation of the <code>AdminPermission</code> actions.
     *
     * <p>Always returns present <code>AdminPermission</code> actions in the following order: <code>
     * class</code>, <code>execute</code>, <code>extensionLifecycle</code>, <code>lifecycle</code>,
     * <code>listener</code>, <code>metadata</code>, <code>resolve</code>, <code>resource</code>,
     * <code>startlevel</code>.
     *
     * @return Canonical string representation of the <code>AdminPermission</code> actions.
     */
    @Override
    public String getActions() {
        StringBuilder builder = new StringBuilder();

        if ((CLASS_BIT & actions) > 0) {
            builder.append(CLASS);
        }
        if ((EXECUTE_BIT & actions) > 0) {
            if (builder.length() > 0) {
                builder.append(",");
            }
            builder.append(EXECUTE);
        }
        if ((EXTENSIONLIFECYCLE_BIT & actions) > 0) {
            if (builder.length() > 0) {
                builder.append(",");
            }
            builder.append(EXTENSIONLIFECYCLE);
        }
        if ((LIFECYCLE_BIT & actions) > 0) {
            if (builder.length() > 0) {
                builder.append(",");
            }
            builder.append(LIFECYCLE);
        }
        if ((LISTENER_BIT & actions) > 0) {
            if (builder.length() > 0) {
                builder.append(",");
            }
            builder.append(LISTENER);
        }
        if ((METADATA_BIT & actions) > 0) {
            if (builder.length() > 0) {
                builder.append(",");
            }
            builder.append(METADATA);
        }
        if ((RESOLVE_BIT & actions) > 0) {
            if (builder.length() > 0) {
                builder.append(",");
            }
            builder.append(RESOLVE);
        }
        if ((RESOURCE_BIT & actions) > 0) {
            if (builder.length() > 0) {
                builder.append(",");
            }
            builder.append(RESOURCE);
        }
        if ((STARTLEVEL_BIT & actions) > 0) {
            if (builder.length() > 0) {
                builder.append(",");
            }
            builder.append(STARTLEVEL);
        }

        return builder.toString();
    }

    /**
     * Determines if the specified permission is implied by this object.
     *
     * <p>The method returns <code>true</code> if all of these conditions are true:
     *
     * <ul>
     *   <li>The specified permission is an <code>AdminPermission</code>.
     *   <li>This object was constructed with a filter.
     *   <li>The actions of this object include all actions of the specified permission.
     *   <li>One of these is true:
     *       <ul>
     *         <li>The specified permission was constructed with a bundle, and the filter of this
     *             object matches the bundle ID, symbolic name, location and signer of that bundle.
     *         <li>The specified permission and this object were both constructed with the filter
     *             "*" or the filter "(id=*)".
     *       </ul>
     * </ul>
     *
     * <p>The method returns <code>false</code> in all other cases. A permission that was
     * constructed with a bundle implies no permission. No permission implies a permission that was
     * constructed with a filter other than "*" or "(id=*)". This includes the permission itself.
     *
     * @param p The permission to interrogate.
     * @return <code>true</code> if the specified permission is implied by this object; <code>false
     *     </code> otherwise.
     */
    @Override
    public boolean implies(Permission p) {
        if (!(p instanceof AdminPermission)) {
            return false;
        }

        AdminPermission that = (AdminPermission) p;

        if ((this.actions & that.actions) != that.actions) {
            return false;
        }
        if (!(this.target instanceof Filter)) {
            return false;
        }
        if (that.target instanceof Dictionary) {
            return ((Filter) this.target).match((Dictionary<String, Object>) that.target);
        }

        return isWildcard() && that.isWildcard();
    }

    private boolean isWildcard() {
        return "(id=*)".equals(getName());
    }

    /**
     * Returns a new <code>PermissionCollection</code> object suitable for storing <code>
     * AdminPermission</code>s.
     *
     * @return A new <code>PermissionCollection</code> object.
     */
    @Override
    public PermissionCollection newPermissionCollection() {
        return new AdminPermissionCollection();
    }
}
