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
package org.eclipse.syson.sysml.services;

import java.util.Objects;

import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.sirius.components.representations.Message;
import org.eclipse.sirius.components.representations.MessageLevel;
import org.eclipse.syson.services.ContextualFeatureChain;
import org.eclipse.syson.sysml.dto.ExpressionPropertiesInput;
import org.eclipse.syson.sysml.metamodel.services.MetamodelMutationElementService;
import org.eclipse.syson.sysml.metamodel.services.MetamodelQueryElementService;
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

    public ExpressionCreationResult updateExpression(IEMFEditingContext editingContext, ContextualFeatureChain path, String text, ExpressionPropertiesInput properties) {
        var redefinitionResult = new MetamodelMutationElementService().redefineFeatureChain(path.context(), path.features());
        ExpressionCreationResult result;
        if (!redefinitionResult.isSuccess()) {
            result = new ExpressionCreationResult(null, redefinitionResult.messages().stream().map(message -> new Message(message, MessageLevel.ERROR)).toList());
        } else {
            var localFeature = redefinitionResult.chain().getLast();
            var expression = new MetamodelQueryElementService().getValueExpression(localFeature);
            if (expression.isPresent()) {
                result = this.expressionEditor.editExpression(editingContext, localFeature, expression.get(), text, properties);
            } else {
                result = this.expressionEditor.createExpression(editingContext, localFeature, text, properties);
            }
            if (result.createdExpression() == null) {
                // The entered expression was not valid, need to revert redefinitions done before.
                redefinitionResult.createdMemberships().reversed().forEach(EcoreUtil::remove);
            }
        }
        return result;
    }
}
