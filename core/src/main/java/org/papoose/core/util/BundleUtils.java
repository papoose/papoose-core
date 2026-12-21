// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core.util;

import org.apache.xbean.classloader.ResourceLocation;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.Filter;
import org.osgi.framework.InvalidSyntaxException;
import org.papoose.core.BootClassExtensionGeneration;
import org.papoose.core.BundleClassLoader;
import org.papoose.core.BundleController;
import org.papoose.core.BundleGeneration;
import org.papoose.core.DefaultFilter;
import org.papoose.core.FragmentGeneration;
import org.papoose.core.FrameworkExtensionGeneration;
import org.papoose.core.Generation;
import org.papoose.core.Papoose;
import org.papoose.core.VersionRange;
import org.papoose.core.Wire;
import org.papoose.core.descriptions.ExportDescription;
import org.papoose.core.descriptions.Extension;
import org.papoose.core.descriptions.FragmentDescription;
import org.papoose.core.descriptions.NativeCodeDescription;
import org.papoose.core.spi.ArchiveStore;
import org.papoose.core.spi.BootClasspathManager;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

/** Static methods that prepare bundle generations for the framework. */
public class BundleUtils {
    /**
     * Gives a bundle generation a class loader that has no wires, and sets the state of the
     * generation to {@link Bundle#RESOLVED}.
     *
     * <p>The class loader uses the class path of the archive store and the class paths of the
     * fragments. The {@code delegateLoadClass} method of the class loader sends a request for a
     * class in an exported package to the parent class loader. For a class in another package,
     * {@code delegateLoadClass} throws {@link ClassNotFoundException}.
     *
     * @param framework the framework instance
     * @param bundle the bundle generation that gets the class loader
     * @throws BundleException if an archive store cannot register a class path element
     */
    public static void insertSystemClassLoader(Papoose framework, BundleGeneration bundle)
            throws BundleException {
        ArchiveStore currentStore = bundle.getArchiveStore();

        Set<String> exportedPackages = new HashSet<>();

        for (ExportDescription desc : currentStore.getExportDescriptions()) {
            exportedPackages.addAll(desc.getPackageNames());
        }

        Set<ArchiveStore> archiveStores = new HashSet<>();

        archiveStores.add(currentStore);
        for (FragmentGeneration fragment : bundle.getFragments()) {
            archiveStores.add(fragment.getArchiveStore());
        }

        List<ResourceLocation> resourceLocations = new ArrayList<>();

        for (String element : currentStore.getBundleClassPath()) {
            ResourceLocation resourceLocation = currentStore.registerClassPathElement(element);
            if (resourceLocation == null) {
                for (FragmentGeneration fragment : bundle.getFragments()) {
                    resourceLocation = fragment.getArchiveStore().registerClassPathElement(element);

                    if (resourceLocation != null) {
                        break;
                    }
                }
            }
            if (resourceLocation != null) {
                resourceLocations.add(resourceLocation);
            }
        }

        // todo: do we have any fragments?
        for (FragmentGeneration fragment : bundle.getFragments()) {
            ArchiveStore archiveStore = fragment.getArchiveStore();

            for (String element : archiveStore.getBundleClassPath()) {
                ResourceLocation resourceLocation = archiveStore.registerClassPathElement(element);
                if (resourceLocation != null) {
                    resourceLocations.add(resourceLocation);
                }
            }
        }

        /* Empty for system bundle */
        List<Wire> requiredBundles = new ArrayList<>();
        Set<Wire> wires = new HashSet<>();

        BundleClassLoader classLoader =
                new BundleClassLoader(
                        framework,
                        bundle,
                        wires,
                        requiredBundles,
                        exportedPackages.toArray(new String[exportedPackages.size()]),
                        currentStore.getDynamicDescriptions(),
                        resourceLocations,
                        archiveStores) {
                    @Override
                    protected Class<?> delegateLoadClass(String className, boolean searchDynamic)
                            throws ClassNotFoundException {
                        String packageName =
                                className.substring(0, Math.max(0, className.lastIndexOf('.')));

                        for (String exportedPackage : getExportedPackages()) {
                            if (exportedPackage.equals(packageName)) {
                                return getParent().loadClass(className);
                            }
                        }

                        throw new ClassNotFoundException();
                    }
                };

        bundle.setClassLoader(classLoader);

        bundle.setState(Bundle.RESOLVED);
    }

    /**
     * Gives the archive store the native code descriptions that match the framework properties. If
     * the archive store has no native code descriptions, this method does nothing.
     *
     * <p>A description matches if its {@code osname}, {@code processor}, {@code osversion}, {@code
     * language}, and {@code selection-filter} parameters agree with the framework properties.
     *
     * @param framework the framework instance that supplies the properties
     * @param archiveStore the archive store of the bundle
     * @throws BundleException if a selection filter is not valid, or if the archive store does not
     *     accept the descriptions
     */
    public static void processNativeCodeDescriptions(Papoose framework, ArchiveStore archiveStore)
            throws BundleException {
        if (!archiveStore.getBundleNativeCodeList().isEmpty()) {
            archiveStore.assignNativeCodeDescriptions(
                    resolveNativeCodeDependencies(
                            framework, archiveStore.getBundleNativeCodeList()));
        }
    }

    /**
     * Makes sure that the framework supplies each execution environment that the bundle requires.
     * The framework property {@link Constants#FRAMEWORK_EXECUTIONENVIRONMENT} holds a
     * comma-separated list of the supplied execution environments.
     *
     * @param framework the framework instance that supplies the properties
     * @param bundleExecutionEnvironment the execution environments that the bundle requires
     * @throws BundleException if the bundle requires an execution environment and the framework
     *     property is not set, or if the framework does not supply a required execution environment
     */
    public static void confirmRequiredExecutionEnvironment(
            Papoose framework, List<String> bundleExecutionEnvironment) throws BundleException {
        if (!bundleExecutionEnvironment.isEmpty()) {
            String string =
                    (String) framework.getProperty(Constants.FRAMEWORK_EXECUTIONENVIRONMENT);
            if (string == null) {
                throw new BundleException(Constants.FRAMEWORK_EXECUTIONENVIRONMENT + " not set");
            }
            String[] environments = string.split(",");

            nextRequirement:
            for (String requirement : bundleExecutionEnvironment) {
                for (String environment : environments) {
                    if (requirement.equals(environment)) {
                        continue nextRequirement;
                    }
                }
                throw new BundleException("Missing required execution environment: " + requirement);
            }
        }
    }

    /**
     * Creates a generation for a bundle. The fragment description of the archive store sets the
     * type of the generation.
     *
     * <ul>
     *   <li>No fragment description gives a {@link BundleGeneration}.
     *   <li>A fragment description without an extension gives a {@link FragmentGeneration}.
     *   <li>A framework extension gives a {@link FrameworkExtensionGeneration}.
     *   <li>A boot class path extension gives a {@link BootClassExtensionGeneration}.
     * </ul>
     *
     * @param framework the framework instance
     * @param bundle the bundle controller that owns the generation
     * @param archiveStore the archive store of the bundle
     * @return the new generation
     * @throws BundleException if an extension bundle imports packages, requires bundles, loads
     *     native code, imports packages dynamically, or has a bundle activator
     */
    public static Generation allocateGeneration(
            Papoose framework, BundleController bundle, ArchiveStore archiveStore)
            throws BundleException {
        if (archiveStore.getFragmentDescription() != null) {
            FragmentDescription description = archiveStore.getFragmentDescription();
            if (description.getExtension() == null) {
                return new FragmentGeneration(bundle, archiveStore);
            } else {
                if (!archiveStore.getImportDescriptions().isEmpty()) {
                    throw new BundleException("Extension bundles cannot import packages");
                }
                if (!archiveStore.getRequireDescriptions().isEmpty()) {
                    throw new BundleException("Extension bundles cannot require other bundles");
                }
                if (!archiveStore.getBundleNativeCodeList().isEmpty()) {
                    throw new BundleException("Extension bundles cannot load native code");
                }
                if (!archiveStore.getDynamicDescriptions().isEmpty()) {
                    throw new BundleException(
                            "Extension bundles cannot dynamically import packages");
                }
                if (archiveStore.getBundleActivatorClass() != null) {
                    throw new BundleException("Extension bundles cannot have a bundle activator");
                }

                if (archiveStore.getFragmentDescription().getExtension() == Extension.FRAMEWORK) {
                    return new FrameworkExtensionGeneration(bundle, archiveStore);
                } else {
                    return new BootClassExtensionGeneration(bundle, archiveStore);
                }
            }
        } else {
            return new BundleGeneration(bundle, archiveStore);
        }
    }

    /**
     * Makes sure that the framework supports a generation. The framework supports a boot class path
     * extension generation only if it has a {@link BootClasspathManager} that supports boot class
     * path extensions. The framework supports all other generations.
     *
     * @param framework the framework instance
     * @param generation the generation to examine
     * @throws BundleException if the generation is a boot class path extension and the framework
     *     does not support boot class path extensions
     */
    public static void confirmBootClasspathSupport(Papoose framework, Generation generation)
            throws BundleException {
        if (!(generation instanceof BootClassExtensionGeneration)) {
            return;
        }

        BootClasspathManager manager =
                (BootClasspathManager)
                        framework.getProperty(BootClasspathManager.BOOT_CLASSPATH_MANAGER);
        if (manager == null || !manager.isSupported()) {
            throw new BundleException(
                    "Boot classpath extensions not supported in this framework configuration");
        }
    }

    /**
     * Make sure that at least one native code description is valid.
     *
     * @param bundleNativeCodeList the raw list of native code descriptions to be processed
     * @return a list of resolvable native code descriptions
     * @throws BundleException if the method is unable to find at least one valid native code
     *     description
     */
    private static SortedSet<NativeCodeDescription> resolveNativeCodeDependencies(
            Papoose framework, List<NativeCodeDescription> bundleNativeCodeList)
            throws BundleException {
        SortedSet<NativeCodeDescription> set = new TreeSet<>();

        if (!bundleNativeCodeList.isEmpty()) {
            VersionRange osVersionRange =
                    VersionRange.parseVersionRange(
                            (String) framework.getProperty(Constants.FRAMEWORK_OS_VERSION));

            nextDescription:
            for (NativeCodeDescription description : bundleNativeCodeList) {
                Map<String, Object> parameters = description.getParameters();
                for (Map.Entry<String, Object> parameter : parameters.entrySet()) {
                    String key = parameter.getKey();
                    if ("osname".equals(key)
                            && !framework
                                    .getProperty(Constants.FRAMEWORK_OS_NAME)
                                    .equals(parameter.getValue())) {
                        continue nextDescription;
                    } else if ("processor".equals(key)
                            && !framework
                                    .getProperty(Constants.FRAMEWORK_PROCESSOR)
                                    .equals(parameter.getValue())) {
                        continue nextDescription;
                    } else if ("osversion".equals(key)) {
                        if (!osVersionRange.includes(description.getOsVersion())) {
                            continue nextDescription;
                        }
                    } else if ("language".equals(key)
                            && !framework
                                    .getProperty(Constants.FRAMEWORK_LANGUAGE)
                                    .equals(description.getLanguage())) {
                        continue nextDescription;
                    } else if ("selection-filter".equals(key)) {
                        try {
                            Filter selectionFilter =
                                    new DefaultFilter(
                                            framework
                                                    .getParser()
                                                    .parse((String) parameter.getValue()));
                            if (!selectionFilter.match(framework.getProperties())) {
                                continue nextDescription;
                            }
                        } catch (InvalidSyntaxException ise) {
                            throw new BundleException("Invalid selection filter", ise);
                        }
                    }
                }

                set.add(description);
            }
        }

        return set;
    }

    private BundleUtils() {}
}
