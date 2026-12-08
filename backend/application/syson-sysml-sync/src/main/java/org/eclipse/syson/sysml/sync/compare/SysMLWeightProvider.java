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

import org.eclipse.emf.compare.match.eobject.DefaultWeightProvider;
import org.eclipse.emf.compare.match.eobject.WeightProvider;
import org.eclipse.emf.compare.match.eobject.WeightProviderDescriptorRegistryImpl;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.syson.sysml.Relationship;
import org.eclipse.syson.sysml.SysmlPackage;

/**
 * Tells EMF Compare which SysML features identify an element when no shared identifier exists.
 * <p>
 * Elements parsed from text get fresh {@code elementId}s every time, so two versions of the same document can only be
 * matched by content. SysML models are mostly made of anonymous relationships (memberships, typings, subsettings...)
 * whose identity is the element they own or the place they occupy, and of named members whose identity is their
 * declared name.
 * </p>
 *
 * @author cbrun
 */
public final class SysMLWeightProvider extends DefaultWeightProvider {

    /**
     * Gives SysML-specific weights to the features that identify an element in a textual model.
     * <p>
     * The declared name is the strongest hint for named members, an anonymous membership is recognized through what it
     * owns, and the generated {@code elementId} is ignored because it differs at each parse.
     * </p>
     */
    @Override
    public int getWeight(final EStructuralFeature feature) {
        int weight = 0;
        if (feature == SysmlPackage.eINSTANCE.getRelationship_OwnedRelatedElement()) {
            weight = SIGNIFICANT;
        } else if (feature == SysmlPackage.eINSTANCE.getElement_DeclaredName()) {
            weight = MASSIVE;
        } else if (feature != SysmlPackage.eINSTANCE.getElement_ElementId()) {
            weight = super.getWeight(feature);
        }
        return weight;
    }

    /**
     * Prevents similar relationships under different owners, such as two identical typings in two parts, from stealing
     * each other's matches.
     */
    @Override
    public int getParentWeight(final EObject object) {
        int weight = super.getParentWeight(object);
        if (object instanceof Relationship) {
            weight = UNLIKELY_TO_MATCH;
        }
        return weight;
    }

    /**
     * Lets relationships stay matched when members are reordered or when a reference is retargeted.
     */
    @Override
    public int getContainingFeatureWeight(final EObject object) {
        int weight = super.getContainingFeatureWeight(object);
        if (object instanceof Relationship) {
            weight = MAJOR;
        }
        return weight;
    }

    /**
     * Provides a registry that applies this weight provider to every package of a SysML model, including the
     * standard library packages a document may reference.
     *
     * @return a registry always answering a new {@link SysMLWeightProvider}.
     */
    public static WeightProvider.Descriptor.Registry registry() {
        final WeightProvider provider = new SysMLWeightProvider();
        return new WeightProviderDescriptorRegistryImpl() {
            @Override
            public WeightProvider getHighestRankingWeightProvider(final EPackage ePackage) {
                return provider;
            }
        };
    }
}
