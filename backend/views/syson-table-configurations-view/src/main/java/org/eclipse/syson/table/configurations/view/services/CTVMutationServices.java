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

import java.util.List;

import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.syson.services.ContextualFeatureChain;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.EnumerationUsage;
import org.eclipse.syson.sysml.Expression;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureReferenceExpression;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.Membership;
import org.eclipse.syson.sysml.Subsetting;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.Usage;
import org.eclipse.syson.sysml.metamodel.helper.EMFUtils;
import org.eclipse.syson.sysml.metamodel.services.MetamodelMutationElementService;
import org.eclipse.syson.sysml.metamodel.services.redefine.FeatureChainRedefinitionResult;
import org.eclipse.syson.sysml.metamodel.util.ElementUtil;

/**
 * Mutation services for the Configurations Table View.
 *
 * @author Jerome Gout
 */
public class CTVMutationServices {

    /**
     * Assigns an enumeration value locally, creating a default when needed and preserving existing value flags.
     * Named members are referenced. For an anonymous member, the assigned expression is a copy of its scalar value
     * because the member has no name that can be used in a textual reference.
     *
     * @param chain
     *            the feature chain to redefine or update
     * @param newValue
     *            the selectable enumeration member to assign
     * @return the updated feature, or {@code null} on an invalid selection or unsuccessful redefinition
     */
    public Feature setEnumerationValue(ContextualFeatureChain chain, Object newValue) {
        CTVQueryServices queryServices = new CTVQueryServices();
        if (!(newValue instanceof EnumerationUsage enumerationValue) || !queryServices.isEnumerationFeatureChain(chain)
                || !queryServices.getEnumerationCandidates(chain).contains(enumerationValue)) {
            return null;
        }

        Expression expression = this.createEnumerationExpression(queryServices, enumerationValue);
        Feature feature = null;
        if (expression != null) {
            FeatureChainRedefinitionResult result = new MetamodelMutationElementService().redefineFeatureChain(chain.context(), chain.features());
            if (result.isSuccess()) {
                feature = result.chain().getLast();
                this.replaceEnumerationExpression(feature, expression);
            }
        }
        return feature;
    }

    /**
     * Selects a variant through a local subsetting, keeping inherited declarations and configured attributes intact.
     * Invalid candidates are rejected before materializing local redefinitions.
     */
    public Feature setVariationValue(ContextualFeatureChain chain, Object newValue) {
        var queryServices = new CTVQueryServices();
        List<Usage> candidates = queryServices.getVariationCandidates(chain);
        if (!(newValue instanceof Usage variant) || !queryServices.isVariationFeatureChain(chain) || !candidates.contains(variant)) {
            return null;
        }

        FeatureChainRedefinitionResult result = new MetamodelMutationElementService().redefineFeatureChain(chain.context(), chain.features());
        Feature feature = null;
        if (result.isSuccess()) {
            feature = result.chain().getLast();
            this.replaceVariantSelection(feature, variant, candidates);
        }
        return feature;
    }

    private Expression createEnumerationExpression(CTVQueryServices queryServices, EnumerationUsage enumerationValue) {
        if (queryServices.hasEnumerationReferenceName(enumerationValue)) {
            FeatureReferenceExpression reference = SysmlFactory.eINSTANCE.createFeatureReferenceExpression();
            Membership membership = SysmlFactory.eINSTANCE.createMembership();
            membership.setMemberElement(enumerationValue);
            reference.getOwnedRelationship().add(membership);
            return reference;
        }
        return queryServices.getCopyableEnumerationLiteral(enumerationValue)
                .map(literal -> {
                    Expression copy = EcoreUtil.copy(literal);
                    EMFUtils.allContainedObjectOfType(copy, Element.class)
                            .forEach(element -> element.setElementId(ElementUtil.generateUUID(element).toString()));
                    return copy;
                })
                .orElse(null);
    }

    private void replaceEnumerationExpression(Feature feature, Expression expression) {
        FeatureValue featureValue = feature.getOwnedRelationship().stream()
                .filter(FeatureValue.class::isInstance)
                .map(FeatureValue.class::cast)
                .findFirst()
                .orElseGet(() -> {
                    FeatureValue value = SysmlFactory.eINSTANCE.createFeatureValue();
                    value.setIsDefault(true);
                    feature.getOwnedRelationship().add(value);
                    return value;
                });
        featureValue.getOwnedRelatedElement().clear();
        featureValue.getOwnedRelatedElement().add(expression);
    }

    private void replaceVariantSelection(Feature feature, Usage variant, List<Usage> candidates) {
        // Convert only recognized local bindings; inherited bindings and unrelated expressions remain untouched.
        var queryServices = new CTVQueryServices();
        feature.getOwnedRelationship().removeIf(relationship -> relationship instanceof FeatureValue value
                && queryServices.getVariantBinding(value, candidates) != null);
        // Redefinitions are also subsettings; replace only relationships selecting one of this variation's variants.
        List<Subsetting> selections = feature.getOwnedSubsetting().stream()
                .filter(subsetting -> subsetting.getSubsettedFeature() instanceof Usage subsettedUsage && candidates.contains(subsettedUsage))
                .toList();
        Subsetting selection = selections.stream().findFirst().orElseGet(() -> {
            Subsetting subsetting = SysmlFactory.eINSTANCE.createSubsetting();
            feature.getOwnedRelationship().add(subsetting);
            subsetting.setSubsettingFeature(feature);
            return subsetting;
        });
        selection.setSubsettedFeature(variant);
        feature.getOwnedRelationship().removeAll(selections.stream().skip(1).toList());
    }
}
