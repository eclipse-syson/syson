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

import java.util.Objects;
import java.util.Optional;

import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.sirius.components.representations.Message;
import org.eclipse.sirius.components.representations.MessageLevel;
import org.eclipse.syson.services.ContextualFeatureChain;
import org.eclipse.syson.sysml.Expression;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.dto.ExpressionPropertiesInput;
import org.eclipse.syson.sysml.metamodel.services.MetamodelMutationElementService;
import org.eclipse.syson.sysml.metamodel.services.MetamodelQueryElementService;
import org.eclipse.syson.sysml.metamodel.services.redefine.FeatureChainRedefinitionComputer;
import org.eclipse.syson.sysml.metamodel.services.redefine.FeatureChainRedefinitionResult;
import org.eclipse.syson.sysml.services.api.ExpressionCreationResult;
import org.eclipse.syson.sysml.services.api.ISysMLExpressionEditor;

/**
 * Creates or updates the value expression of a feature in the context of a feature path.
 * Before writing the expression, inherited path segments are redefined locally and existing
 * local segments are reused. The expression is then created or replaced on the last local feature,
 * leaving the inherited declarations unchanged.
 * <p>
 * If expression creation fails, all newly created memberships are detached, including additional required parameters.
 * Local features that existed before the update are preserved.
 * </p>
 *
 * @author Jerome Gout
 */
public class ContextualFeatureChainExpressionUpdater {

    private final ISysMLExpressionEditor expressionEditor;

    public ContextualFeatureChainExpressionUpdater(ISysMLExpressionEditor expressionEditor) {
        this.expressionEditor = Objects.requireNonNull(expressionEditor);
    }

    /**
     * Creates or replaces the last feature's local value expression, materializing inherited path segments as needed.
     * Existing local segments are reused. If the editor returns no expression or throws, memberships created for the
     * path are detached while pre-existing local features are preserved. Editor exceptions propagate to the caller.
     *
     * @param editingContext the editing context containing the feature chain
     * @param path the contextual feature chain to configure
     * @param text the textual expression to create or replace
     * @param properties the expression properties to apply, or null to use the editor's defaults
     * @return the editor result, or error messages when the chain cannot be redefined
     */
    public ExpressionCreationResult updateExpression(IEMFEditingContext editingContext, ContextualFeatureChain path, String text, ExpressionPropertiesInput properties) {
        var redefinitionComputer = new FeatureChainRedefinitionComputer(new MetamodelMutationElementService());
        FeatureChainRedefinitionResult redefinitionResult = redefinitionComputer.compute(path.context(), path.features());
        ExpressionCreationResult result = null;
        if (!redefinitionResult.isSuccess()) {
            result = new ExpressionCreationResult(null, redefinitionResult.messages().stream().map(message -> new Message(message, MessageLevel.ERROR)).toList());
        } else {
            try {
                Feature localFeature = redefinitionResult.chain().getLast();
                Optional<Expression> expression = new MetamodelQueryElementService().getValueExpression(localFeature);
                if (expression.isPresent()) {
                    result = this.expressionEditor.editExpression(editingContext, localFeature, expression.get(), text, properties);
                } else {
                    result = this.expressionEditor.createExpression(editingContext, localFeature, text, properties);
                }
            } finally {
                if (result == null || result.createdExpression() == null) {
                    // Validation failures and exceptions must both undo the new local redefinitions.
                    redefinitionComputer.rollback();
                }
            }
        }
        return result;
    }
}
