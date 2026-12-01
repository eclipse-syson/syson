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
package org.eclipse.syson.sysml.validation.rules;

import java.util.Objects;
import java.util.function.Function;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.validation.rules.api.IValidationRule;

/**
 * Base class holding the metadata of a validation rule whose message can use the current model.
 * Subclasses implement {@link #getMessage(String, Element, Function)} to provide the complete diagnostic text.
 *
 * @author adaussy
 */
public abstract class AbstractDynamicValidationRule implements IValidationRule {

    private final EClass eClass;

    private final String ruleName;

    private final String expression;

    private final int severity;

    /**
     * Creates the metadata shared by a rule with a contextual diagnostic message.
     *
     * @param eClass
     *            the non-null metaclass on which the rule applies
     * @param ruleName
     *            the non-null name used to report the violation
     * @param expression
     *            the non-null validation expression
     * @param severity
     *            the EMF diagnostic severity
     */
    public AbstractDynamicValidationRule(EClass eClass, String ruleName, String expression, int severity) {
        this.eClass =  Objects.requireNonNull(eClass);
        this.ruleName = Objects.requireNonNull(ruleName);
        this.expression = Objects.requireNonNull(expression);
        this.severity = severity;

    }

    @Override
    public EClass eClass() {
        return eClass;
    }

    @Override
    public int severity() {
        return severity;
    }

    @Override
    public String ruleName() {
        return ruleName;
    }

    @Override
    public String expression() {
        return expression;
    }
}
