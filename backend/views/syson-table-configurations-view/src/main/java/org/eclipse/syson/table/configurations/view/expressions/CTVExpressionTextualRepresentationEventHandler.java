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
package org.eclipse.syson.table.configurations.view.expressions;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.eclipse.sirius.components.collaborative.api.ChangeDescription;
import org.eclipse.sirius.components.collaborative.api.IEditingContextEventHandler;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IInput;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.core.api.IPayload;
import org.eclipse.syson.application.expressions.dto.ExpressionTextualRepresentationInput;
import org.eclipse.syson.application.expressions.dto.ExpressionTextualRepresentationPayload;
import org.eclipse.syson.application.expressions.dto.FeatureValueExpressionPropertiesPayload;
import org.eclipse.syson.services.ContextualFeatureChain;
import org.eclipse.syson.sysml.Expression;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.metamodel.services.MetamodelQueryElementService;
import org.springframework.stereotype.Service;

import reactor.core.publisher.Sinks;

/**
 * Loads local values or unambiguous inherited defaults for configuration table view.
 *
 * @author Jerome Gout
 */
@Service
public class CTVExpressionTextualRepresentationEventHandler implements IEditingContextEventHandler {

    private final IObjectSearchService objectSearchService;

    private final MetamodelQueryElementService metamodelQueryElementService;

    public CTVExpressionTextualRepresentationEventHandler(IObjectSearchService objectSearchService) {
        this.objectSearchService = Objects.requireNonNull(objectSearchService);
        this.metamodelQueryElementService = new MetamodelQueryElementService();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean canHandle(IEditingContext editingContext, IInput input) {
        return input instanceof ExpressionTextualRepresentationInput expressionInput
                && this.objectSearchService.getObject(editingContext, expressionInput.elementId())
                        .filter(ContextualFeatureChain.class::isInstance)
                        .isPresent();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void handle(Sinks.One<IPayload> payloadSink, Sinks.Many<ChangeDescription> changeDescriptionSink, IEditingContext editingContext, IInput input) {
        String textualRepresentation = "";
        FeatureValueExpressionPropertiesPayload featureValueProperties = null;
        if (input instanceof ExpressionTextualRepresentationInput expressionTextualRepresentationInput) {
            Object target = this.objectSearchService.getObject(editingContext, expressionTextualRepresentationInput.elementId()).orElse(null);
            if (target instanceof ContextualFeatureChain path) {
                Optional<FeatureValue> localValue = path.getLastLocalFeature()
                        .map(this.metamodelQueryElementService::getFeatureValue)
                        .filter(value -> value.getValue() != null);
                Optional<Expression> optionalExpression = localValue.map(FeatureValue::getValue);
                featureValueProperties = localValue
                        .map(value -> new FeatureValueExpressionPropertiesPayload(value.isIsDefault(), value.isIsInitial()))
                        .orElse(new FeatureValueExpressionPropertiesPayload(true, false));
                if (optionalExpression.isEmpty()) {
                    optionalExpression = this.getInheritedExpression(path);
                }
                if (optionalExpression.isPresent()) {
                    textualRepresentation = this.metamodelQueryElementService.getExpressionTextualRepresentation(optionalExpression.get());
                }
            }
        }
        payloadSink.tryEmitValue(new ExpressionTextualRepresentationPayload(input.id(), textualRepresentation, featureValueProperties));
    }

    /**
     * Returns the inherited default if there is exactly one most specific expression.
     *
     * @param path the feature chain whose inherited defaults are inspected
     * @return the unique inherited default expression, or an empty optional if none or several exist
     */
    private Optional<Expression> getInheritedExpression(ContextualFeatureChain path) {
        List<Expression> defaults = this.metamodelQueryElementService.getMostSpecificInheritedDefaultValues(path.context(), path.features()).stream()
                .map(FeatureValue::getValue)
                .toList();
        if (defaults.size() == 1) {
            return Optional.of(defaults.getFirst());
        }
        return Optional.empty();
    }
}
