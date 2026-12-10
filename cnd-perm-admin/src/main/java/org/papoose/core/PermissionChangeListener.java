// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.service.condpermadmin.ConditionalPermissionInfo;


/**
 *
 */
public interface PermissionChangeListener
{
    void added(ConditionalPermissionInfo info);

    void replaced(ConditionalPermissionInfo info);

    void removed(ConditionalPermissionInfo info);
}
