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

import java.io.Serial;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.metamodel.services.textual.ImportedText;
import org.eclipse.syson.sysml.metamodel.util.ElementUtil;
import org.eclipse.syson.sysml.sync.SysMLTextualDraftMerger.Baseline;
import org.springframework.stereotype.Service;

/**
 * Keeps merge bases and save receipts for textual editors. Opening the same document again reuses its merge base.
 *
 * @author cbrun
 */
@Service
public class TextualDraftSnapshots {

    public static final int CAPACITY = 128;

    private static final long MODEL_CAPACITY = 500_000;

    private final long modelCapacity;

    private final LinkedHashMap<ProjectRevision, ModelBase> models = new LinkedHashMap<>(16, 0.75f, true);

    private final Map<String, DocumentBase> documents = new LeastRecentlyUsed<>(CAPACITY);

    private final Map<SaveRequest, String> receipts = new LeastRecentlyUsed<>(CAPACITY);

    /**
     * The saves accepted in each editing context. A save that only changes wording, such as an added {@code ref}, keeps
     * the persisted revision: counting saves tells the model it leaves from the one copied before it. One counter per
     * project is kept, since forgetting one could pair a later text with a copy taken before a save.
     */
    private final Map<String, Long> saves = new HashMap<>();

    private long modelSize;

    public TextualDraftSnapshots() {
        this(MODEL_CAPACITY);
    }

    public TextualDraftSnapshots(long modelCapacity) {
        this.modelCapacity = modelCapacity;
    }

    /** Copies a new model revision while the editing context is stable. Registers document text after rendering. */
    public Function<String, String> prepare(String contextId, String revision, String documentId, Resource document) {
        ProjectRevision key;
        ModelBase existing;
        synchronized (this) {
            key = new ProjectRevision(contextId, Objects.requireNonNullElseGet(revision, () -> UUID.randomUUID().toString()), this.saves.getOrDefault(contextId, 0L));
            existing = this.models.get(key);
        }
        if (existing == null) {
            existing = this.copyModel(document);
        }
        if (existing.objectCount() > this.modelCapacity) {
            return text -> null;
        }
        ModelBase captured = existing;
        synchronized (this) {
            this.retainModel(key, captured);
        }
        return text -> this.register(key, captured, documentId, text);
    }

    private ModelBase copyModel(Resource document) {
        var snapshot = new ResourceSetImpl();
        var copier = new EcoreUtil.Copier(false, true);
        for (Resource resource : document.getResourceSet().getResources()) {
            if (resource == document || (!ElementUtil.isStandardLibraryResource(resource) && resource.getContents().stream().anyMatch(Element.class::isInstance))) {
                var copy = new XMIResourceImpl(resource.getURI());
                copy.getContents().addAll(copier.copyAll(resource.getContents()));
                snapshot.getResources().add(copy);
            }
        }
        copier.copyReferences();
        // A save tells an added or removed ref from the keywords of the snapshot.
        new ImportedText().copyKeywords(copier);
        return new ModelBase(snapshot, copier.size());
    }

    private synchronized String register(ProjectRevision revision, ModelBase captured, String documentId, String text) {
        this.retainModel(revision, captured);
        var existing = this.documents.entrySet().stream()
                .filter(entry -> entry.getValue().matches(revision, documentId, text))
                .map(Map.Entry::getKey).findFirst();
        if (existing.isPresent()) {
            this.documents.get(existing.get());
            return existing.get();
        }
        String id = UUID.randomUUID().toString();
        this.documents.put(id, new DocumentBase(revision, documentId, text, new Baseline(text)));
        return id;
    }

    private void retainModel(ProjectRevision revision, ModelBase captured) {
        if (this.models.putIfAbsent(revision, captured) == null) {
            this.modelSize += captured.objectCount();
        }
        while (this.models.size() > CAPACITY || this.modelSize > this.modelCapacity) {
            var evicted = this.models.pollFirstEntry();
            this.modelSize -= evicted.getValue().objectCount();
            this.documents.values().removeIf(document -> document.revision().equals(evicted.getKey()));
        }
    }

    public synchronized Snapshot get(String contextId, String documentId, String id) {
        var document = this.documents.get(id);
        if (document == null || !document.revision().contextId().equals(contextId) || !document.documentId().equals(documentId)) {
            return null;
        }
        return new Snapshot(this.models.get(document.revision()).resources(), document.baseline());
    }

    public synchronized String savedText(SaveTextualDraftInput input) {
        return this.receipts.get(new SaveRequest(input.editingContextId(), input.documentId(), input.snapshotId(), input.id()));
    }

    /**
     * Records an accepted save: a repeated request is confirmed without merging again, and the next document shown is
     * compared with a new copy of the model, which has the wording the save changed. The copies of drafts already open
     * stay as they are.
     */
    public synchronized void recordSave(SaveTextualDraftInput input) {
        this.receipts.put(new SaveRequest(input.editingContextId(), input.documentId(), input.snapshotId(), input.id()), input.text());
        this.saves.merge(input.editingContextId(), 1L, Long::sum);
    }

    /** Holds a shared model and a baseline parsed on the editing context thread. */
    public record Snapshot(ResourceSet resources, Baseline baseline) {
    }

    /** The identity of one persisted project revision, and of the saves that changed its wording only. */
    private record ProjectRevision(String contextId, String revision, long saves) {
    }

    /** A detached model shared by the document baselines of that revision. */
    private record ModelBase(ResourceSet resources, int objectCount) {
    }

    /** Binds a baseline to its original document and project revision. */
    private record DocumentBase(ProjectRevision revision, String documentId, String text, Baseline baseline) {
        boolean matches(ProjectRevision projectRevision, String id, String baseText) {
            return this.revision.equals(projectRevision) && this.documentId.equals(id) && this.text.equals(baseText);
        }
    }

    /** A save receipt survives eviction of its model. */
    private record SaveRequest(String contextId, String documentId, String snapshotId, UUID id) {
    }

    /**
     * Bounds the number of retained document baselines and save receipts independently.
     * @param <K> key type
     * @param <V> value type
     */
    private static final class LeastRecentlyUsed<K, V> extends LinkedHashMap<K, V> {

        @Serial
        private static final long serialVersionUID = 1L;

        private final int capacity;

        /**
         * Creates an access-ordered cache with the given entry limit.
         *
         * @param capacity the maximum number of retained entries
         */
        private LeastRecentlyUsed(int capacity) {
            super(capacity + 1, 1f, true);
            this.capacity = capacity;
        }

        @Override
        protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
            return this.size() > this.capacity;
        }
    }
}
