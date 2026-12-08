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
import java.util.function.Function;
import java.util.function.Supplier;

import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.sirius.components.collaborative.api.ChangeDescription;
import org.eclipse.sirius.components.collaborative.api.IEditingContextEventHandler;
import org.eclipse.sirius.components.core.api.ErrorPayload;
import org.eclipse.sirius.components.core.api.IEditingContext;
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

    private final TextualDocumentRevisionService revisionService;

    private final TextualViewSnapshotService snapshots;

    private final IReadOnlyObjectPredicate readOnlyObjectPredicate;

    private final SysMLParsingService parsingService;

    public TextualViewContentEventHandler(IRepresentationMetadataSearchService metadataSearchService, IObjectSearchService objectSearchService,
            TextualDocumentRevisionService revisionService, IReadOnlyObjectPredicate readOnlyObjectPredicate, TextualViewSnapshotService snapshots, SysMLParsingService parsingService) {
        this.parsingService = Objects.requireNonNull(parsingService);
        this.snapshots = Objects.requireNonNull(snapshots);
        this.readOnlyObjectPredicate = Objects.requireNonNull(readOnlyObjectPredicate);
        this.revisionService = Objects.requireNonNull(revisionService);
        this.metadataSearchService = Objects.requireNonNull(metadataSearchService);
        this.objectSearchService = Objects.requireNonNull(objectSearchService);
    }

    @Override
    public boolean canHandle(IEditingContext editingContext, IInput input) {
        return input instanceof TextualViewContentInput;
    }

    @Override
    public void handle(Sinks.One<IPayload> payloadSink, Sinks.Many<ChangeDescription> changes, IEditingContext editingContext, IInput input) {
        if (input instanceof TextualViewContentInput request) {
            payloadSink.tryEmitValue(this.withErrorPayload(request.id(), () -> this.prepare(editingContext, request)));
        }
    }

    @SuppressWarnings("checkstyle:IllegalCatch")
    private IPayload withErrorPayload(UUID requestId, Supplier<IPayload> operation) {
        try {
            return operation.get();
        } catch (RuntimeException | StackOverflowError exception) {
            // Copying and rendering both recurse through the model.
            this.logger.warn("Unable to serialize the document of a textual view", exception);
            String reason = Objects.requireNonNullElse(exception.getMessage(), exception.getClass().getSimpleName());
            return new ErrorPayload(requestId, "SysON could not produce the text of this document: " + reason);
        }
    }

    /** Captures the same document revision for rendering and later merging, before releasing the project queue. */
    private IPayload prepare(IEditingContext editingContext, TextualViewContentInput request) {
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
        Resource document = resource.get();
        var project = this.revisionService.getProjectRevision(editingContext.getId());
        boolean readOnly = this.readOnlyObjectPredicate.test(document);
        var snapshot = this.snapshots.capture(document, editingContext.getId(), project.revision(), readOnly);
        UUID requestId = request.id();
        return new PreparedTextualViewPayload(requestId,
                () -> this.withErrorPayload(requestId, () -> this.render(requestId, snapshot.documentId(), project, readOnly, snapshot.model(), snapshot.storeMergeBase())));
    }

    /** Serializes the detached model and stores the merge base only if SysON can read the text back. */
    private IPayload render(UUID requestId, String documentId, TextualProjectRevision project, boolean readOnly, TextualViewModelSnapshot model,
            Function<String, String> storeMergeBase) {
        model.initializeLookup();
        var serializer = new SysONTextSerializer();
        var text = new StringBuilder();
        var ranges = new ArrayList<TextualViewContentPayload.ElementRange>();
        for (var root : model.document().getContents()) {
            if (root instanceof Element element) {
                if (!text.isEmpty()) {
                    text.append('\n');
                }
                int base = text.length();
                text.append(serializer.serializeWithElementRanges(element, (source, start, end) ->
                        ranges.add(new TextualViewContentPayload.ElementRange(model.elementIds().get(source), base + start, base + end))));
            }
        }
        String baseText = text.toString();
        List<String> syntaxErrors = this.parsingService.checkSyntax(baseText).stream().map(Message::body).toList();
        String snapshotId = null;
        if (syntaxErrors.isEmpty()) {
            snapshotId = storeMergeBase.apply(baseText);
        }
        return new TextualViewContentPayload(requestId, documentId, project.documentRevision(documentId), snapshotId, readOnly, baseText, ranges,
                syntaxErrors, project, model.dependencyIds());
    }
}
