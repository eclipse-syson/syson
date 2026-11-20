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

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import org.eclipse.syson.sysml.Feature;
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

    /**
     * Creates a chain with a non-null context and an immutable, non-empty copy of its features.
     *
     * @throws NullPointerException if the context, feature list or any feature is null
     * @throws IllegalArgumentException if the feature list is empty
     */
    public ContextualFeatureChain {
        Objects.requireNonNull(context);
        features = List.copyOf(features);
        if (features.isEmpty()) {
            throw new IllegalArgumentException("A feature chain must contain at least one feature");
        }
    }

    /**
     * Returns the dotted feature path represented by joining the feature names in traversal order with dots, without escaping names or adding inheritance markers.
     *
     * @return the dotted feature path
     */
    public String getLabel() {
        return this.features.stream().map(Feature::getName).collect(Collectors.joining("."));
    }

    /**
     * Returns the last local feature only if the entire chain can be followed locally from its context.
     * Each segment must be owned by the preceding local type, either directly or through an existing local redefinition.
     * If any segment cannot be resolved locally, this method returns an empty optional rather than the last local prefix.
     * No redefinitions are created and inherited values are not exposed.
     *
     * @return the last local feature when the whole chain is local, or an empty optional otherwise
     */
    public Optional<Feature> getLastLocalFeature() {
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

}
