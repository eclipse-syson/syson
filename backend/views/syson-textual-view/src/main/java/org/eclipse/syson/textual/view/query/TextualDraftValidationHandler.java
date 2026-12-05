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

import org.eclipse.emf.ecore.change.util.ChangeRecorder;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.sirius.components.collaborative.api.ChangeDescription;
import org.eclipse.sirius.components.collaborative.api.ChangeKind;
import org.eclipse.sirius.components.collaborative.api.IEditingContextEventHandler;
import org.eclipse.sirius.components.core.api.ErrorPayload;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IInput;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.core.api.IPayload;
import org.eclipse.sirius.components.core.api.IReadOnlyObjectPredicate;
import org.eclipse.sirius.components.core.api.SuccessPayload;
import org.eclipse.sirius.components.representations.Message;
import org.eclipse.sirius.components.representations.MessageLevel;
import org.eclipse.syson.sysml.services.SysMLParsingResult;
import org.eclipse.syson.sysml.services.SysMLParsingService;
import org.eclipse.syson.sysml.sync.SysMLMergeSession;
import org.eclipse.syson.sysml.sync.SysMLParsedDraft;
import org.eclipse.syson.sysml.sync.SysMLTextualDraftMerger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import reactor.core.publisher.Sinks;

/**
 * Checks the same merge preconditions for validation and save in the editing context.
 *
 * @author cbrun
 */
@Service
public class TextualDraftValidationHandler implements IEditingContextEventHandler {

    private final Logger logger = LoggerFactory.getLogger(TextualDraftValidationHandler.class);

    private final IObjectSearchService objectSearchService;

    private final SysMLParsingService parsingService;

    private final TextualDraftSnapshots snapshots;

    private final IReadOnlyObjectPredicate readOnly;

    private final SysMLTextualDraftMerger merger;

    public TextualDraftValidationHandler(IObjectSearchService objectSearchService, SysMLParsingService parsingService, TextualDraftSnapshots snapshots, IReadOnlyObjectPredicate readOnly) {
        this.objectSearchService = Objects.requireNonNull(objectSearchService);
        this.parsingService = Objects.requireNonNull(parsingService);
        this.snapshots = Objects.requireNonNull(snapshots);
        this.readOnly = Objects.requireNonNull(readOnly);
        this.merger = new SysMLTextualDraftMerger((context, text) -> {
            var parsed = this.parsingService.parseAndLink(context, null, this.stream(text));
            return new SysMLParsedDraft(parsed.root(), this.diagnostics(parsed));
        });
    }

    @Override
    public boolean canHandle(IEditingContext editingContext, IInput input) {
        return input instanceof TextualDraftInput || input instanceof SaveTextualDraftInput;
    }

    @Override
    @SuppressWarnings("checkstyle:IllegalCatch")
    public void handle(Sinks.One<IPayload> payloadSink, Sinks.Many<ChangeDescription> changes, IEditingContext context, IInput input) {
        try {
            if (input instanceof TextualDraftInput draft) {
                payloadSink.tryEmitValue(this.validate(context, draft));
            } else if (input instanceof SaveTextualDraftInput draft) {
                payloadSink.tryEmitValue(this.save(changes, context, draft));
            }
        } catch (RuntimeException exception) {
            // The editing context never answers an input whose handler fails, which would leave the editor waiting.
            this.logger.warn("Unable to process the textual draft of a document", exception);
            payloadSink.tryEmitValue(this.failure(input));
        }
    }

    private TextualDraftDiagnostics validate(IEditingContext context, TextualDraftInput draft) {
        List<String> messages;
        var document = this.document(context, draft.documentId());
        if (document != null && draft.snapshotId() == null) {
            messages = this.diagnostics(this.parsingService.parseDocumentDraft(document, this.stream(draft.text())));
        } else {
            var snapshot = this.snapshots.get(context.getId(), draft.documentId(), draft.snapshotId());
            messages = this.check(document, snapshot, draft.text(), false);
        }
        return new TextualDraftDiagnostics(draft.id(), messages);
    }

    /**
     * Saves a draft once: a repeated request for a save that already succeeded is confirmed without merging again.
     */
    private IPayload save(Sinks.Many<ChangeDescription> changes, IEditingContext context, SaveTextualDraftInput draft) {
        IPayload payload;
        var snapshot = this.snapshots.get(context.getId(), draft.documentId(), draft.snapshotId());
        if (snapshot != null && snapshot.confirms(draft)) {
            payload = new SuccessPayload(draft.id());
        } else {
            var messages = this.check(this.document(context, draft.documentId()), snapshot, draft.text(), true);
            if (messages.isEmpty()) {
                snapshot.saved(draft);
                changes.tryEmitNext(new ChangeDescription(ChangeKind.SEMANTIC_CHANGE, context.getId(), draft));
                payload = new SuccessPayload(draft.id());
            } else {
                payload = new ErrorPayload(draft.id(), String.join("\n", messages));
            }
        }
        return payload;
    }

    /**
     * Answers an input whose processing failed, so that the editor keeps the draft and stops waiting.
     */
    private IPayload failure(IInput input) {
        IPayload payload;
        if (input instanceof SaveTextualDraftInput) {
            payload = new ErrorPayload(input.id(), "The draft could not be saved because of an unexpected error. Copy your draft before discarding it.");
        } else {
            payload = new TextualDraftDiagnostics(input.id(), List.of("The draft could not be checked because of an unexpected error."));
        }
        return payload;
    }

    private Resource document(IEditingContext context, String documentId) {
        return this.objectSearchService.getObject(context, documentId).filter(Resource.class::isInstance).map(Resource.class::cast).orElse(null);
    }

    /**
     * Lists why the draft cannot be merged into the document, or merges it when saving and nothing prevents it.
     */
    private List<String> check(Resource document, TextualDraftSnapshots.Snapshot snapshot, String text, boolean save) {
        List<String> messages;
        if (document == null || this.readOnly.test(document)) {
            messages = List.of("The document is unavailable or read-only.");
        } else if (snapshot == null) {
            messages = List.of("The original model snapshot is unavailable. Copy your draft before discarding it.");
        } else if (snapshot.savedRequest() != null) {
            messages = List.of("This version has already been saved. Reopen the current model text.");
        } else {
            messages = this.merge(document, snapshot, text, save);
        }
        return messages;
    }

    /**
     * Prepares the merge of the draft from its snapshot and, when saving, applies it unless it is blocked or conflicts
     * with the current model.
     */
    private List<String> merge(Resource document, TextualDraftSnapshots.Snapshot snapshot, String text, boolean save) {
        var preparation = this.merger.prepareWithBaseline(snapshot.resources(), document.getResourceSet(), document.getURI(), snapshot.baseline(), text);
        List<String> messages = preparation.blockingDiagnostics();
        var session = preparation.session();
        if (session.isPresent()) {
            messages = session.get().pendingConflicts().stream().map(conflict -> "Conflicting model change: " + conflict.description()).toList();
            if (messages.isEmpty() && save) {
                messages = this.apply(document, session.get());
            }
        }
        return messages;
    }

    /**
     * Merges the draft into the document, restoring the document when the merge is incomplete or fails.
     */
    private List<String> apply(Resource document, SysMLMergeSession session) {
        var recorder = new ChangeRecorder(document);
        boolean complete = false;
        try {
            complete = session.mergeNonConflictingChanges().isComplete();
        } finally {
            var change = recorder.endRecording();
            recorder.dispose();
            if (!complete) {
                change.apply();
            }
        }
        List<String> messages = List.of();
        if (!complete) {
            messages = List.of("The draft could not be merged completely.");
        }
        return messages;
    }

    private List<String> diagnostics(SysMLParsingResult parsed) {
        return parsed.messages().stream().filter(message -> message.level() == MessageLevel.ERROR || message.level() == MessageLevel.WARNING)
                .map(Message::body).distinct().toList();
    }

    private ByteArrayInputStream stream(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
