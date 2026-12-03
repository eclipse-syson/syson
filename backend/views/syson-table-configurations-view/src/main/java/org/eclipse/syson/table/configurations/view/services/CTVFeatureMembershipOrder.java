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
package org.eclipse.syson.table.configurations.view.services;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureMembership;
import org.eclipse.syson.sysml.Membership;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.metamodel.helper.MembershipComputer;
import org.eclipse.syson.sysml.metamodel.services.NonStandardLibraryFeaturePredicate;

/**
 * Places effective siblings at the earliest inherited declaration they redefine.
 *
 * @author Jerome Gout
 */
final class CTVFeatureMembershipOrder {

    private static final int[] NO_INHERITED_POSITION = { Integer.MAX_VALUE };

    public List<FeatureMembership> order(Type context, List<FeatureMembership> effectiveMemberships) {
        List<FeatureMembership> orderedMemberships = effectiveMemberships;
        if (effectiveMemberships.size() > 1) {
            Map<Feature, Integer> positions = this.getInheritedPositions(context);
            if (!positions.isEmpty()) {
                Map<FeatureMembership, int[]> effectivePositions = new IdentityHashMap<>();
                for (FeatureMembership membership : effectiveMemberships) {
                    effectivePositions.put(membership, this.getPositions(membership.getOwnedMemberFeature(), positions));
                }
                // Later declarations distinguish branches that redefine a common ancestor. A replacement has the
                // same inherited positions as its source. Stable sorting keeps the order of new local declarations.
                orderedMemberships = effectiveMemberships.stream()
                        .sorted((first, second) -> Arrays.compare(effectivePositions.get(first), effectivePositions.get(second)))
                        .toList();
            }
        }
        return orderedMemberships;
    }

    private Map<Feature, Integer> getInheritedPositions(Type context) {
        Map<Feature, Integer> positions = new IdentityHashMap<>();
        NonStandardLibraryFeaturePredicate isModelFeature = new NonStandardLibraryFeaturePredicate();
        for (Membership membership : MembershipComputer.inheritedMembershipsInDeclarationOrder(context)) {
            if (membership instanceof FeatureMembership featureMembership) {
                Feature feature = featureMembership.getOwnedMemberFeature();
                if (feature != null && isModelFeature.test(context, feature)) {
                    positions.putIfAbsent(feature, positions.size());
                }
            }
        }
        return positions;
    }

    private int[] getPositions(Feature feature, Map<Feature, Integer> positions) {
        int[] inheritedPositions = NO_INHERITED_POSITION;
        if (feature != null && feature.getOwnedRedefinition().isEmpty()) {
            Integer position = positions.get(feature);
            if (position != null) {
                inheritedPositions = new int[] { position };
            }
        } else if (feature != null) {
            int[] sourcePositions = feature.allRedefinedFeatures().stream().map(positions::get)
                    .filter(Objects::nonNull).mapToInt(Integer::intValue).sorted().toArray();
            if (sourcePositions.length > 0) {
                inheritedPositions = sourcePositions;
            }
        }
        return inheritedPositions;
    }
}
