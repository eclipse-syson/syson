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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IEditingContextPersistenceService;
import org.eclipse.sirius.components.core.api.IEditingContextProcessor;
import org.eclipse.sirius.components.core.api.IIdentityService;
import org.eclipse.sirius.components.emf.ResourceMetadataAdapter;
import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.sirius.components.events.ICause;
import org.eclipse.sirius.web.application.UUIDParser;
import org.eclipse.sirius.web.application.editingcontext.services.api.IEditingContextPersistenceFilter;
import org.eclipse.syson.textual.view.description.TextualViewDescription;
import org.eclipse.syson.textual.view.handlers.TextualViewCreationService;
import org.eclipse.syson.textual.view.query.TextualDocumentUndoRedo.DocumentHeader;
import org.eclipse.syson.textual.view.query.TextualDocumentUndoRedo.HeaderChange;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Saves document headers and textual view metadata in the same transaction.
 *
 * @author arichard
 */
@Service
public class TextualDocumentPersistenceService implements IEditingContextProcessor {

    private final TextualViewDescription textualViewDescription = new TextualViewDescription();

    private final IEditingContextPersistenceService delegate;
    private final TextualViewCreationService metadataService;
    private final IIdentityService identityService;
    private final TextualDocumentUndoRedo undoRedo;
    private final List<IEditingContextPersistenceFilter> persistenceFilters;
    private final TransactionTemplate transaction;

    /** Configures document persistence and its undo integration. */
    public TextualDocumentPersistenceService(@Qualifier("editingContextPersistenceService") IEditingContextPersistenceService delegate,
            TextualViewCreationService metadataService, IIdentityService identityService, TextualDocumentUndoRedo undoRedo,
            List<IEditingContextPersistenceFilter> persistenceFilters, PlatformTransactionManager transactionManager) {
        this.delegate = Objects.requireNonNull(delegate);
        this.metadataService = Objects.requireNonNull(metadataService);
        this.identityService = Objects.requireNonNull(identityService);
        this.undoRedo = Objects.requireNonNull(undoRedo);
        this.persistenceFilters = List.copyOf(persistenceFilters);
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** Captures the already persisted state of a newly loaded editing context. */
    @Override
    public void postProcess(IEditingContext context) {
        if (context instanceof IEMFEditingContext emfContext) {
            var tracker = this.tracker(emfContext);
            var headers = this.headers(emfContext);
            tracker.committed(headers, Map.of(), tracker.revision());
        }
    }

    /** Checks whether a dispatch requires a full document comparison. */
    boolean hasDocumentChange(IEditingContext context) {
        return context instanceof IEMFEditingContext emfContext && this.tracker(emfContext).hasChanges();
    }

    /** Saves document lifecycle changes before cleanup and registers the committed state for undo. */
    public boolean persistChangedDocuments(ICause cause, IEditingContext context) {
        if (context instanceof IEMFEditingContext emfContext) {
            return new UUIDParser().parse(context.getId()).map(id -> this.persistChangedDocuments(cause, emfContext, id)).orElse(false);
        }
        return false;
    }

    /** Commits the document, metadata, and undo snapshot as one lifecycle operation. */
    private boolean persistChangedDocuments(ICause cause, IEMFEditingContext context, UUID semanticDataId) {
        var tracker = this.tracker(context);
        long revision = tracker.revision();
        var headers = this.headers(context);
        var current = this.eligibleNames(headers);
        var previous = this.eligibleNames(tracker.savedHeaders());
        var changedIds = new LinkedHashSet<>(previous.keySet());
        changedIds.addAll(current.keySet());
        changedIds.removeIf(id -> Objects.equals(previous.get(id), current.get(id)));
        var deltas = this.headerChanges(tracker.savedHeaders(), headers);
        if (changedIds.isEmpty() && deltas.isEmpty()) {
            tracker.markInspected(revision);
            return false;
        }

        return Boolean.TRUE.equals(this.transaction.execute(status -> {
            if (!changedIds.isEmpty() && !this.metadataService.lockSemanticData(semanticDataId)) {
                return false;
            }
            this.delegate.persist(cause, context);
            var removedViews = this.synchronizeViews(cause, context, semanticDataId, tracker, previous, current, changedIds);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    tracker.committed(headers, removedViews, revision);
                    TextualDocumentPersistenceService.this.undoRedo.record(cause, context, deltas.stream()
                            .filter(delta -> delta.before() != null && delta.before().eligible() || delta.after() != null && delta.after().eligible()).toList());
                }
            });
            return true;
        }));
    }

    /** Applies changed textual views while the document save transaction is open. */
    private Map<String, UUID> synchronizeViews(ICause cause, IEMFEditingContext context, UUID semanticDataId,
            TextualDocumentChangeTracker tracker, Map<String, String> previous, Map<String, String> current, Set<String> changedIds) {
        if (changedIds.isEmpty()) {
            return tracker.removedViews();
        }
        return this.metadataService.synchronize(cause, context, semanticDataId, previous, current, changedIds, tracker.removedViews());
    }

    /** Restores the last committed headers after an early persistence failure. */
    void rollback(ICause cause, IEditingContext context) {
        if (context instanceof IEMFEditingContext emfContext) {
            this.undoRedo.rollback(cause, context, this.headerChanges(this.tracker(emfContext).savedHeaders(), this.headers(emfContext)));
        }
    }

    /** Finds or attaches the tracker and committed snapshot shared for the lifetime of the resource set. */
    private TextualDocumentChangeTracker tracker(IEMFEditingContext context) {
        var resourceSet = context.getDomain().getResourceSet();
        var tracker = (TextualDocumentChangeTracker) EcoreUtil.getExistingAdapter(resourceSet, TextualDocumentChangeTracker.class);
        if (tracker == null) {
            tracker = new TextualDocumentChangeTracker();
            resourceSet.eAdapters().add(tracker);
        }
        return tracker;
    }

    /** Captures document headers from a shallow resource-list snapshot because persistence filters may load new resources. */
    private Map<Resource, DocumentHeader> headers(IEMFEditingContext context) {
        var headers = new LinkedHashMap<Resource, DocumentHeader>();
        var resources = List.copyOf(context.getDomain().getResourceSet().getResources());
        for (int index = 0; index < resources.size(); index++) {
            var resource = resources.get(index);
            if (IEMFEditingContext.RESOURCE_SCHEME.equals(resource.getURI().scheme()) && this.persistenceFilters.stream().allMatch(filter -> filter.shouldPersist(resource))) {
                int position = index;
                new UUIDParser().parse(this.identityService.getId(resource)).ifPresent(id -> {
                    var metadata = resource.eAdapters().stream().filter(ResourceMetadataAdapter.class::isInstance)
                            .map(ResourceMetadataAdapter.class::cast).findFirst();
                    headers.put(resource, new DocumentHeader(resource, position, id.toString(), metadata,
                            metadata.map(ResourceMetadataAdapter::getName).orElse(""), this.textualViewDescription.isEligible(resource)));
                });
            }
        }
        return headers;
    }

    /** Reads the subset of headers that can own textual views. */
    private Map<String, String> eligibleNames(Map<Resource, DocumentHeader> headers) {
        return headers.values().stream().filter(DocumentHeader::eligible).collect(Collectors.toMap(DocumentHeader::id, DocumentHeader::name));
    }

    /** Records only added, removed, or renamed resources, independently of root eligibility. */
    private List<HeaderChange> headerChanges(Map<Resource, DocumentHeader> previous, Map<Resource, DocumentHeader> current) {
        var changes = new ArrayList<HeaderChange>();
        previous.forEach((resource, before) -> {
            var after = current.get(resource);
            if (after == null || !before.name().equals(after.name())) {
                changes.add(new HeaderChange(resource, before, after));
            }
        });
        current.forEach((resource, after) -> {
            if (!previous.containsKey(resource)) {
                changes.add(new HeaderChange(resource, null, after));
            }
        });
        return changes;
    }
}
