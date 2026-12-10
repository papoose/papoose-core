// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.Constants;

/**
 *
 */
public enum FragmentAttachmentDirective
{
    ALWAYS,
    NEVER,
    RESOLVE_TIME;

    public static FragmentAttachmentDirective parseFragmentDescription(String string)
    {
        if (Constants.FRAGMENT_ATTACHMENT_ALWAYS.equals(string)) return ALWAYS;
        if (Constants.FRAGMENT_ATTACHMENT_NEVER.equals(string)) return NEVER;
        if (Constants.FRAGMENT_ATTACHMENT_RESOLVETIME.equals(string)) return RESOLVE_TIME;
        throw new IllegalArgumentException("No enum const FragmentAttachmentDirective." + string);
    }
}
