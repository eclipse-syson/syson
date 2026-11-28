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
package org.eclipse.syson.sysml.sync;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.eclipse.emf.common.util.BasicEList;
import org.eclipse.emf.common.util.EList;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceImpl;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.syson.sysml.util.ElementUtil;

/**
 * Prepares the merge of a new text of a SysML document, edited in a textual editor, into the current model.
 * <p>
 * The text was written from a snapshot of the model, taken when the editor showed it (see ADR-004): the snapshot is the
 * origin of the merge, and the text is imported in the context of that snapshot, where it replaces the version of the
 * edited document. Its references keep the meaning they had when the text was written, even if the current model has
 * renamed their targets since. The current model, possibly changed meanwhile by other users or not at all, receives
 * the merge.
 * </p>
 * <p>
 * The snapshot shares the identifiers of the current model, which relates the elements of both exactly. The merged
 * references to the snapshot's other documents and libraries are led to their current versions; a draft reference to
 * an element deleted since from another document of the current model is a conflict that only keeping the current
 * model settles.
 * </p>
 *
 * @author cbrun
 */
public final class SysMLTextualDraftMerger {

    private final SysMLDraftParser parser;

    private final SysMLThreeWayMerger merger = new SysMLThreeWayMerger();

    /**
     * Creates a merger importing texts with the given parser.
     *
     * @param parser
     *            imports the text of a document.
     */
    public SysMLTextualDraftMerger(SysMLDraftParser parser) {
        this.parser = Objects.requireNonNull(parser);
    }

    /**
     * Imports the new text of a document and opens the session merging it into the current model, unless the text
     * cannot be imported.
     * <p>
     * Neither the snapshot nor the current model is modified until the session merges.
     * </p>
     *
     * @param snapshot
     *            the resource set holding the model the text was written from: the documents of the project, and the
     *            libraries it may hold, as they were then. It can be the current resource set itself when the model did
     *            not change.
     * @param current
     *            the resource set receiving the merge, holding the current documents and libraries.
     * @param document
     *            the URI of the edited document in both resource sets.
     * @param text
     *            the new SysML text of the whole document.
     * @return the merge session, or the diagnostics forbidding the merge.
     */
    public SysMLMergePreparation prepare(ResourceSet snapshot, ResourceSet current, URI document, String text) {
        List<String> blocking = new ArrayList<>();
        Resource origin = snapshot.getResource(document, false);
        Resource currentDocument = current.getResource(document, false);
        if (origin == null) {
            blocking.add("The snapshot the text was written from does not hold the document " + document);
        }
        if (currentDocument == null) {
            blocking.add("The document " + document + " no longer exists in the current model");
        }
        SysMLMergePreparation preparation = null;
        if (blocking.isEmpty()) {
            SysMLParsedDraft parsed = this.parser.parse(this.linkingContext(snapshot, current, document), text);
            blocking.addAll(parsed.blockingDiagnostics());
            if (parsed.root() == null && blocking.isEmpty()) {
                blocking.add("The text could not be imported");
            }
            if (blocking.isEmpty()) {
                Resource draft = new ResourceImpl(document);
                draft.getContents().add(parsed.root());
                new ResourceSetImpl().getResources().add(draft);
                preparation = this.merger.prepare(List.of(origin), List.of(currentDocument), List.of(draft));
            }
        }
        if (preparation == null) {
            preparation = new SysMLMergePreparation(blocking, Optional.empty());
        }
        return preparation;
    }

    /**
     * Lists the resources the text is linked against: the snapshot's resources but the edited document, and the
     * standard libraries of the current resource set that the snapshot leaves out because all versions share them.
     * The resources stay in their resource sets.
     */
    private ResourceSet linkingContext(ResourceSet snapshot, ResourceSet current, URI document) {
        // Not named "resources", which would designate the field of ResourceSetImpl in the anonymous class below.
        List<Resource> context = new ArrayList<>();
        Set<URI> held = new HashSet<>();
        held.add(document);
        for (Resource resource : snapshot.getResources()) {
            if (held.add(resource.getURI())) {
                context.add(resource);
            }
        }
        for (Resource resource : current.getResources()) {
            if (ElementUtil.isStandardLibraryResource(resource) && held.add(resource.getURI())) {
                context.add(resource);
            }
        }
        return new ResourceSetImpl() {
            @Override
            public EList<Resource> getResources() {
                return new BasicEList<>(context);
            }
        };
    }
}
