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

import java.util.UUID;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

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
 *
 * @author cbrun
 */
@Service
public class TextualDraftSnapshots {

    private final Cache<Key, Snapshot> snapshots = Caffeine.newBuilder().maximumSize(128).build();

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
        this.snapshots.put(new Key(contextId, documentId, id), new Snapshot(snapshot, baseText));
        return id;
    }

    public Snapshot get(String contextId, String documentId, String id) {
        return this.snapshots.getIfPresent(new Key(contextId, documentId, id));
    }

    /** Access is serialized by the editing context dispatcher. */
    public static final class Snapshot {
        private final ResourceSet resources;

        private final Baseline baseline;

        private UUID savedRequest;

        private String savedText;

        Snapshot(ResourceSet resources, String baseText) {
            this.resources = resources;
            this.baseline = new Baseline(baseText);
        }

        public ResourceSet resources() {
            return this.resources;
        }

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
        }
    }

    /** Binds a snapshot token to its document and editing context. */
    private record Key(String contextId, String documentId, String id) {
    }
}
