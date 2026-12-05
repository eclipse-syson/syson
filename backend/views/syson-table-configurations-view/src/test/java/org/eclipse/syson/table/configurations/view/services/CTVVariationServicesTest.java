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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.syson.services.ContextualFeatureChain;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.Subsetting;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.Usage;
import org.eclipse.syson.sysml.metamodel.services.MetamodelMutationElementService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Checks variation candidates and the replacement of local selections. The minimal Java fixture omits implicit
 * relationships and corresponds to the following SysML:
 *
 * <pre>
 * part def Machine {
 *     variation part choice {
 *         variant part one;
 *         variant part two;
 *     }
 * }
 * part context : Machine;
 * </pre>
 *
 * @author Jerome Gout
 */
public class CTVVariationServicesTest {

    private final CTVQueryServices queryServices = new CTVQueryServices();

    private final CTVMutationServices mutationServices = new CTVMutationServices();

    private PartUsage variation;

    private PartUsage firstVariant;

    private PartUsage secondVariant;

    private PartUsage context;

    private ContextualFeatureChain chain;

    @BeforeEach
    public void setUp() {
        var definition = SysmlFactory.eINSTANCE.createPartDefinition();
        definition.setDeclaredName("Machine");
        this.variation = SysmlFactory.eINSTANCE.createPartUsage();
        this.variation.setDeclaredName("choice");
        this.variation.setIsVariation(true);
        this.addFeature(definition, this.variation);
        this.firstVariant = this.addVariant(this.variation);
        this.firstVariant.setDeclaredName("one");
        this.secondVariant = this.addVariant(this.variation);
        this.secondVariant.setDeclaredName("two");
        this.context = SysmlFactory.eINSTANCE.createPartUsage();
        this.context.setDeclaredName("context");
        var typing = SysmlFactory.eINSTANCE.createFeatureTyping();
        this.context.getOwnedRelationship().add(typing);
        typing.setTypedFeature(this.context);
        typing.setType(definition);
        this.chain = new ContextualFeatureChain(this.context, List.of(this.variation));
    }

    /**
     * Selects two variants successively through an initially inherited path. Candidate identities remain those of
     * the source variation, while both writes reuse the same local feature and subsetting.
     */
    @Test
    @DisplayName("GIVEN an inherited variation, WHEN selecting variants, THEN local selection is created and reused")
    public void createsAndReusesTheLocalSelection() {
        assertThat(this.queryServices.isVariationFeatureChain(this.chain)).isTrue();
        assertThat(this.queryServices.isEnumerationFeatureChain(this.chain)).isFalse();
        assertThat(this.queryServices.getVariationCandidates(this.chain)).containsExactly(this.firstVariant, this.secondVariant);
        assertThat(this.queryServices.getLocalVariationValue(this.chain)).isNull();

        var local = this.mutationServices.setVariationValue(this.chain, this.firstVariant);
        assertThat(local).isNotNull().isNotSameAs(this.variation);
        var localChain = new ContextualFeatureChain(this.context, List.of(local));
        var selection = local.getOwnedSubsetting().stream().filter(subsetting -> subsetting.getSubsettedFeature() == this.firstVariant).findFirst().orElseThrow();
        assertThat(this.queryServices.getLocalVariationValue(localChain)).isSameAs(this.firstVariant);
        assertThat(this.queryServices.getLocalVariationValue(this.chain)).isNull();

        assertThat(this.mutationServices.setVariationValue(this.chain, this.secondVariant)).isSameAs(local);
        assertThat(this.queryServices.getLocalVariationValue(localChain)).isSameAs(this.secondVariant);
        assertThat(selection.getSubsettedFeature()).isSameAs(this.secondVariant);
        assertThat(this.context.getOwnedFeature()).containsExactly(local);
        assertThat(local.getOwnedSubsetting()).hasSize(2);
        assertThat(local.getOwnedRelationship().stream().filter(FeatureValue.class::isInstance)).isEmpty();
        assertThat(this.variation.getOwnedSubsetting()).isEmpty();
    }

    /**
     * A variant from another variation is rejected despite having the correct metaclass. Invalid identifiers and
     * null are also rejected, without creating any local feature.
     */
    @Test
    @DisplayName("GIVEN an inherited variation, WHEN choosing an invalid candidate, THEN no local feature is created")
    public void rejectsForeignAndUnresolvedCandidatesBeforeRedefinition() {
        var foreignVariation = SysmlFactory.eINSTANCE.createPartUsage();
        foreignVariation.setIsVariation(true);
        var foreignVariant = this.addVariant(foreignVariation);
        for (Object candidate : new Object[] { foreignVariant, this.variation, "unknown-variant", null }) {
            assertThat(this.mutationServices.setVariationValue(this.chain, candidate)).isNull();
            assertThat(this.context.getOwnedFeature()).isEmpty();
        }
    }

    /**
     * Replaces duplicate selections on a shorthand ReferenceUsage while preserving its redefinition, unrelated
     * subsettings and owned attributes. A single existing selection relationship is reused.
     */
    @Test
    @DisplayName("GIVEN duplicate variant selections, WHEN choosing a variant, THEN only the selection relationships change")
    public void preservesOtherRelationshipsAndConfiguredAttributes() {
        var local = SysmlFactory.eINSTANCE.createReferenceUsage();
        this.addFeature(this.context, local);
        var redefinition = SysmlFactory.eINSTANCE.createRedefinition();
        local.getOwnedRelationship().add(redefinition);
        redefinition.setRedefiningFeature(local);
        redefinition.setRedefinedFeature(this.variation);
        var attribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addFeature(local, attribute);
        var selection = this.addSubsetting(local, this.firstVariant);
        var duplicate = this.addSubsetting(local, this.secondVariant);
        var unrelated = this.addSubsetting(local, SysmlFactory.eINSTANCE.createPartUsage());
        var localChain = new ContextualFeatureChain(this.context, List.of(local));

        assertThat(this.queryServices.isVariationFeatureChain(localChain)).isTrue();
        assertThat(this.mutationServices.setVariationValue(localChain, this.secondVariant)).isSameAs(local);
        assertThat(this.queryServices.getLocalVariationValue(localChain)).isSameAs(this.secondVariant);
        assertThat(local.getOwnedRelationship()).containsExactly(redefinition, local.getOwnedFeatureMembership().getFirst(), selection, unrelated);
        assertThat(duplicate.eContainer()).isNull();
        assertThat(local.getOwnedFeature()).containsExactly(attribute);
    }

    @Test
    @DisplayName("GIVEN an inherited variant selection, WHEN querying table values, THEN only the inherited value shows the selected variant")
    public void showsInheritedVariantSelection() {
        var inherited = this.createInheritedVariation();
        this.addSubsetting(inherited, this.firstVariant);
        var inheritedChain = new ContextualFeatureChain(this.context, List.of(inherited));

        assertThat(this.queryServices.getLocalVariationValue(inheritedChain)).isNull();
        assertThat(this.queryServices.getInheritedFeatureChainValue(inheritedChain)).isEqualTo("one");
        assertThat(this.context.getOwnedFeature()).isEmpty();
    }

    @Test
    @DisplayName("GIVEN an inherited variant selection, WHEN selecting another variant locally, THEN the inherited selection remains visible and unchanged")
    public void keepsInheritedSelectionAfterLocalOverride() {
        var inherited = this.createInheritedVariation();
        var selection = this.addSubsetting(inherited, this.firstVariant);
        var originalRelationships = List.copyOf(inherited.getOwnedRelationship());
        var inheritedChain = new ContextualFeatureChain(this.context, List.of(inherited));

        var local = this.mutationServices.setVariationValue(inheritedChain, this.secondVariant);

        assertThat(local).isNotNull();
        var localChain = new ContextualFeatureChain(this.context, List.of(local));
        assertThat(this.queryServices.getLocalVariationValue(localChain)).isSameAs(this.secondVariant);
        assertThat(this.queryServices.getInheritedFeatureChainValue(localChain)).isEqualTo("one");
        assertThat(selection.getSubsettedFeature()).isSameAs(this.firstVariant);
        assertThat(inherited.getOwnedRelationship()).containsExactlyElementsOf(originalRelationships);
    }

    @Test
    @DisplayName("GIVEN no inherited variant selection, WHEN selecting a variant locally, THEN the inherited value remains empty")
    public void leavesInheritedValueEmptyWithoutInheritedSelection() {
        var inherited = this.createInheritedVariation();
        this.addSubsetting(inherited, SysmlFactory.eINSTANCE.createPartUsage());
        var inheritedChain = new ContextualFeatureChain(this.context, List.of(inherited));
        assertThat(this.queryServices.getInheritedFeatureChainValue(inheritedChain)).isEmpty();

        var local = this.mutationServices.setVariationValue(inheritedChain, this.secondVariant);

        assertThat(local).isNotNull();
        var localChain = new ContextualFeatureChain(this.context, List.of(local));
        assertThat(this.queryServices.getLocalVariationValue(localChain)).isSameAs(this.secondVariant);
        assertThat(this.queryServices.getInheritedFeatureChainValue(localChain)).isEmpty();
    }

    private Feature createInheritedVariation() {
        var definition = SysmlFactory.eINSTANCE.createPartDefinition();
        definition.setDeclaredName("ConfiguredMachine");
        var subclassification = SysmlFactory.eINSTANCE.createSubclassification();
        definition.getOwnedRelationship().add(subclassification);
        subclassification.setSubclassifier(definition);
        subclassification.setSuperclassifier((PartDefinition) this.variation.getOwningType());
        var inherited = SysmlFactory.eINSTANCE.createReferenceUsage();
        this.addFeature(definition, inherited);
        var redefinition = SysmlFactory.eINSTANCE.createRedefinition();
        inherited.getOwnedRelationship().add(redefinition);
        redefinition.setRedefiningFeature(inherited);
        redefinition.setRedefinedFeature(this.variation);
        this.context.getOwnedTyping().getFirst().setType(definition);
        return inherited;
    }

    private PartUsage addVariant(PartUsage owner) {
        var variant = SysmlFactory.eINSTANCE.createPartUsage();
        var membership = SysmlFactory.eINSTANCE.createVariantMembership();
        owner.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(variant);
        return variant;
    }

    private void addFeature(Type owner, Feature feature) {
        new MetamodelMutationElementService().addChildInParent(owner, feature);
    }

    private Subsetting addSubsetting(Feature owner, Usage target) {
        var subsetting = SysmlFactory.eINSTANCE.createSubsetting();
        owner.getOwnedRelationship().add(subsetting);
        subsetting.setSubsettingFeature(owner);
        subsetting.setSubsettedFeature(target);
        return subsetting;
    }
}
