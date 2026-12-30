// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.Constants;
import org.osgi.framework.FrameworkEvent;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.ServiceEvent;
import org.osgi.framework.ServiceFactory;
import org.osgi.framework.ServicePermission;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.hooks.service.EventHook;
import org.osgi.framework.hooks.service.FindHook;
import org.osgi.framework.hooks.service.ListenerHook;
import org.papoose.core.filter.Expr;
import org.papoose.core.util.SecurityUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Dictionary;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/** */
class ServiceRegistry {
    private static final String CLASS_NAME = ServiceRegistry.class.getName();
    private static final Logger LOGGER = Logger.getLogger(CLASS_NAME);
    private final Object lock = new Object();
    private final Map<Long, ServiceEntry> serviceEntries = new HashMap<>();

    /**
     * The registered services, by each class name of their {@code objectClass} property. It has the
     * same entries as {@link #serviceEntries}. Guarded by {@link #lock}.
     */
    private final Map<String, Map<Long, ServiceEntry>> objectClassIndex = new HashMap<>();

    private final ThreadLocal<ServiceEntry> removing = new ThreadLocal<>();

    /** The service IDs of the find hooks that the current thread is calling. */
    private final ThreadLocal<Set<Long>> callingFindHooks = ThreadLocal.withInitial(HashSet::new);

    private final Papoose framework;
    private long lastServiceId;

    ServiceRegistry(Papoose framework) {
        assert framework != null;

        this.framework = framework;
    }

    public void start() {
        lastServiceId = 0;
    }

    public void stop() {}

    public void validate(long serviceId) {
        synchronized (lock) {
            if (!serviceEntries.containsKey(serviceId)) {
                throw new IllegalStateException("Service removed");
            }
        }
    }

    /**
     * Gets the bundle that registered a service. While this thread unregisters the service, this
     * method returns the bundle that registered the service.
     *
     * @param serviceId the service ID
     * @return the bundle that registered the service, or {@code null} if the service is
     *     unregistered
     */
    public Bundle getBundle(long serviceId) {
        synchronized (lock) {
            ServiceEntry entry = serviceEntries.get(serviceId);
            if (entry == null) {
                ServiceEntry unregistering = removing.get();
                if (unregistering == null
                        || unregistering.getRegistration().getServiceId() != serviceId) {
                    return null;
                }
                entry = unregistering;
            }

            return entry.getBundle();
        }
    }

    /**
     * Gets the bundles that use a service. While this thread unregisters the service, this method
     * returns the bundles that used the service before the unregistration and that did not release
     * it.
     *
     * @param serviceId the service ID
     * @return the bundles that use the service, or {@code null} if no bundle uses it or the service
     *     is unregistered
     */
    public Bundle[] getUsingBundles(long serviceId) {
        synchronized (lock) {
            ServiceEntry entry = serviceEntries.get(serviceId);
            if (entry == null) {
                ServiceEntry unregistering = removing.get();
                if (unregistering == null
                        || unregistering.getRegistration().getServiceId() != serviceId) {
                    return null;
                }
                entry = unregistering;
            }

            Map<BundleController, BundleServiceReference> map = entry.getUsingBundles();

            if (map.isEmpty()) {
                return null;
            } else {
                return map.keySet().toArray(new Bundle[map.keySet().size()]);
            }
        }
    }

    public boolean isAssignableTo(long serviceId, Bundle thatBundle, String className) {
        if (!(thatBundle instanceof BundleController)) {
            return false;
        }

        BundleController requestingBundleController = (BundleController) thatBundle;

        if (requestingBundleController.getFramework() != framework) {
            return false;
        }

        String packageName = className.substring(0, Math.max(0, className.lastIndexOf('.')));

        if (packageName.startsWith("java.")) {
            return true;
        }

        ServiceEntry serviceEntry = findEntry(serviceId);

        if (framework.isBootDelegated(packageName) && parentHasClass(serviceEntry, className)) {
            return true;
        }

        if (serviceEntry == null) {
            return false;
        }

        BundleController registeringBundleController = serviceEntry.getBundle();

        if (registeringBundleController == requestingBundleController) {
            return true;
        }

        return useSameSource(
                requestingBundleController, registeringBundleController, packageName, className);
    }

    /**
     * Finds the entry of a service. While this thread unregisters the service, this method returns
     * the entry of that service.
     *
     * @param serviceId the service ID
     * @return the entry, or {@code null} if the service is unregistered
     */
    private ServiceEntry findEntry(long serviceId) {
        synchronized (lock) {
            ServiceEntry entry = serviceEntries.get(serviceId);
            if (entry != null) {
                return entry;
            }

            ServiceEntry unregistering = removing.get();
            if (unregistering != null
                    && unregistering.getRegistration().getServiceId() == serviceId) {
                return unregistering;
            }

            return null;
        }
    }

    /**
     * Returns whether the boot delegation parent of the framework can load a class. For a class
     * name of the service, the method keeps the result while the service is registered. The method
     * does not keep a result that comes from a {@link LinkageError}.
     *
     * @param serviceEntry the entry of the service, or {@code null} if the service is unregistered
     * @param className the name of the class
     * @return {@code true} if the parent class loader can load the class
     */
    private boolean parentHasClass(ServiceEntry serviceEntry, String className) {
        boolean keep = serviceEntry != null && serviceEntry.hasClassName(className);

        if (keep) {
            Boolean known = serviceEntry.getParentClasses().get(className);
            if (known != null) {
                return known;
            }
        }

        boolean found;
        try {
            ClassLoader bootDelegationParent = framework.getBootDelegationParent();
            bootDelegationParent.loadClass(className);
            found = true;
        } catch (ClassNotFoundException e) {
            found = false;
        } catch (LinkageError e) {
            // The parent class loader cannot link the class.
            return false;
        }

        if (keep) {
            serviceEntry.getParentClasses().put(className, found);
        }

        return found;
    }

    /**
     * Returns whether two bundles use the same source for a class. The method loads classes, and
     * the caller must not hold the registry lock. The method resolves no bundle and adds no wire.
     *
     * @param requester the bundle that asks for the service
     * @param registrant the bundle that registered the service
     * @param packageName the name of the package of the class
     * @param className the name of the class
     * @return {@code true} if the two bundles use the same source
     */
    private static boolean useSameSource(
            BundleController requester,
            BundleController registrant,
            String packageName,
            String className) {
        BundleClassLoader requesterLoader = obtainClassLoader(requester);
        // A bundle that is not resolved has no class loader and no source for the package.
        if (requesterLoader == null) {
            return false;
        }

        BundleClassLoader registrantLoader = obtainClassLoader(registrant);
        if (registrantLoader == null) {
            return true;
        }

        BundleClassLoader requesterSource = obtainSource(requesterLoader, packageName);
        BundleClassLoader registrantSource = obtainSource(registrantLoader, packageName);

        if (requesterSource != null && registrantSource != null) {
            return requesterSource == registrantSource;
        }

        if (requesterSource == registrantLoader || registrantSource == requesterLoader) {
            return true;
        }

        if (requesterSource == null) {
            Class<?> requesterClass = loadWithoutDynamicImports(requesterLoader, className);
            if (requesterClass == null) {
                return dynamicSourceMatches(
                        requesterLoader,
                        registrantLoader,
                        registrantSource,
                        packageName,
                        className);
            }

            Class<?> registrantClass = loadWithoutDynamicImports(registrantLoader, className);
            if (registrantClass == null) {
                return registrantSource == null;
            }

            return requesterClass == registrantClass;
        }

        Class<?> registrantClass = loadWithoutDynamicImports(registrantLoader, className);
        if (registrantClass == null) {
            return true;
        }

        Class<?> requesterClass = loadWithoutDynamicImports(requesterSource, className);

        return requesterClass == registrantClass;
    }

    /**
     * Returns whether a dynamic import of the requesting bundle gives the source that the
     * registering bundle uses for a class. The requesting bundle has no wire for the package and
     * cannot load the class without its dynamic imports.
     *
     * @param requesterLoader the class loader of the bundle that asks for the service
     * @param registrantLoader the class loader of the bundle that registered the service
     * @param registrantSource the class loader that exports the package to the registering bundle,
     *     or {@code null} if the registering bundle has no wire for the package
     * @param packageName the name of the package of the class
     * @param className the name of the class
     * @return {@code true} if no dynamic import gives a source, if the source is the registering
     *     bundle, or if the source is the source that the registering bundle uses
     */
    private static boolean dynamicSourceMatches(
            BundleClassLoader requesterLoader,
            BundleClassLoader registrantLoader,
            BundleClassLoader registrantSource,
            String packageName,
            String className) {
        BundleGeneration dynamicSource = requesterLoader.findDynamicSource(packageName);
        if (dynamicSource == null) {
            return true;
        }

        if (registrantSource != null) {
            return registrantSource.getBundleGeneration() == dynamicSource;
        }

        if (registrantLoader.getBundleGeneration() == dynamicSource) {
            return true;
        }

        Class<?> registrantClass = loadWithoutDynamicImports(registrantLoader, className);
        if (registrantClass == null) {
            return true;
        }

        return registrantClass.getClassLoader() == dynamicSource.getClassLoader();
    }

    /**
     * Loads a class with a bundle class loader. The method does not search the dynamic imports.
     *
     * @param classLoader the bundle class loader
     * @param className the name of the class
     * @return the class, or {@code null} if the class loader cannot find the class
     */
    private static Class<?> loadWithoutDynamicImports(
            BundleClassLoader classLoader, String className) {
        try {
            return classLoader.delegateLoadClass(className, false);
        } catch (ClassNotFoundException e) {
            // The class loader cannot find the class.
            return null;
        }
    }

    private static BundleClassLoader obtainSource(
            BundleClassLoader bundleClassLoader, String packageName) {
        for (Wire wire : bundleClassLoader.getWires()) {
            for (String exportPackage : wire.getExportDescription().getPackageNames()) {
                if (exportPackage.equals(packageName)) {
                    return wire.getBundleClassLoader();
                }
            }
        }

        return null;
    }

    private static BundleClassLoader obtainClassLoader(BundleController bundle) {
        Generation generation = bundle.getCurrentGeneration();
        BundleGeneration bundleGeneration;

        if (generation instanceof BundleGeneration) {
            bundleGeneration = (BundleGeneration) generation;
        } else if (generation instanceof FragmentGeneration) {
            FragmentGeneration fragmentGeneration = (FragmentGeneration) generation;
            bundleGeneration = fragmentGeneration.getHost();

            // A fragment that is not resolved has no host.
            if (bundleGeneration == null) {
                return null;
            }
        } else {
            return null;
        }

        return bundleGeneration.getClassLoader();
    }

    @SuppressWarnings({"unchecked"})
    public ServiceRegistration registerService(
            BundleController bundleController,
            String[] clazzes,
            Object service,
            Dictionary<String, ?> properties) {
        for (String clazz : clazzes) {
            SecurityUtils.checkServicePermission(clazz, ServicePermission.REGISTER);

            ServicePermission permission = new ServicePermission(clazz, ServicePermission.REGISTER);
            if (!bundleController.hasPermission(permission)) {
                throw new SecurityException("Bundle does not have " + permission);
            }
        }

        checkClasses(bundleController, service, clazzes);

        if (properties != null) {
            rejectCaseVariants(properties);
        }

        ServiceRegistrationImpl serviceRegistration;
        HookEntry newListenerHook = null;
        List<ListenerHook.ListenerInfo> existingListeners = new ArrayList<>();

        synchronized (lock) {
            long serviceId = ++lastServiceId;

            String[] c = new String[clazzes.length];
            System.arraycopy(clazzes, 0, c, 0, c.length);

            Dictionary<String, Object> p = new CaseInsensitiveDictionary();
            if (properties != null) {
                Enumeration<String> enumeration = properties.keys();
                while (enumeration.hasMoreElements()) {
                    String key = enumeration.nextElement();
                    if (!isReservedKey(key)) {
                        p.put(key, properties.get(key));
                    }
                }
            }
            p.put(Constants.OBJECTCLASS, c);
            p.put(Constants.SERVICE_ID, serviceId);

            // A ranking that is absent or is not an Integer has the value 0.
            Object ranking = p.get(Constants.SERVICE_RANKING);
            if (!(ranking instanceof Integer)) {
                if (ranking != null) {
                    LOGGER.warning("Bad value for service.ranking " + ranking);
                }
                p.put(Constants.SERVICE_RANKING, 0);
            }

            serviceRegistration = new ServiceRegistrationImpl(p, this);

            ServiceEntry entry = new ServiceEntry(serviceRegistration, bundleController, service);
            serviceEntries.put(serviceId, entry);
            for (String clazz : c) {
                objectClassIndex.computeIfAbsent(clazz, k -> new HashMap<>()).put(serviceId, entry);
            }

            // changeServiceListeners changes the service listeners and finds the listener hooks
            // under this lock. The new hook gets each registration in one added call only, from
            // this list or from changeServiceListeners. If a registration in this list is removed
            // before that added call, the new hook can get the removed call first.
            if (Arrays.asList(c).contains(ListenerHook.class.getName())) {
                ServiceReference reference = serviceRegistration.getReference();
                newListenerHook = new HookEntry(entry, reference, 0, serviceId);

                BundleManager bundleManager = framework.getBundleManager();
                for (BundleController bundle : bundleManager.getBundles()) {
                    existingListeners.addAll(bundle.getServiceListenerInfos());
                }
            }
        }

        framework
                .getBundleManager()
                .fireServiceEvent(
                        new ServiceEvent(
                                ServiceEvent.REGISTERED, serviceRegistration.getReference()));

        if (newListenerHook != null) {
            callListenerHook(newListenerHook, existingListeners, true);
        }

        return serviceRegistration;
    }

    /**
     * Changes the service listener registrations of a bundle, and calls the listener hooks for the
     * change. The method runs {@code change} and finds the listener hooks in one hold of the
     * registry lock. The registration of a listener hook gets the registrations for its first
     * {@code added} call under the same lock. Thus a listener hook gets each registration in one
     * {@code added} call only. After the change, the method calls the {@code removed} method of the
     * hooks for the registrations that {@code change} returns, then the {@code added} method for
     * {@code added}. The hooks are called in the order of their registration. The caller must not
     * hold the registry lock.
     *
     * @param change the change. It returns the registrations that it removes. It runs under the
     *     registry lock, and must not call a listener, a hook or other code outside the framework.
     * @param added the registrations that the change adds
     */
    void changeServiceListeners(
            Supplier<List<ServiceListenerInfo>> change, List<ServiceListenerInfo> added) {
        List<ServiceListenerInfo> removed;
        List<HookEntry> hooks;

        synchronized (lock) {
            removed = change.get();
            hooks = findHooks(ListenerHook.class.getName());
        }

        hooks.sort((h1, h2) -> Long.compare(h1.getServiceId(), h2.getServiceId()));

        callListenerHooks(hooks, removed, false);
        callListenerHooks(hooks, added, true);
    }

    /**
     * Calls each registered event hook in the reverse {@code compareTo} order of their references.
     * A hook can remove bundle contexts from {@code contexts}. A hook cannot add contexts. The
     * system bundle gets the service object of each hook once, and keeps it until the hook is
     * unregistered. If a hook throws an exception or an error, the framework logs it and calls the
     * next hook. A {@link VirtualMachineError} or a {@link ThreadDeath} from a hook goes to the
     * caller. Each hook runs with the access control context of the framework. The caller must not
     * hold the registry lock.
     *
     * @param event the service event
     * @param contexts the bundle contexts of the listeners that can get the event. The hooks change
     *     this list.
     */
    void callEventHooks(ServiceEvent event, List<BundleContext> contexts) {
        List<HookEntry> hooks = findHooks(EventHook.class.getName());

        if (hooks.isEmpty()) {
            return;
        }

        BundleManager bundleManager = framework.getBundleManager();
        BundleController systemBundle = bundleManager.getBundle(0);
        ShrinkableCollection<BundleContext> shrinkable = new ShrinkableCollection<>(contexts);

        for (HookEntry hook : hooks) {
            Object service = obtainHookService(systemBundle, hook);

            try {
                if (service != null) {
                    SecurityUtils.doPrivilegedExceptionAction(
                            () -> {
                                ((EventHook) service).event(event, shrinkable);
                                return null;
                            },
                            framework.getAcc());
                }
            } catch (VirtualMachineError | ThreadDeath e) {
                throw e;
            } catch (Throwable t) {
                LOGGER.log(Level.WARNING, "Event hook failed", t);
            }
        }
    }

    /**
     * Calls the given listener hooks in their order. Each hook gets an unmodifiable collection of
     * the registrations. The method does nothing if {@code infos} is empty. The exception policy
     * and the access control context are those of {@link #callEventHooks}. The caller must not hold
     * the registry lock.
     *
     * @param hooks the listener hooks
     * @param infos the registrations of the service listeners
     * @param added {@code true} to call {@code added}, {@code false} to call {@code removed}
     */
    private void callListenerHooks(
            List<HookEntry> hooks,
            Collection<? extends ListenerHook.ListenerInfo> infos,
            boolean added) {
        if (infos.isEmpty()) {
            return;
        }

        for (HookEntry hook : hooks) {
            callListenerHook(hook, infos, added);
        }
    }

    /**
     * Calls one listener hook. The exception policy and the access control context are those of
     * {@link #callEventHooks}. The caller must not hold the registry lock.
     *
     * @param hook the listener hook
     * @param infos the registrations of the service listeners
     * @param added {@code true} to call {@code added}, {@code false} to call {@code removed}
     */
    private void callListenerHook(
            HookEntry hook, Collection<? extends ListenerHook.ListenerInfo> infos, boolean added) {
        BundleManager bundleManager = framework.getBundleManager();
        BundleController systemBundle = bundleManager.getBundle(0);
        Object service = obtainHookService(systemBundle, hook);

        if (service == null) {
            return;
        }

        List<ListenerHook.ListenerInfo> copy = new ArrayList<>(infos);
        Collection<ListenerHook.ListenerInfo> listeners = Collections.unmodifiableCollection(copy);

        try {
            SecurityUtils.doPrivilegedExceptionAction(
                    () -> {
                        if (added) {
                            ((ListenerHook) service).added(listeners);
                        } else {
                            ((ListenerHook) service).removed(listeners);
                        }
                        return null;
                    },
                    framework.getAcc());
        } catch (VirtualMachineError | ThreadDeath e) {
            throw e;
        } catch (Throwable t) {
            LOGGER.log(Level.WARNING, "Listener hook failed", t);
        }
    }

    public ServiceReference[] getServiceReferences(
            BundleController bundleController,
            BundleContext context,
            String clazz,
            String filterString)
            throws InvalidSyntaxException {
        List<ServiceReference> result =
                findServiceReferences(bundleController, clazz, filterString);

        callFindHooks(context, clazz, filterString, false, result);

        return sortedReferences(result);
    }

    /**
     * Finds the references that match a find operation. The find hooks are not called. The method
     * checks the references without the registry lock, and the caller must not hold that lock. The
     * result has no reference of a service that was unregistered during the checks.
     */
    private List<ServiceReference> findServiceReferences(
            BundleController bundleController, String clazz, String filterString)
            throws InvalidSyntaxException {
        DefaultFilter filter =
                (filterString == null
                        ? null
                        : new DefaultFilter(framework.getParser().parse(filterString)));
        List<ServiceEntry> matches = new ArrayList<>();
        List<ServiceEntry> entries;

        synchronized (lock) {
            entries = new ArrayList<>(entriesOf(clazz));
        }

        for (ServiceEntry entry : entries) {
            ServiceRegistrationImpl registration = entry.getRegistration();
            ServiceRegistrationImpl.ServiceReferenceImpl reference =
                    (ServiceRegistrationImpl.ServiceReferenceImpl) registration.getReference();
            Dictionary<String, Object> p = reference.getProperties();

            if (!callerCanGet(reference)) {
                continue;
            }

            boolean assignable = true;
            for (String objectClass : (String[]) p.get(Constants.OBJECTCLASS)) {
                if (!reference.isAssignableTo(bundleController, objectClass)) {
                    assignable = false;
                    break;
                }
            }
            if (!assignable) {
                continue;
            }

            if (filter != null && !filter.match(p)) {
                continue;
            }

            matches.add(entry);
        }

        List<ServiceReference> result = new ArrayList<>();

        synchronized (lock) {
            for (ServiceEntry entry : matches) {
                ServiceRegistrationImpl registration = entry.getRegistration();

                if (serviceEntries.get(registration.getServiceId()) == entry) {
                    result.add(registration.getReference());
                }
            }
        }

        return result;
    }

    public ServiceReference[] getAllServiceReferences(
            BundleContext context, String clazz, String filter) throws InvalidSyntaxException {
        List<ServiceReference> result = new ArrayList<>();

        synchronized (lock) {
            DefaultFilter defaultFilter = null;
            if (filter != null) {
                Expr expr = framework.getParser().parse(filter);
                defaultFilter = new DefaultFilter(expr);
            }

            for (ServiceEntry entry : entriesOf(clazz)) {
                ServiceRegistrationImpl registration = entry.getRegistration();
                ServiceRegistrationImpl.ServiceReferenceImpl reference =
                        (ServiceRegistrationImpl.ServiceReferenceImpl) registration.getReference();
                Dictionary<String, Object> p = reference.getProperties();

                if (defaultFilter != null && !defaultFilter.match(p)) {
                    continue;
                }

                result.add(reference);
            }
        }

        result.removeIf(reference -> !callerCanGet(reference));

        callFindHooks(context, clazz, filter, true, result);

        return sortedReferences(result);
    }

    /**
     * Calls each registered find hook in the reverse {@code compareTo} order of their references. A
     * hook can remove references from the result. A hook cannot add references to the result. The
     * system bundle gets the service object of each hook once, and keeps it until the hook is
     * unregistered. The framework does not call a hook that is unregistered before its call starts.
     * If a hook throws an exception or an error, the framework logs it and calls the next hook. A
     * {@link VirtualMachineError} or a {@link ThreadDeath} from a hook stops the find and goes to
     * the caller. A find that a hook does on the same thread does not call the hooks that this
     * thread is calling. It calls the other hooks. Each hook runs with the access control context
     * of the framework. The caller must not hold the registry lock.
     *
     * @param context the bundle context of the bundle that does the find
     * @param clazz the class name of the find, or {@code null}
     * @param filter the filter string of the find, or {@code null}
     * @param allServices {@code true} if the find includes the services that are not class
     *     compatible with the bundle that does the find
     * @param result the references that the find returns
     */
    private void callFindHooks(
            BundleContext context,
            String clazz,
            String filter,
            boolean allServices,
            List<ServiceReference> result) {
        List<HookEntry> hooks = findHooks(FindHook.class.getName());

        if (hooks.isEmpty()) {
            return;
        }

        BundleManager bundleManager = framework.getBundleManager();
        BundleController systemBundle = bundleManager.getBundle(0);
        ShrinkableCollection<ServiceReference> references = new ShrinkableCollection<>(result);

        Set<Long> calling = callingFindHooks.get();

        for (HookEntry hook : hooks) {
            long serviceId = hook.getServiceId();
            if (calling.contains(serviceId)) {
                continue;
            }

            Object service = obtainHookService(systemBundle, hook);

            calling.add(serviceId);
            try {
                if (service != null) {
                    SecurityUtils.doPrivilegedExceptionAction(
                            () -> {
                                ((FindHook) service)
                                        .find(context, clazz, filter, allServices, references);
                                return null;
                            },
                            framework.getAcc());
                }
            } catch (VirtualMachineError | ThreadDeath e) {
                throw e;
            } catch (Throwable t) {
                LOGGER.log(Level.WARNING, "Find hook failed", t);
            } finally {
                calling.remove(serviceId);
            }
        }
    }

    /**
     * Gets the service object of a hook for the system bundle. Only the first call for a hook that
     * gets an object calls {@link #obtainService}. The next calls return the same object. The
     * framework keeps the object until the hook is unregistered. If the hook is unregistered or its
     * {@link ServiceFactory} fails, the next call tries again. The caller must not hold the
     * registry lock.
     *
     * @param systemBundle the system bundle
     * @param hook the hook
     * @return the service object, or {@code null} if the hook is unregistered or its {@link
     *     ServiceFactory} fails
     */
    private Object obtainHookService(BundleController systemBundle, HookEntry hook) {
        ServiceEntry entry = hook.getEntry();
        Object hookService =
                entry.getHookService(
                        () -> {
                            ServiceReference reference = hook.getReference();
                            Object service = obtainService(systemBundle, reference);
                            if (service == null) {
                                // The use count holds no factory object. This call does not
                                // call the factory.
                                ungetService(systemBundle, reference);
                                return null;
                            }

                            return service;
                        });

        synchronized (lock) {
            if (serviceEntries.get(hook.getServiceId()) != entry) {
                return null;
            }
        }

        return hookService;
    }

    /**
     * Finds the registered hooks of one hook class, in the reverse {@code compareTo} order of their
     * references. The ranking and the service ID of each hook are read once, under the registry
     * lock. A ranking that is not an {@code Integer} has the value 0.
     *
     * @param hookClass the class name of the hook
     * @return the hooks, with the highest ranking first
     */
    private List<HookEntry> findHooks(String hookClass) {
        List<HookEntry> hooks = new ArrayList<>();

        synchronized (lock) {
            for (ServiceEntry entry : serviceEntries.values()) {
                ServiceReference reference = entry.getRegistration().getReference();
                String[] objectClasses = (String[]) reference.getProperty(Constants.OBJECTCLASS);

                if (Arrays.asList(objectClasses).contains(hookClass)) {
                    Object rankingProperty = reference.getProperty(Constants.SERVICE_RANKING);
                    int ranking =
                            rankingProperty instanceof Integer ? (Integer) rankingProperty : 0;
                    Long serviceId = (Long) reference.getProperty(Constants.SERVICE_ID);
                    hooks.add(new HookEntry(entry, reference, ranking, serviceId));
                }
            }
        }

        hooks.sort(
                (h1, h2) -> {
                    int result = Integer.compare(h2.getRanking(), h1.getRanking());

                    if (result != 0) {
                        return result;
                    }

                    return Long.compare(h1.getServiceId(), h2.getServiceId());
                });

        return hooks;
    }

    private static ServiceReference[] sortedReferences(List<ServiceReference> references) {
        if (references.isEmpty()) {
            return null;
        }

        if (references.size() == 1) {
            return references.toArray(new ServiceReference[1]);
        }

        SortedSet<ServiceReference> sorted =
                new TreeSet<>(
                        (o1, o2) -> {
                            Integer ranking1 = (Integer) o1.getProperty(Constants.SERVICE_RANKING);
                            Integer ranking2 = (Integer) o2.getProperty(Constants.SERVICE_RANKING);

                            int result = ranking2.compareTo(ranking1);

                            if (result != 0) {
                                return result;
                            }

                            Long id1 = (Long) o1.getProperty(Constants.SERVICE_ID);
                            Long id2 = (Long) o2.getProperty(Constants.SERVICE_ID);

                            return id1.compareTo(id2);
                        });
        sorted.addAll(references);

        return sorted.toArray(new ServiceReference[sorted.size()]);
    }

    public ServiceReference getServiceReference(
            BundleController bundleController, BundleContext context, String clazz) {
        List<ServiceReference> found;

        try {
            found = findServiceReferences(bundleController, clazz, null);
        } catch (InvalidSyntaxException neverHappens) {
            return null;
        }

        callFindHooks(context, clazz, null, false, found);

        ServiceReference[] references = sortedReferences(found);

        if (references == null) {
            return null;
        }

        return references[0];
    }

    public Object getService(BundleController bundleController, ServiceReference sr) {
        if (!(sr instanceof ServiceRegistrationImpl.ServiceReferenceImpl)) {
            return null;
        }

        ServiceRegistrationImpl.ServiceReferenceImpl serviceReference =
                (ServiceRegistrationImpl.ServiceReferenceImpl) sr;
        checkGetPermission(serviceReference);

        return obtainService(bundleController, serviceReference);
    }

    /**
     * Gets the references of the services that a bundle registered. The result has only the
     * services for which the calling code has {@code ServicePermission[ServiceReference, GET]}. The
     * method checks the permissions without the registry lock, and the caller must not hold that
     * lock.
     *
     * @param bundleController the bundle that registered the services
     * @return the references, or {@code null} if the result is empty
     */
    public ServiceReference[] getRegisteredServices(BundleController bundleController) {
        List<ServiceReference> result = new ArrayList<>();

        synchronized (lock) {
            for (ServiceEntry entry : serviceEntries.values()) {
                if (entry.getBundle() == bundleController) {
                    ServiceRegistrationImpl registration = entry.getRegistration();
                    result.add(registration.getReference());
                }
            }
        }

        result.removeIf(reference -> !callerCanGet(reference));

        if (result.isEmpty()) {
            return null;
        }

        return result.toArray(new ServiceReference[result.size()]);
    }

    /**
     * Gets the references of the services that a bundle uses. The result has only the services for
     * which the calling code has {@code ServicePermission[ServiceReference, GET]}. The method
     * checks the permissions without the registry lock, and the caller must not hold that lock.
     *
     * @param bundleController the bundle that uses the services
     * @return the references, or {@code null} if the result is empty
     */
    public ServiceReference[] getServicesInUse(BundleController bundleController) {
        List<ServiceReference> result = new ArrayList<>();

        synchronized (lock) {
            for (ServiceEntry entry : serviceEntries.values()) {
                if (entry.getUsingBundles().containsKey(bundleController)) {
                    ServiceRegistrationImpl registration = entry.getRegistration();
                    result.add(registration.getReference());
                }
            }
        }

        result.removeIf(reference -> !callerCanGet(reference));

        if (result.isEmpty()) {
            return null;
        }

        return result.toArray(new ServiceReference[result.size()]);
    }

    /**
     * Checks that the calling code has {@code ServicePermission[ServiceReference, GET]} for a
     * service. {@code GET} for one class name of the service implies this permission. A {@code GET}
     * filter that matches the service and its registering bundle also implies it. The method does
     * nothing if no security manager is installed. The method can get the registry lock and the
     * locks of bundles, and the caller must not hold the registry lock.
     *
     * @param reference the reference of the service
     * @throws SecurityException if the calling code does not have the permission
     */
    private static void checkGetPermission(ServiceReference reference) {
        SecurityManager sm = System.getSecurityManager();
        if (sm != null) {
            sm.checkPermission(new ServicePermission(reference, ServicePermission.GET));
        }
    }

    /**
     * Returns whether the calling code has {@code ServicePermission[ServiceReference, GET]} for a
     * service. The caller must not hold the registry lock.
     *
     * @param reference the reference of the service
     * @return {@code true} if no security manager is installed, or if the calling code has the
     *     permission
     */
    private static boolean callerCanGet(ServiceReference reference) {
        try {
            checkGetPermission(reference);

            return true;
        } catch (SecurityException e) {
            return false;
        }
    }

    /**
     * Gets the service object of a reference for a bundle. This method does not check the
     * permissions of the caller. If the service is unregistered while the {@link ServiceFactory}
     * makes the object, the method releases the object. The method does the same if the bundle's
     * use of the service ends. The caller must not hold the registry lock.
     *
     * @param bundleController the bundle that uses the service
     * @param sr the reference of the service
     * @return the service object, or {@code null} if the service is unregistered, if its {@link
     *     ServiceFactory} fails, or if the services of the bundle are released during the call
     */
    private Object obtainService(BundleController bundleController, ServiceReference sr) {
        ServiceRegistrationImpl.ServiceReferenceImpl serviceReference =
                (ServiceRegistrationImpl.ServiceReferenceImpl) sr;
        ServiceEntry entry;
        BundleServiceReference reference;
        synchronized (lock) {
            //noinspection SuspiciousMethodCalls
            entry = serviceEntries.get(serviceReference.getServiceId());

            if (entry == null) {
                return null;
            }

            reference = entry.getUsingBundles().get(bundleController);
            if (reference == null) {
                entry.getUsingBundles()
                        .put(bundleController, reference = new BundleServiceReference());
            }

            reference.increment();
        }

        //noinspection SynchronizationOnLocalVariableOrMethodParameter
        synchronized (reference) {
            Object service = entry.getService();
            if (service instanceof ServiceFactory) {
                synchronized (lock) {
                    // The service or the use can end while this thread waits for the monitor.
                    if (!isInUse(entry, bundleController, reference)) {
                        return null;
                    }

                    if (reference.isFactoryCalled()) {
                        return reference.getService();
                    }

                    reference.setFactoryCalled(true);
                }

                try {
                    ServiceFactory factory = (ServiceFactory) service;
                    ServiceRegistration registration = entry.getRegistration();
                    service =
                            SecurityUtils.doPrivilegedExceptionAction(
                                    () -> factory.getService(bundleController, registration),
                                    framework.getAcc());

                    String[] objectClass = (String[]) sr.getProperty(Constants.OBJECTCLASS);
                    checkClasses(entry.getBundle(), service, objectClass);
                } catch (Throwable t) {
                    framework
                            .getBundleManager()
                            .fireFrameworkEvent(
                                    new FrameworkEvent(FrameworkEvent.ERROR, bundleController, t));
                    return null;
                }

                synchronized (lock) {
                    // The service can be unregistered, or the use can end, while the factory runs.
                    if (isInUse(entry, bundleController, reference)) {
                        reference.setService(service);
                        return service;
                    }
                }

                releaseFactoryService(entry, bundleController, service);
                return null;
            }
            return service;
        }
    }

    /**
     * Returns whether a use of a service is current. A use is current if the service is registered
     * and the bundle has that use. The caller must hold {@link #lock}.
     *
     * @param entry the entry of the service
     * @param bundle the bundle that uses the service
     * @param reference the use of the service
     * @return {@code true} if the use is current
     */
    private boolean isInUse(
            ServiceEntry entry, BundleController bundle, BundleServiceReference reference) {
        long serviceId = entry.getRegistration().getServiceId();

        return serviceEntries.get(serviceId) == entry
                && entry.getUsingBundles().get(bundle) == reference;
    }

    /**
     * Decrements the use count of a service for a bundle. If the use count becomes zero, the method
     * releases the service and the bundle is not a user of the service after the call. For a
     * service from a {@link ServiceFactory}, the release calls {@link ServiceFactory#ungetService}
     * on this thread. The method also finds the service while this thread fires the {@code
     * UNREGISTERING} event of the service. The caller must not hold the registry lock.
     *
     * @param bundleController the bundle that uses the service
     * @param serviceReference the reference of the service
     * @return {@code false} if the service is unregistered or the use count is zero, else {@code
     *     true}
     */
    public boolean ungetService(
            BundleController bundleController, ServiceReference serviceReference) {
        Object serviceId = serviceReference.getProperty(Constants.SERVICE_ID);
        if (!(serviceId instanceof Long)) {
            return false;
        }

        ServiceEntry entry;
        BundleServiceReference reference;

        synchronized (lock) {
            entry = findEntry((Long) serviceId);

            if (entry == null) {
                return false;
            }

            reference = entry.getUsingBundles().get(bundleController);

            if (reference == null || reference.getCount() == 0) {
                return false;
            }

            reference.decrement();

            if (reference.getCount() > 0) {
                return true;
            }
        }

        releaseUnused(entry, bundleController, reference);

        return true;
    }

    /**
     * Releases the service of a bundle, if its use count is zero. The method holds the monitor of
     * the reference while it calls the factory. Thus, a {@code getService} call of the bundle on a
     * different thread gets a new object from the factory only after the release. If the use count
     * is not zero after the factory call, the bundle stays a user of the service.
     */
    private void releaseUnused(
            ServiceEntry entry, BundleController bundle, BundleServiceReference reference) {
        //noinspection SynchronizationOnLocalVariableOrMethodParameter
        synchronized (reference) {
            Object service;

            synchronized (lock) {
                if (reference.getCount() > 0) {
                    return;
                }

                service = reference.takeService();
                reference.setFactoryCalled(false);
            }

            try {
                if (service != null) {
                    releaseFactoryService(entry, bundle, service);
                }
            } finally {
                synchronized (lock) {
                    if (reference.getCount() == 0) {
                        entry.getUsingBundles().remove(bundle, reference);
                    }
                }
            }
        }
    }

    /**
     * Releases each service that a bundle uses. The bundle is not a user of the services when the
     * method calls {@link ServiceFactory#ungetService} for each service from a {@link
     * ServiceFactory}. A {@code Throwable} from the factory gives a framework {@code ERROR} event.
     * An exception for one service does not prevent the release of the other services. The method
     * throws the first exception after it processes all services. The caller must not hold the
     * registry lock.
     *
     * @param bundleController the bundle that uses the services
     */
    public void ungetService(BundleController bundleController) {
        Map<ServiceEntry, Object> services = new HashMap<>();

        synchronized (lock) {
            for (ServiceEntry entry : serviceEntries.values()) {
                BundleServiceReference reference = entry.getUsingBundles().remove(bundleController);

                if (reference == null) {
                    continue;
                }

                Object service = reference.takeService();
                if (service != null) {
                    services.put(entry, service);
                }
            }
        }

        Throwable failure = null;
        for (Map.Entry<ServiceEntry, Object> used : services.entrySet()) {
            try {
                releaseFactoryService(used.getKey(), bundleController, used.getValue());
            } catch (RuntimeException | Error e) {
                failure = combine(failure, e);
            }
        }

        throwUnchecked(failure);
    }

    public void setProperties(long serviceId, Dictionary<String, Object> old) {
        ServiceEntry entry;
        synchronized (lock) {
            entry = serviceEntries.get(serviceId);

            if (entry == null) {
                return;
            }
        }

        ServiceRegistrationImpl serviceRegistration = entry.getRegistration();

        framework
                .getBundleManager()
                .fireModifiedServiceEvent(serviceRegistration.getReference(), old);
    }

    public void unregister(long serviceId) {
        if (!unregisterIfRegistered(serviceId)) {
            throw new IllegalStateException("Service has already be unregistered");
        }
    }

    /**
     * Unregisters a service, if it is registered. The method fires the {@code UNREGISTERING} event
     * and releases the factory services on this thread. The caller must not hold the registry lock.
     *
     * @param serviceId the service ID
     * @return {@code true} if this call unregistered the service, or {@code false} if the service
     *     was not registered
     */
    private boolean unregisterIfRegistered(long serviceId) {
        ServiceEntry oldEntry;
        ServiceEntry entry;

        synchronized (lock) {
            entry = serviceEntries.get(serviceId);
            if (entry == null) {
                return false;
            }

            oldEntry = removing.get();
            removing.set(entry);

            serviceEntries.remove(serviceId);
            removeFromObjectClassIndex(entry);
            entry.clearHookService();
        }

        try {
            ServiceRegistrationImpl serviceRegistration = entry.getRegistration();
            framework
                    .getBundleManager()
                    .fireServiceEvent(
                            new ServiceEvent(
                                    ServiceEvent.UNREGISTERING,
                                    serviceRegistration.getReference()));

            Map<BundleController, Object> services = new HashMap<>();
            synchronized (lock) {
                for (Map.Entry<BundleController, BundleServiceReference> using :
                        entry.getUsingBundles().entrySet()) {
                    BundleServiceReference reference = using.getValue();
                    reference.clearCount();

                    Object service = reference.takeService();
                    if (service != null) {
                        services.put(using.getKey(), service);
                    }
                }
            }

            for (Map.Entry<BundleController, Object> used : services.entrySet()) {
                releaseFactoryService(entry, used.getKey(), used.getValue());
            }
        } finally {
            removing.set(oldEntry);
        }

        return true;
    }

    /**
     * Calls {@link ServiceFactory#ungetService} of the entry for the bundle. If a security manager
     * is installed, the call runs in a privileged region with the access control context of the
     * framework. A {@link VirtualMachineError} or {@link ThreadDeath} from the factory goes to the
     * caller. The method reports any other {@code Throwable} from the factory as a {@link
     * FrameworkEvent} of type {@code ERROR} for the bundle, and does not give it to the caller. If
     * the method cannot fire the event, it logs the {@code Throwable} as a warning. The caller must
     * not hold the registry lock.
     */
    private void releaseFactoryService(
            ServiceEntry entry, BundleController bundle, Object service) {
        ServiceFactory factory = (ServiceFactory) entry.getService();
        ServiceRegistrationImpl registration = entry.getRegistration();

        try {
            SecurityUtils.doPrivilegedExceptionAction(
                    () -> {
                        factory.ungetService(bundle, registration, service);
                        return null;
                    },
                    framework.getAcc());
        } catch (VirtualMachineError | ThreadDeath e) {
            throw e;
        } catch (Throwable t) {
            // The bundle manager calls the framework listeners on the executor of each bundle,
            // not on this thread.
            try {
                framework
                        .getBundleManager()
                        .fireFrameworkEvent(new FrameworkEvent(FrameworkEvent.ERROR, bundle, t));
            } catch (RuntimeException e) {
                LOGGER.log(Level.WARNING, "ServiceFactory.ungetService failed", t);
                LOGGER.log(Level.WARNING, "Unable to fire the framework ERROR event", e);
            }
        }
    }

    /**
     * Unregisters the services that a bundle has at the time of the call. The caller must not hold
     * the registry lock. A service that a listener or a different thread unregisters during this
     * call is skipped. An exception for one service does not prevent the unregistration of the
     * other services. The method throws the first exception after it processes all services.
     *
     * @param bundleController the bundle that registered the services
     */
    public void unregister(BundleController bundleController) {
        List<Long> serviceIds = new ArrayList<>();

        synchronized (lock) {
            for (ServiceEntry entry : serviceEntries.values()) {
                if (entry.getBundle() == bundleController) {
                    ServiceRegistrationImpl registration = entry.getRegistration();
                    serviceIds.add(registration.getServiceId());
                }
            }
        }

        Throwable failure = null;
        for (long serviceId : serviceIds) {
            try {
                unregisterIfRegistered(serviceId);
            } catch (RuntimeException | Error e) {
                failure = combine(failure, e);
            }
        }

        throwUnchecked(failure);
    }

    /**
     * Adds an exception to an earlier exception as a suppressed exception.
     *
     * @param first the earlier exception, or {@code null}
     * @param next the exception to add
     * @return {@code first}, or {@code next} if {@code first} is {@code null}
     */
    static Throwable combine(Throwable first, Throwable next) {
        if (first == null) {
            return next;
        }

        if (first != next) {
            first.addSuppressed(next);
        }

        return first;
    }

    /** Throws an unchecked exception. If {@code failure} is {@code null}, the method returns. */
    private static void throwUnchecked(Throwable failure) {
        if (failure instanceof Error) {
            throw (Error) failure;
        }
        if (failure != null) {
            throw (RuntimeException) failure;
        }
    }

    public void lock(long serviceId) {
        synchronized (lock) {
            // TODO: Implement this method.
        }
    }

    public void unlock(long serviceId) {
        synchronized (lock) {
            // TODO: Implement this method.
        }
    }

    /**
     * Returns the registered services that have a class name in their {@code objectClass} property.
     * The caller must hold {@link #lock}.
     *
     * @param clazz the class name, or {@code null} for all registered services
     * @return the service entries. The collection is a view and changes with the registry.
     */
    private Collection<ServiceEntry> entriesOf(String clazz) {
        if (clazz == null) {
            return serviceEntries.values();
        }

        Map<Long, ServiceEntry> entries = objectClassIndex.get(clazz);
        if (entries == null) {
            return Collections.emptyList();
        }

        return entries.values();
    }

    /**
     * Removes a service from {@link #objectClassIndex}. The caller must hold {@link #lock}.
     *
     * @param entry the service entry
     */
    private void removeFromObjectClassIndex(ServiceEntry entry) {
        ServiceRegistrationImpl registration = entry.getRegistration();
        ServiceRegistrationImpl.ServiceReferenceImpl reference =
                (ServiceRegistrationImpl.ServiceReferenceImpl) registration.getReference();
        Dictionary<String, Object> properties = reference.getProperties();
        long serviceId = registration.getServiceId();

        for (String clazz : (String[]) properties.get(Constants.OBJECTCLASS)) {
            Map<Long, ServiceEntry> entries = objectClassIndex.get(clazz);
            if (entries != null) {
                entries.remove(serviceId);
                if (entries.isEmpty()) {
                    objectClassIndex.remove(clazz);
                }
            }
        }
    }

    /**
     * Checks that no two keys of a dictionary differ only in case.
     *
     * @param properties the service properties
     * @throws IllegalArgumentException if two keys differ only in case
     */
    static void rejectCaseVariants(Dictionary<?, ?> properties) {
        Set<String> keys = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Enumeration<?> enumeration = properties.keys();
        while (enumeration.hasMoreElements()) {
            String key = (String) enumeration.nextElement();
            if (!keys.add(key)) {
                throw new IllegalArgumentException(
                        "Service properties have keys that differ only in case: " + key);
            }
        }
    }

    /**
     * Returns whether a key is the {@code objectClass} key or the {@code service.id} key in any
     * case. The framework sets the values of these keys.
     *
     * @param key the property key
     * @return {@code true} if the key is a reserved key
     */
    static boolean isReservedKey(String key) {
        return Constants.OBJECTCLASS.equalsIgnoreCase(key)
                || Constants.SERVICE_ID.equalsIgnoreCase(key);
    }

    /**
     * Checks that a service object is an instance of each named class. A {@link ServiceFactory}
     * passes the check for each name.
     *
     * @param bundle the registering bundle. Its class loader loads each named class.
     * @param service the service object
     * @param clazzes the class names
     * @throws IllegalArgumentException if the service object is {@code null}, or if it is not an
     *     instance of a named class
     */
    public static void checkClasses(BundleController bundle, Object service, String[] clazzes) {
        if (service == null) {
            throw new IllegalArgumentException("Service object must not be null");
        }

        if (service instanceof ServiceFactory) {
            return;
        }

        for (String clazz : clazzes) {
            Class<?> serviceClass = loadServiceClass(bundle, clazz);
            if (serviceClass == null || !serviceClass.isInstance(service)) {
                throw new IllegalArgumentException("Service object is not an instance of " + clazz);
            }
        }
    }

    /**
     * Returns the class with a name in the class space of the registering bundle. For the system
     * bundle, the parent class loader of the bundle class loaders loads the class.
     *
     * @param bundle the registering bundle
     * @param className the name of the class
     * @return the class, or {@code null} if the bundle has no class loader or its class space has
     *     no class with the name
     */
    private static Class<?> loadServiceClass(BundleController bundle, String className) {
        ClassLoader classLoader;
        if (bundle instanceof SystemBundleController) {
            Papoose framework = bundle.getFramework();
            classLoader = framework.getClassLoader();
        } else {
            classLoader = obtainClassLoader(bundle);
        }

        if (classLoader == null) {
            return null;
        }

        try {
            return classLoader.loadClass(className);
        } catch (ClassNotFoundException notInClassSpace) {
            return null;
        }
    }

    private static class ServiceEntry {
        private final Object lock = new Object();
        private final ServiceRegistrationImpl registration;
        private final BundleController bundle;
        private final Object service;
        private final Map<BundleController, BundleServiceReference> usingBundles = new HashMap<>();

        /** The results of the parent class loader for the class names of the service. */
        private final ConcurrentMap<String, Boolean> parentClasses = new ConcurrentHashMap<>();

        private volatile Object hookService;

        private ServiceEntry(
                ServiceRegistrationImpl registration, BundleController bundle, Object service) {
            assert registration != null;
            assert bundle != null;
            assert service != null;

            this.registration = registration;
            this.bundle = bundle;
            this.service = service;
        }

        public ServiceRegistrationImpl getRegistration() {
            return registration;
        }

        public BundleController getBundle() {
            return bundle;
        }

        public Object getService() {
            return service;
        }

        public Map<BundleController, BundleServiceReference> getUsingBundles() {
            return usingBundles;
        }

        ConcurrentMap<String, Boolean> getParentClasses() {
            return parentClasses;
        }

        /**
         * Returns whether a class name is a class name of the service.
         *
         * @param className the class name
         * @return {@code true} if the service was registered under the class name
         */
        boolean hasClassName(String className) {
            ServiceReference reference = registration.getReference();
            String[] classNames = (String[]) reference.getProperty(Constants.OBJECTCLASS);

            return Arrays.asList(classNames).contains(className);
        }

        /**
         * Gets the hook service object of this entry. If the entry has no object, this method gets
         * one from {@code ifAbsent} and keeps it if it is not {@code null}. {@code ifAbsent} is
         * called with the lock of this entry held.
         *
         * @param ifAbsent gets the service object, or returns {@code null} if it cannot
         * @return the service object, or {@code null} if {@code ifAbsent} returns {@code null}
         */
        Object getHookService(Supplier<Object> ifAbsent) {
            synchronized (lock) {
                if (hookService == null) {
                    hookService = ifAbsent.get();
                }

                return hookService;
            }
        }

        /**
         * Removes the hook service object of this entry. This method does not take the lock of this
         * entry. The lock order is the lock of an entry first, then the registry lock.
         */
        void clearHookService() {
            hookService = null;
        }

        @Override
        public String toString() {
            return Arrays.toString(
                    (String[]) registration.getReference().getProperty(Constants.OBJECTCLASS));
        }
    }

    private static class HookEntry {
        private final ServiceEntry entry;
        private final ServiceReference reference;
        private final int ranking;
        private final long serviceId;

        private HookEntry(
                ServiceEntry entry, ServiceReference reference, int ranking, long serviceId) {
            this.entry = entry;
            this.reference = reference;
            this.ranking = ranking;
            this.serviceId = serviceId;
        }

        ServiceEntry getEntry() {
            return entry;
        }

        public ServiceReference getReference() {
            return reference;
        }

        public int getRanking() {
            return ranking;
        }

        public long getServiceId() {
            return serviceId;
        }
    }

    /**
     * The use of a service by a bundle. The registry lock guards the fields. The monitor of this
     * object serializes the factory calls that get and release the service object. The lock order
     * is this monitor first, then the registry lock.
     */
    private static class BundleServiceReference {
        private int count;
        private boolean factoryCalled;
        private Object service;

        public void increment() {
            count++;
        }

        public void decrement() {
            count--;
        }

        void clearCount() {
            count = 0;
        }

        public int getCount() {
            return count;
        }

        /** Returns whether the factory was called for the current use of the service. */
        boolean isFactoryCalled() {
            return factoryCalled;
        }

        void setFactoryCalled(boolean factoryCalled) {
            this.factoryCalled = factoryCalled;
        }

        public Object getService() {
            return service;
        }

        public void setService(Object service) {
            this.service = service;
        }

        /**
         * Removes the service object. Only one caller gets the object.
         *
         * @return the service object from the factory, or {@code null} if there is none
         */
        Object takeService() {
            Object taken = service;
            service = null;

            return taken;
        }
    }
}
