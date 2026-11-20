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
package org.eclipse.syson.table.configurations.view.customcells;

import java.util.function.Function;
import java.util.function.Predicate;

import org.eclipse.sirius.components.representations.VariableManager;
import org.eclipse.sirius.components.tables.descriptions.ICellDescription;

/**
 * Runtime description of an expression editor cell in a configuration table.
 *
 * @param id
 *            the cell description identifier
 * @param canCreatePredicate
 *            whether the cell can be created for the current variables
 * @param targetObjectIdProvider
 *            the identifier of the contextual feature chain to edit
 * @param targetObjectKindProvider
 *            the kind of the target object
 * @author Jerome Gout
 */
public record CTVExpressionCellDescription(String id, Predicate<VariableManager> canCreatePredicate,
        Function<VariableManager, String> targetObjectIdProvider, Function<VariableManager, String> targetObjectKindProvider) implements ICellDescription {

    /**
     * {@inheritDoc}
     */
    @Override
    public String getId() {
        return this.id;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Predicate<VariableManager> getCanCreatePredicate() {
        return this.canCreatePredicate;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Function<VariableManager, String> getTargetObjectIdProvider() {
        return this.targetObjectIdProvider;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Function<VariableManager, String> getTargetObjectKindProvider() {
        return this.targetObjectKindProvider;
    }
}
