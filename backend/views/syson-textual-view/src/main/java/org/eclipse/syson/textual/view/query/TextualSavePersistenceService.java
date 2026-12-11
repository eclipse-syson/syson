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

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import org.eclipse.sirius.components.collaborative.api.ChangeDescription;
import org.eclipse.sirius.components.collaborative.api.ChangeKind;
import org.eclipse.sirius.components.collaborative.editingcontext.api.IChangeDescriptionListener;
import org.eclipse.sirius.components.collaborative.editingcontext.api.IInputDispatcher;
import org.eclipse.sirius.components.core.api.ErrorPayload;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IEditingContextPersistenceService;
import org.eclipse.sirius.components.core.api.IInput;
import org.eclipse.sirius.components.core.api.IPayload;
import org.eclipse.sirius.components.events.ICause;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import reactor.core.publisher.Sinks;

/**
 * Saves document lifecycle changes before cleanup and refresh, and reports rollback to the mutation caller.
 *
 * @author cbrun
 */
@Primary
@Service
public class TextualSavePersistenceService implements IEditingContextPersistenceService, IChangeDescriptionListener, IInputDispatcher {

    private final IEditingContextPersistenceService stockPersistence;
    private final IChangeDescriptionListener stockListener;
    private final IInputDispatcher stockDispatcher;
    private final TextualDocumentPersistenceService documents;
    private final ThreadLocal<SaveDecision> saveDecision = new ThreadLocal<>();
    private final ThreadLocal<Consumer<ErrorPayload>> failure = new ThreadLocal<>();
    private final Logger logger = LoggerFactory.getLogger(TextualSavePersistenceService.class);

    /**
     * Wraps the Sirius Web lifecycle while keeping ordinary semantic edits on the stock path.
     */
    public TextualSavePersistenceService(@Qualifier("editingContextPersistenceService") IEditingContextPersistenceService stockPersistence,
            @Lazy @Qualifier("changeDescriptionConsumerOrchestrator") IChangeDescriptionListener stockListener,
            @Lazy @Qualifier("inputDispatcher") IInputDispatcher stockDispatcher,
            TextualDocumentPersistenceService documents) {
        this.stockPersistence = Objects.requireNonNull(stockPersistence);
        this.stockListener = Objects.requireNonNull(stockListener);
        this.stockDispatcher = Objects.requireNonNull(stockDispatcher);
        this.documents = Objects.requireNonNull(documents);
    }

    /**
     * Forwards the mutation payload after the synchronous change listeners have had a chance to roll back.
     */
    @Override
    public void dispatch(ExecutorService executor, Sinks.One<IPayload> payload, Sinks.Many<Boolean> canBeDisposed,
            Sinks.Many<ChangeDescription> changes, IEditingContext context, IInput input) {
        Sinks.One<IPayload> pending = Sinks.one();
        var error = new AtomicReference<ErrorPayload>();
        this.failure.set(value -> {
            if (input.id().equals(value.id())) {
                error.set(value);
            }
        });
        try {
            this.stockDispatcher.dispatch(executor, pending, canBeDisposed, changes, context, input);
        } finally {
            this.failure.remove();
            if (error.get() != null) {
                payload.tryEmitValue(error.get());
            } else {
                pending.asMono().subscribe(payload::tryEmitValue, payload::tryEmitError, payload::tryEmitEmpty);
            }
        }
    }

    /**
     * Persists document changes before the standard listener can delete dangling representations.
     */
    @Override
    @SuppressWarnings("checkstyle:IllegalCatch")
    public void onChange(Sinks.Many<IPayload> payload, Sinks.Many<Boolean> canBeDisposed, IEditingContext context, ChangeDescription change) {
        var cause = change.getCause();
        if (!ChangeKind.SEMANTIC_CHANGE.equals(change.getKind()) || cause instanceof PersistedSave) {
            this.stockListener.onChange(payload, canBeDisposed, context, change);
            return;
        }
        try {
            boolean saved = this.documents.hasDocumentChange(context) && this.documents.persistChangedDocuments(cause, context);
            this.saveDecision.set(new SaveDecision(context, cause, saved));
        } catch (RuntimeException exception) {
            this.documents.rollback(cause, context);
            this.saveDecision.set(new SaveDecision(context, cause, true));
            var error = new ErrorPayload(cause.id(), "The document change could not be saved.");
            var report = this.failure.get();
            if (report != null) {
                report.accept(error);
            }
            payload.tryEmitNext(error);
            this.logger.atError().setMessage("Could not save document change {}").addArgument(cause.id()).setCause(exception).log();
        }
        try {
            this.stockListener.onChange(payload, canBeDisposed, context, change);
        } finally {
            this.saveDecision.remove();
        }
    }

    /**
     * Saves direct calls and delegates dispatches that did not require early persistence.
     */
    @Override
    public void persist(ICause cause, IEditingContext context) {
        if (cause instanceof PersistedSave) {
            return;
        }
        var decision = this.saveDecision.get();
        boolean saved;
        if (decision != null && decision.context() == context && decision.cause() == cause) {
            saved = decision.saved();
        } else {
            saved = this.documents.persistChangedDocuments(cause, context);
        }
        if (!saved) {
            this.stockPersistence.persist(cause, context);
        }
    }

    /** The result of early persistence for one change notification. */
    private record SaveDecision(IEditingContext context, ICause cause, boolean saved) {
    }

    /** The cause of a refresh for a textual change that is already committed. */
    public record PersistedSave(UUID id) implements ICause {
    }
}
