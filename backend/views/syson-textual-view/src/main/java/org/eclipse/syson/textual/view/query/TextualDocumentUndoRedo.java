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
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.sirius.components.collaborative.representations.change.IRepresentationChange;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.emf.ResourceMetadataAdapter;
import org.eclipse.sirius.components.events.ICause;
import org.eclipse.sirius.web.application.editingcontext.EditingContext;
import org.eclipse.sirius.web.application.undo.dto.RedoInput;
import org.eclipse.sirius.web.application.undo.dto.UndoInput;
import org.eclipse.sirius.web.application.undo.services.api.IRepresentationChangeHandler;
import org.springframework.stereotype.Service;

/**
 * Adds resource membership and names to Sirius Web's EObject undo history.
 *
 * @author arichard
 */
@Service
public class TextualDocumentUndoRedo implements IRepresentationChangeHandler {

    /** Records committed header changes alongside the platform's semantic change. */
    void record(ICause cause, IEditingContext context, List<HeaderChange> deltas) {
        if (context instanceof EditingContext editingContext && !deltas.isEmpty() && !(cause instanceof UndoInput || cause instanceof RedoInput)) {
            var history = editingContext.getInputId2RepresentationChanges();
            var changes = new ArrayList<>(history.getOrDefault(cause.id(), List.of()));
            changes.add(new DocumentChange(cause.id(), context.getId(), deltas));
            history.put(cause.id(), changes);
        }
    }

    /** Checks whether the input has recorded header changes. */
    @Override
    public boolean canHandle(UUID inputId, IEditingContext context) {
        return context instanceof EditingContext editingContext && this.changes(inputId, editingContext).findAny().isPresent();
    }

    /** Restores the document state from before the operation. */
    @Override
    public void undo(UUID inputId, IEditingContext context) {
        this.apply(inputId, context, true);
    }

    /** Reapplies the document state from after the operation. */
    @Override
    public void redo(UUID inputId, IEditingContext context) {
        this.apply(inputId, context, false);
    }

    /** Rolls back live model changes and restores the committed document headers. */
    void rollback(ICause cause, IEditingContext context, List<HeaderChange> deltas) {
        if (context instanceof EditingContext editingContext) {
            UUID historyId = switch (cause) {
                case UndoInput undo -> undo.inputId();
                case RedoInput redo -> redo.inputId();
                default -> null;
            };
            if (historyId != null) {
                var change = editingContext.getInputId2change().get(historyId);
                if (change != null) {
                    change.applyAndReverse();
                }
            } else {
                var change = editingContext.getChangeRecorder().endRecording();
                if (change != null) {
                    change.apply();
                }
            }
            this.restore(editingContext, deltas, true);
        }
    }

    /** Restores the requested side of an operation's history. */
    private void apply(UUID inputId, IEditingContext context, boolean before) {
        if (context instanceof EditingContext editingContext) {
            this.changes(inputId, editingContext).forEach(change -> this.restore(editingContext, change.deltas(), before));
        }
    }

    /** Finds the document entries in the shared representation history. */
    private Stream<DocumentChange> changes(UUID inputId, EditingContext context) {
        return context.getInputId2RepresentationChanges().getOrDefault(inputId, List.of()).stream()
                .filter(DocumentChange.class::isInstance).map(DocumentChange.class::cast);
    }

    /** Applies removals before insertions, then restores names and positions in document order. */
    private void restore(EditingContext context, List<HeaderChange> deltas, boolean before) {
        var resources = context.getDomain().getResourceSet().getResources();
        deltas.stream().filter(delta -> delta.header(before) == null).map(HeaderChange::resource).forEach(resources::remove);
        deltas.stream().map(delta -> delta.header(before)).filter(Objects::nonNull).sorted(Comparator.comparingInt(DocumentHeader::index)).forEach(header -> {
            if (!resources.contains(header.resource())) {
                resources.add(Math.min(header.index(), resources.size()), header.resource());
            }
            header.metadata().ifPresent(metadata -> metadata.setName(header.name()));
        });
    }

    /** A resource header that can be restored without replacing its model objects. */
    public record DocumentHeader(Resource resource, int index, String id, Optional<ResourceMetadataAdapter> metadata, String name, boolean eligible) {

        /** Checks the retained adapter directly for names changed without a resource notification. */
        boolean isRenamed() {
            return this.metadata.isPresent() && !this.name.equals(this.metadata.get().getName());
        }
    }

    /** A change to a resource's membership or name. */
    public record HeaderChange(Resource resource, DocumentHeader before, DocumentHeader after) {

        /** Selects the header to restore. */
        DocumentHeader header(boolean restoreBefore) {
            if (restoreBefore) {
                return this.before;
            }
            return this.after;
        }
    }

    /** The document header changes associated with a Sirius Web mutation. */
    private record DocumentChange(UUID inputId, String representationId, List<HeaderChange> deltas) implements IRepresentationChange {
    }
}
