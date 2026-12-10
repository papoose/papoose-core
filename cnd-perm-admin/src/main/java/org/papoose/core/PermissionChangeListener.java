// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.service.condpermadmin.ConditionalPermissionInfo;


/**
 * A listener for changes to conditional permission entries.
 */
public interface PermissionChangeListener
{
    /**
     * Handles the addition of a conditional permission entry.
     *
     * @param info the added conditional permission entry
     */
    void added(ConditionalPermissionInfo info);

    /**
     * Handles the replacement of a conditional permission entry.
     *
     * @param info the conditional permission entry of the replacement
     */
    void replaced(ConditionalPermissionInfo info);

    /**
     * Handles the removal of a conditional permission entry.
     *
     * @param info the removed conditional permission entry
     */
    void removed(ConditionalPermissionInfo info);
}
