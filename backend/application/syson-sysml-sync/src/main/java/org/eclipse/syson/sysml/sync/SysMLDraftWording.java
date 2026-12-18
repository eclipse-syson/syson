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

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import org.eclipse.emf.compare.Comparison;
import org.eclipse.emf.compare.Diff;
import org.eclipse.emf.compare.DifferenceKind;
import org.eclipse.emf.compare.DifferenceSource;
import org.eclipse.emf.compare.DifferenceState;
import org.eclipse.emf.compare.Match;
import org.eclipse.emf.compare.ReferenceChange;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.util.InternalEList;
import org.eclipse.syson.sysml.metamodel.services.textual.ImportedText;

/**
 * Carries the wording of the draft over to what a merge brings into the current model.
 * <p>
 * The import of a textual draft records how its author spelled references and which of the equivalent keywords they
 * used, so that the document is exported as it was written. A merge creates elements in the current model, copied
 * without these records, and changes references whose recorded spelling is then dropped. Without this class, the
 * lines just written in the draft would come back in SysON's own wording, for instance {@code :>} instead of
 * {@code specializes} or {@code Kitchen::kitchen::oven} instead of {@code kitchen::oven}.
 * </p>
 * <p>
 * Only what comes from the draft is carried: the keywords of an element the merge created, and the spelling of a
 * reference the merge set to the draft's targets. The current model keeps its own wording everywhere else, including
 * where a decision kept its changes. A carried spelling that no longer designates its target in the current model,
 * because the target was renamed or an import removed concurrently, is not written by the serializer.
 * </p>
 *
 * @author cbrun
 */
public final class SysMLDraftWording {

    private final Comparison comparison;

    private final ImportedText importedText = new ImportedText();

    private final SysMLExternalReferences externalReferences;

    public SysMLDraftWording(Comparison comparison, SysMLExternalReferences externalReferences) {
        this.comparison = Objects.requireNonNull(comparison);
        this.externalReferences = Objects.requireNonNull(externalReferences);
    }

    /**
     * Gives the current model the draft wording of the draft changes among the given ones that have been merged.
     *
     * @param diffs
     *            differences that have just been merged, on either side.
     * @param updateWording
     *            runs or defers the updates to the wording adapters.
     */
    void carry(Collection<Diff> diffs, Consumer<Runnable> updateWording) {
        for (Diff diff : diffs) {
            if (diff instanceof ReferenceChange change && diff.getSource() == DifferenceSource.RIGHT && diff.getState() == DifferenceState.MERGED) {
                this.carry(change, updateWording);
            }
        }
    }

    /**
     * Gives the current elements the explicit {@code ref} of their draft counterparts wherever the draft added or removed
     * it. On a usage that importing makes non-composite anyway, such as a part in a package, this changes no model
     * content: no difference carries it, yet the user wrote it.
     * <p>
     * The other changes of wording, such as {@code specializes} written for {@code :>}, are formatting: they are not
     * carried to the elements the draft did not change.
     * </p>
     *
     * @param updateWording
     *            runs or defers the updates to the wording adapters.
     */
    void carryEditedRefs(Consumer<Runnable> updateWording) {
        this.comparison.getMatches().forEach(match -> this.carryEditedRefs(match, updateWording));
    }

    private void carryEditedRefs(Match match, Consumer<Runnable> updateWording) {
        EObject origin = match.getOrigin();
        EObject draft = match.getRight();
        EObject current = match.getLeft();
        if (origin != null && draft != null && current != null && this.importedText.hasExplicitRef(origin) != this.importedText.hasExplicitRef(draft)) {
            boolean explicitRef = this.importedText.hasExplicitRef(draft);
            updateWording.accept(() -> this.importedText.setExplicitRef(current, explicitRef));
        }
        match.getSubmatches().forEach(submatch -> this.carryEditedRefs(submatch, updateWording));
    }

    /**
     * Carries the keywords of an element the change added, or the spelling of the reference it set.
     */
    private void carry(ReferenceChange change, Consumer<Runnable> updateWording) {
        if (!change.getReference().isContainment()) {
            this.carrySpelling(change.getMatch(), change.getReference(), updateWording);
        } else if (change.getKind() == DifferenceKind.ADD || change.getKind() == DifferenceKind.CHANGE) {
            this.carryKeywords(this.comparison.getMatch(change.getValue()), updateWording);
        }
    }

    /**
     * Gives an element the merge created the keywords of the draft element it was copied from.
     */
    private void carryKeywords(Match added, Consumer<Runnable> updateWording) {
        if (added != null && added.getRight() != null && added.getLeft() != null) {
            EObject source = added.getRight();
            EObject target = added.getLeft();
            updateWording.accept(() -> this.importedText.copyKeywords(source, target));
        }
    }

    /**
     * Gives a reference of a current element the draft spelling, if the merge set it to the draft targets.
     */
    private void carrySpelling(Match owner, EReference reference, Consumer<Runnable> updateWording) {
        if (owner.getRight() != null && owner.getLeft() != null && this.hasSameTargets(owner.getRight(), owner.getLeft(), reference)) {
            EObject source = owner.getRight();
            EObject target = owner.getLeft();
            updateWording.accept(() -> this.importedText.copyReferenceSpelling(source, target, reference));
        }
    }

    /**
     * Tells whether a reference of the current element now leads to the counterparts of the draft targets, in order.
     * <p>
     * A draft spelling names all the targets of the reference: it would misname them while only some of the draft
     * targets have been merged, or once a decision kept the concurrent targets.
     * </p>
     */
    private boolean hasSameTargets(EObject draft, EObject current, EReference reference) {
        List<?> draftTargets = this.targets(draft, reference);
        List<?> currentTargets = this.targets(current, reference);
        boolean same = draftTargets.size() == currentTargets.size();
        for (int index = 0; same && index < draftTargets.size(); index++) {
            same = this.isCounterpart((EObject) draftTargets.get(index), (EObject) currentTargets.get(index));
        }
        return same;
    }

    /**
     * Reads the targets of a reference without resolving proxies.
     */
    private List<?> targets(EObject owner, EReference reference) {
        Object value = owner.eGet(reference, false);
        List<?> targets;
        if (reference.isMany()) {
            targets = ((InternalEList<?>) value).basicList();
        } else if (value == null) {
            targets = List.of();
        } else {
            targets = List.of(value);
        }
        return targets;
    }

    /**
     * Tells whether a current element stands for a draft element: its match in the compared documents, or the current
     * version of an element outside them, such as an element of another document or of a library.
     */
    private boolean isCounterpart(EObject draftTarget, EObject currentTarget) {
        Match match = this.comparison.getMatch(draftTarget);
        boolean counterpart;
        if (match != null) {
            counterpart = match.getLeft() == currentTarget;
        } else {
            counterpart = this.externalReferences.counterpart(draftTarget).orElse(null) == currentTarget
                    || EcoreUtil.getURI(draftTarget).equals(EcoreUtil.getURI(currentTarget));
        }
        return counterpart;
    }
}
