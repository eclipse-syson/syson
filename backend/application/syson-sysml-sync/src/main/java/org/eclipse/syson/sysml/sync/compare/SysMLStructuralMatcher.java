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
import java.util.function.Function;

import org.eclipse.emf.common.util.Monitor;
import org.eclipse.emf.compare.Comparison;
import org.eclipse.emf.compare.match.eobject.IEObjectMatcher;
import org.eclipse.emf.compare.match.eobject.IdentifierEObjectMatcher;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Relationship;
import org.eclipse.syson.sysml.SysmlPackage;

/**
 * Matches the three versions of a SysML document through its structure, the way a reader relates two versions of a
 * text.
 * <p>
 * A named element is the same element when it has the same metaclass and the same path of names, or, once moved, when
 * it is the only element of its metaclass with that name. A membership or another relationship owning a single element
 * follows the element it owns: a position in a list of members means nothing. An anonymous element, such as the value
 * of an attribute or the typing of a feature, is the same element when it is the only one of its metaclass at that
 * place in matched owners, whatever its content: this also relates an element renamed in one version to its origin.
 * Anonymous siblings of the same metaclass are told apart by their content. The remaining elements are not related:
 * guessing would pair unrelated additions made on both sides, such as two new attribute values in different places.
 * </p>
 *
 * @author cbrun
 */
final class SysMLStructuralMatcher implements IEObjectMatcher {

    private static final int SIDES = 3;

    private static final int ORIGIN = 2;

    @Override
    public void createMatches(Comparison comparison, Iterator<? extends EObject> left, Iterator<? extends EObject> right, Iterator<? extends EObject> origin,
            Monitor monitor) {
        List<EObject> leftObjects = toList(left);
        List<EObject> rightObjects = toList(right);
        List<EObject> originObjects = toList(origin);
        Map<EObject, String> identifiers = new Tuples(List.of(leftObjects, rightObjects, originObjects)).identifiers();
        new IdentifierEObjectMatcher(identifiers::get).createMatches(comparison, leftObjects.iterator(), rightObjects.iterator(),
                originObjects.iterator(), monitor);
    }

    private static List<EObject> toList(Iterator<? extends EObject> objects) {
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

        private final List<List<EObject>> sides;

        private final List<Set<EObject>> members = new ArrayList<>();

        private final Map<EObject, EObject[]> tupleOf = new IdentityHashMap<>();

        private final List<EObject[]> tuples = new ArrayList<>();

        private final Map<EObject, String> signatures = new IdentityHashMap<>();

        Tuples(List<List<EObject>> sides) {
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
        Map<EObject, String> identifiers() {
            this.matchRoots();
            this.matchNamedElementsByPath();
            this.matchMovedNamedElements();
            this.matchOwningRelationships();
            this.matchUniqueChildren();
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
            this.addIfConsistent(roots);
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
                String key = this.nameKey(Arrays.stream(tuple).filter(Objects::nonNull).findFirst().orElseThrow());
                for (int side = 0; side < SIDES && key != null; side++) {
                    EObject moved = byName.get(side).get(key);
                    if (tuple[side] == null && moved != null && !this.tupleOf.containsKey(moved)) {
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
                this.addIfConsistent(owners);
            }
        }

        /**
         * Relates, under matched owners and level by level, the children that are the only unmatched child of their
         * metaclass in their containment feature.
         */
        private void matchUniqueChildren() {
            Deque<EObject[]> owners = new ArrayDeque<>(this.tuples);
            while (!owners.isEmpty()) {
                EObject[] owner = owners.pop();
                for (EReference feature : this.containmentFeatures(owner)) {
                    this.matchChildren(owner, feature, this::signature, false, owners);
                    // Relationships owning a named element follow that element: they compete for a place last, which
                    // relates a renamed element to its origin.
                    this.matchChildren(owner, feature, this::anonymousType, true, owners);
                    this.matchChildren(owner, feature, child -> child.eClass().getName(), true, owners);
                }
            }
        }

        /**
         * Relates the children of an owner that are alone with their key in each version, queuing the new tuples as
         * owners to visit.
         *
         * @param needsOrigin
         *            whether a child must exist in the origin when its owner does: two additions are not the same
         *            element because they took the same place.
         */
        private void matchChildren(EObject[] owner, EReference feature, Function<EObject, String> keyOf, boolean needsOrigin, Deque<EObject[]> owners) {
            for (EObject[] children : this.uniqueChildren(owner, feature, keyOf)) {
                boolean related = !needsOrigin || owner[ORIGIN] == null || children[ORIGIN] != null;
                if (related && this.addIfConsistent(children)) {
                    owners.add(children);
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
         * Describes the content of an element: its metaclass, stored values, the elements it refers to by their path,
         * and the content of its children. Identical anonymous siblings, such as two transitions between the same
         * states, are told apart by what they refer to.
         */
        private String signature(EObject object) {
            String signature = this.signatures.get(object);
            if (signature == null) {
                StringBuilder builder = new StringBuilder(object.eClass().getName()).append('{');
                Set<EObject> computed = SysMLFeatureFilter.derivedRedefinitions(object.eClass());
                computed.addAll(SysMLFeatureFilter.redefinedByReferences(object.eClass()));
                for (EStructuralFeature feature : object.eClass().getEAllStructuralFeatures()) {
                    if (isStoredContent(feature) && !computed.contains(feature) && object.eIsSet(feature)) {
                        builder.append(feature.getName()).append('=');
                        this.appendValues(builder, feature, object.eGet(feature, false));
                        builder.append(';');
                    }
                }
                signature = builder.append('}').toString();
                this.signatures.put(object, signature);
            }
            return signature;
        }

        /**
         * Tells whether a feature holds content a user writes, rather than derived values, identifiers or the owner.
         */
        private static boolean isStoredContent(EStructuralFeature feature) {
            boolean container = feature instanceof EReference reference && reference.isContainer();
            return !feature.isDerived() && !feature.isTransient() && !container && feature != SysmlPackage.eINSTANCE.getElement_ElementId();
        }

        /**
         * Appends the values of a feature: the content of contained elements, the path of referenced ones.
         */
        private void appendValues(StringBuilder builder, EStructuralFeature feature, Object value) {
            List<?> values = List.of(value);
            if (value instanceof List<?> list) {
                values = list;
            }
            boolean containment = feature instanceof EReference reference && reference.isContainment();
            for (Object item : values) {
                if (containment) {
                    builder.append(this.signature((EObject) item));
                } else if (item instanceof EObject target) {
                    builder.append(Objects.requireNonNullElse(this.path(target), target.eClass().getName()));
                } else {
                    builder.append(item);
                }
                builder.append(',');
            }
        }

        /**
         * Groups, per key, the unmatched children of an owner's versions in one containment feature, keeping the groups
         * where each version has at most one such child.
         */
        private List<EObject[]> uniqueChildren(EObject[] owner, EReference feature, Function<EObject, String> keyOf) {
            Map<String, EObject[]> byKey = new LinkedHashMap<>();
            Set<String> ambiguous = new HashSet<>();
            for (int side = 0; side < SIDES; side++) {
                for (EObject child : this.unmatchedChildren(owner, side, feature)) {
                    String key = keyOf.apply(child);
                    if (key != null) {
                        EObject[] group = byKey.computeIfAbsent(key, ignored -> new EObject[SIDES]);
                        if (group[side] != null) {
                            ambiguous.add(key);
                        }
                        group[side] = child;
                    }
                }
            }
            ambiguous.forEach(byKey::remove);
            return List.copyOf(byKey.values());
        }

        /**
         * Lists the children of one version of an owner in a containment feature that are not matched yet.
         */
        private List<EObject> unmatchedChildren(EObject[] owner, int side, EReference feature) {
            List<EObject> unmatched = List.of();
            if (owner[side] != null && owner[side].eClass().getEAllContainments().contains(feature)) {
                unmatched = children(owner[side], feature).stream()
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

        private static List<EObject> children(EObject owner, EReference feature) {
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
                this.addIfConsistent(tuple);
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
         * Records a tuple when it relates at least two versions of elements of the same metaclass that are not
         * matched yet.
         *
         * @return whether the tuple was recorded.
         */
        private boolean addIfConsistent(EObject[] tuple) {
            int present = 0;
            Object type = null;
            boolean consistent = true;
            for (EObject object : tuple) {
                if (object != null) {
                    present++;
                    consistent = consistent && !this.tupleOf.containsKey(object) && (type == null || type == object.eClass());
                    type = object.eClass();
                }
            }
            boolean added = consistent && present >= 2;
            if (added) {
                this.tuples.add(tuple);
                for (EObject object : tuple) {
                    if (object != null) {
                        this.tupleOf.put(object, tuple);
                    }
                }
            }
            return added;
        }
    }
}
