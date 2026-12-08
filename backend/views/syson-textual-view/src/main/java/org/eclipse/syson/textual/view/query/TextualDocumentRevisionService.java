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

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.eclipse.sirius.web.domain.boundedcontexts.semanticdata.events.SemanticDataUpdatedEvent;
import org.eclipse.sirius.web.domain.boundedcontexts.semanticdata.services.api.ISemanticDataSearchService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

/**
 * Supplies the persisted model revision on connect and after each semantic update.
 *
 * @author cbrun
 */
@Service
public class TextualDocumentRevisionService {

    private final ISemanticDataSearchService semanticDataSearchService;

    private final Sinks.Many<Update> updates = Sinks.many().multicast().directBestEffort();

    /**
     * Creates a revision service backed by persisted semantic data.
     *
     * @param semanticDataSearchService
     *            reads the projects and documents persisted by Sirius Web.
     */
    public TextualDocumentRevisionService(ISemanticDataSearchService semanticDataSearchService) {
        this.semanticDataSearchService = Objects.requireNonNull(semanticDataSearchService);
    }

    /**
     * Reads the current revision and document list of a project.
     *
     * @param contextId
     *            the editing context identifier.
     * @return the persisted revision, or an empty revision when the project is unavailable.
     */
    public TextualProjectRevision getProjectRevision(String contextId) {
        return this.semanticDataSearchService.findById(UUID.fromString(contextId)).map(TextualProjectRevision::from)
                .orElseGet(() -> new TextualProjectRevision(null, List.of(), List.of()));
    }

    /**
     * Reads the persisted revision of one document.
     *
     * @param contextId
     *            the editing context identifier.
     * @param documentId
     *            the document identifier.
     * @return the revision timestamp, or {@code null} if the document is unavailable.
     */
    public String getRevision(String contextId, String documentId) {
        return this.getProjectRevision(contextId).documentRevision(documentId);
    }

    /**
     * Streams the initial project revision and subsequent committed updates for that project.
     *
     * @param contextId
     *            the editing context identifier.
     * @return the stream of project revisions, with consecutive duplicate revisions omitted.
     */
    public Flux<TextualProjectRevision> subscribe(String contextId) {
        UUID id = UUID.fromString(contextId);
        return Flux.merge(this.updates.asFlux().filter(event -> event.contextId().equals(id)).map(Update::revision),
                Mono.fromSupplier(() -> this.getProjectRevision(contextId)))
                .distinctUntilChanged();
    }

    /**
     * Publishes the updated project revision after the transaction commits.
     *
     * @param event
     *            the event describing the committed semantic data update.
     */
    @TransactionalEventListener
    public synchronized void onSemanticDataUpdated(SemanticDataUpdatedEvent event) {
        if (this.updates.currentSubscriberCount() > 0) {
            this.updates.tryEmitNext(new Update(event.semanticData().getId(), TextualProjectRevision.from(event.semanticData())));
        }
    }

    /** A committed revision and the editing context it belongs to. */
    private record Update(UUID contextId, TextualProjectRevision revision) {
    }
}
