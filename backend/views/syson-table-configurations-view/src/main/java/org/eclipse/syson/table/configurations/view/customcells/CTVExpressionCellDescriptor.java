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

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.eclipse.sirius.components.representations.Element;
import org.eclipse.sirius.components.representations.IProps;
import org.eclipse.sirius.components.representations.VariableManager;
import org.eclipse.sirius.components.tables.components.ICustomCellDescriptor;
import org.eclipse.sirius.components.tables.descriptions.ICellDescription;
import org.eclipse.syson.services.ContextualFeatureChain;
import org.eclipse.syson.table.configurations.view.services.CTVQueryServices;
import org.springframework.stereotype.Component;

/**
 * Instantiates expression editor cells in configuration tables.
 *
 * @author Jerome Gout
 */
@Component
public class CTVExpressionCellDescriptor implements ICustomCellDescriptor {

    private final CTVQueryServices queryServices = new CTVQueryServices();

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<Boolean> validateComponentProps(Class<?> componentType, IProps props) {
        return Optional.empty();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<Boolean> validateInstanceProps(String type, IProps props) {
        if (CTVExpressionCell.TYPE.equals(type)) {
            return Optional.of(props instanceof CTVExpressionCell);
        }
        return Optional.empty();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<Object> instantiate(String type, IProps elementProps, List<Object> children) {
        if (CTVExpressionCell.TYPE.equals(type) && elementProps instanceof CTVExpressionCell cell) {
            return Optional.of(cell);
        }
        return Optional.empty();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<Element> createElement(VariableManager variableManager, ICellDescription cellDescription, UUID cellId, UUID columnId, Object columnTargetObject) {
        if (cellDescription instanceof CTVExpressionCellDescription description) {
            Optional<ContextualFeatureChain> chain = variableManager.get(VariableManager.SELF, ContextualFeatureChain.class);
            String value = chain.map(this.queryServices::getLocalFeatureChainValueLabel).orElse("");
            boolean hasLocalExpression = chain.filter(this.queryServices::hasLocalExpression).isPresent();
            var cell = new CTVExpressionCell(cellId, description.getId(), columnId, description.getTargetObjectIdProvider().apply(variableManager), value, hasLocalExpression);
            return Optional.of(new Element(CTVExpressionCell.TYPE, cell));
        }
        return Optional.empty();
    }
}
