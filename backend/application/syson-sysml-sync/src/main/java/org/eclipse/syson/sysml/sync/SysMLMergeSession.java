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
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

import org.eclipse.emf.common.util.BasicMonitor;
import org.eclipse.emf.compare.CompareFactory;
import org.eclipse.emf.compare.Comparison;
import org.eclipse.emf.compare.Conflict;
import org.eclipse.emf.compare.ConflictKind;
import org.eclipse.emf.compare.Diff;
import org.eclipse.emf.compare.DifferenceKind;
import org.eclipse.emf.compare.DifferenceSource;
import org.eclipse.emf.compare.DifferenceState;
import org.eclipse.emf.compare.Match;
import org.eclipse.emf.compare.MatchResource;
import org.eclipse.emf.compare.ReferenceChange;
import org.eclipse.emf.compare.merge.BatchMerger;
import org.eclipse.emf.compare.merge.ComputeDiffsToMerge;
import org.eclipse.emf.compare.merge.DiffRelationshipComputer;
import org.eclipse.emf.compare.merge.IMerger;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Expression;
import org.eclipse.syson.sysml.MultiplicityRange;

/**
 * Merges a draft into the current model step by step, letting the user settle each conflict.
 * <p>
 * A session is created by {@link SysMLThreeWayMerger#prepare(List, List, List)}. Its client first lists the
 * {@link #changes() changes} and {@link #pendingConflicts() conflicts}, then {@link #mergeNonConflictingChanges()
 * merges} every draft change that does not depend on a conflict, and finally sends one
 * {@link #resolve(Collection) decision} per conflict, possibly over several calls. The current model is modified in
 * place by each merge step; the changes of the current model are already in it and are only reported.
 * </p>
 * <p>
 * The merged draft changes keep the wording the draft was written with, such as its spelling of references, so
 * that a textual draft is exported as its author wrote it (see {@link SysMLDraftWording}).
 * </p>
 * <p>
 * Changes made identically on both sides are not conflicts. A session is not thread-safe and is tied to the
 * documents it was prepared with: they must not be modified by anything else until the session is over.
 * </p>
 *
 * @author cbrun
 */
public final class SysMLMergeSession {

    private static final String CONFLICT_PREFIX = "conflict-";

    private final IMerger.Registry mergers = IMerger.RegistryImpl.createStandaloneInstance();

    private final Map<Diff, SysMLChange> changes = new LinkedHashMap<>();

    private final Map<String, Conflict> conflicts = new LinkedHashMap<>();

    private final Set<Conflict> resolved = new HashSet<>();

    /** The unit of each change belonging to one, in the order of the differences so that conflicts are numbered alike. */
    private final Map<Diff, List<Diff>> units = new LinkedHashMap<>();

    private final Set<List<Diff>> deletionUnits = Collections.newSetFromMap(new IdentityHashMap<>());

    private final SysMLDiffDescriber describer = new SysMLDiffDescriber();

    private final SysMLDraftWording wording;

    private final SysMLExternalReferences externalReferences;

    /** The conflicts on draft references to elements deleted from the current model, with the missing elements. */
    private final Map<Conflict, List<EObject>> missingTargets = new LinkedHashMap<>();

    /** The conflicts on draft deletions of elements that other documents use, with the used elements. */
    private final Map<Conflict, List<EObject>> usedDeletions = new LinkedHashMap<>();

    /**
     * Creates a merge session for a comparison and its cross-document reference policy.
     *
     * @param comparison
     *            the compared model versions and their differences
     * @param externalReferences
     *            maps references between the origin and current resource sets
     */
    public SysMLMergeSession(Comparison comparison, SysMLExternalReferences externalReferences) {
        this.externalReferences = externalReferences;
        this.wording = new SysMLDraftWording(comparison, externalReferences);
        this.groupUnits(comparison);
        this.conflictConcurrentValueChanges(comparison);
        this.conflictMissingTargets(comparison);
        this.conflictUsedDeletions(comparison);
        for (Conflict conflict : comparison.getConflicts()) {
            if (conflict.getKind() == ConflictKind.REAL) {
                this.conflicts.put(CONFLICT_PREFIX + (this.conflicts.size() + 1), conflict);
            }
        }
        Map<Conflict, String> conflictIds = new LinkedHashMap<>();
        this.conflicts.forEach((id, conflict) -> conflictIds.put(conflict, id));
        for (Diff diff : comparison.getDifferences()) {
            ChangeSource source = ChangeSource.DRAFT;
            if (diff.getSource() == DifferenceSource.LEFT) {
                source = ChangeSource.CURRENT;
            }
            this.changes.put(diff, new SysMLChange(source, this.describer.describe(diff), conflictIds.get(diff.getConflict()), diff));
        }
    }

    /**
     * Turns the changes made on both sides to the same value or multiplicity into a single conflict.
     * <p>
     * EMF Compare compares the parts of a value: a draft changing {@code [2]} into {@code [3]} and a concurrent change
     * into {@code [1..2]} touch different bounds and would merge into {@code [1..3]}, which neither user wrote.
     * Identical changes on both sides remain pseudo conflicts.
     * </p>
     */
    private void conflictConcurrentValueChanges(Comparison comparison) {
        for (List<Diff> unit : new LinkedHashSet<>(this.units.values())) {
            if (this.hasChanges(unit, DifferenceSource.LEFT) && this.hasChanges(unit, DifferenceSource.RIGHT) && !this.isDeletionUnit(unit)) {
                Conflict conflict = CompareFactory.eINSTANCE.createConflict();
                conflict.setKind(ConflictKind.REAL);
                unit.forEach(diff -> this.moveIntoConflict(diff, conflict, comparison));
                comparison.getConflicts().add(conflict);
            }
        }
    }

    /**
     * Turns the draft references to elements outside the compared documents that no longer exist in the current model
     * into conflicts that only keeping the current model settles.
     * <p>
     * The draft is linked against a snapshot of the model: another document of the current model can have lost the
     * element a new draft reference leads to, which the comparison of the edited documents does not see. Taking the
     * draft would leave the current model referring to the snapshot.
     * </p>
     */
    private void conflictMissingTargets(Comparison comparison) {
        for (Diff diff : comparison.getDifferences()) {
            if (diff instanceof ReferenceChange change && this.isDraftReference(change) && change.getKind() != DifferenceKind.DELETE
                    && this.isMissingFromCurrent(change.getValue(), comparison)) {
                Conflict conflict = diff.getConflict();
                if (conflict == null || conflict.getKind() != ConflictKind.REAL) {
                    conflict = CompareFactory.eINSTANCE.createConflict();
                    conflict.setKind(ConflictKind.REAL);
                    this.moveIntoConflict(diff, conflict, comparison);
                    comparison.getConflicts().add(conflict);
                }
                this.missingTargets.computeIfAbsent(conflict, ignored -> new ArrayList<>()).add(change.getValue());
            }
        }
    }

    /**
     * Turns the draft deletions of elements that other documents of the current model use into conflicts that only
     * keeping the current model settles.
     * <p>
     * The comparison only holds the edited documents: merging such a deletion would leave the other documents referring
     * to an element that no longer belongs to the model.
     * </p>
     */
    private void conflictUsedDeletions(Comparison comparison) {
        Map<EObject, Diff> deletions = new IdentityHashMap<>();
        for (Diff diff : comparison.getDifferences()) {
            EObject deleted = this.deletedCurrentObject(diff);
            if (deleted != null) {
                deletions.putIfAbsent(deleted, diff);
                deleted.eAllContents().forEachRemaining(content -> deletions.putIfAbsent(content, diff));
            }
        }
        Set<Resource> compared = Collections.newSetFromMap(new IdentityHashMap<>());
        comparison.getMatchedResources().stream().map(MatchResource::getLeft).filter(Objects::nonNull).forEach(compared::add);
        Set<EObject> deleted = Collections.newSetFromMap(new IdentityHashMap<>());
        deleted.addAll(deletions.keySet());
        for (EObject used : this.externalReferences.usesOutside(deleted, compared).keySet()) {
            Diff deletion = deletions.get(used);
            Conflict conflict = deletion.getConflict();
            if (conflict == null || conflict.getKind() != ConflictKind.REAL) {
                conflict = CompareFactory.eINSTANCE.createConflict();
                conflict.setKind(ConflictKind.REAL);
                this.moveIntoConflict(deletion, conflict, comparison);
                comparison.getConflicts().add(conflict);
            }
            this.usedDeletions.computeIfAbsent(conflict, ignored -> new ArrayList<>()).add(used);
        }
    }

    /**
     * Gives the current version of the element a draft containment deletion removes, or {@code null} for other
     * differences and for elements the current model no longer holds.
     */
    private EObject deletedCurrentObject(Diff diff) {
        EObject deleted = null;
        if (diff.getSource() == DifferenceSource.RIGHT && diff instanceof ReferenceChange change && change.getKind() == DifferenceKind.DELETE
                && change.getReference().isContainment()) {
            Match match = diff.getMatch().getComparison().getMatch(change.getValue());
            if (match != null) {
                deleted = match.getLeft();
            }
        }
        return deleted;
    }

    /**
     * Tells whether a change of a non-containment reference comes from the draft.
     */
    private boolean isDraftReference(ReferenceChange change) {
        return change.getSource() == DifferenceSource.RIGHT && !change.getReference().isContainment();
    }

    /**
     * Tells whether an element outside the compared documents has no version in the current model.
     */
    private boolean isMissingFromCurrent(EObject target, Comparison comparison) {
        return comparison.getMatch(target) == null && this.externalReferences.counterpart(target).isEmpty();
    }

    private boolean hasChanges(List<Diff> unit, DifferenceSource source) {
        return unit.stream().anyMatch(diff -> diff.getSource() == source && !this.isPseudo(diff));
    }

    /**
     * Puts a change in a conflict, along with the changes of the real conflict it already belongs to.
     */
    private void moveIntoConflict(Diff diff, Conflict conflict, Comparison comparison) {
        Conflict previous = diff.getConflict();
        if (previous == null) {
            conflict.getDifferences().add(diff);
        } else if (previous != conflict && previous.getKind() == ConflictKind.REAL) {
            conflict.getDifferences().addAll(List.copyOf(previous.getDifferences()));
            comparison.getConflicts().remove(previous);
        }
    }

    private boolean isPseudo(Diff diff) {
        return diff.getConflict() != null && diff.getConflict().getKind() == ConflictKind.PSEUDO;
    }

    private boolean isDeletionUnit(List<Diff> unit) {
        return this.deletionUnits.contains(unit);
    }

    /**
     * Gathers the changes that the user sees as a single change, which are merged, blocked, settled and discarded
     * together.
     * <p>
     * A deletion is all or nothing: when either version deletes an element, the changes reported inside it, such as
     * the deletion of its contents or the reset of their references, belong to that deletion. Taking the draft over a
     * concurrent deletion thus restores the whole deleted element, and the draft deletion of an element is merged,
     * held or discarded with the deletion of its contents. A value or a multiplicity is
     * replaced as a whole: taking the draft's {@code [3]} over a concurrent {@code [1..2]} must not keep the
     * concurrent lower bound.
     * </p>
     */
    private void groupUnits(Comparison comparison) {
        Map<EObject, Match> deletedRoots = new IdentityHashMap<>();
        for (Diff diff : comparison.getDifferences()) {
            EObject deleted = this.deletedOriginObject(diff);
            if (deleted != null) {
                deletedRoots.put(deleted, comparison.getMatch(deleted));
            }
        }
        Map<Object, List<Diff>> byUnit = new LinkedHashMap<>();
        for (Diff diff : comparison.getDifferences()) {
            Object unit = this.unitOf(diff, deletedRoots);
            if (unit != null) {
                byUnit.computeIfAbsent(unit, key -> new ArrayList<>()).add(diff);
            }
        }
        byUnit.forEach((key, unit) -> {
            if (unit.size() > 1) {
                unit.forEach(diff -> this.units.put(diff, unit));
                if (deletedRoots.containsValue(key)) {
                    this.deletionUnits.add(unit);
                }
            }
        });
    }

    /**
     * Gives the unit of a change: the outermost element deleted by a version around the changed element, else the
     * value or multiplicity holding it, else none.
     */
    private Object unitOf(Diff diff, Map<EObject, Match> deletedRoots) {
        List<EObject> ancestors = new ArrayList<>();
        for (EObject ancestor = this.changedObject(diff); ancestor != null; ancestor = ancestor.eContainer()) {
            ancestors.add(ancestor);
        }
        int deletionDepth = -1;
        for (int depth = 0; depth < ancestors.size(); depth++) {
            if (deletedRoots.containsKey(ancestors.get(depth))) {
                deletionDepth = depth;
            }
        }
        int valueDepth = this.valueDepth(ancestors);
        // The outermost unit wins: a deletion inside a value changes the value, a value inside a deletion is deleted.
        Object unit = null;
        if (valueDepth > deletionDepth) {
            unit = diff.getMatch().getComparison().getMatch(ancestors.get(valueDepth));
        } else if (deletionDepth >= 0) {
            unit = deletedRoots.get(ancestors.get(deletionDepth));
        }
        return unit;
    }

    /**
     * Gives the version of the element a change is about, preferring the origin's: the element itself for a
     * containment change, its owner otherwise.
     */
    private EObject changedObject(Diff diff) {
        Match changed = diff.getMatch();
        if (diff instanceof ReferenceChange change && change.getReference().isContainment() && changed.getComparison().getMatch(change.getValue()) != null) {
            changed = changed.getComparison().getMatch(change.getValue());
        }
        EObject object = changed.getOrigin();
        if (object == null) {
            object = changed.getLeft();
        }
        if (object == null) {
            object = changed.getRight();
        }
        return object;
    }

    /**
     * Finds the outermost anonymous expression or multiplicity range among the anonymous ancestors of an element:
     * the value written as a whole in the text.
     *
     * @return its index in the ancestors, or -1.
     */
    private int valueDepth(List<EObject> ancestors) {
        int valueDepth = -1;
        for (int depth = 0; depth < ancestors.size() && !(ancestors.get(depth) instanceof Element element && element.getDeclaredName() != null); depth++) {
            if (ancestors.get(depth) instanceof Expression || ancestors.get(depth) instanceof MultiplicityRange) {
                valueDepth = depth;
            }
        }
        return valueDepth;
    }

    /**
     * Gives the changes that must be merged or discarded together with a change.
     */
    private List<Diff> unitOf(Diff diff) {
        return this.units.getOrDefault(diff, List.of(diff));
    }

    private List<Diff> draftUnitOf(Diff diff) {
        return this.unitOf(diff).stream().filter(member -> member.getSource() == DifferenceSource.RIGHT).toList();
    }

    /**
     * Gives the origin version of the element a containment deletion removes, or {@code null} for other differences.
     */
    private EObject deletedOriginObject(Diff diff) {
        EObject deleted = null;
        if (diff instanceof ReferenceChange change && change.getKind() == DifferenceKind.DELETE && change.getReference().isContainment()) {
            Match match = diff.getMatch().getComparison().getMatch(change.getValue());
            if (match != null) {
                deleted = match.getOrigin();
            }
        }
        return deleted;
    }

    /**
     * Lists every change made in the current model or in the draft since the origin, in a stable order.
     *
     * @return the changes of both sides.
     */
    public List<SysMLChange> changes() {
        return List.copyOf(this.changes.values());
    }

    /**
     * Lists the conflicts still waiting for a decision.
     *
     * @return the pending conflicts.
     */
    public List<SysMLConflict> pendingConflicts() {
        return this.conflicts.entrySet().stream()
                .filter(entry -> !this.resolved.contains(entry.getValue()))
                .map(entry -> this.toConflict(entry.getKey(), entry.getValue()))
                .toList();
    }

    /**
     * Applies to the current model every draft change that neither belongs to a pending conflict nor depends on one.
     * <p>
     * The draft changes depending on a pending conflict are reported as blocked, as are the draft changes of a deletion,
     * a value or a multiplicity of which another change is in a pending conflict; they are merged once their conflict
     * is settled in favor of the draft and discarded otherwise.
     * </p>
     *
     * @return what this step merged and what is left.
     */
    public SysMLMergeReport mergeNonConflictingChanges() {
        return this.mergeNonConflictingChanges(Runnable::run);
    }

    /**
     * Merges the non-conflicting changes and hands off updates to the imported wording adapters.
     *
     * @param deferWording
     *            receives the wording updates in merge order. The caller runs them after accepting the model changes.
     * @return the result of the merge.
     */
    public SysMLMergeReport mergeNonConflictingChanges(Consumer<Runnable> deferWording) {
        List<SysMLChange> merged = new ArrayList<>();
        List<SysMLChange> overridden = new ArrayList<>();
        List<SysMLChange> blocked = new ArrayList<>();
        for (Diff diff : this.unresolvedDraftDiffs()) {
            if (diff.getState() != DifferenceState.UNRESOLVED) {
                // Already merged along with a change that required it.
                continue;
            }
            if (this.isPending(diff.getConflict())) {
                continue;
            }
            List<Diff> group = this.draftUnitOf(diff);
            if (this.unitOf(diff).stream().anyMatch(member -> this.isPending(member.getConflict()))) {
                blocked.add(this.changes.get(diff));
                continue;
            }
            Set<Diff> toMerge = this.diffsToMerge(group);
            if (toMerge.containsAll(group)) {
                this.merge(toMerge, deferWording);
                this.report(toMerge, merged, overridden);
            } else {
                // A change it requires is in a pending conflict.
                blocked.add(this.changes.get(diff));
            }
        }
        this.wording.carryEditedRefs(deferWording);
        return new SysMLMergeReport(merged, List.of(), overridden, blocked, this.pendingConflicts(), List.of());
    }

    /**
     * Settles conflicts with the user's decisions, then merges the draft changes these decisions unblocked.
     * <p>
     * Decisions are checked before anything is applied: if one of them names an unknown or already settled conflict,
     * if two of them name the same conflict, or if taking the draft of a conflict requires a draft change of another
     * conflict that does not take the draft too, no decision is applied and the report tells why.
     * </p>
     *
     * @param decisions
     *            at most one decision per conflict; conflicts without a decision stay pending.
     * @return what this step merged, discarded and what is left, or the reasons why the decisions were rejected.
     */
    public SysMLMergeReport resolve(Collection<SysMLConflictDecision> decisions) {
        Map<Conflict, ConflictResolution> resolutions = new LinkedHashMap<>();
        List<String> rejected = this.checkDecisions(decisions, resolutions);
        SysMLMergeReport report;
        if (rejected.isEmpty()) {
            report = this.apply(resolutions);
        } else {
            report = new SysMLMergeReport(List.of(), List.of(), List.of(), List.of(), this.pendingConflicts(), rejected);
        }
        return report;
    }

    /**
     * Settles conflicts with checked decisions, then merges the draft changes these decisions unblocked.
     */
    private SysMLMergeReport apply(Map<Conflict, ConflictResolution> resolutions) {
        List<SysMLChange> merged = new ArrayList<>();
        List<SysMLChange> discarded = new ArrayList<>();
        List<SysMLChange> overridden = new ArrayList<>();
        resolutions.forEach((conflict, resolution) -> {
            List<Diff> draftDiffs = this.draftDiffsOf(conflict);
            if (resolution == ConflictResolution.TAKE_DRAFT) {
                // The concurrent changes of the conflict, and of the deletion, value or multiplicity it is about, give way.
                List<Diff> concurrent = conflict.getDifferences().stream()
                        .flatMap(diff -> this.unitOf(diff).stream())
                        .filter(diff -> diff.getSource() == DifferenceSource.LEFT && diff.getState() == DifferenceState.UNRESOLVED)
                        .distinct()
                        .toList();
                this.merge(concurrent);
                this.report(concurrent, merged, overridden);
                Set<Diff> toMerge = new LinkedHashSet<>(this.takingDraft(conflict, resolutions).getAllDiffsToMerge(draftDiffs));
                toMerge.removeIf(diff -> diff.getState() != DifferenceState.UNRESOLVED);
                this.merge(toMerge);
                this.report(toMerge, merged, overridden);
            } else {
                draftDiffs.forEach(diff -> this.discardWithDependents(diff, discarded));
            }
            this.resolved.add(conflict);
        });
        SysMLMergeReport unblocked = this.mergeNonConflictingChanges();
        merged.addAll(unblocked.merged());
        overridden.addAll(unblocked.overridden());
        return new SysMLMergeReport(merged, discarded, overridden, unblocked.blocked(), unblocked.pendingConflicts(), List.of());
    }

    /**
     * Maps each decision to the pending conflict it settles, and tells why the decisions that cannot settle their
     * conflict are rejected.
     */
    private List<String> checkDecisions(Collection<SysMLConflictDecision> decisions, Map<Conflict, ConflictResolution> resolutions) {
        List<String> rejected = new ArrayList<>();
        for (SysMLConflictDecision decision : decisions) {
            Optional<String> rejection = this.rejection(decision);
            if (rejection.isPresent()) {
                rejected.add(rejection.get());
            } else if (resolutions.put(this.conflicts.get(decision.conflictId()), decision.resolution()) != null) {
                rejected.add("Several decisions for conflict: " + decision.conflictId());
            }
        }
        for (SysMLConflictDecision decision : decisions) {
            Conflict conflict = this.conflicts.get(decision.conflictId());
            if (decision.resolution() == ConflictResolution.TAKE_DRAFT && resolutions.get(conflict) == ConflictResolution.TAKE_DRAFT) {
                List<Diff> draftDiffs = this.draftDiffsOf(conflict);
                if (!this.takingDraft(conflict, resolutions).getAllDiffsToMerge(draftDiffs).containsAll(draftDiffs)) {
                    rejected.add("The draft of conflict " + decision.conflictId() + " depends on another pending conflict, which must take the draft too");
                }
            }
        }
        return rejected;
    }

    /**
     * Lists the draft changes a decision on a conflict settles: those of the conflict and of the deletion, value or
     * multiplicity they belong to.
     */
    private List<Diff> draftDiffsOf(Conflict conflict) {
        return conflict.getDifferences().stream()
                .filter(diff -> diff.getSource() == DifferenceSource.RIGHT)
                .flatMap(diff -> this.draftUnitOf(diff).stream())
                .distinct()
                .toList();
    }

    /**
     * Computes the differences to merge when taking the draft of a conflict, leaving out those requiring a change in a
     * conflict that stays pending or keeps the current model: taking a draft must not settle other conflicts.
     */
    private ComputeDiffsToMerge takingDraft(Conflict conflict, Map<Conflict, ConflictResolution> resolutions) {
        return new ComputeDiffsToMerge(true, new DiffRelationshipComputer(this.mergers))
                .failOnRealConflictUnless(other -> other == conflict || !this.isPending(other) || resolutions.get(other) == ConflictResolution.TAKE_DRAFT);
    }

    /**
     * Tells why a decision cannot settle the conflict it names, if it cannot.
     */
    private Optional<String> rejection(SysMLConflictDecision decision) {
        Conflict conflict = this.conflicts.get(decision.conflictId());
        Optional<String> rejection = Optional.empty();
        if (conflict == null) {
            rejection = Optional.of("Unknown conflict: " + decision.conflictId());
        } else if (this.resolved.contains(conflict)) {
            rejection = Optional.of("Conflict already settled: " + decision.conflictId());
        } else if (decision.resolution() == ConflictResolution.TAKE_DRAFT && this.missingTargets.containsKey(conflict)) {
            rejection = Optional.of("The draft of conflict " + decision.conflictId() + " refers to elements deleted from the current model");
        } else if (decision.resolution() == ConflictResolution.TAKE_DRAFT && this.usedDeletions.containsKey(conflict)) {
            rejection = Optional.of("The draft of conflict " + decision.conflictId() + " deletes elements other documents use");
        }
        return rejection;
    }

    /**
     * Computes the differences to merge with draft changes, leaving out the draft changes that require a change in a
     * pending conflict, and the changes they require.
     */
    private Set<Diff> diffsToMerge(List<Diff> diffs) {
        return new ComputeDiffsToMerge(true, new DiffRelationshipComputer(this.mergers))
                .failOnRealConflictUnless(conflict -> !this.isPending(conflict))
                .getAllDiffsToMerge(diffs);
    }

    /**
     * Gives up a draft change, the other draft changes of its unit and the draft changes requiring them, which could not
     * be applied without them.
     */
    private void discardWithDependents(Diff diff, List<SysMLChange> discarded) {
        if (diff.getState() == DifferenceState.UNRESOLVED) {
            diff.setState(DifferenceState.DISCARDED);
            discarded.add(this.changes.get(diff));
            this.draftUnitOf(diff).forEach(member -> this.discardWithDependents(member, discarded));
            diff.getRequiredBy().stream().filter(dependent -> dependent.getSource() == DifferenceSource.RIGHT)
                    .forEach(dependent -> this.discardWithDependents(dependent, discarded));
        }
    }

    /**
     * Reports merged differences: the draft ones as merged, the current ones, which merging from the draft undoes, as
     * overridden.
     */
    private void report(Collection<Diff> diffs, List<SysMLChange> merged, List<SysMLChange> overridden) {
        for (Diff diff : diffs) {
            if (diff.getSource() == DifferenceSource.RIGHT) {
                merged.add(this.changes.get(diff));
            } else {
                overridden.add(this.changes.get(diff));
            }
        }
    }

    /**
     * Applies differences to the current model, the draft ones with the wording of the draft.
     */
    private void merge(Collection<Diff> diffs) {
        this.merge(diffs, Runnable::run);
    }

    private void merge(Collection<Diff> diffs, Consumer<Runnable> deferWording) {
        new BatchMerger(this.mergers).copyAllRightToLeft(diffs, new BasicMonitor());
        for (Diff diff : diffs) {
            if (diff instanceof ReferenceChange change && this.isDraftReference(change) && diff.getState() == DifferenceState.MERGED
                    && diff.getMatch().getLeft() != null) {
                this.externalReferences.redirect(diff.getMatch().getLeft(), change.getReference());
            }
        }
        this.wording.carry(diffs, deferWording);
    }

    private List<Diff> unresolvedDraftDiffs() {
        return this.changes.keySet().stream()
                .filter(diff -> diff.getSource() == DifferenceSource.RIGHT && diff.getState() == DifferenceState.UNRESOLVED)
                .toList();
    }

    private boolean isPending(Conflict conflict) {
        return conflict != null && conflict.getKind() == ConflictKind.REAL && !this.resolved.contains(conflict);
    }

    /**
     * Presents an EMF Compare conflict to the user as the changes of each side and the elements they touch.
     */
    private SysMLConflict toConflict(String id, Conflict conflict) {
        List<SysMLChange> current = new ArrayList<>();
        List<SysMLChange> draft = new ArrayList<>();
        for (Diff diff : conflict.getDifferences()) {
            SysMLChange change = this.changes.get(diff);
            if (change.source() == ChangeSource.CURRENT) {
                current.add(change);
            } else {
                draft.add(change);
            }
        }
        String description = conflict.getDifferences().stream()
                .map(diff -> this.describer.label(diff.getMatch()))
                .distinct()
                .reduce((first, second) -> first + ", " + second)
                .map(elements -> "Concurrent changes on " + elements)
                .orElse("Concurrent changes");
        List<ConflictResolution> resolutions = List.of(ConflictResolution.values());
        List<EObject> missing = this.missingTargets.get(conflict);
        List<EObject> used = this.usedDeletions.get(conflict);
        if (missing != null) {
            description = "The draft refers to elements deleted from the current model: " + this.labels(missing);
            resolutions = List.of(ConflictResolution.KEEP_CURRENT);
        } else if (used != null) {
            description = "The draft deletes elements other documents use: " + this.labels(used);
            resolutions = List.of(ConflictResolution.KEEP_CURRENT);
        }
        return new SysMLConflict(id, description, current, draft, resolutions);
    }

    private String labels(List<EObject> elements) {
        return String.join(", ", elements.stream().map(this.describer::label).distinct().toList());
    }
}
