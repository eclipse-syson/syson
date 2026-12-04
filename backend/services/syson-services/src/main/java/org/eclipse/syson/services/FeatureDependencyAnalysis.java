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
package org.eclipse.syson.services;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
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
 * Finds direct redefining features, including semantic positional parameter redefinitions in specializing types.
 * Discovery uses the editing context's {@link ECrossReferenceAdapter} to find relationships across resources.
 * <p>
 * Reuse an instance for multiple queries on the same model state. Create a new instance after model changes to
 * recompute the dependencies.
 * </p>
 *
 * @author Arthur Daussy
 */
public class FeatureDependencyAnalysis {

    private final Set<Type> analyzedTypes = new HashSet<>();

    private final Map<Feature, Set<Feature>> implicitDependents = new LinkedHashMap<>();

    private final Map<Feature, Set<Feature>> directDependents = new HashMap<>();

    /**
     * Finds direct explicit and implicit redefining features without traversing containment. Results are cached
     * for this operation and must not be reused after model changes.
     *
     * @param feature
     *            the non-null feature whose incoming dependencies are requested
     * @return the cached set of direct dependents; callers must not modify it
     * @throws NullPointerException
     *             if the feature is null
     */
    public Set<Feature> findDirectDependents(Feature feature) {
        return this.directDependents.computeIfAbsent(Objects.requireNonNull(feature), this::computeDirectDependents);
    }

    private Collection<Setting> getInverseReferences(EObject object) {
        ECrossReferenceAdapter adapter = ECrossReferenceAdapter.getCrossReferenceAdapter(object);
        if (adapter == null) {
            return List.of();
        }
        return adapter.getInverseReferences(object);
    }

    private Set<Feature> computeDirectDependents(Feature feature) {
        Set<Feature> dependents = this.findExplicitDependents(feature);
        Type owner = feature.getOwningType();
        if (feature.getDirection() != null && (owner instanceof Behavior || owner instanceof Step)) {
            this.collectImplicitDependents(owner);
            dependents.addAll(this.implicitDependents.getOrDefault(feature, Set.of()));
        }
        return dependents;
    }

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
