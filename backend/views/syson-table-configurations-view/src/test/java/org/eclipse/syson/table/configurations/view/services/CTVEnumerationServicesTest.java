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
import org.eclipse.syson.sysml.EnumerationUsage;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.Type;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Checks enumeration selection and rejects invalid candidates before creating local redefinitions.
 * The shared fixture corresponds to the following SysML; Definition and context name otherwise unnamed Java objects.
 *
 * <pre>
 * enum def Color {
 *     enum red;
 *     enum green;
 * }
 * part def Definition {
 *     attribute color : Color;
 * }
 * part context : Definition;
 * </pre>
 *
 * @author Jerome Gout
 */
public class CTVEnumerationServicesTest {

    private final CTVQueryServices queryServices = new CTVQueryServices();

    private final CTVMutationServices mutationServices = new CTVMutationServices();

    private AttributeUsage attribute;

    private EnumerationUsage red;

    private EnumerationUsage green;

    private PartUsage context;

    private ContextualFeatureChain inheritedChain;

    @BeforeEach
    public void setUp() {
        var enumeration = SysmlFactory.eINSTANCE.createEnumerationDefinition();
        enumeration.setDeclaredName("Color");
        this.red = this.addEnumerationValue(enumeration, "red");
        this.green = this.addEnumerationValue(enumeration, "green");
        this.attribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.attribute.setDeclaredName("color");
        this.addTyping(this.attribute, enumeration);
        var definition = SysmlFactory.eINSTANCE.createPartDefinition();
        var membership = SysmlFactory.eINSTANCE.createFeatureMembership();
        definition.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(this.attribute);
        this.context = SysmlFactory.eINSTANCE.createPartUsage();
        this.addTyping(this.context, definition);
        this.inheritedChain = new ContextualFeatureChain(this.context, List.of(this.attribute));
    }

    /**
     * Selecting green creates a local redefinition; selecting red then reuses it and its FeatureValue.
     * The inherited declaration remains unchanged, and existing default and initial flags are preserved.
     */
    @Test
    @DisplayName("GIVEN an inherited enumeration attribute, WHEN selecting two values in succession, THEN the second selection reuses the local redefinition and value relationship")
    public void selectsLocallyAndReusesTheRedefinitionAndValueRelationship() {
        assertThat(this.queryServices.isEnumerationFeatureChain(this.inheritedChain)).isTrue();
        assertThat(this.queryServices.getEnumerationCandidates(this.inheritedChain)).containsExactly(this.red, this.green);
        assertThat(this.queryServices.getLocalEnumerationValue(this.inheritedChain)).isNull();

        var localAttribute = this.mutationServices.setEnumerationValue(this.inheritedChain, this.green);
        assertThat(localAttribute).isNotNull().isNotSameAs(this.attribute);
        var localChain = new ContextualFeatureChain(this.context, List.of(localAttribute));
        assertThat(this.queryServices.isEnumerationFeatureChain(localChain)).isTrue();
        assertThat(this.queryServices.getEnumerationCandidates(localChain)).containsExactly(this.red, this.green);
        assertThat(this.queryServices.getLocalEnumerationValue(localChain)).isSameAs(this.green);
        var featureValue = (FeatureValue) localAttribute.getOwnedRelationship().stream().filter(FeatureValue.class::isInstance).findFirst().orElseThrow();
        featureValue.setIsDefault(true);
        featureValue.setIsInitial(true);

        assertThat(this.mutationServices.setEnumerationValue(localChain, this.red)).isSameAs(localAttribute);
        assertThat(this.queryServices.getLocalEnumerationValue(localChain)).isSameAs(this.red);
        assertThat(this.context.getOwnedFeature()).containsExactly(localAttribute);
        assertThat(localAttribute.getOwnedRelationship().stream().filter(FeatureValue.class::isInstance)).containsExactly(featureValue);
        assertThat(featureValue.getOwnedRelatedElement()).hasSize(1);
        assertThat(featureValue.isIsDefault()).isTrue();
        assertThat(featureValue.isIsInitial()).isTrue();
        assertThat(this.attribute.getOwnedRelationship().stream().filter(FeatureValue.class::isInstance)).isEmpty();
    }

    /**
     * Uses the same label service for Select candidates and inherited values before and after a local green override.
     * Labels stay simple while semantic expressions retain their qualified references. Definition.color has this default:
     *
     * <pre>
     * attribute color : Color default = Color::red;
     * </pre>
     */
    @Test
    @DisplayName("GIVEN an inherited enumeration default, WHEN overriding it locally, THEN both labels use simple names and the expressions retain qualified references")
    public void showsSimpleInheritedEnumerationNamesWithoutChangingExpressions() {
        this.addDefaultReference(this.red);
        assertThat(this.queryServices.getFeatureValue(this.attribute)).isEqualTo("Color::red");
        assertThat(this.queryServices.getEnumerationValueLabel(this.red)).isEqualTo("red");
        assertThat(this.queryServices.getInheritedFeatureChainValue(this.inheritedChain)).isEqualTo(this.queryServices.getEnumerationValueLabel(this.red));

        var localAttribute = this.mutationServices.setEnumerationValue(this.inheritedChain, this.green);
        var localChain = new ContextualFeatureChain(this.context, List.of(localAttribute));
        assertThat(this.queryServices.getInheritedFeatureChainValue(localChain)).isEqualTo(this.queryServices.getEnumerationValueLabel(this.red));
        assertThat(this.queryServices.getEnumerationValueLabel(this.queryServices.getLocalEnumerationValue(localChain))).isEqualTo("green");
        assertThat(this.queryServices.getFeatureValue(localAttribute)).isEqualTo("Color::green");
        assertThat(this.queryServices.getFeatureValue(this.attribute)).isEqualTo("Color::red");
    }

    /**
     * Keeps a reference to an ordinary attribute qualified, even when the configured attribute has an enumeration type.
     * This test replaces Definition.color's declaration with the following reference:
     *
     * <pre>
     * part def Defaults {
     *     attribute otherColor;
     * }
     * // In Definition:
     * attribute color : Color default = Defaults::otherColor;
     * </pre>
     */
    @Test
    @DisplayName("GIVEN an enumeration attribute whose default references an ordinary attribute, WHEN displaying the inherited value, THEN the reference stays qualified")
    public void keepsNonEnumerationReferencesQualified() {
        var definition = SysmlFactory.eINSTANCE.createPartDefinition();
        definition.setDeclaredName("Defaults");
        var otherAttribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        otherAttribute.setDeclaredName("otherColor");
        var membership = SysmlFactory.eINSTANCE.createFeatureMembership();
        definition.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(otherAttribute);
        this.addDefaultReference(otherAttribute);

        assertThat(this.queryServices.getInheritedFeatureChainValue(this.inheritedChain)).isEqualTo("Defaults::otherColor");
    }

    /**
     * Rejects an unrelated enumeration value also named red, an unresolved identifier, a wrong object type and null.
     * Every rejection must leave the context without local features.
     */
    @Test
    @DisplayName("GIVEN an inherited enumeration attribute, WHEN submitting invalid candidates, THEN each candidate is rejected without creating local features")
    public void rejectsForeignAndUnresolvedCandidatesWithoutCreatingLocalFeatures() {
        var foreignValue = SysmlFactory.eINSTANCE.createEnumerationUsage();
        foreignValue.setDeclaredName("red");
        for (Object candidate : new Object[] { foreignValue, "unknown-id", this.context, null }) {
            assertThat(this.mutationServices.setEnumerationValue(this.inheritedChain, candidate)).isNull();
            assertThat(this.context.getOwnedFeature()).isEmpty();
        }
    }

    /**
     * Recognizes an empty enumeration as a Select type, but excludes untyped features and variations.
     * The variation is deliberately given an enumeration type to verify that variation status takes precedence.
     */
    @Test
    @DisplayName("GIVEN an empty enumeration, an untyped attribute and an enumeration-typed variation, WHEN checking for an enumeration Select, THEN only the enumeration attribute qualifies")
    public void recognizesAnEmptyEnumerationAndKeepsOtherFeaturesAsExpressions() {
        var emptyEnumeration = SysmlFactory.eINSTANCE.createEnumerationDefinition();
        this.attribute.getOwnedRelationship().clear();
        this.addTyping(this.attribute, emptyEnumeration);
        assertThat(this.queryServices.isEnumerationFeatureChain(this.inheritedChain)).isTrue();
        assertThat(this.queryServices.getEnumerationCandidates(this.inheritedChain)).isEmpty();

        this.attribute.getOwnedRelationship().clear();
        assertThat(this.queryServices.isEnumerationFeatureChain(this.inheritedChain)).isFalse();
        var variation = SysmlFactory.eINSTANCE.createPartUsage();
        variation.setIsVariation(true);
        this.addTyping(variation, emptyEnumeration);
        assertThat(this.queryServices.isEnumerationFeatureChain(new ContextualFeatureChain(this.context, List.of(variation)))).isFalse();
    }

    private EnumerationUsage addEnumerationValue(Type enumeration, String name) {
        var value = SysmlFactory.eINSTANCE.createEnumerationUsage();
        value.setDeclaredName(name);
        var membership = SysmlFactory.eINSTANCE.createVariantMembership();
        enumeration.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(value);
        return value;
    }

    private void addDefaultReference(Feature referent) {
        var expression = SysmlFactory.eINSTANCE.createFeatureReferenceExpression();
        var membership = SysmlFactory.eINSTANCE.createMembership();
        membership.setMemberElement(referent);
        expression.getOwnedRelationship().add(membership);
        var value = SysmlFactory.eINSTANCE.createFeatureValue();
        value.setIsDefault(true);
        value.getOwnedRelatedElement().add(expression);
        this.attribute.getOwnedRelationship().add(value);
    }

    private void addTyping(Feature feature, Type type) {
        var typing = SysmlFactory.eINSTANCE.createFeatureTyping();
        feature.getOwnedRelationship().add(typing);
        typing.setTypedFeature(feature);
        typing.setType(type);
    }
}
