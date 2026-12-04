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
package org.eclipse.syson.textual.view.query;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.sirius.components.collaborative.api.ChangeDescription;
import org.eclipse.sirius.components.collaborative.api.IEditingContextEventHandler;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IInput;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.core.api.IPayload;
import org.eclipse.sirius.components.representations.Message;
import org.eclipse.sirius.components.representations.MessageLevel;
import org.eclipse.syson.sysml.services.SysMLParsingService;
import org.springframework.stereotype.Service;

import reactor.core.publisher.Sinks;

/**
 * Parses and links a local draft against the current editing context.
 *
 * @author cbrun
 */
@Service
public class TextualDraftValidationHandler implements IEditingContextEventHandler {

    private final IObjectSearchService objectSearchService;

    private final SysMLParsingService parsingService;

    public TextualDraftValidationHandler(IObjectSearchService objectSearchService, SysMLParsingService parsingService) {
        this.objectSearchService = Objects.requireNonNull(objectSearchService);
        this.parsingService = Objects.requireNonNull(parsingService);
    }

    @Override
    public boolean canHandle(IEditingContext editingContext, IInput input) {
        return input instanceof TextualDraftInput;
    }

    @Override
    public void handle(Sinks.One<IPayload> payloadSink, Sinks.Many<ChangeDescription> changes, IEditingContext editingContext, IInput input) {
        if (input instanceof TextualDraftInput draft) {
            var messages = this.objectSearchService.getObject(editingContext, draft.documentId())
                    .filter(Resource.class::isInstance)
                    .map(Resource.class::cast)
                    .map(document -> this.parsingService.parseDocumentDraft(document, new ByteArrayInputStream(draft.text().getBytes(StandardCharsets.UTF_8))))
                    .map(result -> result.messages().stream()
                            .filter(message -> message.level() == MessageLevel.ERROR || message.level() == MessageLevel.WARNING)
                            .map(Message::body).distinct().toList())
                    .orElse(List.of("The document is unavailable."));
            payloadSink.tryEmitValue(new TextualDraftDiagnostics(input.id(), messages));
        }
    }
}
