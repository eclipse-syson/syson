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

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.sirius.components.collaborative.api.IRepresentationMetadataPersistenceService;
import org.eclipse.sirius.components.core.RepresentationMetadata;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IIdentityService;
import org.eclipse.sirius.components.emf.ResourceMetadataAdapter;
import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.sirius.components.events.ICause;
import org.eclipse.sirius.web.application.UUIDParser;
import org.eclipse.sirius.web.application.library.services.LibraryMetadataAdapter;
import org.eclipse.sirius.web.core.domain.results.Failure;
import org.eclipse.sirius.web.domain.boundedcontexts.representationdata.RepresentationIconURL;
import org.eclipse.sirius.web.domain.boundedcontexts.representationdata.services.api.IRepresentationMetadataDeletionService;
import org.eclipse.sirius.web.domain.boundedcontexts.representationdata.services.api.IRepresentationMetadataSearchService;
import org.eclipse.sirius.web.domain.boundedcontexts.representationdata.services.api.IRepresentationMetadataUpdateService;
import org.eclipse.sirius.web.domain.boundedcontexts.semanticdata.SemanticData;
import org.eclipse.syson.textual.view.description.TextualViewDescription;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.jdbc.core.mapping.AggregateReference;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Maintains textual view metadata for persisted documents.
 *
 * @author arichard
 */
@Service
public class TextualViewCreationService {

    private final IRepresentationMetadataPersistenceService metadataPersistenceService;

    private final IRepresentationMetadataSearchService metadataSearchService;

    private final IIdentityService identityService;

    private final IRepresentationMetadataUpdateService metadataUpdateService;

    private final IRepresentationMetadataDeletionService metadataDeletionService;

    private final JdbcClient jdbcClient;

    private final boolean enabled;

    /**
     * Creates the service for storing document views.
     */
    public TextualViewCreationService(IRepresentationMetadataPersistenceService metadataPersistenceService, IRepresentationMetadataSearchService metadataSearchService,
            IIdentityService identityService, IRepresentationMetadataUpdateService metadataUpdateService,
            IRepresentationMetadataDeletionService metadataDeletionService, JdbcClient jdbcClient, @Value("${org.eclipse.syson.textual.representation.enabled:true}") boolean enabled) {
        this.metadataPersistenceService = Objects.requireNonNull(metadataPersistenceService);
        this.metadataSearchService = Objects.requireNonNull(metadataSearchService);
        this.identityService = Objects.requireNonNull(identityService);
        this.metadataUpdateService = Objects.requireNonNull(metadataUpdateService);
        this.metadataDeletionService = Objects.requireNonNull(metadataDeletionService);
        this.jdbcClient = Objects.requireNonNull(jdbcClient);
        this.enabled = enabled;
    }

    /**
     * Returns the existing textual view or saves its metadata. Text is generated when the view is opened.
     */
    @Transactional
    public Optional<CreationResult> getOrCreate(ICause cause, IEditingContext editingContext, Resource document) {
        return new UUIDParser().parse(editingContext.getId()).filter(this::lockSemanticData)
                .flatMap(semanticDataId -> this.getOrCreateLocked(cause, editingContext, semanticDataId, document));
    }

    /**
     * Finds or creates the view while holding the semantic data lock.
     */
    private Optional<CreationResult> getOrCreateLocked(ICause cause, IEditingContext editingContext, UUID semanticDataId, Resource document) {
        String documentId = this.identityService.getId(document);
        String persistedName = this.persistedNames(semanticDataId, Set.of(documentId)).get(documentId);
        if (IEMFEditingContext.RESOURCE_SCHEME.equals(document.getURI().scheme()) && persistedName == null
                && document.eAdapters().stream().noneMatch(LibraryMetadataAdapter.class::isInstance)) {
            return Optional.empty();
        }
        var existing = this.metadataSearchService.findAllRepresentationMetadataBySemanticDataAndTargetObjectId(AggregateReference.to(semanticDataId), documentId).stream()
                .filter(candidate -> TextualViewDescription.ID.equals(candidate.getDescriptionId()))
                .findFirst();

        return Optional.of(existing.map(stored -> {
            var metadata = RepresentationMetadata.newRepresentationMetadata(stored.getRepresentationMetadataId().toString())
                    .kind(stored.getKind())
                    .label(stored.getLabel())
                    .descriptionId(stored.getDescriptionId())
                    .iconURLs(stored.getIconURLs().stream().map(RepresentationIconURL::url).toList())
                    .build();
            return new CreationResult(metadata, false);
        }).orElseGet(() -> {
            String name = Optional.ofNullable(persistedName).orElseGet(() -> document.eAdapters().stream().filter(ResourceMetadataAdapter.class::isInstance)
                    .map(ResourceMetadataAdapter.class::cast).map(ResourceMetadataAdapter::getName).findFirst().orElse(document.getURI().lastSegment()));
            return new CreationResult(this.create(cause, editingContext, documentId, name, this.defaultViewId(documentId)), true);
        }));
    }

    /**
     * Serializes document lifecycle updates and explicit opens across editing contexts and server instances.
     * The caller holds a transaction until it has finished reading and writing metadata.
     */
    public boolean lockSemanticData(UUID semanticDataId) {
        return this.jdbcClient.sql("SELECT id FROM semantic_data WHERE id = :id FOR UPDATE")
                .param("id", semanticDataId)
                .query(UUID.class).optional().isPresent();
    }

    /**
     * Synchronizes changed document identities and names against the rows written by editing-context persistence.
     * The caller holds the semantic data lock in the same transaction as the document save.
     * A failed label update aborts the transaction so the document and its textual view retain the same name.
     */
    public Map<String, UUID> synchronize(ICause cause, IEditingContext editingContext, UUID semanticDataId, Map<String, String> previous,
            Map<String, String> current, Set<String> changedIds, Map<String, UUID> removedViews) {
        var semanticData = AggregateReference.<SemanticData, UUID>to(semanticDataId);
        var documents = this.persistedNames(semanticDataId, changedIds);
        var metadataByTarget = this.metadataForDocuments(semanticData, changedIds).stream()
                .filter(metadata -> TextualViewDescription.ID.equals(metadata.getDescriptionId()))
                .filter(metadata -> changedIds.contains(metadata.getTargetObjectId()))
                .collect(Collectors.groupingBy(metadata -> metadata.getTargetObjectId()));

        var removedViewIds = new LinkedHashMap<>(removedViews);
        for (String id : changedIds) {
            var views = metadataByTarget.getOrDefault(id, List.of());
            String savedName = documents.get(id);
            if (!current.containsKey(id)) {
                views.stream().findFirst().ifPresent(view -> {
                    if (!view.getRepresentationMetadataId().equals(this.defaultViewId(id))) {
                        removedViewIds.put(id, view.getRepresentationMetadataId());
                    }
                });
                // Sirius Web reports a missing row as a deletion failure. The row is already absent in that case.
                views.forEach(view -> this.metadataDeletionService.delete(cause, semanticData, view.getRepresentationMetadataId()));
            } else if (savedName == null) {
                throw new IllegalStateException("Could not save textual view for unpersisted document " + id);
            } else if (views.isEmpty() && this.enabled) {
                var viewId = removedViewIds.getOrDefault(id, this.defaultViewId(id));
                this.create(cause, editingContext, id, savedName, viewId);
                removedViewIds.remove(id);
            } else if (!Objects.equals(previous.get(id), savedName)) {
                views.stream().filter(view -> !savedName.equals(view.getLabel()))
                        .forEach(view -> {
                            var result = this.metadataUpdateService.updateLabel(cause, semanticData, view.getRepresentationMetadataId(), savedName);
                            if (result instanceof Failure<?> failure) {
                                throw new IllegalStateException("Could not rename textual view " + view.getRepresentationMetadataId() + ": " + failure.message());
                            }
                        });
            }
        }
        return Map.copyOf(removedViewIds);
    }

    /** Uses a target lookup for one document and batches bulk changes. */
    private List<org.eclipse.sirius.web.domain.boundedcontexts.representationdata.RepresentationMetadata> metadataForDocuments(
            AggregateReference<SemanticData, UUID> semanticData, Set<String> documentIds) {
        if (documentIds.size() == 1) {
            return this.metadataSearchService.findAllRepresentationMetadataBySemanticDataAndTargetObjectId(semanticData, documentIds.iterator().next());
        }
        return this.metadataSearchService.findAllRepresentationMetadataBySemanticData(semanticData);
    }

    /** Reads persisted names in one query without loading document content. */
    private Map<String, String> persistedNames(UUID semanticDataId, Set<String> documentIds) {
        var ids = documentIds.stream().flatMap(id -> new UUIDParser().parse(id).stream()).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return this.jdbcClient.sql("SELECT id, name FROM document WHERE semantic_data_id = :id AND id IN (:documentIds)")
                .param("id", semanticDataId).param("documentIds", ids)
                .query((row, index) -> Map.entry(row.getObject("id", UUID.class).toString(), row.getString("name")))
                .list().stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /**
     * Persists a metadata-only representation with a stable identity for redo and restoration.
     */
    private RepresentationMetadata create(ICause cause, IEditingContext editingContext, String documentId, String name, UUID viewId) {
        var metadata = RepresentationMetadata.newRepresentationMetadata(viewId.toString())
                .kind(TextualViewDescription.KIND)
                .label(name)
                .descriptionId(TextualViewDescription.ID)
                .iconURLs(List.of())
                .build();
        this.metadataPersistenceService.save(cause, editingContext, metadata, documentId);
        return metadata;
    }

    /**
     * Derives a stable identity within a project for a new view.
     */
    private UUID defaultViewId(String documentId) {
        return UUID.nameUUIDFromBytes((TextualViewDescription.ID + ":" + documentId).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * The persisted view and whether this call created it.
     */
    public record CreationResult(RepresentationMetadata metadata, boolean created) {
    }
}
