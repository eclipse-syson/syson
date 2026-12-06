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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.sync.SysMLTextualDraftMerger.Baseline;
import org.eclipse.syson.sysml.util.ElementUtil;
import org.springframework.stereotype.Service;

/**
 * Keeps the ancestors of displayed documents for three-way merges.
 * <p>
 * Each time a textual editor shows a document, it gets a new snapshot, which its draft needs until it is saved or
 * discarded. Beyond {@link #CAPACITY} snapshots, the least recently used one is dropped: a snapshot just taken, or one
 * whose draft is being edited and checked, is kept, whereas the snapshots of the texts nobody edits any more go first.
 * </p>
 *
 * @author cbrun
 */
@Service
public class TextualDraftSnapshots {

    /** The number of snapshots kept, for all the projects of the server. */
    public static final int CAPACITY = 128;

    /** Guarded by itself: the editing contexts of different projects capture and read snapshots concurrently. */
    private final Map<Key, Snapshot> snapshots = new LeastRecentlyUsed(CAPACITY);

    public String capture(String contextId, String documentId, Resource document, String baseText) {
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
        String id = UUID.randomUUID().toString();
        synchronized (this.snapshots) {
            this.snapshots.put(new Key(contextId, documentId, id), new Snapshot(snapshot, baseText));
        }
        return id;
    }

    /**
     * Gives a snapshot, which becomes the most recently used one, or {@code null} if it was dropped or never taken.
     */
    public Snapshot get(String contextId, String documentId, String id) {
        synchronized (this.snapshots) {
            return this.snapshots.get(new Key(contextId, documentId, id));
        }
    }

    /** Access is serialized by the editing context dispatcher. */
    public static final class Snapshot {
        private ResourceSet resources;

        private Baseline baseline;

        private UUID savedRequest;

        private String savedText;

        Snapshot(ResourceSet resources, String baseText) {
            this.resources = resources;
            this.baseline = new Baseline(baseText);
        }

        /** Gives the snapshot resources until a save is recorded, then returns {@code null}. */
        public ResourceSet resources() {
            return this.resources;
        }

        /** Gives the baseline until a save is recorded, then returns {@code null}. */
        public Baseline baseline() {
            return this.baseline;
        }

        public UUID savedRequest() {
            return this.savedRequest;
        }

        public boolean confirms(SaveTextualDraftInput input) {
            return input.id().equals(this.savedRequest) && input.text().equals(this.savedText);
        }

        public void saved(SaveTextualDraftInput input) {
            this.savedRequest = input.id();
            this.savedText = input.text();
            this.resources = null;
            this.baseline = null;
        }
    }

    /** Binds a snapshot token to its document and editing context. */
    private record Key(String contextId, String documentId, String id) {
    }

    /**
     * Keeps the snapshots in the order of their last use, dropping the least recently used one beyond a capacity.
     */
    private static final class LeastRecentlyUsed extends LinkedHashMap<Key, Snapshot> {

        @Serial
        private static final long serialVersionUID = 1L;

        private final int capacity;

        LeastRecentlyUsed(int capacity) {
            super(capacity + 1, 1f, true);
            this.capacity = capacity;
        }

        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, Snapshot> eldest) {
            return this.size() > this.capacity;
        }
    }
}
