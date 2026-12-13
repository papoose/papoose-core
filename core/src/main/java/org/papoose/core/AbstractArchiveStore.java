// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.BundleException;
import org.osgi.framework.Constants;
import org.osgi.framework.InvalidSyntaxException;
import org.osgi.framework.Version;
import org.papoose.core.descriptions.DynamicDescription;
import org.papoose.core.descriptions.ExportDescription;
import org.papoose.core.descriptions.Extension;
import org.papoose.core.descriptions.FragmentDescription;
import org.papoose.core.descriptions.ImportDescription;
import org.papoose.core.descriptions.LazyActivationDescription;
import org.papoose.core.descriptions.NativeCodeDescription;
import org.papoose.core.descriptions.RequireDescription;
import org.papoose.core.descriptions.Resolution;
import org.papoose.core.descriptions.Visibility;
import org.papoose.core.spi.ArchiveStore;
import org.papoose.core.util.AttributeUtils;
import org.papoose.core.util.AttributesWrapper;
import org.papoose.core.util.Util;

import java.net.MalformedURLException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.jar.Attributes;

/**
 * A base {@link ArchiveStore} that parses the bundle manifest headers. The constructor parses the
 * headers, and the getters return the parsed values.
 */
public abstract class AbstractArchiveStore implements ArchiveStore {
    private final Papoose framework;
    private final long bundleId;
    private final int generation;
    private final Attributes attributes;
    private final String bundleActivatorClass;
    private final List<String> bundleClassPath;
    private final String bundleLocalization;
    private final List<NativeCodeDescription> bundleNativeCodeList;
    private final List<String> bundleRequiredExecutionEnvironment;
    private final String bundleSymbolicName;
    private final boolean singleton;
    private final FragmentAttachmentDirective fragmentAttachmentDirective;
    private final URL bundleUpdateLocation;
    private final Version bundleVersion;
    private final List<DynamicDescription> bundleDynamicImportList;
    private final List<ExportDescription> bundleExportList;
    private final FragmentDescription bundleFragmentHost;
    private final List<ImportDescription> bundleImportList;
    private final List<RequireDescription> bundleRequireBundle;
    private final LazyActivationDescription lazyActivationDescription;

    /**
     * Creates an archive store and parses the bundle manifest headers.
     *
     * @param framework the framework that {@link #getFramework()} returns
     * @param bundleId the id of the bundle
     * @param generation the generation number of the bundle
     * @param attributes the main attributes of the bundle manifest
     * @throws BundleException if the manifest has no Bundle-SymbolicName header, if
     *     Bundle-ManifestVersion is not 2, or if a header has a value that the parse methods reject
     */
    protected AbstractArchiveStore(
            Papoose framework, long bundleId, int generation, Attributes attributes)
            throws BundleException {
        this.framework = framework;
        this.bundleId = bundleId;
        this.generation = generation;

        this.attributes = new AttributesWrapper(attributes);

        if (!this.attributes.containsKey(Constants.BUNDLE_SYMBOLICNAME)) {
            throw new BundleException("Manifest missing " + Constants.BUNDLE_SYMBOLICNAME);
        }
        String[] tokens = this.attributes.getValue(Constants.BUNDLE_SYMBOLICNAME).split(";");
        this.bundleSymbolicName = tokens[0];

        String singletonString = "false";
        String fragmentAttachmentString = Constants.FRAGMENT_ATTACHMENT_ALWAYS;
        for (int i = 1; i < tokens.length; i++) {
            String[] assignment = tokens[i].split("=:");
            if (Constants.SINGLETON_DIRECTIVE.equals(assignment[0])) {
                singletonString = assignment[1];
            } else if (Constants.FRAGMENT_ATTACHMENT_DIRECTIVE.equals(assignment[0])) {
                fragmentAttachmentString = assignment[1];
            }
        }
        this.singleton = Boolean.parseBoolean(singletonString);
        this.fragmentAttachmentDirective =
                FragmentAttachmentDirective.parseFragmentDescription(fragmentAttachmentString);

        this.bundleActivatorClass = this.attributes.getValue(Constants.BUNDLE_ACTIVATOR);
        this.bundleClassPath = obtainBundleClasspath(this.attributes);
        this.bundleLocalization = this.attributes.getValue(Constants.BUNDLE_LOCALIZATION);
        this.bundleNativeCodeList = obtainBundleNativeCodeList(this.attributes);
        this.bundleRequiredExecutionEnvironment = obtainBundleExecutionEnvironment(this.attributes);
        this.bundleUpdateLocation = obtainBundleUpdateLocation(this.attributes);
        this.bundleVersion =
                Version.parseVersion(this.attributes.getValue(Constants.BUNDLE_VERSION));
        this.bundleDynamicImportList = obtainBundleDynamicImportList(this.attributes);
        this.bundleExportList =
                obtainBundleExportList(this.attributes, bundleSymbolicName, bundleVersion);
        this.bundleFragmentHost = obtainBundleFragementHost(this.attributes);
        this.bundleImportList = obtainBundleImportList(this.attributes);
        this.bundleRequireBundle = obtainBundleRequireBundle(this.attributes);
        this.lazyActivationDescription = obtainLazyActivationDescription(this.attributes);

        short bundleManifestVersion =
                obtainBundleManifestVersion(
                        this.attributes.getValue(Constants.BUNDLE_MANIFESTVERSION));
        if (bundleManifestVersion != 2) {
            throw new BundleException("Bundle-ManifestVersion must be 2");
        }

        assert this.lazyActivationDescription != null;
    }

    /**
     * Returns the framework of this archive store.
     *
     * @return the framework that the constructor received
     */
    public Papoose getFramework() {
        return framework;
    }

    public String getFrameworkName() {
        return framework.getFrameworkName();
    }

    public long getBundleId() {
        return bundleId;
    }

    public int getGeneration() {
        return generation;
    }

    public Attributes getAttributes() {
        return new AttributesWrapper(attributes);
    }

    public String getBundleActivatorClass() {
        return bundleActivatorClass;
    }

    public String getBundleSymbolicName() {
        return bundleSymbolicName;
    }

    public boolean isSingleton() {
        return singleton;
    }

    /**
     * Returns the fragment-attachment directive of the Bundle-SymbolicName header. The default is
     * {@code always}.
     *
     * @return the fragment-attachment directive
     */
    public FragmentAttachmentDirective getFragmentAttachmentDirective() {
        return fragmentAttachmentDirective;
    }

    public URL getBundleUpdateLocation() {
        return bundleUpdateLocation;
    }

    public Version getBundleVersion() {
        return bundleVersion;
    }

    public List<String> getBundleClassPath() {
        return Collections.unmodifiableList(bundleClassPath);
    }

    public List<NativeCodeDescription> getBundleNativeCodeList() {
        return Collections.unmodifiableList(bundleNativeCodeList);
    }

    public List<String> getBundleRequiredExecutionEnvironment() {
        return Collections.unmodifiableList(bundleRequiredExecutionEnvironment);
    }

    /**
     * Returns the value of the Bundle-Localization header.
     *
     * @return the header value, or {@code null} if the manifest has no such header
     */
    public String getBundleLocalization() {
        return bundleLocalization;
    }

    public List<ExportDescription> getExportDescriptions() {
        return Collections.unmodifiableList(bundleExportList);
    }

    public List<ImportDescription> getImportDescriptions() {
        return Collections.unmodifiableList(bundleImportList);
    }

    public List<RequireDescription> getRequireDescriptions() {
        return Collections.unmodifiableList(bundleRequireBundle);
    }

    public List<DynamicDescription> getDynamicDescriptions() {
        return Collections.unmodifiableList(bundleDynamicImportList);
    }

    public FragmentDescription getFragmentDescription() {
        return bundleFragmentHost;
    }

    public LazyActivationDescription getLazyActivationDescription() {
        return lazyActivationDescription;
    }

    public boolean isLazyActivationPolicy() {
        return lazyActivationDescription.isLazyActivation();
    }

    @Override
    public int hashCode() {
        int result = (int) (bundleId ^ (bundleId >>> 32));
        result = 31 * result + generation;
        return result;
    }

    @SuppressWarnings({"SimplifiableIfStatement"})
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }

        AbstractArchiveStore that = (AbstractArchiveStore) o;

        if (bundleId != that.bundleId) {
            return false;
        }
        return generation == that.generation;
    }

    /**
     * Returns the entries of the Bundle-ClassPath header. The method trims each entry. If the
     * header is absent, the method returns a list with the single entry {@code "."}.
     *
     * @param headers the main attributes of the bundle manifest
     * @return the class path entries
     * @throws BundleException this method does not throw this exception
     */
    protected static List<String> obtainBundleClasspath(Attributes headers) throws BundleException {
        List<String> result;

        if (headers.containsKey(Constants.BUNDLE_CLASSPATH)) {
            String[] tokens = headers.getValue(Constants.BUNDLE_CLASSPATH).split(",");
            result = new ArrayList<>(tokens.length);

            for (String token : tokens) {
                result.add(token.trim());
            }
        } else {
            result = new ArrayList<>(1);
            result.add(".");
        }

        return result;
    }

    private static short obtainBundleManifestVersion(String value) {
        try {
            return Short.parseShort(value);
        } catch (NumberFormatException e) {
            return 2;
        }
    }

    /**
     * Parses the clauses of the Bundle-NativeCode header. The method converts the {@code osversion}
     * and {@code selection-filter} parameters to a {@link VersionRange} and the {@code language}
     * parameter to a {@link Locale}. Each description gets its clause position as its ordinal.
     *
     * @param headers the main attributes of the bundle manifest
     * @return the native code descriptions, or an empty list if the header is absent
     * @throws BundleException if the parameters of a clause have invalid syntax
     */
    protected static List<NativeCodeDescription> obtainBundleNativeCodeList(Attributes headers)
            throws BundleException {
        List<NativeCodeDescription> result = Collections.emptyList();
        if (headers.containsKey(Constants.BUNDLE_NATIVECODE)) {
            String[] nativecodes = Util.split(headers.getValue(Constants.BUNDLE_NATIVECODE), ",");
            result = new ArrayList<>(nativecodes.length);
            int ordinal = 0;

            for (String nativecode : nativecodes) {
                Set<String> paths = new HashSet<>(1);
                Map<String, Object> parameters = new HashMap<>();
                NativeCodeDescription nativeCodeDescription =
                        new NativeCodeDescription(paths, parameters, ordinal++);

                Util.parseParameters(nativecode, nativeCodeDescription, parameters, false, paths);

                if (parameters.containsKey("osversion")) {
                    parameters.put(
                            "osversion",
                            VersionRange.parseVersionRange((String) parameters.get("osversion")));
                }
                if (parameters.containsKey("language")) {
                    parameters.put("language", new Locale((String) parameters.get("language")));
                }
                if (parameters.containsKey("selection-filter")) {
                    parameters.put(
                            "selection-filter",
                            VersionRange.parseVersionRange(
                                    (String) parameters.get("selection-filter")));
                }

                result.add(nativeCodeDescription);
            }
        }

        return result;
    }

    /**
     * Returns the entries of the Bundle-RequiredExecutionEnvironment header. The method trims each
     * entry.
     *
     * @param headers the main attributes of the bundle manifest
     * @return the execution environments, or an empty list if the header is absent
     */
    protected static List<String> obtainBundleExecutionEnvironment(Attributes headers) {
        List<String> result = Collections.emptyList();

        if (headers.containsKey(Constants.BUNDLE_REQUIREDEXECUTIONENVIRONMENT)) {
            String[] tokens =
                    headers.getValue(Constants.BUNDLE_REQUIREDEXECUTIONENVIRONMENT).split(",");
            result = new ArrayList<>(tokens.length);

            for (String token : tokens) {
                result.add(token.trim());
            }
        }

        return result;
    }

    /**
     * Returns the URL of the Bundle-UpdateLocation header.
     *
     * @param headers the main attributes of the bundle manifest
     * @return the update location, or {@code null} if the header is absent
     * @throws BundleException if the header value is not a valid URL
     */
    protected static URL obtainBundleUpdateLocation(Attributes headers) throws BundleException {
        try {
            if (headers.containsKey(Constants.BUNDLE_UPDATELOCATION)) {
                return new URL(headers.getValue(Constants.BUNDLE_UPDATELOCATION));
            } else {
                return null;
            }
        } catch (MalformedURLException murle) {
            throw new BundleException("Invalid Bundle-UpdateLocation", murle);
        }
    }

    /**
     * Parses the clauses of the DynamicImport-Package header. The method converts the {@code
     * version} parameter to a {@link VersionRange}. If a clause has no {@code version} parameter,
     * the method sets {@link DynamicDescription#DEFAULT_VERSION_RANGE}. The method sets the same
     * default if a clause has no {@code bundle-version} parameter.
     *
     * @param headers the main attributes of the bundle manifest
     * @return the dynamic import descriptions, or an empty list if the header is absent
     * @throws BundleException if the parameters of a clause have invalid syntax
     */
    protected static List<DynamicDescription> obtainBundleDynamicImportList(Attributes headers)
            throws BundleException {
        List<DynamicDescription> result = Collections.emptyList();

        if (headers.containsKey("DynamicImport-Package")) {
            String[] dynamicDescriptions =
                    Util.split(headers.getValue("DynamicImport-Package"), ",");
            result = new ArrayList<>(dynamicDescriptions.length);

            for (String dynamicDescription : dynamicDescriptions) {
                Set<String> paths = new HashSet<>(1);
                Map<String, Object> parameters = new HashMap<>();
                DynamicDescription description = new DynamicDescription(paths, parameters);

                Util.parseParameters(dynamicDescription, description, parameters, true, paths);

                if (parameters.containsKey("version")) {
                    parameters.put(
                            "version",
                            VersionRange.parseVersionRange((String) parameters.get("version")));
                } else {
                    parameters.put("version", DynamicDescription.DEFAULT_VERSION_RANGE);
                }

                if (parameters.containsKey("bundle-version")) {
                    parameters.put(
                            "bundle-version",
                            VersionRange.parseVersionRange(
                                    (String) parameters.get("bundle-version")));
                } else {
                    parameters.put("bundle-version", DynamicDescription.DEFAULT_VERSION_RANGE);
                }

                result.add(description);
            }
        }

        return result;
    }

    /**
     * Parses the Export-Package header.
     *
     * @param headers the main attributes of the bundle manifest
     * @param bundleSymbolicName the symbolic name of the bundle
     * @param bundleVersion the version of the bundle
     * @return the export descriptions, or an empty list if the header is absent
     * @throws BundleException if the header value is not valid
     */
    protected static List<ExportDescription> obtainBundleExportList(
            Attributes headers, String bundleSymbolicName, Version bundleVersion)
            throws BundleException {
        List<ExportDescription> result = Collections.emptyList();

        if (headers.containsKey(Constants.EXPORT_PACKAGE)) {
            result =
                    AttributeUtils.parseBundleExportList(
                            headers.getValue(Constants.EXPORT_PACKAGE),
                            bundleSymbolicName,
                            bundleVersion);
        }

        return result;
    }

    private static FragmentDescription obtainBundleFragementHost(Attributes headers)
            throws BundleException {
        FragmentDescription fragmentDescription = null;

        if (headers.containsKey(Constants.FRAGMENT_HOST)) {
            Map<String, Object> parameters = new HashMap<>();
            String description = headers.getValue(Constants.FRAGMENT_HOST);
            int index = description.indexOf(';');

            if (index != -1) {
                fragmentDescription =
                        new FragmentDescription(
                                Util.checkSymbolName(description.substring(0, index)), parameters);

                Util.parseParameters(
                        description.substring(index + 1), fragmentDescription, parameters, true);
            } else {
                fragmentDescription =
                        new FragmentDescription(Util.checkSymbolName(description), parameters);
            }

            if (parameters.containsKey("bundle-version")) {
                try {
                    fragmentDescription.setVersionRange(
                            VersionRange.parseVersionRange(
                                    (String) parameters.get("bundle-version")));
                } catch (IllegalArgumentException e) {
                    throw new BundleException("Illegal value for extension parameter", e);
                }
            } else {
                fragmentDescription.setVersionRange(FragmentDescription.DEFAULT_VERSION_RANGE);
            }

            if (parameters.containsKey("extension")) {
                try {
                    fragmentDescription.setExtension(
                            Extension.valueOf((String) parameters.get("extension")));
                } catch (IllegalArgumentException e) {
                    throw new BundleException("Illegal value for extension parameter", e);
                }
            }
        }

        return fragmentDescription;
    }

    /**
     * Parses the clauses of the Import-Package header. The method converts the {@code version} and
     * {@code specification-version} parameters to a {@link VersionRange}. If a clause has no {@code
     * version} parameter, the method uses the {@code specification-version} parameter. If the
     * clause has neither, the method sets {@link ImportDescription#DEFAULT_VERSION_RANGE}. The
     * method sets the same default if a clause has no {@code bundle-version} parameter.
     *
     * @param headers the main attributes of the bundle manifest
     * @return the import descriptions, or an empty list if the header is absent
     * @throws BundleException if the parameters of a clause have invalid syntax, if {@code version}
     *     and {@code specification-version} do not match, or if the header imports a package more
     *     than one time
     */
    protected static List<ImportDescription> obtainBundleImportList(Attributes headers)
            throws BundleException {
        List<ImportDescription> result = Collections.emptyList();

        if (headers.containsKey(Constants.IMPORT_PACKAGE)) {
            Set<String> importedPaths = new HashSet<>();
            String[] importDescriptions =
                    Util.split(headers.getValue(Constants.IMPORT_PACKAGE), ",");
            result = new ArrayList<>(importDescriptions.length);

            for (String importDescription : importDescriptions) {
                Set<String> paths = new HashSet<>(1);
                Map<String, Object> parameters = new HashMap<>();

                ImportDescription description = new ImportDescription(paths, parameters);

                Util.parseParameters(importDescription, description, parameters, true, paths);

                if (parameters.containsKey("specification-version")) {
                    parameters.put(
                            "specification-version",
                            VersionRange.parseVersionRange(
                                    (String) parameters.get("specification-version")));
                }

                if (!parameters.containsKey("version")) {
                    if (parameters.containsKey("specification-version")) {
                        parameters.put("version", parameters.get("specification-version"));
                    } else {
                        parameters.put("version", ImportDescription.DEFAULT_VERSION_RANGE);
                    }
                } else {
                    parameters.put(
                            "version",
                            VersionRange.parseVersionRange((String) parameters.get("version")));
                }

                if (parameters.containsKey("specification-version")
                        && !parameters
                                .get("specification-version")
                                .equals(parameters.get("version"))) {
                    throw new BundleException("version and specification-version do not match");
                }

                if (parameters.containsKey("bundle-version")) {
                    parameters.put(
                            "bundle-version",
                            VersionRange.parseVersionRange(
                                    (String) parameters.get("bundle-version")));
                } else {
                    parameters.put("bundle-version", ImportDescription.DEFAULT_VERSION_RANGE);
                }

                for (String path : paths) {
                    if (importedPaths.contains(path)) {
                        throw new BundleException("Duplicate import: " + path);
                    } else {
                        importedPaths.add(path);
                    }
                }

                result.add(description);
            }
        }

        return result;
    }

    /**
     * Parses the clauses of the Require-Bundle header. If a clause has no visibility, the method
     * sets {@link Visibility#PRIVATE}. If a clause has no resolution, the method sets {@link
     * Resolution#MANDATORY}. If a clause has no {@code bundle-version} parameter, the method sets
     * {@link RequireDescription#DEFAULT_VERSION_RANGE}.
     *
     * @param headers the main attributes of the bundle manifest
     * @return the require descriptions, or an empty list if the header is absent
     * @throws BundleException if the parameters of a clause have invalid syntax
     */
    protected static List<RequireDescription> obtainBundleRequireBundle(Attributes headers)
            throws BundleException {
        List<RequireDescription> result = new ArrayList<>();

        if (headers.containsKey(Constants.REQUIRE_BUNDLE)) {
            String[] descriptions = Util.split(headers.getValue(Constants.REQUIRE_BUNDLE), ",");
            for (String description : descriptions) {
                Map<String, Object> parameters = new HashMap<>();
                RequireDescription requireDescription;
                int index = description.indexOf(';');

                if (index != -1) {
                    requireDescription =
                            new RequireDescription(
                                    Util.checkSymbolName(description.substring(0, index)),
                                    parameters);

                    Util.parseParameters(
                            description.substring(index + 1), requireDescription, parameters, true);
                } else {
                    requireDescription =
                            new RequireDescription(Util.checkSymbolName(description), parameters);
                }

                if (requireDescription.getVisibility() == null) {
                    Util.callSetter(requireDescription, "visibility", Visibility.PRIVATE);
                }

                if (requireDescription.getResolution() == null) {
                    Util.callSetter(requireDescription, "resolution", Resolution.MANDATORY);
                }

                if (parameters.containsKey("bundle-version")) {
                    parameters.put(
                            "bundle-version",
                            VersionRange.parseVersionRange(
                                    (String) parameters.get("bundle-version")));
                } else {
                    parameters.put("bundle-version", RequireDescription.DEFAULT_VERSION_RANGE);
                }

                result.add(requireDescription);
            }
        }

        return result;
    }

    private static LazyActivationDescription obtainLazyActivationDescription(Attributes headers)
            throws BundleException {
        LazyActivationDescription lazyActivationDescription = new LazyActivationDescription(false);

        if (headers.containsKey(Constants.BUNDLE_ACTIVATIONPOLICY)) {
            String description = headers.getValue(Constants.BUNDLE_ACTIVATIONPOLICY);
            int index = description.indexOf(';');

            if (index != -1) {
                if ("lazy".equals(description.substring(0, index - 1))) {
                    lazyActivationDescription = new LazyActivationDescription(true);
                }

                Util.parseLazyActivationDescription(
                        description.substring(index + 1), lazyActivationDescription);
            } else if ("lazy".equals(description)) {
                lazyActivationDescription = new LazyActivationDescription(true);
            } else {
                throw new BundleException("Only lazy activation policy is allowed");
            }
        }

        return lazyActivationDescription;
    }

    /**
     * Parses a filter value expression. The method reads the expression up to the first {@code )}.
     * A backslash escapes the next character. An unescaped {@code *} separates the value into
     * substrings.
     *
     * @param expression the value expression
     * @return the value as a {@code String} if it has no unescaped {@code *}. Otherwise, an array
     *     of the substrings between the {@code *} characters. For the expression {@code "*"}, an
     *     array with one empty string. For a value that is only {@code *} followed by {@code )},
     *     {@code null}.
     * @throws InvalidSyntaxException if a backslash is the last character of the expression
     */
    protected static Object parseValue(String expression) throws InvalidSyntaxException {
        List<String> values = new ArrayList<>();
        int pointer = 0;

        if ("*".equals(expression)) {
            return new String[] {""};
        }
        expression += ")"; // TODO: this is stupid

        StringBuilder builder = new StringBuilder();
        try {
            char c;

            while (isValidValueChar(c = expression.charAt(pointer))) {
                switch (c) {
                    case '\\':
                        {
                            pointer++;
                            builder.append(expression.charAt(pointer++));
                            break;
                        }
                    case '*':
                        {
                            pointer++;
                            values.add(builder.toString());
                            builder = new StringBuilder();
                            break;
                        }
                    default:
                        {
                            pointer++;
                            builder.append(c);
                        }
                }
            }
        } catch (StringIndexOutOfBoundsException e) {
            throw new InvalidSyntaxException("Invalid escaping of value", expression);
        }

        values.add(builder.toString());

        if (values.size() == 1) {
            return values.get(0);
        } else if (values.size() == 2
                && values.get(0).length() == 0
                && values.get(1).length() == 0) {
            return null;
        } else {
            return values.toArray(new String[values.size()]);
        }
    }

    /**
     * Tells if a character can be part of a filter value.
     *
     * @param c the character
     * @return {@code true} if the character is not {@code )}
     */
    protected static boolean isValidValueChar(char c) {
        return c != ')';
    }
}
