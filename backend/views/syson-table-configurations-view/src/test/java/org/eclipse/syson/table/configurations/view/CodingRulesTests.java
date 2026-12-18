/*******************************************************************************
 * Copyright (c) 2026 Obeo.
 * This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v2.0
 * which accompanies this distribution, and is available at
 * https://www.eclipse.org/legal/epl-2.0/
 *
 * SPDX-License-Identifier: EPL-2.0
 *
 * Contributors:
 *     Obeo - initial API and implementation
 *******************************************************************************/
package org.eclipse.syson.table.configurations.view;

import com.tngtech.archunit.core.domain.JavaClasses;

import org.eclipse.syson.tests.architecture.AbstractCodingRulesTests;

/**
 * Coding rules tests for the configurations table.
 *
 * @author arichard
 */
public class CodingRulesTests extends AbstractCodingRulesTests {

    /**
     * {@inheritDoc}
     */
    @Override
    protected String getProjectRootPackage() {
        return ArchitectureConstants.SYSON_TABLE_CONFIGURATIONS_VIEW_ROOT_PACKAGE;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected JavaClasses getClasses() {
        return ArchitectureConstants.CLASSES;
    }
}
