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
package org.eclipse.syson.services.helpers;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EStructuralFeature.Setting;
import org.eclipse.emf.ecore.util.ECrossReferenceAdapter;
import org.eclipse.syson.sysml.Behavior;
import org.eclipse.syson.sysml.Conjugation;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.Specialization;
import org.eclipse.syson.sysml.Step;
import org.eclipse.syson.sysml.SysmlPackage;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.helper.ImplicitParameterRedefinition;

/**
 * Analyzes feature redefinition dependencies, including semantic positional parameter redefinitions in specializing types.
 * Discovery uses the editing context's {@link ECrossReferenceAdapter} to find relationships across resources.
 * <p>
 * Reuse an instance for multiple queries on the same model state. Create a new instance after model changes to
 * recompute the dependencies.
 * </p>
 *
 * @author Arthur Daussy
 */
public final class FeatureDependencyAnalysis {

    private final Set<Type> analyzedTypes = new HashSet<>();

    private final Map<Feature, Set<Feature>> implicitDependents = new LinkedHashMap<>();

    private final Map<Feature, Set<Feature>> directDependents = new HashMap<>();

    /**
     * Finds an affected cycle containing a feature outside the final deletion scope. Iterative graph passes group
     * mutually reachable features, allowing fully deleted cycles without hiding overlapping cycles with survivors.
     * Traversal uses linear time and space in the affected dependency graph, without retaining transitive closures.
     *
     * @param deletedFeatures
     *            the non-null set of all features in the final deletion scope; the model must remain unchanged
     * @return a cycle through a surviving feature in redefining-to-redefined order, repeating its first feature
     *         at the end, or an empty list when no such cycle exists
     */
    List<Feature> findSurvivingRedefinitionCycle(Set<Feature> deletedFeatures) {
        Objects.requireNonNull(deletedFeatures);
        Map<Feature, Set<Feature>> redefinitionTargets = new HashMap<>();
        List<Feature> postorder = this.getDependencyPostorder(deletedFeatures, redefinitionTargets);
        Collections.reverse(postorder);
        Set<Feature> visited = new HashSet<>();
        for (Feature root : postorder) {
            if (visited.add(root)) {
                Set<Feature> component = new LinkedHashSet<>();
                Deque<Feature> pending = new ArrayDeque<>();
                pending.add(root);
                while (!pending.isEmpty()) {
                    Feature current = pending.removeFirst();
                    component.add(current);
                    for (Feature target : redefinitionTargets.getOrDefault(current, Set.of())) {
                        if (visited.add(target)) {
                            pending.add(target);
                        }
                    }
                }
                if (component.size() > 1 || redefinitionTargets.getOrDefault(root, Set.of()).contains(root)) {
                    Feature survivor = component.stream().filter(feature -> !deletedFeatures.contains(feature)).findFirst().orElse(null);
                    if (survivor != null) {
                        return this.findClosedRedefinitionCycle(survivor, component, redefinitionTargets);
                    }
                }
            }
        }
        return List.of();
    }

    /**
     * Finds direct explicit and implicit redefining features without traversing containment. Results are cached
     * for this operation and must not be reused after model changes.
     *
     * @param feature
     *            the non-null feature whose incoming dependencies are requested
     * @return the unmodifiable cached set of direct dependents
     * @throws NullPointerException
     *             if the feature is null
     */
    Set<Feature> findDirectDependents(Feature feature) {
        return this.directDependents.computeIfAbsent(Objects.requireNonNull(feature), this::computeDirectDependents);
    }

    /**
     * Finds a closed path through a surviving feature in a cyclic strongly connected component.
     *
     * @param start
     *            the non-null surviving feature that must appear in the reported cycle
     * @param component
     *            the non-null cyclic component containing start
     * @param redefinitionTargets
     *            the non-null affected graph in redefining-to-redefined direction
     * @return an actual cycle starting and ending at start, in redefining-to-redefined order
     */
    private List<Feature> findClosedRedefinitionCycle(Feature start, Set<Feature> component, Map<Feature, Set<Feature>> redefinitionTargets) {
        Feature firstTarget = redefinitionTargets.get(start).stream().filter(component::contains).findFirst().orElseThrow();
        Map<Feature, Feature> previousFeatures = new HashMap<>();
        previousFeatures.put(firstTarget, null);
        Deque<Feature> pending = new ArrayDeque<>();
        pending.add(firstTarget);
        while (!previousFeatures.containsKey(start)) {
            Feature current = pending.removeFirst();
            for (Feature target : redefinitionTargets.getOrDefault(current, Set.of())) {
                if (component.contains(target) && !previousFeatures.containsKey(target)) {
                    previousFeatures.put(target, current);
                    pending.add(target);
                }
            }
        }
        List<Feature> cycle = new ArrayList<>();
        Feature current = start;
        while (current != null) {
            cycle.add(current);
            current = previousFeatures.get(current);
        }
        Collections.reverse(cycle);
        cycle.addFirst(start);
        return cycle;
    }

    /**
     * Orders the affected dependency graph by DFS completion and collects its reverse edges without recursion.
     *
     * @param roots
     *            the non-null deleted features from which incoming dependencies are traversed
     * @param redefinitionTargets
     *            the non-null map populated with affected redefining-to-redefined edges
     * @return the affected features in DFS completion order, without duplicates
     */
    private List<Feature> getDependencyPostorder(Set<Feature> roots, Map<Feature, Set<Feature>> redefinitionTargets) {
        List<Feature> postorder = new ArrayList<>();
        Set<Feature> visited = new HashSet<>();
        Deque<Feature> path = new ArrayDeque<>();
        Deque<Iterator<Feature>> pending = new ArrayDeque<>();
        for (Feature root : roots) {
            if (visited.add(root)) {
                path.addLast(root);
                pending.push(this.findDirectDependents(root).iterator());
                while (!pending.isEmpty()) {
                    Iterator<Feature> dependents = pending.peek();
                    if (dependents.hasNext()) {
                        Feature dependent = dependents.next();
                        redefinitionTargets.computeIfAbsent(dependent, key -> new LinkedHashSet<>()).add(path.getLast());
                        if (visited.add(dependent)) {
                            path.addLast(dependent);
                            pending.push(this.findDirectDependents(dependent).iterator());
                        }
                    } else {
                        pending.pop();
                        postorder.add(path.removeLast());
                    }
                }
            }
        }
        return postorder;
    }

    /**
     * Gets incoming references from the object's cross-reference adapter.
     *
     * @param object
     *            the non-null object whose incoming references are requested
     * @return the incoming reference settings, or an empty collection when no adapter is installed
     */
    private Collection<Setting> getInverseReferences(EObject object) {
        ECrossReferenceAdapter adapter = ECrossReferenceAdapter.getCrossReferenceAdapter(object);
        if (adapter == null) {
            return List.of();
        }
        return adapter.getInverseReferences(object);
    }

    /**
     * Computes direct redefining features, supplementing stored relationships with inferred parameter mappings
     * for directed features owned by a behavior or step.
     *
     * @param feature
     *            the non-null feature whose direct dependents are computed
     * @return an unmodifiable set of direct dependents to store in the cache
     */
    private Set<Feature> computeDirectDependents(Feature feature) {
        Set<Feature> dependents = this.findExplicitDependents(feature);
        Type owner = feature.getOwningType();
        if (feature.getDirection() != null && (owner instanceof Behavior || owner instanceof Step)) {
            this.collectImplicitDependents(owner);
            dependents.addAll(this.implicitDependents.getOrDefault(feature, Set.of()));
        }
        return Collections.unmodifiableSet(dependents);
    }

    /**
     * Finds resolved redefining features through stored incoming redefinition relationships.
     *
     * @param feature
     *            the non-null feature targeted by the incoming redefinitions
     * @return a mutable set of redefining features, excluding missing or proxy sources
     */
    private Set<Feature> findExplicitDependents(Feature feature) {
        Set<Feature> dependents = new LinkedHashSet<>();
        for (Setting setting : this.getInverseReferences(feature)) {
            if (setting.getEStructuralFeature() == SysmlPackage.eINSTANCE.getRedefinition_RedefinedFeature()
                    && setting.getEObject() instanceof Redefinition redefinition) {
                Feature dependent = redefinition.getRedefiningFeature();
                if (dependent != null && !dependent.eIsProxy()) {
                    dependents.add(dependent);
                }
            }
        }
        return dependents;
    }

    /**
     * Indexes inferred parameter redefinitions in the owner and its transitive specializing or conjugated types.
     * Each resolved type is analyzed once per instance, including when the type relationships contain cycles.
     *
     * @param owner
     *            the non-null parameter owner from which incoming type relationships are traversed
     */
    private void collectImplicitDependents(Type owner) {
        Deque<Type> pending = new ArrayDeque<>();
        pending.add(owner);
        while (!pending.isEmpty()) {
            Type current = pending.removeFirst();
            if (!current.eIsProxy() && this.analyzedTypes.add(current)) {
                for (Feature parameter : current.getOwnedFeature()) {
                    if (!parameter.eIsProxy() && parameter.getDirection() != null) {
                        for (Feature target : new ImplicitParameterRedefinition(parameter).findMissingRedefinitionTargets(List.of())) {
                            this.implicitDependents.computeIfAbsent(target, key -> new LinkedHashSet<>()).add(parameter);
                        }
                    }
                }
                for (Setting setting : this.getInverseReferences(current)) {
                    Type specific = this.getSpecific(setting, current);
                    if (specific != null && !specific.eIsProxy()) {
                        pending.add(specific);
                    }
                }
            }
        }
    }

    /**
     * Gets the specific or conjugated type from an incoming relationship targeting the given general type.
     *
     * @param setting
     *            the non-null incoming reference setting whose relationship is inspected
     * @param general
     *            the non-null general or original type expected as the relationship target
     * @return the specific or conjugated type, or null when the relationship does not match or has no source
     */
    private Type getSpecific(Setting setting, Type general) {
        Type specific = null;
        if (setting.getEObject() instanceof Specialization specialization && specialization.getGeneral() == general) {
            specific = specialization.getSpecific();
        } else if (setting.getEObject() instanceof Conjugation conjugation && conjugation.getOriginalType() == general) {
            specific = conjugation.getConjugatedType();
        }
        return specific;
    }
}
