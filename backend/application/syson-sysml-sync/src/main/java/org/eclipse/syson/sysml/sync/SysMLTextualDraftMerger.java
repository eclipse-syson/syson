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
import org.eclipse.emf.compare.DifferenceKind;
import org.eclipse.emf.compare.Match;
import org.eclipse.emf.compare.ReferenceChange;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceImpl;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.syson.sysml.metamodel.services.textual.ImportedText;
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

    private final ISysMLDraftParser parser;

    private final SysMLThreeWayMerger merger = new SysMLThreeWayMerger();

    /**
     * Creates a merger importing texts with the given parser.
     *
     * @param parser
     *            imports the text of a document.
     */
    public SysMLTextualDraftMerger(ISysMLDraftParser parser) {
        this.parser = Objects.requireNonNull(parser);
    }

    /**
     * Imports the new text of a document and opens the session merging it into the current model, unless the text
     * cannot be imported.
     * <p>
     * Neither the snapshot nor the current model is modified until the session merges.
     * </p>
     * <p>
     * The text is compared with the snapshot of the document itself: the model data the serialization leaves out of the
     * text, or represents with another structure, is seen as changed by the draft. An editor knowing the text it showed
     * prepares the merge with that base text instead, so that only the changes made to the text are merged.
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
     * @see #prepare(ResourceSet, ResourceSet, URI, String, String)
     */
    public SysMLMergePreparation prepare(ResourceSet snapshot, ResourceSet current, URI document, String text) {
        return this.prepareWithBaseline(snapshot, current, document, null, text);
    }

    /**
     * Prepares a save from the base text displayed in the editor and a draft edited from it.
     * The SysML renderer and parser can represent the same content with different model structures.
     * Apply only changes between the two parsed texts to a copy of the snapshot before comparing against the live model.
     */
    public SysMLMergePreparation prepare(ResourceSet snapshot, ResourceSet current, URI document, String baseText, String text) {
        Baseline baseline = null;
        if (baseText != null) {
            baseline = new Baseline(baseText);
        }
        return this.prepareWithBaseline(snapshot, current, document, baseline, text);
    }

    /** Prepares a draft using the parsed baseline for its snapshot, when available. */
    public SysMLMergePreparation prepareWithBaseline(ResourceSet snapshot, ResourceSet current, URI document, Baseline baseline, String text) {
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
            ResourceSet context = this.linkingContext(snapshot, current, document);
            ParsedDocument parsed;
            if (baseline == null) {
                parsed = this.parseDocument(context, document, text);
            } else {
                parsed = baseline.draft.parse(this, context, document, text);
            }
            blocking.addAll(parsed.diagnostics());
            if (parsed.resource() != null) {
                preparation = this.compare(context, origin, currentDocument, parsed.resource(), baseline);
            }
        }
        if (preparation == null) {
            preparation = new SysMLMergePreparation(blocking, Optional.empty());
        }
        return preparation;
    }

    private ParsedDocument parseDocument(ResourceSet context, URI document, String text) {
        SysMLParsedDraft parsed = this.parser.parse(context, text);
        if (!parsed.blockingDiagnostics().isEmpty()) {
            return new ParsedDocument(null, parsed.blockingDiagnostics());
        }
        ParsedDocument result;
        if (parsed.root() == null) {
            result = new ParsedDocument(null, List.of("The text could not be imported"));
        } else {
            Resource resource = new ResourceImpl(document);
            resource.getContents().add(parsed.root());
            new ResourceSetImpl().getResources().add(resource);
            result = new ParsedDocument(resource, List.of());
        }
        return result;
    }

    /** Holds one successfully imported text or the diagnostics that blocked it. */
    private record ParsedDocument(Resource resource, List<String> diagnostics) {
    }

    /**
     * Compares the imported draft with the current document: through the changes between the base text and the draft
     * when the base text is known, else directly from the snapshot of the document.
     */
    private SysMLMergePreparation compare(ResourceSet context, Resource origin, Resource current, Resource draft, Baseline baseline) {
        SysMLMergePreparation preparation;
        if (baseline == null) {
            preparation = this.merger.prepareTextualDraft(List.of(origin), List.of(current), List.of(draft));
        } else {
            preparation = this.prepareTextualChanges(context, origin, current, draft, baseline);
        }
        return preparation;
    }

    private SysMLMergePreparation prepareTextualChanges(ResourceSet context, Resource origin, Resource current, Resource draft, Baseline baseline) {
        ParsedDocument base = baseline.original.parse(this, context, origin.getURI(), baseline.text);
        if (base.resource() == null) {
            List<String> messages = new ArrayList<>();
            messages.add("The original document could not be reparsed safely.");
            messages.addAll(base.diagnostics());
            return new SysMLMergePreparation(messages, Optional.empty());
        }
        Resource parsedOrigin = this.copyDocument(origin.getURI(), base.resource().getContents());
        Resource candidate = this.copyDocument(origin.getURI(), origin.getContents());
        var projection = this.merger.prepareTextualDraft(List.of(parsedOrigin), List.of(candidate), List.of(draft));
        return projection.session().map(session -> this.applyToSnapshot(origin, current, candidate, session)).orElse(projection);
    }

    private Resource copyDocument(URI uri, List<? extends EObject> contents) {
        Resource copy = new ResourceImpl(uri);
        new ResourceSetImpl().getResources().add(copy);
        var copier = new EcoreUtil.Copier(false, true);
        copy.getContents().addAll(copier.copyAll(contents));
        copier.copyReferences();
        // The merges tell an added or removed ref from the keywords of the copies.
        new ImportedText().copyKeywords(copier);
        return copy;
    }

    /**
     * Applies the changes made to the text to a copy of the snapshot of the document, then prepares the merge of that
     * copy into the current model, unless some of these changes cannot reach the copy.
     */
    private SysMLMergePreparation applyToSnapshot(Resource origin, Resource current, Resource candidate, SysMLMergeSession session) {
        // Merging a deletion forgets the deleted element of the snapshot: the deletions are checked before.
        var missingDeletions = this.deletionsMissingFromSnapshot(session);
        if (missingDeletions.isEmpty()) {
            this.takeDraftDeletions(session);
        }
        var conflicts = session.pendingConflicts();
        SysMLMergePreparation result;
        if (!missingDeletions.isEmpty()) {
            result = new SysMLMergePreparation(missingDeletions, Optional.empty());
        } else if (!conflicts.isEmpty()) {
            var messages = conflicts.stream().map(conflict -> "Cannot apply the textual change to the original model: " + conflict.description()).toList();
            result = new SysMLMergePreparation(messages, Optional.empty());
        } else if (!session.mergeNonConflictingChanges().isComplete()) {
            result = new SysMLMergePreparation(List.of("Cannot apply all textual changes to the original model."), Optional.empty());
        } else {
            result = this.merger.prepare(List.of(origin), List.of(current), List.of(candidate));
        }
        return result;
    }

    /**
     * Settles in favor of the draft the conflicts between the deletion of an element from the text and the differences
     * between that element and its text.
     * <p>
     * Here, the changes of the current side are not concurrent changes: they tell how the model the text was written
     * from differs from the text read back, such as the visibility of an expose that the text does not show. They do
     * not keep an element the user deleted from the text. The conflicts that only keeping the model settles, such as
     * the deletion of an element another document uses, stay.
     * </p>
     */
    private void takeDraftDeletions(SysMLMergeSession session) {
        var decisions = session.pendingConflicts().stream()
                .filter(conflict -> conflict.resolutions().contains(ConflictResolution.TAKE_DRAFT))
                .filter(conflict -> conflict.draftChanges().stream().anyMatch(this::isDeletion))
                .map(conflict -> new SysMLConflictDecision(conflict.id(), ConflictResolution.TAKE_DRAFT))
                .toList();
        if (!decisions.isEmpty()) {
            session.resolve(decisions);
        }
    }

    /**
     * Checks whether a change deletes a contained element.
     *
     * @param change
     *            the change to inspect
     * @return whether the change removes containment content
     */
    private boolean isDeletion(SysMLChange change) {
        return change.diff() instanceof ReferenceChange referenceChange && referenceChange.getKind() == DifferenceKind.DELETE
                && referenceChange.getReference().isContainment();
    }

    /**
     * Describes the deletions of the text that would delete nothing in the snapshot, if any.
     * <p>
     * The changes made to the text reach the snapshot through the elements of the text read back that the comparison
     * relates to elements of the snapshot. An element deleted from the text and related to no element of the snapshot
     * deletes nothing: the save would report a success while the element stays in the model. This happens when the
     * comparison cannot tell which element of the model a part of the text stands for. The elements deleted along with
     * their owner are left out: the text read back can hold elements that the model only implies.
     * </p>
     */
    private List<String> deletionsMissingFromSnapshot(SysMLMergeSession session) {
        return session.changes().stream()
                .filter(change -> change.source() == ChangeSource.DRAFT && this.isDeletion(change))
                .filter(change -> {
                    var deletion = (ReferenceChange) change.diff();
                    Match owner = deletion.getMatch();
                    Match deleted = owner.getComparison().getMatch(deletion.getValue());
                    return owner.getLeft() != null && owner.getRight() != null && (deleted == null || deleted.getLeft() == null);
                })
                .map(change -> "Some changes of the text cannot be applied to the model: " + change.description() + ".")
                .toList();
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

    /**
     * Keeps the parsed original and latest valid draft for one document snapshot. Callers serialize access with
     * the editing context. Every comparison still uses the current model.
     *
     * @author cbrun
     */
    public static final class Baseline {

        private final String text;

        private final LastParsedDocument original = new LastParsedDocument();

        private final LastParsedDocument draft = new LastParsedDocument();

        public Baseline(String text) {
            this.text = text;
        }
    }

    /** Reuses an imported document only as long as its exact text and linking resources match. */
    private static final class LastParsedDocument {

        private String text;

        private URI document;

        private List<Resource> resources;

        private ParsedDocument parsed;

        private ParsedDocument parse(SysMLTextualDraftMerger merger, ResourceSet context, URI uri, String source) {
            var linkingResources = context.getResources();
            ParsedDocument result = this.parsed;
            if (result == null || !source.equals(this.text) || !uri.equals(this.document) || !linkingResources.equals(this.resources)) {
                result = merger.parseDocument(context, uri, source);
                if (result.resource() != null) {
                    this.parsed = result;
                    this.text = source;
                    this.document = uri;
                    this.resources = List.copyOf(linkingResources);
                }
            }
            return result;
        }
    }
}
