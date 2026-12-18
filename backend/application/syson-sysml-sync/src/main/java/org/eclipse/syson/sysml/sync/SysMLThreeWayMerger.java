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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.eclipse.emf.common.util.Diagnostic;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.compare.Comparison;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceImpl;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.syson.sysml.sync.compare.SysMLModelComparator;

/**
 * Entry point to reconcile a draft of SysML documents with the current model it was derived from.
 * <p>
 * This is the reconciliation used when a user edits SysML text in SysON while the model keeps evolving: the
 * <em>origin</em> is the state of the documents when the user started editing, the <em>draft</em> is the model built
 * from the edited text, and the <em>current</em> model holds the changes made meanwhile by other users. The draft
 * changes are merged into the current model, in place, so that the current elements which are kept retain their
 * identity and identifiers; the changes made on both sides that overlap are reported as conflicts for the user to
 * settle.
 * </p>
 * <p>
 * All versions are given in the SysON runtime metamodel, as lists of document resources where versions of the same
 * document have the same URI. The three lists must hold the same documents: a document missing from the draft would
 * read as deleted by the draft, and a document only in the draft has no place in the current model.
 * </p>
 * <p>
 * The origin can be a snapshot of the current model, sharing its identifiers, and the draft can be linked against that
 * snapshot: the merged draft references to the snapshot's other documents and libraries are led to their current
 * versions (see {@link SysMLTextualDraftMerger}, which prepares such a draft from text).
 * </p>
 *
 * @author cbrun
 */
public final class SysMLThreeWayMerger {

    private final SysMLModelComparator comparator = new SysMLModelComparator();

    /**
     * Compares the three versions and opens a session to merge the draft into the current model.
     * <p>
     * Nothing is modified until the session is asked to merge.
     * </p>
     *
     * @param origin
     *            the documents both the current model and the draft derive from.
     * @param current
     *            the documents receiving the merge.
     * @param draft
     *            the documents whose changes are merged.
     * @return the merge session, listing the changes of both sides and their conflicts, or why the draft cannot be
     *         merged: the three versions do not hold the same documents, or the comparison failed.
     */
    public SysMLMergePreparation prepare(List<? extends Resource> origin, List<? extends Resource> current, List<? extends Resource> draft) {
        return this.prepare(origin, current, draft, false);
    }

    /** Checks whether the text changes can be applied to a copy of the snapshot without guessing identities. */
    public SysMLMergePreparation prepareTextualDraft(List<? extends Resource> origin, List<? extends Resource> current, List<? extends Resource> draft) {
        return this.prepare(origin, current, draft, true);
    }

    private SysMLMergePreparation prepare(List<? extends Resource> origin, List<? extends Resource> current, List<? extends Resource> draft, boolean textualDraft) {
        List<String> blocking = new ArrayList<>();
        Set<URI> documents = this.documents(current);
        if (!documents.equals(this.documents(origin)) || !documents.equals(this.documents(draft))) {
            blocking.add("The origin, current and draft versions must hold the same documents: " + this.documents(origin) + ", " + documents + ", "
                    + this.documents(draft));
        }
        Optional<SysMLMergeSession> session = Optional.empty();
        if (blocking.isEmpty()) {
            var distinctOrigin = this.distinctFrom(origin, current);
            Comparison comparison;
            if (textualDraft) {
                comparison = this.comparator.compareTextualDraft(current, draft, distinctOrigin, blocking::add);
            } else {
                comparison = this.comparator.compare(current, draft, distinctOrigin);
            }
            blocking.addAll(this.errors(comparison.getDiagnostic()));
            if (blocking.isEmpty()) {
                ResourceSet currentResourceSet = current.stream().map(Resource::getResourceSet).filter(Objects::nonNull).findFirst().orElse(null);
                ResourceSet originResourceSet = origin.stream().map(Resource::getResourceSet).filter(Objects::nonNull).findFirst().orElse(null);
                session = Optional.of(new SysMLMergeSession(comparison, new SysMLExternalReferences(currentResourceSet, originResourceSet)));
            }
        }
        return new SysMLMergePreparation(blocking, session);
    }

    /**
     * Lists the errors EMF Compare reported while comparing, which make its comparison unfit for a merge.
     */
    private List<String> errors(Diagnostic diagnostic) {
        List<String> errors = new ArrayList<>();
        if (diagnostic != null && diagnostic.getSeverity() >= Diagnostic.ERROR) {
            errors.add("The comparison failed: " + diagnostic.getMessage());
            diagnostic.getChildren().stream()
                    .filter(child -> child.getSeverity() >= Diagnostic.ERROR)
                    .map(Diagnostic::getMessage)
                    .forEach(errors::add);
        }
        return errors;
    }

    /**
     * Gives versions of the origin documents distinct from the current ones: a client whose current model did not
     * change since the draft started can give the same documents as origin and current, which are then compared with a
     * copy of themselves.
     */
    private List<Resource> distinctFrom(List<? extends Resource> origin, List<? extends Resource> current) {
        List<Resource> distinct = new ArrayList<>();
        for (Resource resource : origin) {
            if (current.contains(resource)) {
                Resource copy = new ResourceImpl(resource.getURI());
                copy.getContents().addAll(EcoreUtil.copyAll(resource.getContents()));
                new ResourceSetImpl().getResources().add(copy);
                distinct.add(copy);
            } else {
                distinct.add(resource);
            }
        }
        return distinct;
    }

    /**
     * Lists the document identifiers held by a model version.
     *
     * @param version
     *            the document resources of the version
     * @return the document identifiers in encounter order
     */
    private Set<URI> documents(List<? extends Resource> version) {
        Set<URI> documents = new LinkedHashSet<>();
        version.forEach(resource -> documents.add(resource.getURI()));
        return documents;
    }
}
