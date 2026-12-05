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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.sirius.components.collaborative.api.ChangeDescription;
import org.eclipse.sirius.components.collaborative.api.IEditingContextEventHandler;
import org.eclipse.sirius.components.core.api.ErrorPayload;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IIdentityService;
import org.eclipse.sirius.components.core.api.IInput;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.core.api.IPayload;
import org.eclipse.sirius.components.core.api.IReadOnlyObjectPredicate;
import org.eclipse.sirius.components.representations.Message;
import org.eclipse.sirius.web.domain.boundedcontexts.representationdata.services.api.IRepresentationMetadataSearchService;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.metamodel.services.textual.SysONTextSerializer;
import org.eclipse.syson.sysml.services.SysMLParsingService;
import org.eclipse.syson.textual.view.description.TextualViewDescription;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.jdbc.core.mapping.AggregateReference;
import org.springframework.stereotype.Service;

import reactor.core.publisher.Sinks;

/**
 * Serializes all SysML roots of the resource containing the textual view target, and reports the syntax errors of the
 * text, which make it impossible to edit.
 *
 * @author cbrun
 */
@Service
public class TextualViewContentEventHandler implements IEditingContextEventHandler {

    private final Logger logger = LoggerFactory.getLogger(TextualViewContentEventHandler.class);

    private final IRepresentationMetadataSearchService metadataSearchService;

    private final IObjectSearchService objectSearchService;

    private final IIdentityService identityService;

    private final TextualDocumentRevisionService revisionService;

    private final TextualDraftSnapshots snapshots;

    private final IReadOnlyObjectPredicate readOnlyObjectPredicate;

    private final SysMLParsingService parsingService;

    public TextualViewContentEventHandler(IRepresentationMetadataSearchService metadataSearchService, IObjectSearchService objectSearchService, IIdentityService identityService,
            TextualDocumentRevisionService revisionService, IReadOnlyObjectPredicate readOnlyObjectPredicate, TextualDraftSnapshots snapshots, SysMLParsingService parsingService) {
        this.parsingService = Objects.requireNonNull(parsingService);
        this.snapshots = Objects.requireNonNull(snapshots);
        this.readOnlyObjectPredicate = Objects.requireNonNull(readOnlyObjectPredicate);
        this.revisionService = Objects.requireNonNull(revisionService);
        this.identityService = Objects.requireNonNull(identityService);
        this.metadataSearchService = Objects.requireNonNull(metadataSearchService);
        this.objectSearchService = Objects.requireNonNull(objectSearchService);
    }

    @Override
    public boolean canHandle(IEditingContext editingContext, IInput input) {
        return input instanceof TextualViewContentInput;
    }

    @Override
    @SuppressWarnings("checkstyle:IllegalCatch")
    public void handle(Sinks.One<IPayload> payloadSink, Sinks.Many<ChangeDescription> changes, IEditingContext editingContext, IInput input) {
        if (input instanceof TextualViewContentInput request) {
            IPayload payload;
            try {
                payload = this.content(editingContext, request);
            } catch (RuntimeException | StackOverflowError exception) {
                // The editing context never answers an input whose handler fails, which would leave the view loading.
                // The serializer recurses through the model: a malformed model can exhaust the stack.
                this.logger.warn("Unable to serialize the document of a textual view", exception);
                String reason = Objects.requireNonNullElse(exception.getMessage(), exception.getClass().getSimpleName());
                payload = new ErrorPayload(input.id(), "SysON could not produce the text of this document: " + reason);
            }
            payloadSink.tryEmitValue(payload);
        }
    }

    /**
     * Serializes the document shown by the textual view and, when it can be edited, captures the snapshot its drafts
     * are merged from. A text with syntax errors gets no snapshot: SysON could not read it back to merge any change
     * made from it.
     */
    private IPayload content(IEditingContext editingContext, TextualViewContentInput request) {
        var resource = this.metadataSearchService.findMetadataById(AggregateReference.to(UUID.fromString(editingContext.getId())), request.representationId())
                .filter(metadata -> TextualViewDescription.ID.equals(metadata.getDescriptionId()))
                .flatMap(metadata -> this.objectSearchService.getObject(editingContext, metadata.getTargetObjectId()))
                .map(target -> {
                    if (target instanceof Element element) {
                        return element.eResource();
                    }
                    return target;
                })
                .filter(Resource.class::isInstance)
                .map(Resource.class::cast);
        if (resource.isEmpty()) {
            return new ErrorPayload(request.id(), "The textual view document is unavailable.");
        }
        String documentId = this.identityService.getId(resource.get());
        String revision = this.revisionService.getRevision(editingContext.getId(), documentId);
        var serializer = new SysONTextSerializer();
        var text = new StringBuilder();
        var ranges = new ArrayList<TextualViewContentPayload.ElementRange>();
        for (var root : resource.get().getContents()) {
            if (root instanceof Element element) {
                if (!text.isEmpty()) {
                    text.append('\n');
                }
                int base = text.length();
                text.append(serializer.serializeWithElementRanges(element, (source, start, end) ->
                        ranges.add(new TextualViewContentPayload.ElementRange(this.identityService.getId(source), base + start, base + end))));
            }
        }
        String baseText = text.toString();
        List<String> syntaxErrors = this.parsingService.checkSyntax(baseText).stream().map(Message::body).toList();
        boolean readOnly = this.readOnlyObjectPredicate.test(resource.get());
        String snapshotId = null;
        if (!readOnly && syntaxErrors.isEmpty()) {
            snapshotId = this.snapshots.capture(editingContext.getId(), documentId, resource.get(), baseText);
        }
        return new TextualViewContentPayload(request.id(), documentId, revision, snapshotId, readOnly, baseText, ranges, syntaxErrors);
    }
}
