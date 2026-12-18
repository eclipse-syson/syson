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
package org.eclipse.syson.sysml.parser;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClasses;

import org.eclipse.syson.sysml.parser.internal.AbstractSysMLEMFParser;
import org.eclipse.syson.tests.architecture.AbstractCodingRulesTests;

/**
 * Coding rules tests for the parser.
 *
 * @author arichard
 */
public class CodingRulesTests extends AbstractCodingRulesTests {

    /**
     * {@inheritDoc}
     */
    @Override
    protected String getProjectRootPackage() {
        return ArchitectureConstants.SYSON_SYSML_PARSER_ROOT_PACKAGE;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected JavaClasses getClasses() {
        return ArchitectureConstants.CLASSES;
    }

    /**
     * ANTLR requires grammar actions in its parser superclass. Keep checking that handwritten superclass with every
     * other rule, while exempting it from the rule against business code in abstract classes.
     *
     * @return the classes subject to the abstract-class business-code rule
     */
    @Override
    protected JavaClasses getClassesForBusinessCodeCheck() {
        return this.getClasses().that(DescribedPredicate.describe("classes other than the ANTLR parser base",
                javaClass -> !javaClass.isEquivalentTo(AbstractSysMLEMFParser.class)));
    }
}
