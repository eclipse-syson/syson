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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureMembership;
import org.eclipse.syson.sysml.Type;

/**
 * A virtual element representing an ordered chain of features relative to a context.
 *
 * @param context
 *            the accessing type, excluded from the features
 * @param features
 *            the features in traversal order
 * @author Jerome Gout
 */
public record ContextualFeatureChain(Type context, List<Feature> features) {

    public ContextualFeatureChain {
        Objects.requireNonNull(context);
        features = List.copyOf(features);
        if (features.isEmpty()) {
            throw new IllegalArgumentException("A feature chain must contain at least one feature");
        }
    }

    public String getLabel() {
        return this.features.stream().map(Feature::getName).collect(Collectors.joining("."));
    }

    /**
     * Resolves the last feature locally without creating redefinitions or exposing an inherited value.
     */
    public Optional<Feature> getLocalLastFeature() {
        Type owner = this.context;
        Optional<Feature> local = Optional.empty();
        for (Feature source : this.features) {
            local = owner.getOwnedFeature().stream().filter(feature -> feature == source || feature.redefines(source)).findFirst();
            if (local.isEmpty()) {
                return Optional.empty();
            }
            owner = local.get();
        }
        return local;
    }

    /**
     * Resolves the chain after an edit may have replaced one or more inherited segments.
     */
    public Optional<ContextualFeatureChain> resolveEffectiveChain() {
        List<Feature> effectiveFeatures = new ArrayList<>(this.features.size());
        Type owner = this.context;
        for (Feature source : this.features) {
            Optional<Feature> effective = resolveEffectiveFeature(owner, source);
            if (effective.isEmpty()) {
                return Optional.empty();
            }
            Feature feature = effective.get();
            effectiveFeatures.add(feature);
            owner = feature;
        }
        return Optional.of(new ContextualFeatureChain(this.context, effectiveFeatures));
    }

    /**
     * Keeps an accessible segment as is, or resolves it to a unique effective local redefinition.
     */
    public static Optional<Feature> resolveEffectiveFeature(Type context, Feature source) {
        List<FeatureMembership> memberships = context.getFeatureMembership();
        if (memberships.stream().anyMatch(membership -> membership.getOwnedMemberFeature() == source)) {
            return Optional.of(source);
        }
        List<Feature> replacements = memberships.stream()
                .filter(membership -> membership.getOwningType() == context)
                .map(FeatureMembership::getOwnedMemberFeature)
                .filter(Objects::nonNull)
                .filter(feature -> feature.allRedefinedFeatures().contains(source))
                .limit(2)
                .toList();
        return Optional.of(replacements).filter(features -> features.size() == 1).map(List::getFirst);
    }

}
