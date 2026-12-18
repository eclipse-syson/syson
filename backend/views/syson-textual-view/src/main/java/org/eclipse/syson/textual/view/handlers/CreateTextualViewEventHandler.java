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
package org.eclipse.syson.textual.view.handlers;

import java.util.Objects;

import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.sirius.components.collaborative.api.ChangeDescription;
import org.eclipse.sirius.components.collaborative.api.ChangeKind;
import org.eclipse.sirius.components.collaborative.api.IEditingContextEventHandler;
import org.eclipse.sirius.components.collaborative.dto.CreateRepresentationInput;
import org.eclipse.sirius.components.collaborative.dto.CreateRepresentationSuccessPayload;
import org.eclipse.sirius.components.core.api.ErrorPayload;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IInput;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.core.api.IPayload;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.textual.view.description.TextualViewDescription;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import reactor.core.publisher.Sinks.Many;
import reactor.core.publisher.Sinks.One;

/**
 * Handler used to create a new textual view.
 *
 * @author gcoutable
 */
@Service
public class CreateTextualViewEventHandler implements IEditingContextEventHandler {

    private final TextualViewDescription textualViewDescription = new TextualViewDescription();

    private final IObjectSearchService objectSearchService;

    private final TextualViewCreationService creationService;

    private final boolean enabled;

    /**
     * Creates the handler for opening or creating a document's textual view.
     */
    public CreateTextualViewEventHandler(IObjectSearchService objectSearchService, TextualViewCreationService creationService,
            @Value("${org.eclipse.syson.textual.representation.enabled:true}") boolean enabled) {
        this.objectSearchService = Objects.requireNonNull(objectSearchService);
        this.creationService = Objects.requireNonNull(creationService);
        this.enabled = enabled;
    }

    @Override
    public boolean canHandle(IEditingContext editingContext, IInput input) {
        return input instanceof CreateRepresentationInput creation && TextualViewDescription.ID.equals(creation.representationDescriptionId()) && enabled;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void handle(One<IPayload> payloadSink, Many<ChangeDescription> changeSink, IEditingContext editingContext, IInput input) {
        if (input instanceof CreateRepresentationInput createRepresentationInput) {
            Object target = this.objectSearchService.getObject(editingContext, createRepresentationInput.objectId()).orElse(null);
            if (target instanceof Element element) {
                target = element.eResource();
            }
            if (!(target instanceof Resource document) || !this.textualViewDescription.isEligible(document)) {
                payloadSink.tryEmitValue(new ErrorPayload(input.id(), "Select a SysML v2 document to create a textual representation."));
                changeSink.tryEmitNext(new ChangeDescription(ChangeKind.NOTHING, editingContext.getId(), input));
                return;
            }
            var textualView = this.creationService.getOrCreate(input, editingContext, document);
            if (textualView.isEmpty()) {
                payloadSink.tryEmitValue(new ErrorPayload(input.id(), "The SysML v2 document is unavailable."));
                changeSink.tryEmitNext(new ChangeDescription(ChangeKind.NOTHING, editingContext.getId(), input));
                return;
            }
            var result = textualView.get();
            String changeKind = ChangeKind.NOTHING;
            if (result.created()) {
                changeKind = ChangeKind.REPRESENTATION_CREATION;
            }
            payloadSink.tryEmitValue(new CreateRepresentationSuccessPayload(input.id(), result.metadata()));
            changeSink.tryEmitNext(new ChangeDescription(changeKind, editingContext.getId(), input));
        }
    }
}
