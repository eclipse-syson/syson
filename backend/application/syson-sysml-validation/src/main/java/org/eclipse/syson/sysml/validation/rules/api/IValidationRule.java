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
package org.eclipse.syson.sysml.validation.rules.api;

import java.util.List;

import org.eclipse.emf.common.util.Diagnostic;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.syson.sysml.SysmlPackage;
import org.eclipse.syson.sysml.validation.SysONSysMLValidator;

/**
 * Common interface for the validation rules supported by {@link SysONSysMLValidator}.
 *
 * @author flatombe
 */
public interface IValidationRule {

    /**
     * Provides the type on which this rule applies. Depending on the {@link IValidationRulesProvider} implementation in
     * use, this rule will most likely also apply on sub-types of the provided type.
     *
     * @return a (non-{@code null}) {@link EClass}, most likely from {@link SysmlPackage}, or sub-typing one of its
     *         types.
     */
    EClass eClass();

    /**
     * Provides the name of this rule.
     *
     * @return a (non-{@code null}) {@link String}.
     */
    String ruleName();

    /**
     * Provides the stable, qualified identifier used to target this rule in exclusions. Diagnostic display continues
     * to use {@link #ruleName()}. Implementations sharing a class and a display name must override this method with
     * distinct identifiers when they represent independent rules.
     *
     * @return the non-null identifier, qualified by the implementation class by default.
     */
    default String getRuleId() {
        return this.getClass().getName() + "#" + this.ruleName();
    }

    /**
     * Provides the expression used to implement this rule. See {@link SysONSysMLValidator} for the supported expression
     * language(s).
     *
     * @return a (non-{@code null}) {@link String}.
     */
    String expression();

    /**
     * Provides the message, in English natural language, to display when this rule does not succeed.
     *
     * @return a (non-{@code null}) {@link String}
     */
    String message();

    /**
     * Provides the severity associated to this rule.
     *
     * @return an {@code int} as per {@link Diagnostic#getSeverity()}, most likely one of {@link Diagnostic#OK},
     *         {@link Diagnostic#INFO}, {@link Diagnostic#WARNING}, {@link Diagnostic#ERROR}, {@link Diagnostic#CANCEL}.
     */
    int severity();

    /**
     * Provides the {@link #getRuleId() identifiers} of subsequent rules to skip on the same element when this rule evaluates to Boolean false
     * with status OK. Passing rules and unsuccessful evaluations do not exclude any rules. Providers must place
     * prerequisites before the rules they may exclude; exclusions do not affect earlier evaluations or other elements.
     *
     * @return a non-null list of qualified rule identifiers, empty by default for existing implementations.
     */
    default List<String> getRulesToIgnoreOnFailure() {
        return List.of();
    }
}
