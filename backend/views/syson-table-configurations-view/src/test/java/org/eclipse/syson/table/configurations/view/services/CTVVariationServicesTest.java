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
import org.eclipse.syson.sysml.AttributeUsage;
import org.eclipse.syson.sysml.Expression;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureChainExpression;
import org.eclipse.syson.sysml.FeatureDirectionKind;
import org.eclipse.syson.sysml.FeatureReferenceExpression;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.LiteralInteger;
import org.eclipse.syson.sysml.Membership;
import org.eclipse.syson.sysml.ParameterMembership;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.ReferenceUsage;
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

    private static final String FIRST_VARIANT = "one";

    private final CTVQueryServices queryServices = new CTVQueryServices();

    private final CTVMutationServices mutationServices = new CTVMutationServices();

    private PartUsage variation;

    private PartUsage firstVariant;

    private PartUsage secondVariant;

    private PartUsage context;

    private ContextualFeatureChain chain;

    /**
     * Reads an inherited variant selection, redefines the variation without a selection and selects another variant locally.
     * Value follows the inherited selection until the variation becomes local, then only its own selection.
     */
    @Test
    @DisplayName("GIVEN an inherited variant selection, WHEN redefining and selecting locally, THEN Value follows the feature's ownership")
    public void displaysInheritedOrOwnedVariantSelection() {
        // GIVEN the fixture's variation with an inherited selection of its first variant
        // part def ConfiguredMachine :> Machine { :>> choice :> Machine::choice::one; }
        // part context : ConfiguredMachine;
        Feature inherited = this.createInheritedVariation();
        this.addSubsetting(inherited, this.firstVariant);
        ContextualFeatureChain inheritedChain = new ContextualFeatureChain(this.context, List.of(inherited));

        // WHEN querying the inherited chain
        // THEN Value shows the first variant without creating a local feature
        assertThat(this.queryServices.getVariationValue(inheritedChain)).isSameAs(this.firstVariant);
        assertThat(this.queryServices.getFeatureChainValueLabel(inheritedChain)).isEqualTo(FIRST_VARIANT);
        assertThat(this.context.getOwnedFeature()).isEmpty();

        // WHEN redefining the variation without a selection
        // THEN Value is empty
        List<Feature> localFeatures = new MetamodelMutationElementService().redefineFeatureChain(this.context, List.of(inherited)).chain();
        ContextualFeatureChain localChain = new ContextualFeatureChain(this.context, localFeatures);
        assertThat(this.queryServices.getVariationValue(localChain)).isNull();

        // WHEN selecting the second variant locally
        // THEN Value shows it and the inherited selection is preserved
        this.mutationServices.setVariationValue(localChain, this.secondVariant);
        assertThat(this.queryServices.getVariationValue(localChain)).isSameAs(this.secondVariant);
        assertThat(this.queryServices.getInheritedFeatureChainValue(localChain)).isEqualTo(FIRST_VARIANT);
    }

    @Test
    @DisplayName("GIVEN independent inherited variant selections, WHEN reading distinct then identical variants, THEN only a unique variant is selected")
    public void leavesAmbiguousInheritedVariantsUnselected() {
        // GIVEN this SysML model:
        // part def Machine {
        //     variation part choice {
        //         variant part one;
        //         variant part two;
        //     }
        // }
        // part def ConfiguredMachine :> Machine {
        //     ref left :>> choice :> Machine::choice::one;
        //     ref right :>> choice :> Machine::choice::two;
        //     ref merged :>> left, right;
        // }
        // part context : ConfiguredMachine;
        Feature left = this.createInheritedVariation();
        left.setDeclaredName("left");
        this.addSubsetting(left, this.firstVariant);
        ReferenceUsage right = SysmlFactory.eINSTANCE.createReferenceUsage();
        right.setDeclaredName("right");
        this.addFeature(left.getOwningType(), right);
        Redefinition rightRedefinition = SysmlFactory.eINSTANCE.createRedefinition();
        right.getOwnedRelationship().add(rightRedefinition);
        rightRedefinition.setRedefiningFeature(right);
        rightRedefinition.setRedefinedFeature(this.variation);
        Subsetting rightSelection = this.addSubsetting(right, this.secondVariant);
        ReferenceUsage merged = SysmlFactory.eINSTANCE.createReferenceUsage();
        merged.setDeclaredName("merged");
        this.addFeature(left.getOwningType(), merged);
        for (Feature source : List.of(left, right)) {
            Redefinition redefinition = SysmlFactory.eINSTANCE.createRedefinition();
            merged.getOwnedRelationship().add(redefinition);
            redefinition.setRedefiningFeature(merged);
            redefinition.setRedefinedFeature(source);
        }
        ContextualFeatureChain inheritedChain = new ContextualFeatureChain(this.context, List.of(merged));

        // WHEN reading the selections inherited from the two independent sources
        Usage selected = this.queryServices.getVariationValue(inheritedChain);

        // THEN no arbitrary variant is selected and the inherited column preserves both variants
        assertThat(selected).isNull();
        assertThat(this.queryServices.getInheritedFeatureChainValue(inheritedChain)).isEqualTo("one, two");
        assertThat(this.context.getOwnedFeature()).isEmpty();

        // WHEN both sources select the first variant
        rightSelection.setSubsettedFeature(this.firstVariant);

        // THEN their shared variant is selected without creating a local feature
        assertThat(this.queryServices.getVariationValue(inheritedChain)).isSameAs(this.firstVariant);
        assertThat(this.queryServices.getInheritedFeatureChainValue(inheritedChain)).isEqualTo("one");
        assertThat(this.context.getOwnedFeature()).isEmpty();
    }

    @BeforeEach
    public void setUp() {
        var definition = SysmlFactory.eINSTANCE.createPartDefinition();
        definition.setDeclaredName("Machine");
        this.variation = SysmlFactory.eINSTANCE.createPartUsage();
        this.variation.setDeclaredName("choice");
        this.variation.setIsVariation(true);
        this.addFeature(definition, this.variation);
        this.firstVariant = this.addVariant(this.variation);
        this.firstVariant.setDeclaredName(FIRST_VARIANT);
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
        assertThat(this.queryServices.getInheritedFeatureChainValue(inheritedChain)).isEqualTo(FIRST_VARIANT);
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
        assertThat(this.queryServices.getInheritedFeatureChainValue(localChain)).isEqualTo(FIRST_VARIANT);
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

    /**
     * Reads a local dotted binding, equivalent to Batmobile's {@code choice = choice.one}, then switches twice.
     * The old binding is converted to one subsetting, preserving the local feature and its configured content.
     */
    @Test
    @DisplayName("GIVEN a local dotted variant binding, WHEN switching variants and back, THEN one selection replaces the old binding")
    public void replacesLocalDottedBindingWithVariantSelection() {
        // GIVEN context : Machine { :>> choice = choice.one; }
        Feature local = new MetamodelMutationElementService().redefineFeatureChain(this.context, this.chain.features()).chain().getLast();
        FeatureChainExpression expression = SysmlFactory.eINSTANCE.createFeatureChainExpression();
        ParameterMembership parameter = SysmlFactory.eINSTANCE.createParameterMembership();
        expression.getOwnedRelationship().add(parameter);
        Feature receiver = SysmlFactory.eINSTANCE.createFeature();
        receiver.setDirection(FeatureDirectionKind.IN);
        parameter.getOwnedRelatedElement().add(receiver);
        this.addBinding(receiver, this.referenceTo(local));
        Membership target = SysmlFactory.eINSTANCE.createMembership();
        target.setMemberElement(this.firstVariant);
        expression.getOwnedRelationship().add(target);
        FeatureValue binding = this.addBinding(local, expression);
        var localChain = new ContextualFeatureChain(this.context, List.of(local));
        assertThat(this.queryServices.getLocalVariationValue(localChain)).isSameAs(this.firstVariant);
        assertThat(this.queryServices.getLocalFeatureChainValueLabel(localChain)).isEqualTo(FIRST_VARIANT);

        // WHEN choosing the second variant
        Feature configured = this.mutationServices.setVariationValue(localChain, this.secondVariant);

        // THEN the local binding is removed and a single selection chooses the second variant
        assertThat(configured).isSameAs(local);
        assertThat(binding.eContainer()).isNull();
        assertThat(local.getOwnedRelationship()).noneMatch(FeatureValue.class::isInstance);
        assertThat(this.queryServices.getLocalVariationValue(localChain)).isSameAs(this.secondVariant);
        assertThat(local.getOwnedSubsetting()).hasSize(2);

        // WHEN switching back to the first variant
        this.mutationServices.setVariationValue(localChain, this.firstVariant);

        // THEN the same local feature and single selection are reused
        assertThat(this.queryServices.getLocalVariationValue(localChain)).isSameAs(this.firstVariant);
        assertThat(local.getOwnedSubsetting()).hasSize(2);
        assertThat(this.variation.getOwnedRelationship()).noneMatch(FeatureValue.class::isInstance);
    }

    /**
     * Reads a default binding inherited from ConfiguredMachine and selects another variant locally.
     * The inherited binding remains unchanged and is displayed separately from the local selection.
     */
    @Test
    @DisplayName("GIVEN an inherited default variant binding, WHEN selecting another variant, THEN the source binding is preserved")
    public void preservesInheritedVariantBinding() {
        // GIVEN ConfiguredMachine :> Machine { :>> choice default = Machine::choice::one; } and context : ConfiguredMachine
        Feature inherited = this.createInheritedVariation();
        FeatureValue binding = this.addBinding(inherited, this.referenceTo(this.firstVariant));
        binding.setIsDefault(true);
        var inheritedChain = new ContextualFeatureChain(this.context, List.of(inherited));
        assertThat(this.queryServices.getLocalVariationValue(inheritedChain)).isNull();
        assertThat(this.queryServices.getInheritedFeatureChainValue(inheritedChain)).isEqualTo(FIRST_VARIANT);

        // WHEN choosing the second variant in the occurrence
        Feature local = this.mutationServices.setVariationValue(inheritedChain, this.secondVariant);

        // THEN only a local selection is created and the inherited binding still selects the first variant
        var localChain = new ContextualFeatureChain(this.context, List.of(local));
        assertThat(this.queryServices.getLocalVariationValue(localChain)).isSameAs(this.secondVariant);
        assertThat(this.queryServices.getInheritedFeatureChainValue(localChain)).isEqualTo(FIRST_VARIANT);
        assertThat(binding.eContainer()).isSameAs(inherited);
        assertThat(this.queryServices.getVariantBinding(binding, List.of(this.firstVariant, this.secondVariant))).isSameAs(this.firstVariant);
        assertThat(binding.isIsDefault()).isTrue();
    }

    /**
     * Keeps a local expression referring to a feature outside the offered variants when another variant is selected.
     * An unrelated expression is not interpreted or removed as a variant binding.
     */
    @Test
    @DisplayName("GIVEN an unrelated local expression, WHEN selecting a variant, THEN the expression remains unchanged")
    public void preservesUnrecognizedLocalExpression() {
        // GIVEN context : Machine { :>> choice = context; }, whose value is outside the variant candidates
        Feature local = new MetamodelMutationElementService().redefineFeatureChain(this.context, this.chain.features()).chain().getLast();
        FeatureReferenceExpression expression = this.referenceTo(this.context);
        FeatureValue binding = this.addBinding(local, expression);
        var localChain = new ContextualFeatureChain(this.context, List.of(local));

        // WHEN choosing an offered variant
        this.mutationServices.setVariationValue(localChain, this.secondVariant);

        // THEN the unrelated expression is retained and the selector reads the new subsetting
        assertThat(binding.eContainer()).isSameAs(local);
        assertThat(binding.getValue()).isSameAs(expression);
        assertThat(this.queryServices.getLocalVariationValue(localChain)).isSameAs(this.secondVariant);
    }

    /**
     * Keeps a local initializer that references a variant when selecting another variant.
     * An initial value does not impose a binding and must not be removed as one.
     */
    @Test
    @DisplayName("GIVEN a variant initializer, WHEN selecting another variant, THEN the initializer is preserved")
    public void preservesVariantInitializer() {
        // GIVEN context : Machine { :>> choice := Machine::choice::one; }
        Feature local = new MetamodelMutationElementService().redefineFeatureChain(this.context, this.chain.features()).chain().getLast();
        FeatureValue initializer = this.addBinding(local, this.referenceTo(this.firstVariant));
        initializer.setIsInitial(true);
        var localChain = new ContextualFeatureChain(this.context, List.of(local));
        assertThat(this.queryServices.getLocalVariationValue(localChain)).isNull();

        // WHEN choosing the second variant
        this.mutationServices.setVariationValue(localChain, this.secondVariant);

        // THEN the initializer is retained and the selector reads the new subsetting
        assertThat(initializer.eContainer()).isSameAs(local);
        assertThat(initializer.isIsInitial()).isTrue();
        assertThat(this.queryServices.getLocalVariationValue(localChain)).isSameAs(this.secondVariant);
    }

    /**
     * Saves a nested parameter of the first variant alongside a common override and an independent local parameter.
     * Switching hides the inactive branch, preserves common and independent parameters, then restores the saved value.
     */
    @Test
    @DisplayName("GIVEN saved variant and common parameters, WHEN switching variants and back, THEN only the inactive branch is hidden")
    public void hidesInactiveNestedOverridesWhileKeepingCommonAndLocalParameters() {
        // GIVEN the Machine fixture extended with:
        // variation part choice {
        //     attribute common;
        //     variant part one { part component { attribute setting; } }
        //     variant part two;
        // }
        // part context : Machine { :>> choice :> Machine::choice::one {
        //     :>> common = 7; part :>> component { :>> setting = 7; } attribute independent;
        // } }
        // These names identify otherwise unnamed Java fixture elements.
        AttributeUsage common = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addFeature(this.variation, common);
        PartUsage component = SysmlFactory.eINSTANCE.createPartUsage();
        this.addFeature(this.firstVariant, component);
        AttributeUsage setting = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addFeature(component, setting);
        Feature local = this.mutationServices.setVariationValue(this.chain, this.firstVariant);
        var localChain = new ContextualFeatureChain(this.context, List.of(local));
        var metamodelServices = new MetamodelMutationElementService();
        Feature localCommon = metamodelServices.redefineFeatureChain(this.context, List.of(local, common)).chain().getLast();
        LiteralInteger commonValue = SysmlFactory.eINSTANCE.createLiteralInteger();
        commonValue.setValue(7);
        this.addBinding(localCommon, commonValue);
        List<Feature> settingChain = metamodelServices.redefineFeatureChain(this.context, List.of(local, component, setting)).chain();
        Feature localSetting = settingChain.getLast();
        LiteralInteger savedValue = SysmlFactory.eINSTANCE.createLiteralInteger();
        savedValue.setValue(7);
        FeatureValue binding = this.addBinding(localSetting, savedValue);
        AttributeUsage independent = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addFeature(local, independent);

        // WHEN choosing the second variant
        this.mutationServices.setVariationValue(localChain, this.secondVariant);

        // THEN the inactive component and all its descendants are hidden, while common and independent parameters remain
        assertThat(this.queryServices.getConfigurableFeatureChains(this.context)).containsExactly(
                localChain, new ContextualFeatureChain(this.context, List.of(local, localCommon)),
                new ContextualFeatureChain(this.context, List.of(local, independent)));
        assertThat(binding.eContainer()).isSameAs(localSetting);

        // WHEN switching back to the first variant
        this.mutationServices.setVariationValue(localChain, this.firstVariant);

        // THEN the same nested override and value reappear
        assertThat(this.queryServices.getConfigurableFeatureChains(this.context)).contains(new ContextualFeatureChain(this.context, settingChain));
        assertThat(binding.getValue()).isSameAs(savedValue);
        assertThat(this.queryServices.getLocalFeatureChainValueLabel(new ContextualFeatureChain(this.context, settingChain))).isEqualTo("7");
    }

    /**
     * Starts with a local default reference to the first variant and rejects an unlisted candidate before mutation.
     * A subsequent valid selection removes the recognized binding and selects only the second variant.
     */
    @Test
    @DisplayName("GIVEN a local default variant binding, WHEN rejecting then accepting a candidate, THEN only the valid selection replaces the binding")
    public void replacesLocalReferenceBindingOnlyForValidCandidates() {
        // GIVEN context : Machine { :>> choice default = Machine::choice::one; }
        Feature local = new MetamodelMutationElementService().redefineFeatureChain(this.context, this.chain.features()).chain().getLast();
        FeatureValue binding = this.addBinding(local, this.referenceTo(this.firstVariant));
        binding.setIsDefault(true);
        var localChain = new ContextualFeatureChain(this.context, List.of(local));

        // WHEN choosing an unlisted candidate
        Feature rejected = this.mutationServices.setVariationValue(localChain, this.context);

        // THEN the existing binding remains intact
        assertThat(rejected).isNull();
        assertThat(binding.eContainer()).isSameAs(local);
        assertThat(this.queryServices.getLocalVariationValue(localChain)).isSameAs(this.firstVariant);

        // WHEN choosing the second variant
        this.mutationServices.setVariationValue(localChain, this.secondVariant);

        // THEN the recognized local reference is replaced by the new selection
        assertThat(binding.eContainer()).isNull();
        assertThat(this.queryServices.getLocalVariationValue(localChain)).isSameAs(this.secondVariant);
        assertThat(local.getOwnedRelationship()).noneMatch(FeatureValue.class::isInstance);
    }

    private FeatureValue addBinding(Feature owner, Expression expression) {
        FeatureValue value = SysmlFactory.eINSTANCE.createFeatureValue();
        owner.getOwnedRelationship().add(value);
        value.getOwnedRelatedElement().add(expression);
        return value;
    }

    private FeatureReferenceExpression referenceTo(Feature feature) {
        FeatureReferenceExpression expression = SysmlFactory.eINSTANCE.createFeatureReferenceExpression();
        Membership membership = SysmlFactory.eINSTANCE.createMembership();
        membership.setMemberElement(feature);
        expression.getOwnedRelationship().add(membership);
        return expression;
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
