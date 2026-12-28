// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.permissionadmin.PermissionAdmin;
import org.osgi.service.permissionadmin.PermissionInfo;

import java.lang.reflect.Constructor;
import java.security.AllPermission;
import java.security.Permission;
import java.security.Permissions;
import java.security.ProtectionDomain;
import java.security.UnresolvedPermission;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Implements the OSGi permission admin service.
 *
 * <p>The service keeps the permissions of each bundle location and the default permissions. It
 * gives each generation of a bundle a protection domain with the permissions of the bundle
 * location. A new generation gets the domain before other code can get the generation. If the
 * location has no permissions, the domain has the default permissions. If the default permissions
 * are not set either, the generation has no protection domain, and {@link
 * BundleGeneration#hasPermission(Object)} gives all permissions. The service never gives the system
 * bundle a protection domain, so the system bundle has all permissions.
 *
 * <p>The classes of a generation use the protection domain that the service sets on the generation.
 * A change of the permissions or of the default permissions applies to the next permission check of
 * the classes that the generation already loaded.
 */
public class PermissionAdminImpl implements PermissionAdmin {
    private final Object lock = new Object();
    private final Map<String, PermissionInfo[]> permissions = new HashMap<>();
    private final Set<Generation> generations = Collections.newSetFromMap(new WeakHashMap<>());
    private PermissionInfo[] defaultPermissions;
    private Integer frameworkId;
    private ServiceRegistration registration;

    /**
     * Starts the service for a framework.
     *
     * <p>This method sets this object as the permission assigner of the bundle manager. It
     * registers this object as a {@link PermissionAdmin} service with the system bundle context.
     *
     * @param framework the framework that the service belongs to
     */
    public void start(Papoose framework) {
        synchronized (lock) {
            frameworkId = framework.getFrameworkId();
        }

        framework.getBundleManager().setPermissionAssigner(this::add);

        BundleContext context = framework.getSystemBundleContext();
        registration = context.registerService(PermissionAdmin.class.getName(), this, null);
    }

    /**
     * Stops the service.
     *
     * <p>This method unregisters the service and removes this object as the permission assigner of
     * the bundle manager. A later change of the permissions does not change a generation.
     */
    public void stop() {
        Papoose framework;
        synchronized (lock) {
            framework = Papoose.getFramework(frameworkId);
            framework.getBundleManager().setPermissionAssigner(generation -> {});
            frameworkId = null;
            generations.clear();
        }

        registration.unregister();

        registration = null;
    }

    /**
     * Returns the permissions of a bundle location.
     *
     * @param location the bundle location
     * @return a copy of the permissions of the location, or {@code null} if the location has no
     *     permissions
     */
    @Override
    public PermissionInfo[] getPermissions(String location) {
        synchronized (lock) {
            PermissionInfo[] infos = permissions.get(location);

            return infos == null ? null : infos.clone();
        }
    }

    /**
     * Sets the permissions of a bundle location. The method gives each generation of a bundle with
     * this location a protection domain with the new permissions.
     *
     * @param location the bundle location
     * @param permissionInfos the permissions, or {@code null} to remove the permissions of the
     *     location
     * @throws SecurityException if a security manager is installed and the caller does not have
     *     {@link AllPermission}
     */
    @Override
    public void setPermissions(String location, PermissionInfo[] permissionInfos) {
        checkAllPermission();

        synchronized (lock) {
            if (permissionInfos == null) {
                permissions.remove(location);
            } else {
                permissions.put(location, permissionInfos.clone());
            }

            assignAll();
        }
    }

    /**
     * Returns the bundle locations that have permissions.
     *
     * @return the locations, or {@code null} if no location has permissions
     */
    @Override
    public String[] getLocations() {
        synchronized (lock) {
            if (permissions.isEmpty()) {
                return null;
            }

            Set<String> locations = permissions.keySet();

            return locations.toArray(new String[0]);
        }
    }

    /**
     * Returns the default permissions.
     *
     * @return a copy of the default permissions, or {@code null} if no default permissions are set
     */
    @Override
    public PermissionInfo[] getDefaultPermissions() {
        synchronized (lock) {
            return defaultPermissions == null ? null : defaultPermissions.clone();
        }
    }

    /**
     * Sets the default permissions. The method gives each generation of a bundle whose location has
     * no permissions a protection domain with the new default permissions.
     *
     * @param permissionInfos the default permissions, or {@code null} to remove them
     * @throws SecurityException if a security manager is installed and the caller does not have
     *     {@link AllPermission}
     */
    @Override
    public void setDefaultPermissions(PermissionInfo[] permissionInfos) {
        checkAllPermission();

        synchronized (lock) {
            defaultPermissions = permissionInfos == null ? null : permissionInfos.clone();

            assignAll();
        }
    }

    private static void checkAllPermission() {
        SecurityManager securityManager = System.getSecurityManager();
        if (securityManager != null) {
            securityManager.checkPermission(new AllPermission());
        }
    }

    private void add(Generation generation) {
        synchronized (lock) {
            generations.add(generation);

            assign(generation);
        }
    }

    private void assignAll() {
        for (Generation generation : generations) {
            assign(generation);
        }
    }

    private void assign(Generation generation) {
        BundleController bundle = generation.getBundleController();
        String location = bundle.getBundleStore().getLocation();
        PermissionInfo[] infos = permissions.get(location);
        if (infos == null) {
            infos = defaultPermissions;
        }

        ProtectionDomain domain = null;
        if (infos != null) {
            Permissions collection = new Permissions();
            for (PermissionInfo info : infos) {
                collection.add(createPermission(info));
            }
            domain = new ProtectionDomain(null, collection);
        }

        generation.setProtectionDomain(domain);
    }

    /**
     * Creates the permission of a permission info. The permission class must have a public
     * constructor that takes the name and the actions, the name only, or no argument, to match the
     * parts that the permission info has. If the class cannot be loaded or created, the result is
     * an {@link UnresolvedPermission}.
     */
    private static Permission createPermission(PermissionInfo info) {
        String type = info.getType();
        String name = info.getName();
        String actions = info.getActions();

        try {
            Class<?> permissionClass = Class.forName(type);
            Object permission;
            if (name == null) {
                Constructor<?> constructor = permissionClass.getConstructor();
                permission = constructor.newInstance();
            } else if (actions == null) {
                Constructor<?> constructor = permissionClass.getConstructor(String.class);
                permission = constructor.newInstance(name);
            } else {
                Constructor<?> constructor =
                        permissionClass.getConstructor(String.class, String.class);
                permission = constructor.newInstance(name, actions);
            }
            return (Permission) permission;
        } catch (ReflectiveOperationException | ClassCastException | IllegalArgumentException e) {
            return new UnresolvedPermission(type, name, actions, null);
        }
    }
}
