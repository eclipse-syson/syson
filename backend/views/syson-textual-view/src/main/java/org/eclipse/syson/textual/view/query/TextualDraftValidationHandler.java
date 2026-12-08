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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.eclipse.emf.ecore.change.util.ChangeRecorder;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.sirius.components.collaborative.api.ChangeDescription;
import org.eclipse.sirius.components.collaborative.api.ChangeKind;
import org.eclipse.sirius.components.collaborative.api.IEditingContextEventHandler;
import org.eclipse.sirius.components.core.api.ErrorPayload;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IEditingContextPersistenceService;
import org.eclipse.sirius.components.core.api.IInput;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.core.api.IPayload;
import org.eclipse.sirius.components.core.api.IReadOnlyObjectPredicate;
import org.eclipse.sirius.components.core.api.SuccessPayload;
import org.eclipse.sirius.components.representations.Message;
import org.eclipse.sirius.components.representations.MessageLevel;
import org.eclipse.syson.sysml.services.SysMLParsingResult;
import org.eclipse.syson.sysml.services.SysMLParsingService;
import org.eclipse.syson.sysml.sync.SysMLMergePreparation;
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

    private final IEditingContextPersistenceService persistenceService;

    public TextualDraftValidationHandler(IObjectSearchService objectSearchService, SysMLParsingService parsingService, TextualDraftSnapshots snapshots, IReadOnlyObjectPredicate readOnly,
            IEditingContextPersistenceService persistenceService) {
        this.objectSearchService = Objects.requireNonNull(objectSearchService);
        this.parsingService = Objects.requireNonNull(parsingService);
        this.snapshots = Objects.requireNonNull(snapshots);
        this.readOnly = Objects.requireNonNull(readOnly);
        this.persistenceService = Objects.requireNonNull(persistenceService);
        this.merger = new SysMLTextualDraftMerger((context, text) -> {
            var parsed = this.parsingService.parseDocumentDraft(context, this.stream(text));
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
            messages = this.blockingMessages(this.prepare(document, snapshot, draft.text()));
        }
        return new TextualDraftDiagnostics(draft.id(), messages);
    }

    /**
     * Saves a draft once: a repeated request for a save that already succeeded is confirmed without merging again.
     */
    private IPayload save(Sinks.Many<ChangeDescription> changes, IEditingContext context, SaveTextualDraftInput draft) {
        var savedText = this.snapshots.savedText(draft);
        IPayload result;
        if (savedText == null) {
            result = this.saveNewDraft(changes, context, draft);
        } else if (savedText.equals(draft.text())) {
            result = new SuccessPayload(draft.id());
        } else {
            result = new ErrorPayload(draft.id(), "This save request already saved different text.");
        }
        return result;
    }

    private IPayload saveNewDraft(Sinks.Many<ChangeDescription> changes, IEditingContext context, SaveTextualDraftInput draft) {
        var document = this.document(context, draft.documentId());
        var snapshot = this.snapshots.get(context.getId(), draft.documentId(), draft.snapshotId());
        var preparation = this.prepare(document, snapshot, draft.text());
        var messages = this.blockingMessages(preparation);
        if (!messages.isEmpty()) {
            return new ErrorPayload(draft.id(), String.join("\n", messages));
        }
        return this.applyAndAcknowledge(changes, context, draft, document, preparation.session().orElseThrow());
    }

    private IPayload applyAndAcknowledge(Sinks.Many<ChangeDescription> changes, IEditingContext context, SaveTextualDraftInput draft, Resource document, SysMLMergeSession session) {
        var result = this.apply(document, session, context, draft);
        if (!result.complete()) {
            return new ErrorPayload(draft.id(), "The draft could not be merged completely.");
        }
        this.snapshots.recordSave(draft);
        if (result.changed()) {
            changes.tryEmitNext(new ChangeDescription(ChangeKind.SEMANTIC_CHANGE, context.getId(), new TextualSavePersistenceService.PersistedSave(draft.id())));
        }
        return new SuccessPayload(draft.id());
    }

    /**
     * Answers an input whose processing failed, so that the editor keeps the draft and stops waiting.
     */
    private IPayload failure(IInput input) {
        IPayload payload;
        if (input instanceof SaveTextualDraftInput) {
            payload = new ErrorPayload(input.id(), "The draft could not be saved because of an unexpected error. Your draft is kept. Try saving again.");
        } else {
            payload = new TextualDraftDiagnostics(input.id(), List.of("The draft could not be checked because of an unexpected error."));
        }
        return payload;
    }

    private Resource document(IEditingContext context, String documentId) {
        return this.objectSearchService.getObject(context, documentId).filter(Resource.class::isInstance).map(Resource.class::cast).orElse(null);
    }

    /** Checks whether the document and its merge base are available before comparing the draft. */
    private SysMLMergePreparation prepare(Resource document, TextualDraftSnapshots.Snapshot snapshot, String text) {
        String unavailable = null;
        if (document == null || this.readOnly.test(document)) {
            unavailable = "The document is unavailable or read-only.";
        } else if (snapshot == null) {
            unavailable = "The original model snapshot is unavailable. Copy your draft before discarding it.";
        }
        if (unavailable != null) {
            return new SysMLMergePreparation(List.of(unavailable), Optional.empty());
        }
        return this.merger.prepareWithBaseline(snapshot.resources(), document.getResourceSet(), document.getURI(), snapshot.baseline(), text);
    }

    private List<String> blockingMessages(SysMLMergePreparation preparation) {
        return preparation.session()
                .map(session -> session.pendingConflicts().stream().map(conflict -> "Conflicting model change: " + conflict.description()).toList())
                .orElseGet(preparation::blockingDiagnostics);
    }

    /** Applies the merge and persists it on the editing-context thread, rolling back a failed save. */
    private MergeResult apply(Resource document, SysMLMergeSession session, IEditingContext context, SaveTextualDraftInput draft) {
        var recorder = new ChangeRecorder(document.getResourceSet());
        List<Runnable> updateWording = new ArrayList<>();
        boolean saved = false;
        try {
            var report = session.mergeNonConflictingChanges(updateWording::add);
            if (!report.isComplete()) {
                return new MergeResult(false, false);
            }
            boolean changed = !report.merged().isEmpty() || !report.overridden().isEmpty();
            if (changed) {
                this.persistenceService.persist(draft, context);
            }
            saved = true;
            return new MergeResult(true, changed);
        } finally {
            var change = recorder.endRecording();
            recorder.dispose();
            if (saved) {
                updateWording.forEach(Runnable::run);
            } else {
                change.apply();
            }
        }
    }

    /** Whether the merge completed and whether it applied any model changes. */
    private record MergeResult(boolean complete, boolean changed) {
    }

    private List<String> diagnostics(SysMLParsingResult parsed) {
        return parsed.messages().stream().filter(message -> message.level() == MessageLevel.ERROR || message.level() == MessageLevel.WARNING)
                .map(Message::body).distinct().toList();
    }

    private ByteArrayInputStream stream(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
