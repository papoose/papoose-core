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
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.regex.Pattern;

/**
 * A base {@link ArchiveStore} that parses the bundle manifest headers. The constructor parses the
 * headers, and the getters return the parsed values.
 */
public abstract class AbstractArchiveStore implements ArchiveStore {
    /** A path without quotes. A path can end with one {@code /}. */
    private static final Pattern PATH =
            Pattern.compile("/|/?[^/\"\\r\\n\\x00]+(?:/[^/\"\\r\\n\\x00]+)*+/?");

    /**
     * The value of a parameter: an extended token or a quoted string. Inside the quotes, a
     * backslash escapes the next character.
     */
    private static final Pattern ARGUMENT =
            Pattern.compile(
                    "[A-Za-z0-9_\\-.]+"
                            + "|\"[^\"\\\\\\r\\n\\x00]*+"
                            + "(?:\\\\[^\\r\\n\\x00][^\"\\\\\\r\\n\\x00]*+)*+\"");

    private static final Set<String> NATIVE_CODE_PARAMETERS =
            new HashSet<>(
                    Arrays.asList(
                            "osname", "processor", "osversion", "language", "selection-filter"));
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
     * <p>A manifest without a Bundle-ManifestVersion header is a legacy manifest. For a legacy
     * manifest, the Bundle-SymbolicName header is optional, a Bundle-Version that is not valid
     * gives version 0.0.0, and a Bundle-UpdateLocation that is not a valid URL gives no update
     * location. The archive store ignores the Fragment-Host, Require-Bundle and
     * Bundle-ActivationPolicy headers of a legacy manifest. Each export of a legacy manifest gets a
     * {@code uses} directive with all package names of the Import-Package and Export-Package
     * headers. Each exported package that the Import-Package header does not import gets an import
     * with the version of the export as the lowest version.
     *
     * @param framework the framework that {@link #getFramework()} returns
     * @param bundleId the id of the bundle
     * @param generation the generation number of the bundle
     * @param attributes the main attributes of the bundle manifest
     * @throws BundleException if Bundle-ManifestVersion is present and is not 2, if a manifest with
     *     a Bundle-ManifestVersion header has no Bundle-SymbolicName header, if the
     *     Bundle-SymbolicName header is not valid, if the Bundle-SymbolicName header or a clause of
     *     the Import-Package, Export-Package or DynamicImport-Package header of a legacy manifest
     *     has a directive, if the Import-Package or Export-Package header has a package that starts
     *     with {@code java.}, or if a header has a value that the parse methods reject
     */
    protected AbstractArchiveStore(
            Papoose framework, long bundleId, int generation, Attributes attributes)
            throws BundleException {
        this.framework = framework;
        this.bundleId = bundleId;
        this.generation = generation;

        this.attributes = new AttributesWrapper(attributes);

        String manifestVersion = this.attributes.getValue(Constants.BUNDLE_MANIFESTVERSION);
        boolean legacy = manifestVersion == null;
        if (!legacy && obtainBundleManifestVersion(manifestVersion) != 2) {
            throw new BundleException("Bundle-ManifestVersion must be 2");
        }

        String symbolicNameHeader = this.attributes.getValue(Constants.BUNDLE_SYMBOLICNAME);
        if (symbolicNameHeader == null) {
            if (!legacy) {
                throw new BundleException("Manifest missing " + Constants.BUNDLE_SYMBOLICNAME);
            }
            this.bundleSymbolicName = null;
            this.singleton = false;
            this.fragmentAttachmentDirective = FragmentAttachmentDirective.ALWAYS;
        } else {
            SymbolicNameClause clause = SymbolicNameClause.parse(symbolicNameHeader);
            if (legacy && clause.directive) {
                throw legacyDirectiveException(Constants.BUNDLE_SYMBOLICNAME);
            }
            this.bundleSymbolicName = clause.name;
            this.singleton = clause.singleton;
            this.fragmentAttachmentDirective = clause.fragmentAttachmentDirective;
        }

        this.bundleActivatorClass = this.attributes.getValue(Constants.BUNDLE_ACTIVATOR);
        this.bundleClassPath = obtainBundleClasspath(this.attributes);
        this.bundleLocalization = this.attributes.getValue(Constants.BUNDLE_LOCALIZATION);
        this.bundleNativeCodeList = obtainBundleNativeCodeList(this.attributes);
        this.bundleRequiredExecutionEnvironment = obtainBundleExecutionEnvironment(this.attributes);
        this.bundleDynamicImportList = obtainBundleDynamicImportList(this.attributes);

        if (legacy) {
            this.bundleFragmentHost = null;
            this.bundleRequireBundle = Collections.emptyList();
            this.lazyActivationDescription = new LazyActivationDescription(false);

            confirmNoLegacyDynamicImportDirective(this.attributes);

            this.bundleUpdateLocation = obtainLegacyBundleUpdateLocation(this.attributes);
            this.bundleVersion = obtainLegacyBundleVersion(this.attributes);

            Set<String> packageNames = collectLegacyPackageNames(this.attributes);
            this.bundleExportList =
                    obtainLegacyBundleExportList(
                            this.attributes, bundleSymbolicName, bundleVersion, packageNames);
            List<ImportDescription> importList = obtainBundleImportList(this.attributes);
            this.bundleImportList = addLegacyExportImports(importList, bundleExportList);
        } else {
            this.bundleFragmentHost = obtainBundleFragementHost(this.attributes);
            this.bundleRequireBundle = obtainBundleRequireBundle(this.attributes);
            this.lazyActivationDescription = obtainLazyActivationDescription(this.attributes);
            this.bundleUpdateLocation = obtainBundleUpdateLocation(this.attributes);
            this.bundleVersion =
                    Version.parseVersion(this.attributes.getValue(Constants.BUNDLE_VERSION));
            this.bundleExportList =
                    obtainBundleExportList(this.attributes, bundleSymbolicName, bundleVersion);
            this.bundleImportList = obtainBundleImportList(this.attributes);
        }

        confirmNoJavaPackage(bundleImportList, bundleExportList);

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
     * Returns the targets of the entries of the Bundle-ClassPath header, in header order. If the
     * header is absent, the method returns a list with the single target {@code "."}.
     *
     * <p>The entries are separated by {@code ,} and the parts of an entry by {@code ;}, outside
     * quotes. The first part of an entry is a target. A later part is a parameter if it has {@code
     * =} or {@code :=} outside quotes, and the text before it is an extended token. The method
     * ignores the parameters. Each other part is a target. The method removes the white space
     * around each part, and then the quotes around a target. White space inside the quotes is part
     * of the target. The target {@code /} becomes {@code .}, and the method removes a leading
     * {@code /} from each other target.
     *
     * @param headers the main attributes of the bundle manifest
     * @return the class path targets
     * @throws BundleException if the header has a quote that is not closed, an empty entry, an
     *     empty part, a target after a parameter, a target that does not conform to the path syntax
     *     of section 1.3.2 of the core specification, a parameter value that is neither an extended
     *     token nor a quoted string, or an attribute or a directive that occurs more than once in
     *     an entry. A target can end with one {@code /}, which that syntax does not permit.
     */
    protected static List<String> obtainBundleClasspath(Attributes headers) throws BundleException {
        List<String> result = new ArrayList<>();

        if (!headers.containsKey(Constants.BUNDLE_CLASSPATH)) {
            result.add(".");
            return result;
        }

        String header = headers.getValue(Constants.BUNDLE_CLASSPATH);
        if (hasUnclosedQuote(header)) {
            throw new BundleException("Bundle-ClassPath has a quote that is not closed");
        }

        for (String entry : Util.split(header, ",")) {
            boolean hasTarget = false;
            Set<String> directiveNames = new HashSet<>();
            Set<String> attributeNames = new HashSet<>();

            for (String element : Util.split(entry, ";")) {
                String part = element.trim();
                if (part.isEmpty()) {
                    throw new BundleException("Bundle-ClassPath has an empty part: " + header);
                }

                int equals = indexOfUnquotedEquals(part);
                String name = equals < 0 ? "" : part.substring(0, equals).trim();
                boolean directive = name.endsWith(":");
                if (directive) {
                    name = name.substring(0, name.length() - 1).trim();
                }

                if (hasTarget && SymbolicNameClause.EXTENDED.matcher(name).matches()) {
                    String argument = part.substring(equals + 1).trim();
                    if (!ARGUMENT.matcher(argument).matches()) {
                        throw new BundleException(
                                "Bundle-ClassPath parameter value is not valid: " + part);
                    }

                    Set<String> names = directive ? directiveNames : attributeNames;
                    if (!names.add(name)) {
                        throw new BundleException("Bundle-ClassPath duplicate parameter: " + part);
                    }
                    continue;
                }

                if (!directiveNames.isEmpty() || !attributeNames.isEmpty()) {
                    throw new BundleException("Bundle-ClassPath target after a parameter: " + part);
                }

                String target = unquote(part);
                if (!PATH.matcher(target).matches()) {
                    throw new BundleException("Bundle-ClassPath target is not valid: " + part);
                }

                if ("/".equals(target)) {
                    target = ".";
                } else if (target.startsWith("/")) {
                    target = target.substring(1);
                }

                result.add(target);
                hasTarget = true;
            }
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
     * Parses the clauses of the Bundle-NativeCode header. Each description gets its clause position
     * as its ordinal, and keeps its paths in header order. The optional clause {@code *} must be
     * the last clause and gives {@link NativeCodeDescription#WILDCARD}.
     *
     * <p>A part of a clause with {@code =} outside quotes is a parameter. Each other part is a
     * path. A parameter value can be quoted. A value that is not quoted continues up to the next
     * {@code ;}. The method keeps the values of the architected parameters {@code osname}, {@code
     * processor}, {@code osversion}, {@code language} and {@code selection-filter} as lists, in
     * header order, and ignores other parameters. It converts each {@code osversion} value to a
     * {@link VersionRange}. It does not parse the {@code selection-filter} values.
     *
     * @param headers the main attributes of the bundle manifest
     * @return the native code descriptions, or an empty list if the header is absent
     * @throws BundleException if the header does not conform to the syntax of the header, or if an
     *     {@code osversion} value is not a valid version range
     */
    protected static List<NativeCodeDescription> obtainBundleNativeCodeList(Attributes headers)
            throws BundleException {
        if (!headers.containsKey(Constants.BUNDLE_NATIVECODE)) {
            return Collections.emptyList();
        }

        String header = headers.getValue(Constants.BUNDLE_NATIVECODE);
        String[] clauses = Util.split(header, ",");
        List<NativeCodeDescription> result = new ArrayList<>(clauses.length);

        for (int ordinal = 0; ordinal < clauses.length; ordinal++) {
            String clause = clauses[ordinal].trim();

            if ("*".equals(clause)) {
                if (ordinal != clauses.length - 1) {
                    throw new BundleException("The optional native code clause is not last");
                }
                result.add(NativeCodeDescription.WILDCARD);
            } else {
                NativeCodeDescription description = parseNativeCodeClause(clause, ordinal);
                result.add(description);
            }
        }

        return result;
    }

    private static NativeCodeDescription parseNativeCodeClause(String clause, int ordinal)
            throws BundleException {
        if (clause.isEmpty()) {
            throw new BundleException("Empty native code clause");
        }
        if (clause.chars().filter(c -> c == '"').count() % 2 != 0) {
            throw new BundleException("Native code clause has a quote that is not closed");
        }

        Set<String> paths = new LinkedHashSet<>();
        Map<String, List<Object>> values = new HashMap<>();
        boolean hasParameter = false;

        for (String element : Util.split(clause, ";")) {
            String part = element.trim();
            int equals = indexOfUnquotedEquals(part);

            if (equals < 0) {
                if (hasParameter) {
                    throw new BundleException("Native code path after a parameter: " + part);
                }
                String path = unquote(part);
                if (path.isEmpty()) {
                    throw new BundleException("Empty native code path");
                }
                paths.add(path);
            } else {
                String name = part.substring(0, equals).trim();
                String rawValue = part.substring(equals + 1).trim();
                String value = unquote(rawValue);
                if (name.isEmpty() || value.isEmpty()) {
                    throw new BundleException("Native code parameter without name or value");
                }
                hasParameter = true;

                if (NATIVE_CODE_PARAMETERS.contains(name)) {
                    Object converted = convertNativeCodeValue(name, value);
                    values.computeIfAbsent(name, k -> new ArrayList<>()).add(converted);
                }
            }
        }

        if (paths.isEmpty()) {
            throw new BundleException("Native code clause without a path");
        }
        if (!hasParameter) {
            throw new BundleException("Native code clause without a parameter");
        }

        Map<String, Object> parameters = new HashMap<>();
        for (Map.Entry<String, List<Object>> entry : values.entrySet()) {
            List<Object> list = Collections.unmodifiableList(entry.getValue());
            parameters.put(entry.getKey(), list);
        }

        return new NativeCodeDescription(paths, parameters, ordinal);
    }

    private static Object convertNativeCodeValue(String name, String value) throws BundleException {
        if (!"osversion".equals(name)) {
            return value;
        }

        try {
            return VersionRange.parseVersionRange(value);
        } catch (IllegalArgumentException iae) {
            throw new BundleException("Invalid native code osversion: " + value, iae);
        }
    }

    /**
     * Returns the index of the first {@code =} outside quotes. Inside quotes, a backslash escapes
     * the next character.
     *
     * @param part the text to search
     * @return the index, or {@code -1} if the text has no {@code =} outside quotes
     */
    private static int indexOfUnquotedEquals(String part) {
        boolean quoted = false;

        for (int i = 0; i < part.length(); i++) {
            char c = part.charAt(i);
            if (quoted && c == '\\') {
                i++;
            } else if (c == '"') {
                quoted = !quoted;
            } else if (c == '=' && !quoted) {
                return i;
            }
        }

        return -1;
    }

    /**
     * Returns whether a text has a quote that is not closed. Inside quotes, a backslash escapes the
     * next character.
     *
     * @param value the text to examine
     * @return {@code true} if the text ends inside quotes
     */
    private static boolean hasUnclosedQuote(String value) {
        boolean quoted = false;

        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (quoted && c == '\\') {
                i++;
            } else if (c == '"') {
                quoted = !quoted;
            }
        }

        return quoted;
    }

    private static String unquote(String value) {
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            return value.substring(1, value.length() - 1);
        }
        return value;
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

    private static URL obtainLegacyBundleUpdateLocation(Attributes headers) {
        try {
            return obtainBundleUpdateLocation(headers);
        } catch (BundleException e) {
            // A legacy manifest with a malformed update location has no update location.
            return null;
        }
    }

    private static Version obtainLegacyBundleVersion(Attributes headers) {
        try {
            return Version.parseVersion(headers.getValue(Constants.BUNDLE_VERSION));
        } catch (IllegalArgumentException e) {
            // A legacy manifest with a malformed bundle version has version 0.0.0.
            return Version.emptyVersion;
        }
    }

    /**
     * Returns the package names of the Import-Package and Export-Package headers of a legacy
     * manifest.
     *
     * @param headers the main attributes of the bundle manifest
     * @return the package names, imports first, in header order
     * @throws BundleException if a clause of the two headers has a directive or is not valid
     */
    private static Set<String> collectLegacyPackageNames(Attributes headers)
            throws BundleException {
        Set<String> result = new LinkedHashSet<>();

        for (String header : new String[] {Constants.IMPORT_PACKAGE, Constants.EXPORT_PACKAGE}) {
            String value = headers.getValue(header);
            if (value == null) {
                continue;
            }

            for (String clause : Util.split(value, ",")) {
                Set<String> paths = new LinkedHashSet<>();
                Set<String> directiveNames = new HashSet<>();
                Map<String, Object> parameters = new HashMap<>();
                Object pojo =
                        Constants.IMPORT_PACKAGE.equals(header)
                                ? new ImportDescription(paths, parameters)
                                : new ExportDescription(paths, parameters);

                Util.parseParameters(clause, pojo, parameters, false, paths, directiveNames);

                if (!directiveNames.isEmpty()) {
                    throw legacyDirectiveException(header);
                }
                result.addAll(paths);
            }
        }

        return result;
    }

    /**
     * Confirms that no clause of the DynamicImport-Package header of a legacy manifest has a
     * directive.
     *
     * @param headers the main attributes of the bundle manifest
     * @throws BundleException if a clause has a directive or is not valid
     */
    private static void confirmNoLegacyDynamicImportDirective(Attributes headers)
            throws BundleException {
        String value = headers.getValue(Constants.DYNAMICIMPORT_PACKAGE);
        if (value == null) {
            return;
        }

        for (String clause : Util.split(value, ",")) {
            Set<String> paths = new HashSet<>();
            Set<String> directiveNames = new HashSet<>();
            Map<String, Object> parameters = new HashMap<>();
            DynamicDescription description =
                    new DynamicDescription(paths, parameters, new HashSet<>());

            Util.parseParameters(clause, description, parameters, true, paths, directiveNames);

            if (!directiveNames.isEmpty()) {
                throw legacyDirectiveException(Constants.DYNAMICIMPORT_PACKAGE);
            }
        }
    }

    /**
     * Confirms that no import and no export names a {@code java.*} package.
     *
     * @param imports the imports of the bundle
     * @param exports the exports of the bundle
     * @throws BundleException if an import or an export names a package that starts with {@code
     *     java.}
     */
    private static void confirmNoJavaPackage(
            List<ImportDescription> imports, List<ExportDescription> exports)
            throws BundleException {
        for (ImportDescription description : imports) {
            confirmNoJavaPackage(description.getPackageNames(), Constants.IMPORT_PACKAGE);
        }
        for (ExportDescription description : exports) {
            confirmNoJavaPackage(description.getPackageNames(), Constants.EXPORT_PACKAGE);
        }
    }

    private static void confirmNoJavaPackage(Set<String> packageNames, String header)
            throws BundleException {
        for (String packageName : packageNames) {
            if (packageName.startsWith("java.")) {
                throw new BundleException(header + " has the java package " + packageName);
            }
        }
    }

    private static BundleException legacyDirectiveException(String header) {
        return new BundleException(
                "A manifest without "
                        + Constants.BUNDLE_MANIFESTVERSION
                        + " has a directive in "
                        + header);
    }

    /**
     * Parses the Export-Package header of a legacy manifest. Each clause gets a {@code uses}
     * directive with the given package names.
     *
     * @param headers the main attributes of the bundle manifest
     * @param bundleSymbolicName the symbolic name of the bundle, or {@code null}
     * @param bundleVersion the version of the bundle
     * @param packageNames the package names of the {@code uses} directive
     * @return the export descriptions, or an empty list if the header is absent
     * @throws BundleException if the header value is not valid
     */
    private static List<ExportDescription> obtainLegacyBundleExportList(
            Attributes headers,
            String bundleSymbolicName,
            Version bundleVersion,
            Set<String> packageNames)
            throws BundleException {
        String value = headers.getValue(Constants.EXPORT_PACKAGE);
        if (value == null) {
            return Collections.emptyList();
        }

        String uses =
                ";" + Constants.USES_DIRECTIVE + ":=\"" + String.join(",", packageNames) + "\"";
        StringBuilder builder = new StringBuilder();
        for (String clause : Util.split(value, ",")) {
            if (builder.length() > 0) {
                builder.append(',');
            }
            builder.append(clause).append(uses);
        }

        return AttributeUtils.parseBundleExportList(
                builder.toString(), bundleSymbolicName, bundleVersion);
    }

    /**
     * Returns the imports of a legacy manifest with an added import for each exported package that
     * the imports do not contain. The {@code version} attribute of an added import is the range
     * from the version of the export to infinity.
     *
     * @param imports the imports of the Import-Package header
     * @param exports the exports of the Export-Package header
     * @return the imports and the added imports
     */
    private static List<ImportDescription> addLegacyExportImports(
            List<ImportDescription> imports, List<ExportDescription> exports) {
        List<ImportDescription> result = new ArrayList<>(imports);
        Set<String> importedPackages = new HashSet<>();
        for (ImportDescription description : imports) {
            importedPackages.addAll(description.getPackageNames());
        }

        for (ExportDescription description : exports) {
            Version version =
                    (Version) description.getParameters().get(Constants.VERSION_ATTRIBUTE);

            for (String packageName : description.getPackageNames()) {
                if (!importedPackages.add(packageName)) {
                    continue;
                }

                Map<String, Object> parameters = new HashMap<>();
                parameters.put(
                        Constants.VERSION_ATTRIBUTE, new VersionRange(version, null, true, false));
                parameters.put(
                        Constants.BUNDLE_VERSION_ATTRIBUTE,
                        ImportDescription.DEFAULT_VERSION_RANGE);
                Set<String> paths = new HashSet<>();
                paths.add(packageName);

                result.add(
                        new ImportDescription(
                                paths,
                                parameters,
                                Collections.singleton(Constants.VERSION_ATTRIBUTE)));
            }
        }

        return result;
    }

    /**
     * Parses the clauses of the DynamicImport-Package header. The method converts the {@code
     * version} and {@code specification-version} parameters to a {@link VersionRange}. If a clause
     * has no {@code version} parameter, the method uses the {@code specification-version}
     * parameter. If the clause has neither, the method sets {@link
     * DynamicDescription#DEFAULT_VERSION_RANGE}. The method sets the same default if a clause has
     * no {@code bundle-version} parameter. A {@code specification-version} parameter also declares
     * the {@code version} attribute.
     *
     * @param headers the main attributes of the bundle manifest
     * @return the dynamic import descriptions, or an empty list if the header is absent
     * @throws BundleException if the parameters of a clause have invalid syntax, or if {@code
     *     version} and {@code specification-version} do not match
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
                Set<String> declaredAttributes = new HashSet<>();
                DynamicDescription description =
                        new DynamicDescription(paths, parameters, declaredAttributes);

                Util.parseParameters(dynamicDescription, description, parameters, true, paths);
                declaredAttributes.addAll(parameters.keySet());

                if (parameters.containsKey("specification-version")) {
                    declaredAttributes.add(Constants.VERSION_ATTRIBUTE);
                    String value = (String) parameters.get("specification-version");
                    VersionRange specificationVersion = VersionRange.parseVersionRange(value);
                    parameters.put("specification-version", specificationVersion);
                }

                if (parameters.containsKey("version")) {
                    parameters.put(
                            "version",
                            VersionRange.parseVersionRange((String) parameters.get("version")));
                } else if (parameters.containsKey("specification-version")) {
                    parameters.put("version", parameters.get("specification-version"));
                } else {
                    parameters.put("version", DynamicDescription.DEFAULT_VERSION_RANGE);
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

    /**
     * Returns the symbolic name at the start of a clause of a header. The method ignores the
     * whitespace around the name.
     *
     * @param text the text of the clause before the first {@code ;}
     * @param header the name of the header, for the exception message
     * @return the symbolic name
     * @throws BundleException if the text is not exactly one symbolic name
     */
    private static String obtainClauseSymbolicName(String text, String header)
            throws BundleException {
        String symbolicName = text.trim();
        if (!SymbolicNameClause.SYMBOLIC_NAME.matcher(symbolicName).matches()) {
            throw new BundleException("Invalid symbolic name in " + header + " header: " + text);
        }

        return symbolicName;
    }

    private static FragmentDescription obtainBundleFragementHost(Attributes headers)
            throws BundleException {
        FragmentDescription fragmentDescription = null;

        if (headers.containsKey(Constants.FRAGMENT_HOST)) {
            Map<String, Object> parameters = new HashMap<>();
            String description = headers.getValue(Constants.FRAGMENT_HOST);
            int index = description.indexOf(';');

            if (index != -1) {
                String hostText = description.substring(0, index);
                String symbolicName = obtainClauseSymbolicName(hostText, Constants.FRAGMENT_HOST);
                fragmentDescription = new FragmentDescription(symbolicName, parameters);

                Util.parseParameters(
                        description.substring(index + 1), fragmentDescription, parameters, true);
            } else {
                String symbolicName =
                        obtainClauseSymbolicName(description, Constants.FRAGMENT_HOST);
                fragmentDescription = new FragmentDescription(symbolicName, parameters);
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
     * method sets the same default if a clause has no {@code bundle-version} parameter. A {@code
     * specification-version} parameter also declares the {@code version} attribute.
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
                Set<String> declaredAttributes = new HashSet<>();

                ImportDescription description =
                        new ImportDescription(paths, parameters, declaredAttributes);

                Util.parseParameters(importDescription, description, parameters, true, paths);
                declaredAttributes.addAll(parameters.keySet());

                if (parameters.containsKey("specification-version")) {
                    declaredAttributes.add(Constants.VERSION_ATTRIBUTE);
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
     * @throws BundleException if the parameters of a clause have invalid syntax, if a clause has a
     *     parameter that is neither a directive nor an attribute, if a symbolic name does not
     *     conform to the syntax {@code token ('.' token)*}, or if the header names a symbolic name
     *     more than one time
     */
    protected static List<RequireDescription> obtainBundleRequireBundle(Attributes headers)
            throws BundleException {
        List<RequireDescription> result = new ArrayList<>();

        if (headers.containsKey(Constants.REQUIRE_BUNDLE)) {
            Set<String> symbolicNames = new HashSet<>();
            String[] descriptions = Util.split(headers.getValue(Constants.REQUIRE_BUNDLE), ",");
            for (String description : descriptions) {
                Map<String, Object> parameters = new HashMap<>();
                int index = description.indexOf(';');
                String nameText = index == -1 ? description : description.substring(0, index);
                String symbolName = obtainClauseSymbolicName(nameText, Constants.REQUIRE_BUNDLE);
                RequireDescription requireDescription =
                        new RequireDescription(symbolName, parameters);

                if (!symbolicNames.add(symbolName)) {
                    throw new BundleException(
                            "Duplicate symbolic name in Require-Bundle header: " + symbolName);
                }

                if (index != -1) {
                    Set<String> paths = new HashSet<>();
                    String clause = description.substring(index + 1);
                    Util.parseParameters(clause, requireDescription, parameters, true, paths);
                    if (!paths.isEmpty()) {
                        throw new BundleException(
                                "Invalid parameter in Require-Bundle header: " + description);
                    }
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
        if (!headers.containsKey(Constants.BUNDLE_ACTIVATIONPOLICY)) {
            return new LazyActivationDescription(false);
        }

        String description = headers.getValue(Constants.BUNDLE_ACTIVATIONPOLICY);
        int index = description.indexOf(';');
        String policy = index == -1 ? description : description.substring(0, index);

        if (!"lazy".equals(policy.trim())) {
            throw new BundleException("Only lazy activation policy is allowed");
        }

        LazyActivationDescription lazyActivationDescription = new LazyActivationDescription(true);

        if (index != -1) {
            String directives = description.substring(index + 1);
            Util.parseLazyActivationDescription(directives, lazyActivationDescription);
        }

        return lazyActivationDescription;
    }

    /** The parsed value of the Bundle-SymbolicName header. */
    private static final class SymbolicNameClause {
        private static final Pattern SYMBOLIC_NAME =
                Pattern.compile("[A-Za-z0-9_\\-]+(\\.[A-Za-z0-9_\\-]+)*");
        private static final Pattern EXTENDED = Pattern.compile("[A-Za-z0-9_\\-.]+");

        private final String name;
        private final boolean singleton;
        private final FragmentAttachmentDirective fragmentAttachmentDirective;
        private final boolean directive;

        private SymbolicNameClause(
                String name,
                boolean singleton,
                FragmentAttachmentDirective fragmentAttachmentDirective,
                boolean directive) {
            this.name = name;
            this.singleton = singleton;
            this.fragmentAttachmentDirective = fragmentAttachmentDirective;
            this.directive = directive;
        }

        /**
         * Parses the value of the Bundle-SymbolicName header. The method reads the {@code
         * singleton} and {@code fragment-attachment} directives and ignores other directives and
         * the attributes.
         *
         * @param header the header value
         * @return the parsed header
         * @throws BundleException if the symbolic name does not conform to the syntax {@code token
         *     ('.' token)*}, if a parameter has no name or no value, if a parameter name is not an
         *     extended token, if a parameter value is neither an extended token nor a quoted
         *     string, if a directive or an attribute occurs more than once, or if the {@code
         *     fragment-attachment} value is not valid
         */
        static SymbolicNameClause parse(String header) throws BundleException {
            String[] parts = Util.split(header, ";");
            String name = parts[0].trim();
            if (!SYMBOLIC_NAME.matcher(name).matches()) {
                throw new BundleException(
                        "Invalid " + Constants.BUNDLE_SYMBOLICNAME + ": " + header);
            }

            boolean singleton = false;
            FragmentAttachmentDirective fragmentAttachmentDirective =
                    FragmentAttachmentDirective.ALWAYS;
            Set<String> directiveNames = new HashSet<>();
            Set<String> attributeNames = new HashSet<>();

            for (int i = 1; i < parts.length; i++) {
                String part = parts[i];
                int index = part.indexOf('=');
                if (index < 1) {
                    throw new BundleException("Invalid parameter in " + header);
                }

                boolean directive = part.charAt(index - 1) == ':';
                String key = part.substring(0, directive ? index - 1 : index).trim();
                String argument = part.substring(index + 1).trim();
                if (!EXTENDED.matcher(key).matches()
                        || !(isQuoted(argument) || EXTENDED.matcher(argument).matches())) {
                    throw new BundleException("Invalid parameter in " + header);
                }

                String value = unquote(argument);
                if (value.isEmpty()) {
                    throw new BundleException("Invalid parameter in " + header);
                }

                Set<String> names = directive ? directiveNames : attributeNames;
                if (!names.add(key)) {
                    throw new BundleException("Duplicate parameter " + key + " in " + header);
                }

                if (directive && Constants.SINGLETON_DIRECTIVE.equals(key)) {
                    if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
                        throw new BundleException("Invalid singleton value in " + header);
                    }
                    singleton = Boolean.parseBoolean(value);
                } else if (directive && Constants.FRAGMENT_ATTACHMENT_DIRECTIVE.equals(key)) {
                    try {
                        fragmentAttachmentDirective =
                                FragmentAttachmentDirective.parseFragmentDescription(value);
                    } catch (IllegalArgumentException e) {
                        throw new BundleException("Invalid parameter in " + header, e);
                    }
                }
            }

            boolean anyDirective = !directiveNames.isEmpty();

            return new SymbolicNameClause(
                    name, singleton, fragmentAttachmentDirective, anyDirective);
        }

        private static boolean isQuoted(String value) {
            return value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"");
        }

        private static String unquote(String value) {
            if (isQuoted(value)) {
                return value.substring(1, value.length() - 1);
            }
            return value;
        }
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
