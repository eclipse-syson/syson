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

import org.eclipse.sirius.components.collaborative.api.ChangeDescription;
import org.eclipse.sirius.components.collaborative.api.ChangeKind;
import org.eclipse.sirius.components.collaborative.api.IEditingContextEventHandler;
import org.eclipse.sirius.components.collaborative.api.Monitoring;
import org.eclipse.sirius.components.collaborative.messages.ICollaborativeMessageService;
import org.eclipse.sirius.components.core.api.ErrorPayload;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IIdentityService;
import org.eclipse.sirius.components.core.api.IInput;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.core.api.IPayload;
import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.syson.services.ContextualFeatureChain;
import org.eclipse.syson.sysml.dto.CreateExpressionInput;
import org.eclipse.syson.sysml.dto.CreateExpressionSuccessPayload;
import org.eclipse.syson.sysml.services.api.ExpressionCreationResult;
import org.eclipse.syson.sysml.services.api.ISysMLExpressionEditor;
import org.springframework.stereotype.Service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import reactor.core.publisher.Sinks;

/**
 * Handles create expression requests for configuration table view.
 *
 * @author Jerome Gout
 */
@Service
public class CTVCreateExpressionEventHandler implements IEditingContextEventHandler {

    private final IObjectSearchService objectSearchService;

    private final IIdentityService identityService;

    private final ICollaborativeMessageService messageService;

    private final ContextualFeatureChainExpressionUpdater expressionUpdater;

    private final Counter counter;

    public CTVCreateExpressionEventHandler(IObjectSearchService objectSearchService, IIdentityService identityService, ICollaborativeMessageService messageService,
            ISysMLExpressionEditor expressionEditor, MeterRegistry meterRegistry) {
        this.objectSearchService = Objects.requireNonNull(objectSearchService);
        this.identityService = Objects.requireNonNull(identityService);
        this.messageService = Objects.requireNonNull(messageService);
        this.expressionUpdater = new ContextualFeatureChainExpressionUpdater(expressionEditor);
        this.counter = Counter.builder(Monitoring.EVENT_HANDLER)
                .tag(Monitoring.NAME, this.getClass().getSimpleName())
                .register(meterRegistry);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean canHandle(IEditingContext editingContext, IInput input) {
        return editingContext instanceof IEMFEditingContext && input instanceof CreateExpressionInput expressionInput
                && this.objectSearchService.getObject(editingContext, expressionInput.parentElementId())
                        .filter(ContextualFeatureChain.class::isInstance)
                        .isPresent();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void handle(Sinks.One<IPayload> payloadSink, Sinks.Many<ChangeDescription> changeDescriptionSink, IEditingContext editingContext, IInput input) {
        this.counter.increment();
        IPayload payload;
        ChangeDescription changeDescription = new ChangeDescription(ChangeKind.NOTHING, editingContext.getId(), input);
        if (input instanceof CreateExpressionInput expressionInput && editingContext instanceof IEMFEditingContext emfEditingContext) {
            Object target = this.objectSearchService.getObject(editingContext, expressionInput.parentElementId()).orElse(null);
            if (target instanceof ContextualFeatureChain path) {
                ExpressionCreationResult result = this.expressionUpdater.updateExpression(emfEditingContext, path, expressionInput.expressionText(), expressionInput.properties());
                if (result.createdExpression() != null) {
                    changeDescription = new ChangeDescription(ChangeKind.SEMANTIC_CHANGE, editingContext.getId(), input);
                    payload = new CreateExpressionSuccessPayload(input.id(), this.identityService.getId(result.createdExpression()), result.messages());
                } else {
                    payload = new ErrorPayload(input.id(), result.messages());
                }
            } else {
                payload = new ErrorPayload(input.id(), this.messageService.notFound());
            }
        } else {
            payload = new ErrorPayload(input.id(), this.messageService.invalidInput(CreateExpressionInput.class.getName(), input.getClass().getName()));
        }
        payloadSink.tryEmitValue(payload);
        changeDescriptionSink.tryEmitNext(changeDescription);
    }
}
