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
 * Converts configuration table value-cell descriptions into runtime descriptions for cells using expression editor.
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

    /**
     * Converts the configuration table's editable value-cell description, preserving its AQL precondition.
     *
     * @param cellDescription the view cell description to convert
     * @param interpreter the interpreter used to evaluate the precondition
     * @return a runtime expression-cell description, or an empty optional for other cell descriptions
     */
    @Override
    public Optional<ICellDescription> convert(CellDescription cellDescription, AQLInterpreter interpreter) {
        if (CTVTableDescriptionProvider.NEW_VALUE_CELL_DESCRIPTION_NAME.equals(cellDescription.getName())) {
            return Optional.of(new CTVExpressionCellDescription(this.tableIdProvider.getId(cellDescription),
                    variableManager -> interpreter.evaluateExpression(variableManager.getVariables(), cellDescription.getPreconditionExpression()).asBoolean().orElse(false),
                    variableManager -> variableManager.get(VariableManager.SELF, ContextualFeatureChain.class)
                            .map(this.identityService::getId)
                            .orElse(""),
                    variableManager -> ""));
        }
        return Optional.empty();
    }

}
