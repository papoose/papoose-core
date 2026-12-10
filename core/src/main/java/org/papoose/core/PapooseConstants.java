// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

/**
 * Property keys that the Papoose framework reads from the framework
 * properties.
 */
public final class PapooseConstants
{
    /**
     * The property key for the framework version. The framework uses this value
     * as the version of the system bundle.
     */
    public final static String PAPOOSE_VERSION = "org.papoose.framework.version";
    /**
     * The property key for the {@code Bundle-ContactAddress} header of the system
     * bundle.
     */
    public final static String PAPOOSE_CONTACT_ADDRESS = "org.papoose.framework.contact.address";
    /**
     * The property key for the {@code Bundle-Copyright} header of the system bundle.
     */
    public final static String PAPOOSE_COPYRIGHT = "org.papoose.framework.copyright";
    /**
     * The property key for the {@code Bundle-Description} header of the system
     * bundle.
     */
    public final static String PAPOOSE_DESCRIPTION = "org.papoose.framework.description";
    /**
     * The property key for the {@code Bundle-DocURL} header of the system bundle.
     */
    public final static String PAPOOSE_DOC_URL = "org.papoose.framework.doc.url";
    /**
     * The property key for the {@code Bundle-Vendor} header of the system bundle.
     */
    public final static String PAPOOSE_VENDOR = "org.papoose.framework.vendor";

    /**
     * The property key for a comma-separated list of boot level service keys.
     * The value of each boot level service key is the name of a class. The
     * framework creates an instance of each class and starts it.
     */
    public final static String PAPOOSE_BOOT_LEVEL_SERVICES = "org.papoose.service.boot";
    /**
     * A property key for the Package Admin service. If this property has a value,
     * the system bundle exports the {@code org.osgi.service.packageadmin} and
     * {@code org.osgi.service.permissionadmin} packages.
     */
    public final static String PAPOOSE_SERVICE_PACKAGE_ADMIN = "org.papoose.service.boot.packageAdmin";
    /**
     * A property key for the Start Level service. If this property has a value,
     * the system bundle exports the {@code org.osgi.service.startlevel} package.
     */
    public final static String PAPOOSE_SERVICE_START_LEVEL = "org.papoose.service.boot.startLevel";
    /**
     * A property key for the URL Handlers service. If this property has a value,
     * the system bundle exports the {@code org.osgi.service.url} package.
     */
    public final static String PAPOOSE_SERVICE_URL_HANDLERS = "org.papoose.service.boot.urlHandlers";
    /**
     * A property key for the Conditional Permission Admin service. If this
     * property has a value, the system bundle exports the
     * {@code org.osgi.service.condpermadmin} package.
     */
    public final static String PAPOOSE_SERVICE_CND_PERM_ADMIN = "org.papoose.service.boot.conditionalPermissionAdmin";
    /**
     * A property key for the Permission Admin service.
     */
    public final static String PAPOOSE_SERVICE_PERM_ADMIN = "org.papoose.service.boot.permissionAdmin";

    /**
     * The property key for the beginning start level of the framework. The
     * default value is 1.
     */
    public final static String PAPOOSE_FRAMEWORK_START_LEVEL = "org.osgi.framework.startlevel.beginning";

    /**
     * The property key for the framework name.
     */
    public final static String PAPOOSE_FRAMEWORK_NAME = "org.papoose.framework.name";
    /**
     * The property key for the type of the bundle store. The default value is
     * {@code FILE}.
     */
    public final static String PAPOOSE_FRAMEWORK_STORE_TYPE = "org.papoose.framework.store.type";
    /**
     * The property key for the size of the framework thread pool. The default
     * value is 5.
     */
    public final static String PAPOOSE_FRAMEWORK_THREADPOOL_SIZE = "org.papoose.framework.threadpool.size";

    private PapooseConstants() {}
}
