// SPDX-FileCopyrightText: the original author or authors
// SPDX-License-Identifier: Apache-2.0

package com.acme.fixture;

import java.util.concurrent.Callable;

import javax.swing.JComponent;
import javax.swing.JPanel;

/**
 * A service provider with a method that returns a {@link JPanel} as a {@link JComponent}. The JVM
 * loads both classes when it verifies this class.
 */
public class PanelSource implements Callable<Object> {
    @Override
    public Object call() {
        return newComponent();
    }

    private static JComponent newComponent() {
        return new JPanel();
    }
}
