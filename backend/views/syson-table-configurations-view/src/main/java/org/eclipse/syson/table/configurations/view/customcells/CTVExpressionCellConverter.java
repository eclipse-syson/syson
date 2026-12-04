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

import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;

import org.eclipse.sirius.components.core.api.IIdentityService;
import org.eclipse.sirius.components.interpreter.AQLInterpreter;
import org.eclipse.sirius.components.representations.VariableManager;
import org.eclipse.sirius.components.tables.descriptions.ICellDescription;
import org.eclipse.sirius.components.view.emf.table.ITableIdProvider;
import org.eclipse.sirius.components.view.emf.table.api.ICustomCellConverter;
import org.eclipse.sirius.components.view.table.CellDescription;
import org.eclipse.syson.services.ContextualFeatureChain;
import org.eclipse.syson.table.configurations.view.CTVTableDescriptionProvider;
import org.springframework.stereotype.Component;

/**
 * Converts the new value column into expression editor cells.
 *
 * @author Jerome Gout
 */
@Component
public class CTVExpressionCellConverter implements ICustomCellConverter {

    private final IIdentityService identityService;

    private final ITableIdProvider tableIdProvider;

    public CTVExpressionCellConverter(IIdentityService identityService, ITableIdProvider tableIdProvider) {
        this.identityService = identityService;
        this.tableIdProvider = tableIdProvider;
    }

    @Override
    public Optional<ICellDescription> convert(CellDescription cellDescription, AQLInterpreter interpreter) {
        if (CTVTableDescriptionProvider.NEW_VALUE_CELL_DESCRIPTION_NAME.equals(cellDescription.getName())) {
            return Optional.of(new ExpressionCellDescription(this.tableIdProvider.getId(cellDescription),
                    variableManager -> interpreter.evaluateExpression(variableManager.getVariables(), cellDescription.getPreconditionExpression()).asBoolean().orElse(false),
                    variableManager -> variableManager.get(VariableManager.SELF, ContextualFeatureChain.class)
                            .map(this.identityService::getId)
                            .orElse(""),
                    variableManager -> ""));
        }
        return Optional.empty();
    }

    /**
     * Runtime description of an expression editor cell.
     *
     * @author Jerome Gout
     */
    public record ExpressionCellDescription(String id, Predicate<VariableManager> canCreatePredicate,
            Function<VariableManager, String> targetObjectIdProvider, Function<VariableManager, String> targetObjectKindProvider) implements ICellDescription {

        @Override
        public String getId() {
            return this.id;
        }

        @Override
        public Predicate<VariableManager> getCanCreatePredicate() {
            return this.canCreatePredicate;
        }

        @Override
        public Function<VariableManager, String> getTargetObjectIdProvider() {
            return this.targetObjectIdProvider;
        }

        @Override
        public Function<VariableManager, String> getTargetObjectKindProvider() {
            return this.targetObjectKindProvider;
        }
    }
}
