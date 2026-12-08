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
import java.util.function.Function;

import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.sirius.components.core.api.IIdentityService;
import org.eclipse.syson.application.configuration.SysONDefaultLibrariesConfiguration;
import org.eclipse.syson.sysml.metamodel.util.ElementUtil;
import org.springframework.stereotype.Service;

/**
 * Captures a document for rendering and reserves its merge base while the project's model is stable.
 *
 * @author cbrun
 */
@Service
public class TextualViewSnapshotService {

    private final IIdentityService identityService;

    private final TextualDraftSnapshots snapshots;

    private final SysONDefaultLibrariesConfiguration defaultLibraries;

    public TextualViewSnapshotService(IIdentityService identityService, TextualDraftSnapshots snapshots, SysONDefaultLibrariesConfiguration defaultLibraries) {
        this.identityService = Objects.requireNonNull(identityService);
        this.snapshots = Objects.requireNonNull(snapshots);
        this.defaultLibraries = Objects.requireNonNull(defaultLibraries);
    }

    /** Captures the same document revision for rendering and, if editable, for merging later drafts. */
    public Capture capture(Resource document, String contextId, String revision, boolean readOnly) {
        String documentId = this.identityService.getId(document);
        var model = TextualViewModelSnapshot.copy(document, this.identityService, this.defaultLibrariesOf(document));
        Function<String, String> storeMergeBase = ignored -> null;
        if (!readOnly) {
            storeMergeBase = this.snapshots.prepare(contextId, revision, documentId, document);
        }
        return new Capture(documentId, model, storeMergeBase);
    }

    /** Selects the immutable application source for standards already installed in this editing context. */
    private List<Resource> defaultLibrariesOf(Resource document) {
        var installed = document.getResourceSet().getResources().stream().filter(ElementUtil::isStandardLibraryResource).map(Resource::getURI).toList();
        if (installed.isEmpty()) {
            return List.of();
        }
        List<Resource> matching = List.of();
        var defaults = this.defaultLibraries.getLibrariesResourceSet().getResources().stream().filter(ElementUtil::isStandardLibraryResource).toList();
        // Keep copying from the editing context if it has a different standard library set.
        if (defaults.size() == installed.size() && defaults.stream().map(Resource::getURI).allMatch(installed::contains)) {
            matching = defaults;
        }
        return matching;
    }

    /** The detached render input and the action that registers the displayed text as a merge base. */
    public record Capture(String documentId, TextualViewModelSnapshot model, Function<String, String> storeMergeBase) {
    }
}
