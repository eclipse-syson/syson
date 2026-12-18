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
package org.eclipse.syson.sysml.sync.compare;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.eclipse.emf.common.util.Monitor;
import org.eclipse.emf.compare.Comparison;
import org.eclipse.emf.compare.match.eobject.IEObjectMatcher;
import org.eclipse.emf.compare.match.eobject.IdentifierEObjectMatcher;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Relationship;
import org.eclipse.syson.sysml.SysmlPackage;

/**
 * Matches the three versions of a SysML document through its structure, the way a reader relates two versions of a
 * text.
 * <p>
 * Elements sharing their identifier are the same element: a snapshot of the current model taken when the draft started
 * is related to the current model this way, whatever changed since. The draft, imported from text, has new identifiers
 * and is related to the other versions through its structure.
 * </p>
 * <p>
 * A named element is the same element when it has the same metaclass and the same path of names, or, once moved, when
 * it is the only element of its metaclass with that name. A membership or another relationship owning a single element
 * follows the element it owns: a position in a list of members means nothing. An anonymous element, such as the value
 * of an attribute or the typing of a feature, is the same element when it is the only one of its metaclass at that
 * place in matched owners, whatever its content: this also relates an element renamed in one version to its origin.
 * Anonymous siblings of the same metaclass are told apart by their content, or else by the elements they refer to, and
 * then by their place after a related sibling: the model can hold content that the text does not show, such as the
 * visibility of an expose. The remaining elements are not related: guessing would pair unrelated additions made on both
 * sides, such as two new attribute values in different places.
 * </p>
 *
 * @author cbrun
 */
public final class SysMLStructuralMatcher implements IEObjectMatcher {

    private static final int SIDES = 3;

    private static final int DRAFT = 1;

    private static final int ORIGIN = 2;

    private final Consumer<String> reportAmbiguity;

    /**
     * Creates a matcher reporting candidates whose identity cannot be established.
     *
     * @param reportAmbiguity
     *            receives ambiguous matching diagnostics
     */
    public SysMLStructuralMatcher(Consumer<String> reportAmbiguity) {
        this.reportAmbiguity = reportAmbiguity;
    }

    @Override
    public void createMatches(Comparison comparison, Iterator<? extends EObject> left, Iterator<? extends EObject> right, Iterator<? extends EObject> origin,
            Monitor monitor) {
        List<EObject> leftObjects = this.toList(left);
        List<EObject> rightObjects = this.toList(right);
        List<EObject> originObjects = this.toList(origin);
        Map<EObject, String> identifiers = new Tuples(List.of(leftObjects, rightObjects, originObjects)).identifiers(this.reportAmbiguity);
        new IdentifierEObjectMatcher(identifiers::get).createMatches(comparison, leftObjects.iterator(), rightObjects.iterator(),
                originObjects.iterator(), monitor);
    }

    /**
     * Collects an iterator into a list while preserving its order.
     *
     * @param objects
     *            the objects to collect
     * @return the objects in iteration order
     */
    private List<EObject> toList(Iterator<? extends EObject> objects) {
        List<EObject> list = new ArrayList<>();
        objects.forEachRemaining(list::add);
        return list;
    }

    /**
     * Relates the elements of the versions of one document, giving the elements of each tuple a shared identifier.
     *
     * @author cbrun
     */
    private static final class Tuples {

        private final SysMLFeatureFilter featureFilter = new SysMLFeatureFilter();

        private final List<List<EObject>> sides;

        private final List<Set<EObject>> members = new ArrayList<>();

        private final Map<EObject, EObject[]> tupleOf = new IdentityHashMap<>();

        private final List<EObject[]> tuples = new ArrayList<>();

        private final Map<EObject[], Integer> tupleIds = new IdentityHashMap<>();

        private final Map<Integer, Map<EObject, List<EStructuralFeature.Setting>>> usages = new HashMap<>();

        private final Map<EClass, List<EStructuralFeature>> storedFeaturesByType = new IdentityHashMap<>();

        /** The qualified names of the elements referred to without a path, computed from their whole ancestry. */
        private final Map<EObject, String> qualifiedNames = new IdentityHashMap<>();

        /** Tells, for each version, whether it shares the identifiers of the origin, as a snapshot and its model do. */
        private final boolean[] identifiedLikeOrigin = new boolean[SIDES];

        /**
         * Creates the correspondence state for the compared versions.
         *
         * @param sides
         *            the elements of each compared version
         */
        private Tuples(List<List<EObject>> sides) {
            this.sides = sides;
            for (List<EObject> side : sides) {
                Set<EObject> set = Collections.newSetFromMap(new IdentityHashMap<>());
                set.addAll(side);
                this.members.add(set);
            }
        }

        /**
         * Computes the identifiers: elements of the same tuple share one, the other elements have their own.
         */
        Map<EObject, String> identifiers(Consumer<String> reportAmbiguity) {
            this.matchIdentifiers();
            this.matchRoots();
            this.matchNamedElementsByPath();
            this.matchMovedNamedElements();
            this.matchOwningRelationships();
            this.matchUniqueChildren();
            if (reportAmbiguity != null && !this.identifiedLikeOrigin[DRAFT]) {
                this.reportAmbiguousDraftRenames(reportAmbiguity);
            }
            Map<EObject, String> identifiers = new IdentityHashMap<>();
            for (int index = 0; index < this.tuples.size(); index++) {
                for (EObject object : this.tuples.get(index)) {
                    if (object != null) {
                        identifiers.put(object, "sysml-structure-" + index);
                    }
                }
            }
            int unmatched = 0;
            for (List<EObject> side : this.sides) {
                for (EObject object : side) {
                    if (!identifiers.containsKey(object)) {
                        identifiers.put(object, "sysml-unmatched-" + unmatched++);
                    }
                }
            }
            return identifiers;
        }

        /** Checks the candidates left after the matcher has exhausted the evidence from other matches. */
        private void reportAmbiguousDraftRenames(Consumer<String> report) {
            for (EObject[] owner : this.tuples) {
                if (owner[ORIGIN] != null && owner[DRAFT] != null) {
                    for (EReference feature : this.containmentFeatures(owner)) {
                        this.reportAmbiguousDraftRenames(owner, feature, report);
                    }
                }
            }
        }

        private void reportAmbiguousDraftRenames(EObject[] owner, EReference feature, Consumer<String> report) {
            List<EObject> additions = this.unmatchedChildren(owner, DRAFT, feature).stream()
                    .filter(child -> this.namedElementOf(child) != null).toList();
            if (additions.isEmpty() || !owner[ORIGIN].eClass().getEAllContainments().contains(feature)) {
                return;
            }
            var index = new RenameCandidates(additions);
            Set<EObject> claims = Collections.newSetFromMap(new IdentityHashMap<>());
            for (EObject original : this.children(owner[ORIGIN], feature)) {
                EObject named = this.namedElementOf(original);
                var existing = this.tupleOf.get(original);
                if (named instanceof Element element && (existing == null || existing[DRAFT] == null)) {
                    EObject[] tuple = existing;
                    if (tuple == null) {
                        tuple = new EObject[SIDES];
                        tuple[ORIGIN] = original;
                    }
                    this.reportAmbiguousRename(element, index.find(tuple, DRAFT), claims, report);
                }
            }
        }

        private void reportAmbiguousRename(Element original, List<EObject> candidates, Set<EObject> claims, Consumer<String> report) {
            if (candidates.size() > 1 || candidates.size() == 1 && !claims.add(candidates.getFirst())) {
                String names = candidates.stream().limit(3).map(this::namedElementOf).map(Element.class::cast).map(Element::getDeclaredName)
                        .collect(Collectors.joining(", "));
                report.accept("Ambiguous rename of " + original.getQualifiedName() + ": " + names + ". Rename one declaration at a time.");
            }
        }

        /**
         * Relates the elements of the versions that share their identifier, such as the current model and a snapshot of
         * it taken when the draft started: whatever changed in the current model, they are the same element.
         * <p>
         * A draft imported from text has new identifiers, and is related to the other versions by the next phases.
         * </p>
         */
        private void matchIdentifiers() {
            Map<String, EObject[]> byIdentifier = new LinkedHashMap<>();
            Set<String> ambiguous = new HashSet<>();
            for (int side = 0; side < SIDES; side++) {
                for (EObject object : this.sides.get(side)) {
                    if (object instanceof Element element && element.getElementId() != null) {
                        EObject[] group = byIdentifier.computeIfAbsent(element.getElementId(), ignored -> new EObject[SIDES]);
                        if (group[side] != null) {
                            ambiguous.add(element.getElementId());
                        }
                        group[side] = object;
                    }
                }
            }
            ambiguous.forEach(byIdentifier::remove);
            byIdentifier.values().forEach(this::recordIdentifiedLikeOrigin);
            byIdentifier.values().forEach(this::relate);
        }

        /**
         * Records the versions holding an element of the origin under its identifier.
         */
        private void recordIdentifiedLikeOrigin(EObject[] group) {
            for (int side = 0; side < ORIGIN; side++) {
                this.identifiedLikeOrigin[side] = this.identifiedLikeOrigin[side] || group[ORIGIN] != null && group[side] != null;
            }
        }

        /**
         * Tells whether the elements of a tuple can be versions of the same element. A version sharing the identifiers
         * of the origin keeps the identifier of each element: its named element with another identifier than the named
         * element of the origin was added while the origin's was deleted, even if they look alike.
         */
        private boolean keepsIdentities(EObject[] tuple) {
            EObject origin = tuple[ORIGIN];
            boolean keeps = true;
            if (origin != null && this.namedElementOf(origin) != null) {
                for (int side = 0; side < ORIGIN && keeps; side++) {
                    keeps = tuple[side] == null || !this.identifiedLikeOrigin[side] || Objects.equals(this.identifier(origin), this.identifier(tuple[side]));
                }
            }
            return keeps;
        }

        /**
         * Tells whether an element can take the empty place of a version in a tuple without relating different elements.
         */
        private boolean accepts(EObject[] tuple, int side, EObject object) {
            EObject[] completed = tuple.clone();
            completed[side] = object;
            return this.keepsIdentities(completed);
        }

        /**
         * Reads the identifier of a SysML element.
         *
         * @param object
         *            the candidate model object
         * @return the element identifier, or null for a non-SysML object
         */
        private String identifier(EObject object) {
            String identifier = null;
            if (object instanceof Element element) {
                identifier = element.getElementId();
            }
            return identifier;
        }

        /**
         * Relates the root of each version: a document has a single root namespace.
         */
        private void matchRoots() {
            EObject[] roots = new EObject[SIDES];
            for (int side = 0; side < SIDES; side++) {
                Set<EObject> sideMembers = this.members.get(side);
                List<EObject> sideRoots = this.sides.get(side).stream().filter(object -> !sideMembers.contains(object.eContainer())).toList();
                if (sideRoots.size() == 1) {
                    roots[side] = sideRoots.get(0);
                }
            }
            this.relate(roots);
        }

        /**
         * Relates named elements having the same metaclass and the same path of names in their version.
         */
        private void matchNamedElementsByPath() {
            List<Map<String, EObject>> byPath = new ArrayList<>();
            for (int side = 0; side < SIDES; side++) {
                byPath.add(this.uniqueKeys(side, this::path));
            }
            this.matchByKeys(byPath);
        }

        /**
         * Relates the named elements left alone, which can have moved, when they are the only unmatched element of
         * their metaclass with their name in each version, possibly completing a tuple that misses one version.
         */
        private void matchMovedNamedElements() {
            List<Map<String, EObject>> byName = new ArrayList<>();
            for (int side = 0; side < SIDES; side++) {
                byName.add(this.uniqueKeys(side, object -> {
                    String key = null;
                    if (!this.tupleOf.containsKey(object)) {
                        key = this.nameKey(object);
                    }
                    return key;
                }));
            }
            for (EObject[] tuple : List.copyOf(this.tuples)) {
                String key = this.nameKey(this.referenceOf(tuple));
                for (int side = 0; side < SIDES && key != null; side++) {
                    EObject moved = byName.get(side).get(key);
                    if (tuple[side] == null && moved != null && !this.tupleOf.containsKey(moved) && this.accepts(tuple, side, moved)) {
                        tuple[side] = moved;
                        this.tupleOf.put(moved, tuple);
                    }
                }
            }
            this.matchByKeys(byName);
        }

        private String nameKey(EObject object) {
            String key = null;
            if (object instanceof Element element && element.getDeclaredName() != null) {
                key = element.eClass().getName() + ":" + element.getDeclaredName();
            }
            return key;
        }

        /**
         * Relates the relationships owning a single element to the relationships owning the matched versions of that
         * element.
         */
        private void matchOwningRelationships() {
            for (EObject[] tuple : List.copyOf(this.tuples)) {
                EObject[] owners = new EObject[SIDES];
                for (int side = 0; side < SIDES; side++) {
                    if (tuple[side] != null && tuple[side].eContainer() instanceof Relationship relationship
                            && relationship.getOwnedRelatedElement().size() == 1 && this.members.get(side).contains(relationship)) {
                        owners[side] = relationship;
                    }
                }
                this.relate(owners);
            }
        }

        /**
         * Relates, under matched owners and level by level, the children that are the only unmatched child of their
         * metaclass in their containment feature.
         */
        private void matchUniqueChildren() {
            int matched;
            do {
                // A renamed element is recognized by its content, which can refer to elements related later on: the
                // owners are visited again until no element is related any more.
                matched = this.tupleOf.size();
                Deque<EObject[]> owners = new ArrayDeque<>(this.tuples);
                while (!owners.isEmpty()) {
                    EObject[] owner = owners.pop();
                    for (EReference feature : this.containmentFeatures(owner)) {
                        this.matchChildren(owner, feature, this::signature, false, true, owners);
                        this.matchChildren(owner, feature, this::references, true, false, owners);
                        this.matchChildren(owner, feature, this::placedReferences, true, false, owners);
                        // Relationships owning a named element follow that element: they compete for a place last,
                        // which relates a renamed element to its origin.
                        this.matchChildren(owner, feature, this::anonymousType, true, false, owners);
                        this.matchChildren(owner, feature, child -> child.eClass().getName(), true, false, owners);
                        this.matchRenamedChildren(owner, feature, owners);
                        this.completeChildren(owner, feature, owners);
                    }
                }
            } while (this.tupleOf.size() > matched);
        }

        /**
         * Relates an unmatched named child of the origin to the only unmatched child of each other version that can be
         * its renamed version, when no other origin child claims that candidate.
         * <p>
         * Both versions can rename elements at the same place, such as {@code Helmet} renamed {@code Cap} in one
         * version and {@code Hat} in the other: the renamed elements kept their content.
         * </p>
         */
        private void matchRenamedChildren(EObject[] owner, EReference feature, Deque<EObject[]> owners) {
            var originals = this.unmatchedChildren(owner, ORIGIN, feature).stream()
                    .filter(original -> this.namedElementOf(original) != null).toList();
            if (originals.isEmpty()) {
                return;
            }
            List<RenameCandidates> candidates = new ArrayList<>();
            for (int side = 0; side < ORIGIN; side++) {
                candidates.add(new RenameCandidates(this.unmatchedChildren(owner, side, feature)));
            }
            var proposals = originals.stream().map(original -> this.renamedVersions(original, candidates)).toList();
            Map<EObject, Long> claims = proposals.stream().flatMap(proposal -> Arrays.stream(proposal, 0, ORIGIN)).filter(Objects::nonNull)
                    .collect(Collectors.groupingBy(Function.identity(), IdentityHashMap::new, Collectors.counting()));
            for (EObject[] proposal : proposals) {
                for (int side = 0; side < ORIGIN; side++) {
                    if (proposal[side] != null && claims.get(proposal[side]) > 1) {
                        proposal[side] = null;
                    }
                }
                EObject[] related = this.relate(proposal);
                if (related != null) {
                    owners.add(related);
                }
            }
        }

        /**
         * Proposes, for an unmatched named child of the origin, the only unmatched child of each other version that can
         * be its renamed version.
         */
        private EObject[] renamedVersions(EObject original, List<RenameCandidates> candidates) {
            EObject[] proposal = new EObject[SIDES];
            proposal[ORIGIN] = original;
            for (int side = 0; side < ORIGIN; side++) {
                List<EObject> same = candidates.get(side).find(proposal, side);
                if (same.size() == 1) {
                    proposal[side] = same.getFirst();
                }
            }
            return proposal;
        }

        /**
         * Completes the tuples of an owner's children that miss one version with the unmatched children of that version,
         * queuing the completed tuples as owners to visit.
         * <p>
         * Two versions can agree on a child while the third one changed it: an element renamed only in the current
         * model while the draft adds a sibling, or a value changed on one side only. The two agreeing versions are
         * related by their path or content first. A child of the third version then completes their tuple when it has
         * the same content, in order among identical ones, or else when it is the only candidate of its metaclass at
         * that place.
         * </p>
         */
        private void completeChildren(EObject[] owner, EReference feature, Deque<EObject[]> owners) {
            for (int side = 0; side < SIDES; side++) {
                this.completeChildrenByKey(owner, feature, side, owners, this::signature, true);
                this.completeChildrenByKey(owner, feature, side, owners, this::references, false);
                this.completeChildrenByKey(owner, feature, side, owners, this::placedReferences, false);
                List<EObject> candidates = this.unmatchedChildren(owner, side, feature);
                if (!candidates.isEmpty()) {
                    this.completeChildrenByType(owner, feature, side, owners, candidates);
                }
            }
        }

        /**
         * Completes the tuples missing a version with the unmatched children of that version having the same key: their
         * content, or what they refer to when a version holds values the others do not show.
         *
         * @param inOrder
         *            whether the tuples and children sharing a key are related in order, rather than only when the key
         *            designates a single tuple and a single child.
         */
        private void completeChildrenByKey(EObject[] owner, EReference feature, int side, Deque<EObject[]> owners, Function<EObject, String> keyOf,
                boolean inOrder) {
            List<EObject> unmatched = this.unmatchedChildren(owner, side, feature);
            if (unmatched.isEmpty()) {
                return;
            }
            var partialByKey = this.incompleteChildrenByKey(this.childTuples(owner, feature), side, keyOf);
            if (partialByKey.isEmpty()) {
                return;
            }
            Map<String, List<EObject>> candidatesByKey = new HashMap<>();
            for (EObject child : unmatched) {
                String key = keyOf.apply(child);
                if (partialByKey.containsKey(key)) {
                    candidatesByKey.computeIfAbsent(key, ignored -> new ArrayList<>()).add(child);
                }
            }
            partialByKey.forEach((key, partial) -> {
                List<EObject> candidates = candidatesByKey.getOrDefault(key, List.of());
                if (inOrder || partial.size() == 1 && candidates.size() == 1) {
                    for (int index = 0; index < Math.min(partial.size(), candidates.size()); index++) {
                        this.complete(partial.get(index), side, candidates.get(index), owners);
                    }
                }
            });
        }

        private Map<String, List<EObject[]>> incompleteChildrenByKey(Set<EObject[]> childTuples, int side, Function<EObject, String> keyOf) {
            Map<String, List<EObject[]>> partialByKey = new LinkedHashMap<>();
            for (EObject[] tuple : childTuples) {
                if (tuple[side] == null) {
                    String key = keyOf.apply(this.referenceOf(tuple));
                    if (key != null) {
                        partialByKey.computeIfAbsent(key, ignored -> new ArrayList<>()).add(tuple);
                    }
                }
            }
            return partialByKey;
        }

        /**
         * Completes the tuples missing a version with an unmatched child of their metaclass in that version: for a named
         * element, the only candidate that can be its renamed version and that no other tuple claims; for an anonymous
         * element, the only anonymous candidate when it is the only anonymous tuple missing that version.
         */
        private void completeChildrenByType(EObject[] owner, EReference feature, int side, Deque<EObject[]> owners, List<EObject> candidates) {
            List<EObject[]> partial = this.childTuples(owner, feature).stream().filter(tuple -> tuple[side] == null).toList();
            Map<EObject, List<EObject[]>> claims = new LinkedHashMap<>();
            Map<Object, List<EObject[]>> anonymousByType = new HashMap<>();
            var renameCandidates = new RenameCandidates(candidates);
            for (EObject[] tuple : partial) {
                EObject reference = this.referenceOf(tuple);
                if (this.namedElementOf(reference) == null) {
                    anonymousByType.computeIfAbsent(reference.eClass(), ignored -> new ArrayList<>()).add(tuple);
                } else {
                    List<EObject> same = renameCandidates.find(tuple, side);
                    if (same.size() == 1) {
                        claims.computeIfAbsent(same.get(0), ignored -> new ArrayList<>()).add(tuple);
                    }
                }
            }
            claims.forEach((candidate, claiming) -> {
                if (claiming.size() == 1) {
                    this.complete(claiming.get(0), side, candidate, owners);
                }
            });
            anonymousByType.forEach((type, anonymousTuples) -> {
                List<EObject> anonymous = candidates.stream()
                        .filter(candidate -> candidate.eClass() == type && this.namedElementOf(candidate) == null && !this.tupleOf.containsKey(candidate))
                        .toList();
                if (anonymousTuples.size() == 1 && anonymous.size() == 1) {
                    this.complete(anonymousTuples.get(0), side, anonymous.get(0), owners);
                }
            });
        }

        private void complete(EObject[] tuple, int side, EObject child, Deque<EObject[]> owners) {
            if (this.accepts(tuple, side, child)) {
                tuple[side] = child;
                this.tupleOf.put(child, tuple);
                owners.add(tuple);
            }
        }

        /**
         * Gives the element of a tuple other versions are compared to: its origin version if any.
         */
        private EObject referenceOf(EObject[] tuple) {
            EObject reference = tuple[ORIGIN];
            if (reference == null) {
                reference = Arrays.stream(tuple).filter(Objects::nonNull).findFirst().orElseThrow();
            }
            return reference;
        }

        /**
         * Lists the distinct tuples of the children of an owner's versions in one containment feature.
         */
        private Set<EObject[]> childTuples(EObject[] owner, EReference feature) {
            Set<EObject[]> childTuples = Collections.newSetFromMap(new IdentityHashMap<>());
            for (int side = 0; side < SIDES; side++) {
                if (owner[side] != null && owner[side].eClass().getEAllContainments().contains(feature)) {
                    for (EObject child : this.children(owner[side], feature)) {
                        EObject[] tuple = this.tupleOf.get(child);
                        if (tuple != null) {
                            childTuples.add(tuple);
                        }
                    }
                }
            }
            return childTuples;
        }

        /**
         * Indexes the evidence for named candidates before any tuples in the current pass are changed.
         */
        private final class RenameCandidates {

            private final Map<EClass, Map<String, List<EObject>>> byShape = new IdentityHashMap<>();

            private final Map<EObject, EObject> byTarget = new IdentityHashMap<>();

            private final Map<EObject[], Set<EObject>> byRetainedChild = new IdentityHashMap<>();

            private final Map<EObject, String> shapes = new IdentityHashMap<>();

            /**
             * Indexes the evidence for matching the supplied rename candidates.
             *
             * @param candidates
             *            the unmatched named candidates
             */
            private RenameCandidates(List<EObject> candidates) {
                for (EObject candidate : candidates) {
                    EObject named = Tuples.this.namedElementOf(candidate);
                    if (named != null) {
                        this.byTarget.put(named, candidate);
                        this.byShape.computeIfAbsent(candidate.eClass(), ignored -> new HashMap<>())
                                .computeIfAbsent(this.shapeOf(candidate), ignored -> new ArrayList<>()).add(candidate);
                        candidate.eAllContents().forEachRemaining(child -> {
                            var tuple = Tuples.this.tupleOf.get(child);
                            if (tuple != null) {
                                this.byRetainedChild.computeIfAbsent(tuple, ignored -> new LinkedHashSet<>()).add(candidate);
                            }
                        });
                    }
                }
            }

            private String shapeOf(EObject object) {
                return this.shapes.computeIfAbsent(object, candidate -> Tuples.this.shape(candidate, candidate, Tuples.this.namedElementOf(candidate)));
            }

            /** Reference evidence distinguishes identical declarations and can establish identity after edits. */
            private List<EObject> find(EObject[] tuple, int side) {
                EObject reference = Tuples.this.referenceOf(tuple);
                Map<String, List<EObject>> shapesOfType = this.byShape.get(reference.eClass());
                List<EObject> candidates = List.of();
                if (shapesOfType != null) {
                    Set<EObject> referenced = this.referencedInstead(tuple, side, reference.eClass());
                    if (referenced.isEmpty()) {
                        candidates = this.structurallySimilar(reference, shapesOfType);
                    } else {
                        candidates = List.copyOf(referenced);
                    }
                }
                return candidates;
            }

            private List<EObject> structurallySimilar(EObject reference, Map<String, List<EObject>> shapesOfType) {
                List<EObject> sameShape = shapesOfType.getOrDefault(this.shapeOf(reference), List.of());
                if (sameShape.size() > 1) {
                    return sameShape;
                }
                Set<EObject> retained = new LinkedHashSet<>(sameShape);
                this.addRetaining(reference, reference.eClass(), retained);
                var descendants = reference.eAllContents();
                while (descendants.hasNext() && retained.size() < 3) {
                    this.addRetaining(descendants.next(), reference.eClass(), retained);
                }
                return List.copyOf(retained);
            }

            private void addRetaining(EObject child, EClass type, Set<EObject> retained) {
                var candidates = this.byRetainedChild.get(Tuples.this.tupleOf.get(child));
                if (candidates != null) {
                    retained.addAll(candidates.stream().filter(candidate -> candidate.eClass() == type).limit(3).toList());
                }
            }

            private Set<EObject> referencedInstead(EObject[] tuple, int side, EClass type) {
                Set<EObject> referenced = new LinkedHashSet<>();
                for (int other = 0; other < SIDES; other++) {
                    if (tuple[other] != null && other != side) {
                        EObject previous = Objects.requireNonNullElse(Tuples.this.namedElementOf(tuple[other]), tuple[other]);
                        for (var usage : Tuples.this.usages(other).getOrDefault(previous, List.of())) {
                            this.collectReferencedCandidates(usage, side, type, referenced);
                        }
                    }
                }
                return referenced;
            }

            private void collectReferencedCandidates(EStructuralFeature.Setting usage, int side, EClass type, Set<EObject> referenced) {
                EObject[] referrer = Tuples.this.tupleOf.get(usage.getEObject());
                if (referrer == null || referrer[side] == null) {
                    return;
                }
                Object target = referrer[side].eGet(usage.getEStructuralFeature(), false);
                if (target instanceof List<?> list) {
                    list.forEach(item -> this.addReferenced(referenced, item, type));
                } else {
                    this.addReferenced(referenced, target, type);
                }
            }

            private void addReferenced(Set<EObject> referenced, Object target, EClass type) {
                EObject candidate = this.byTarget.get(target);
                if (candidate != null && candidate.eClass() == type) {
                    referenced.add(candidate);
                }
            }
        }

        /**
         * Indexes the references between the elements of a version by their target.
         */
        private Map<EObject, List<EStructuralFeature.Setting>> usages(int side) {
            return this.usages.computeIfAbsent(side, ignored -> {
                Map<EObject, List<EStructuralFeature.Setting>> index = new IdentityHashMap<>();
                for (EObject object : this.sides.get(side)) {
                    for (EReference reference : object.eClass().getEAllReferences()) {
                        if (this.isStoredContent(reference) && !reference.isContainment() && object.eIsSet(reference)) {
                            this.index(object, reference, index);
                        }
                    }
                }
                return index;
            });
        }

        private void index(EObject object, EReference reference, Map<EObject, List<EStructuralFeature.Setting>> index) {
            Object value = object.eGet(reference, false);
            List<?> targets = List.of(value);
            if (value instanceof List<?> list) {
                targets = list;
            }
            for (Object target : targets) {
                index.computeIfAbsent((EObject) target, ignored -> new ArrayList<>()).add(((InternalEObject) object).eSetting(reference));
            }
        }

        /**
         * Gives the named element a child stands for: itself, or the named element a relationship owns.
         */
        private EObject namedElementOf(EObject child) {
            EObject named = null;
            if (this.isIdentifiedByMember(child)) {
                named = ((Relationship) child).getOwnedRelatedElement().get(0);
            } else if (child instanceof Element element && element.getDeclaredName() != null) {
                named = element;
            }
            return named;
        }

        /**
         * Describes the content of an element like {@link #signature(EObject)}, leaving out the names of one of its
         * elements. References name their targets independently of renames: an element of the described content by
         * its metaclass, a related element by its tuple, and other elements by their path.
         */
        private String shape(EObject object, EObject root, EObject renamed) {
            StringBuilder builder = new StringBuilder(object.eClass().getName()).append('{');
            List<EStructuralFeature> features = this.storedFeaturesByType.computeIfAbsent(object.eClass(), this::storedFeatures);
            for (EStructuralFeature feature : features) {
                boolean name = object == renamed && (feature == SysmlPackage.eINSTANCE.getElement_DeclaredName()
                        || feature == SysmlPackage.eINSTANCE.getElement_DeclaredShortName());
                if (!name && object.eIsSet(feature)) {
                    builder.append(feature.getName()).append('=');
                    Object value = object.eGet(feature, false);
                    List<?> values = List.of(value);
                    if (value instanceof List<?> list) {
                        values = list;
                    }
                    for (Object item : values) {
                        builder.append(this.shapeOfValue(feature, item, root, renamed)).append(',');
                    }
                    builder.append(';');
                }
            }
            return builder.append('}').toString();
        }

        /**
         * Lists stored content features that are not replaced by computed redefinitions.
         *
         * @param type
         *            the element type
         * @return the features contributing stored user content
         */
        private List<EStructuralFeature> storedFeatures(EClass type) {
            Set<EObject> computed = this.featureFilter.derivedRedefinitions(type);
            computed.addAll(this.featureFilter.redefinedByReferences(type));
            return type.getEAllStructuralFeatures().stream()
                    .filter(this::isStoredContent)
                    .filter(feature -> !computed.contains(feature))
                    .toList();
        }

        private String shapeOfValue(EStructuralFeature feature, Object item, EObject root, EObject renamed) {
            String shape;
            if (feature instanceof EReference reference && reference.isContainment()) {
                shape = this.shape((EObject) item, root, renamed);
            } else if (item instanceof EObject target && EcoreUtil.isAncestor(root, target)) {
                shape = "#" + target.eClass().getName();
            } else if (item instanceof EObject target) {
                shape = this.nameOfTarget(target);
            } else {
                shape = String.valueOf(item);
            }
            return shape;
        }

        /**
         * Names an element referred to from outside of it independently of renames: a related element by its tuple, and
         * other elements by their path.
         */
        private String nameOfTarget(EObject target) {
            String name;
            if (this.tupleOf.containsKey(target)) {
                name = "@" + this.tupleIds.get(this.tupleOf.get(target));
            } else {
                name = Objects.requireNonNullElse(this.path(target), target.eClass().getName());
            }
            return name;
        }

        /**
         * Relates the children of an owner having the same key in each version, queuing the new tuples as owners to
         * visit.
         *
         * @param needsOrigin
         *            whether a child must exist in the origin when its owner does: two additions are not the same
         *            element because they took the same place.
         * @param inOrder
         *            whether the children sharing a key in a version are related in order, rather than left alone.
         */
        private void matchChildren(EObject[] owner, EReference feature, Function<EObject, String> keyOf, boolean needsOrigin, boolean inOrder,
                Deque<EObject[]> owners) {
            for (EObject[] children : this.childrenByKey(owner, feature, keyOf, inOrder)) {
                boolean related = !needsOrigin || owner[ORIGIN] == null || children[ORIGIN] != null;
                EObject[] tuple = null;
                if (related) {
                    tuple = this.relate(children);
                }
                if (tuple != null) {
                    owners.add(tuple);
                }
            }
        }

        /**
         * Keys a child by its metaclass unless it is a relationship identified by the named element it owns.
         */
        private String anonymousType(EObject child) {
            String type = null;
            if (!this.isIdentifiedByMember(child)) {
                type = child.eClass().getName();
            }
            return type;
        }

        private boolean isIdentifiedByMember(EObject object) {
            return object instanceof Relationship relationship && relationship.getOwnedRelatedElement().size() == 1
                    && relationship.getOwnedRelatedElement().get(0).getDeclaredName() != null;
        }

        /**
         * Describes the content of an element: its metaclass, stored values, the elements it refers to and the content
         * of its children. Identical anonymous siblings, such as two transitions between the same states, are told
         * apart by what they refer to.
         * <p>
         * Referenced elements are named independently of renames, as in {@link #shape(EObject, EObject, EObject)}: the
         * content of an element is the same in a version where an element it refers to, or one of its ancestors, was
         * renamed.
         * </p>
         */
        private String signature(EObject object) {
            return this.shape(object, object, null);
        }

        /**
         * Describes an anonymous element by its metaclass and the elements outside of it that it and its content refer
         * to, whatever the values and the structure of that content.
         * <p>
         * The model can hold content that its text does not show, or shows the same way as the content a parse of the
         * text creates: the visibility of an expose, always written {@code expose A;}, the order of the relationships of
         * a feature, or the parameters of an expression such as {@code 80 [SI::centimetre]}. The element read from the
         * text and the element of the model then differ in their content, yet they are the same element when no sibling
         * refers to the same elements, such as {@code :>> length} and {@code :>> width} redefining different features.
         * A named element, or a relationship owning one, is left to the phases relating names.
         * </p>
         */
        private String references(EObject object) {
            String references = null;
            if (this.namedElementOf(object) == null) {
                List<String> targets = new ArrayList<>();
                this.collectOuterTargets(object, object, targets);
                object.eAllContents().forEachRemaining(content -> this.collectOuterTargets(content, object, targets));
                Collections.sort(targets);
                references = object.eClass().getName() + targets;
            }
            return references;
        }

        /**
         * Describes an anonymous element like {@link #references(EObject)}, and by its place: the nearest sibling before
         * it that is related to the other versions.
         * <p>
         * Some elements are only told apart by their place: a succession written {@code then action start;} refers to
         * nothing in the model, its source and target being the actions around it.
         * </p>
         */
        private String placedReferences(EObject object) {
            String placed = this.references(object);
            if (placed != null && object.eContainer() != null && object.eContainmentFeature().isMany()) {
                List<?> siblings = (List<?>) object.eContainer().eGet(object.eContainmentFeature(), false);
                String previous = "first";
                for (int index = siblings.indexOf(object) - 1; index >= 0 && "first".equals(previous); index--) {
                    EObject[] tuple = this.tupleOf.get(siblings.get(index));
                    if (tuple != null) {
                        previous = "@" + this.tupleIds.get(tuple);
                    }
                }
                placed = placed + " after " + previous;
            }
            return placed;
        }

        /**
         * Names an element referred to like {@link #nameOfTarget(EObject)}, or else by its qualified name, which also
         * names the elements whose name comes from the feature they redefine, such as the {@code length} of
         * {@code RectangularCuboid}: two siblings redefining different features of a library are told apart.
         */
        private String nameOfOuterTarget(EObject target) {
            String name = this.nameOfTarget(target);
            if (!this.tupleOf.containsKey(target) && this.path(target) == null && target instanceof Element element) {
                String qualifiedName = this.qualifiedNames.computeIfAbsent(element, ignored -> Objects.requireNonNullElse(element.getQualifiedName(), ""));
                if (!qualifiedName.isEmpty()) {
                    name = qualifiedName;
                }
            }
            return name;
        }

        /**
         * Adds the names of the elements outside of a root that an element of its content refers to.
         */
        private void collectOuterTargets(EObject object, EObject root, List<String> targets) {
            for (EStructuralFeature feature : this.storedFeaturesByType.computeIfAbsent(object.eClass(), this::storedFeatures)) {
                if (feature instanceof EReference reference && !reference.isContainment() && object.eIsSet(reference)) {
                    this.valuesOf(object, reference).stream()
                            .filter(item -> item instanceof EObject target && !EcoreUtil.isAncestor(root, target))
                            .forEach(target -> targets.add(reference.getName() + "=" + this.nameOfOuterTarget((EObject) target)));
                }
            }
        }

        /**
         * Gives the values of a feature of an element as a list, whether the feature holds one value or many.
         */
        private List<?> valuesOf(EObject object, EStructuralFeature feature) {
            Object value = object.eGet(feature, false);
            List<?> values = List.of(value);
            if (value instanceof List<?> list) {
                values = list;
            }
            return values;
        }

        /**
         * Tells whether a feature holds content a user writes, rather than derived values, identifiers or the owner.
         */
        private boolean isStoredContent(EStructuralFeature feature) {
            boolean container = feature instanceof EReference reference && reference.isContainer();
            return !feature.isDerived() && !feature.isTransient() && !container && feature != SysmlPackage.eINSTANCE.getElement_ElementId();
        }

        /**
         * Groups, per key, the unmatched children of an owner's versions in one containment feature.
         * <p>
         * Children sharing a key in a version are grouped in order when {@code inOrder} is set, left out otherwise.
         * Identical anonymous siblings, such as the two implicit parameters of a transition, have the same content:
         * relating them in order gives the same model as any other pairing.
         * </p>
         */
        private List<EObject[]> childrenByKey(EObject[] owner, EReference feature, Function<EObject, String> keyOf, boolean inOrder) {
            List<List<EObject>> unmatchedBySide = new ArrayList<>(SIDES);
            int sidesWithCandidates = 0;
            for (int side = 0; side < SIDES; side++) {
                List<EObject> unmatched = this.unmatchedChildren(owner, side, feature);
                unmatchedBySide.add(unmatched);
                if (!unmatched.isEmpty()) {
                    sidesWithCandidates++;
                }
            }
            if (sidesWithCandidates < 2) {
                return List.of();
            }
            List<EObject[]> groups = new ArrayList<>();
            for (List<List<EObject>> children : this.unmatchedChildrenByKey(unmatchedBySide, keyOf).values()) {
                int count = children.stream().mapToInt(List::size).max().orElse(0);
                if (inOrder || count == 1) {
                    for (int index = 0; index < count; index++) {
                        groups.add(this.group(children, index));
                    }
                }
            }
            return groups;
        }

        private Map<String, List<List<EObject>>> unmatchedChildrenByKey(List<List<EObject>> unmatchedBySide, Function<EObject, String> keyOf) {
            Map<String, List<List<EObject>>> byKey = new LinkedHashMap<>();
            for (int side = 0; side < SIDES; side++) {
                for (EObject child : unmatchedBySide.get(side)) {
                    String key = keyOf.apply(child);
                    if (key != null) {
                        byKey.computeIfAbsent(key, ignored -> List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>())).get(side).add(child);
                    }
                }
            }
            return byKey;
        }

        /**
         * Groups the children found at a given rank in each version.
         */
        private EObject[] group(List<List<EObject>> children, int index) {
            EObject[] group = new EObject[SIDES];
            for (int side = 0; side < SIDES; side++) {
                if (index < children.get(side).size()) {
                    group[side] = children.get(side).get(index);
                }
            }
            return group;
        }

        /**
         * Lists the children of one version of an owner in a containment feature that are not matched yet.
         */
        private List<EObject> unmatchedChildren(EObject[] owner, int side, EReference feature) {
            List<EObject> unmatched = List.of();
            if (owner[side] != null && owner[side].eClass().getEAllContainments().contains(feature)) {
                unmatched = this.children(owner[side], feature).stream()
                        .filter(child -> !this.tupleOf.containsKey(child) && this.members.get(side).contains(child))
                        .toList();
            }
            return unmatched;
        }

        private List<EReference> containmentFeatures(EObject[] owner) {
            List<EReference> features = new ArrayList<>();
            for (EObject object : owner) {
                if (object != null) {
                    object.eClass().getEAllContainments().stream().filter(feature -> !features.contains(feature)).forEach(features::add);
                }
            }
            return features;
        }

        /**
         * Lists the children held by one containment feature.
         *
         * @param owner
         *            the object holding the children
         * @param feature
         *            the containment feature to read
         * @return the children in containment order
         */
        private List<EObject> children(EObject owner, EReference feature) {
            List<EObject> children = new ArrayList<>();
            Object value = owner.eGet(feature, false);
            if (value instanceof List<?> list) {
                list.stream().filter(EObject.class::isInstance).map(EObject.class::cast).forEach(children::add);
            } else if (value instanceof EObject child) {
                children.add(child);
            }
            return children;
        }

        /**
         * Indexes the elements of a version by a key, leaving out the keys shared by several elements of that version.
         */
        private Map<String, EObject> uniqueKeys(int side, Function<EObject, String> keyOf) {
            Map<String, EObject> byKey = new HashMap<>();
            Set<String> ambiguous = new HashSet<>();
            for (EObject object : this.sides.get(side)) {
                String key = keyOf.apply(object);
                if (key != null && byKey.put(key, object) != null) {
                    ambiguous.add(key);
                }
            }
            ambiguous.forEach(byKey::remove);
            return byKey;
        }

        private void matchByKeys(List<Map<String, EObject>> byKey) {
            Set<String> keys = new LinkedHashSet<>();
            byKey.forEach(map -> keys.addAll(map.keySet()));
            for (String key : keys) {
                EObject[] tuple = new EObject[SIDES];
                for (int side = 0; side < SIDES; side++) {
                    tuple[side] = byKey.get(side).get(key);
                }
                this.relate(tuple);
            }
        }

        /**
         * Gives the path of names of a named element, made of the metaclasses and names of its named ancestors.
         */
        private String path(EObject object) {
            String path = null;
            if (object instanceof Element element && element.getDeclaredName() != null) {
                StringBuilder builder = new StringBuilder();
                EObject current = object;
                while (current != null) {
                    if (current instanceof Element ancestor && ancestor.getDeclaredName() != null) {
                        builder.insert(0, "/" + ancestor.eClass().getName() + ":" + ancestor.getDeclaredName());
                    }
                    current = current.eContainer();
                }
                path = builder.toString();
            }
            return path;
        }

        /**
         * Relates elements of at least two versions having the same metaclass, either as a new tuple or by completing
         * the tuple some of them already belong to.
         * <p>
         * A tuple is only completed in its empty places: an element related to another element of its own version is
         * never related again.
         * </p>
         *
         * @return the new or completed tuple, or {@code null} if nothing was related.
         */
        private EObject[] relate(EObject[] proposal) {
            int present = 0;
            Object type = null;
            boolean consistent = true;
            EObject[] existing = null;
            for (int side = 0; side < SIDES; side++) {
                EObject object = proposal[side];
                if (object != null) {
                    present++;
                    consistent = consistent && (type == null || type == object.eClass());
                    type = object.eClass();
                    EObject[] tuple = this.tupleOf.get(object);
                    if (tuple != null) {
                        consistent = consistent && (existing == null || existing == tuple);
                        existing = tuple;
                    }
                }
            }
            EObject[] related = null;
            if (consistent && present >= 2 && this.keepsIdentities(this.completed(existing, proposal))) {
                related = this.add(existing, proposal);
            }
            return related;
        }

        /**
         * Adds a proposal as a new tuple, or completes the tuple some of its elements already belong to.
         */
        private EObject[] add(EObject[] existing, EObject[] proposal) {
            EObject[] related;
            if (existing == null) {
                related = proposal;
                this.tupleIds.put(proposal, this.tuples.size());
                this.tuples.add(proposal);
                Arrays.stream(proposal).filter(Objects::nonNull).forEach(object -> this.tupleOf.put(object, proposal));
            } else {
                related = this.completeWith(existing, proposal);
            }
            return related;
        }

        /**
         * Gives the tuple a proposal would make, completing the tuple some of its elements already belong to.
         */
        private EObject[] completed(EObject[] existing, EObject[] proposal) {
            EObject[] completed = proposal;
            if (existing != null) {
                completed = existing.clone();
                for (int side = 0; side < SIDES; side++) {
                    if (completed[side] == null) {
                        completed[side] = proposal[side];
                    }
                }
            }
            return completed;
        }

        /**
         * Puts the elements of a proposal that are not related yet in the empty places of a tuple, if they all fit.
         */
        private EObject[] completeWith(EObject[] tuple, EObject[] proposal) {
            boolean fits = true;
            boolean completed = false;
            for (int side = 0; side < SIDES; side++) {
                if (proposal[side] != null && tuple[side] != proposal[side]) {
                    fits = fits && tuple[side] == null;
                    completed = true;
                }
            }
            EObject[] related = null;
            if (fits && completed) {
                for (int side = 0; side < SIDES; side++) {
                    if (proposal[side] != null && tuple[side] == null) {
                        tuple[side] = proposal[side];
                        this.tupleOf.put(proposal[side], tuple);
                    }
                }
                related = tuple;
            }
            return related;
        }
    }
}
