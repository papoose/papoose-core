// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package org.papoose.core;

import org.osgi.framework.Constants;

/** The values of the fragment attachment directive of a bundle. */
public enum FragmentAttachmentDirective {
    /** The value {@code Constants.FRAGMENT_ATTACHMENT_ALWAYS}. */
    ALWAYS,
    /** The value {@code Constants.FRAGMENT_ATTACHMENT_NEVER}. */
    NEVER,
    /** The value {@code Constants.FRAGMENT_ATTACHMENT_RESOLVETIME}. */
    RESOLVE_TIME;

    /**
     * Returns the directive value that matches the given string.
     *
     * @param string the value of the fragment attachment directive
     * @return the matching directive value
     * @throws IllegalArgumentException if the string matches no directive value
     */
    public static FragmentAttachmentDirective parseFragmentDescription(String string) {
        if (Constants.FRAGMENT_ATTACHMENT_ALWAYS.equals(string)) {
            return ALWAYS;
        }
        if (Constants.FRAGMENT_ATTACHMENT_NEVER.equals(string)) {
            return NEVER;
        }
        if (Constants.FRAGMENT_ATTACHMENT_RESOLVETIME.equals(string)) {
            return RESOLVE_TIME;
        }
        throw new IllegalArgumentException("No enum const FragmentAttachmentDirective." + string);
    }
}
