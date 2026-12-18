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

import java.util.List;
import java.util.Set;

import org.eclipse.emf.compare.match.eobject.WeightProvider;
import org.eclipse.emf.compare.match.hash.ContentHasher;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Relationship;
import org.eclipse.syson.sysml.SysmlPackage;

/**
 * Fingerprints SysML elements so that two parses of the same text produce the same fingerprints.
 * <p>
 * Only stored user content is hashed: generated identifiers and features computed by derived redefinitions are left
 * out. Declared names anchor named members, and an anonymous membership is anchored by the name of the single element
 * it owns, which is how a reader recognizes it in the text.
 * </p>
 *
 * @author cbrun
 */
public final class SysMLContentHasher extends ContentHasher {

    private final SysMLFeatureFilter featureFilter = new SysMLFeatureFilter();

    /**
     * Creates a content hasher using the supplied feature-weight registry.
     *
     * @param weights
     *            the SysML feature weights
     */
    public SysMLContentHasher(final WeightProvider.Descriptor.Registry weights) {
        super(weights);
    }

    /**
     * Keeps the stored features of a type that a parse reproduces identically.
     */
    @Override
    protected List<EStructuralFeature> featuresOf(final EClass type) {
        final Set<EObject> computed = this.featureFilter.derivedRedefinitions(type);
        computed.addAll(this.featureFilter.redefinedByReferences(type));
        return super.featuresOf(type).stream()
                .filter(feature -> !computed.contains(feature))
                .filter(feature -> feature != SysmlPackage.eINSTANCE.getElement_ElementId())
                .toList();
    }

    /**
     * Uses the declared name as the stable key of a SysML element.
     */
    @Override
    protected String getCustomKeyForElement(final EObject object) {
        String name = null;
        if (object instanceof Element element) {
            name = element.getDeclaredName();
        }
        return name;
    }

    /**
     * Lets every SysML element contribute its key to the paths of the references pointing at it.
     */
    @Override
    protected boolean contributesCustomReferenceSegment(final EObject object) {
        return object instanceof Element;
    }

    /**
     * Anchors a named element by its name and an anonymous membership by the kind and name of its owned member.
     */
    @Override
    protected String anchor(final EObject object) {
        String name = this.getCustomKeyForElement(object);
        if (name == null && object instanceof Relationship relationship && relationship.getOwnedRelatedElement().size() == 1) {
            final Element member = relationship.getOwnedRelatedElement().get(0);
            if (member.getDeclaredName() != null) {
                name = member.eClass().getName() + ":" + member.getDeclaredName();
            }
        }
        return name;
    }
}
