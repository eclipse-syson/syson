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
import java.util.stream.Stream;

import org.eclipse.emf.ecore.util.EcoreUtil;

import org.eclipse.syson.services.ContextualFeatureChain;
import org.eclipse.syson.sysml.AttributeUsage;
import org.eclipse.syson.sysml.EnumerationDefinition;
import org.eclipse.syson.sysml.EnumerationUsage;
import org.eclipse.syson.sysml.Expression;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureMembership;
import org.eclipse.syson.sysml.FeatureReferenceExpression;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.LiteralBoolean;
import org.eclipse.syson.sysml.LiteralExpression;
import org.eclipse.syson.sysml.LiteralInteger;
import org.eclipse.syson.sysml.LiteralRational;
import org.eclipse.syson.sysml.LiteralString;
import org.eclipse.syson.sysml.Membership;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.metamodel.services.MetamodelMutationElementService;
import org.eclipse.syson.sysml.metamodel.services.MetamodelQueryElementService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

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

    /**
     * Reads the fixture's inherited red default, redefines color without a value and selects green locally.
     * Value shows red, becomes empty for the local feature without an expression, then shows green.
     */
    @Test
    @DisplayName("GIVEN an inherited enumeration default, WHEN redefining and assigning it locally, THEN Value follows the feature's ownership")
    public void displaysInheritedOrOwnedEnumerationValue() {
        // GIVEN the fixture's color attribute with an inherited red default
        this.addDefaultReference(this.red);

        // WHEN querying the inherited chain
        // THEN Value displays red without creating a local feature
        assertThat(this.queryServices.getEnumerationValue(this.inheritedChain)).isSameAs(this.red);
        assertThat(this.context.getOwnedFeature()).isEmpty();

        // WHEN redefining color without an expression
        // THEN Value is empty
        List<Feature> localFeatures = new MetamodelMutationElementService().redefineFeatureChain(this.context, List.of(this.attribute)).chain();
        ContextualFeatureChain localChain = new ContextualFeatureChain(this.context, localFeatures);
        assertThat(this.queryServices.getEnumerationValue(localChain)).isNull();

        // WHEN selecting green locally
        // THEN Value displays green and the inherited default stays red
        this.mutationServices.setEnumerationValue(localChain, this.green);
        assertThat(this.queryServices.getEnumerationValue(localChain)).isSameAs(this.green);
        assertThat(this.queryServices.getInheritedFeatureChainValue(localChain)).isEqualTo("red");
    }

    @Test
    @DisplayName("GIVEN independent inherited enumeration defaults, WHEN reading distinct then identical literals, THEN only a unique literal is selected")
    public void leavesAmbiguousInheritedEnumerationDefaultsUnselected() {
        // GIVEN this SysML model:
        // enum def Color {
        //     enum red;
        //     enum green;
        // }
        // part def Definition {
        //     attribute color : Color default = Color::red;
        //     attribute otherColor : Color default = Color::green;
        //     attribute merged :>> color, otherColor;
        // }
        // part context : Definition;
        Type definition = this.attribute.getOwningType();
        definition.setDeclaredName("Definition");
        this.context.setDeclaredName("context");
        this.addDefaultReference(this.red);
        AttributeUsage otherColor = SysmlFactory.eINSTANCE.createAttributeUsage();
        otherColor.setDeclaredName("otherColor");
        new MetamodelMutationElementService().addChildInParent(definition, otherColor);
        this.addTyping(otherColor, this.attribute.getType().getFirst());
        FeatureReferenceExpression expression = SysmlFactory.eINSTANCE.createFeatureReferenceExpression();
        Membership reference = SysmlFactory.eINSTANCE.createMembership();
        reference.setMemberElement(this.green);
        expression.getOwnedRelationship().add(reference);
        FeatureValue value = SysmlFactory.eINSTANCE.createFeatureValue();
        value.setIsDefault(true);
        value.getOwnedRelatedElement().add(expression);
        otherColor.getOwnedRelationship().add(value);
        AttributeUsage merged = SysmlFactory.eINSTANCE.createAttributeUsage();
        merged.setDeclaredName("merged");
        new MetamodelMutationElementService().addChildInParent(definition, merged);
        for (Feature source : List.of(this.attribute, otherColor)) {
            Redefinition redefinition = SysmlFactory.eINSTANCE.createRedefinition();
            merged.getOwnedRelationship().add(redefinition);
            redefinition.setRedefiningFeature(merged);
            redefinition.setRedefinedFeature(source);
        }
        ContextualFeatureChain chain = new ContextualFeatureChain(this.context, List.of(merged));

        // WHEN reading the inherited defaults from two independent sources
        EnumerationUsage selected = this.queryServices.getEnumerationValue(chain);

        // THEN the selector stays available but empty, and the inherited column preserves both values
        assertThat(selected).isNull();
        assertThat(this.queryServices.isEnumerationSelectableFeatureChain(chain)).isTrue();
        assertThat(this.queryServices.isExpressionEditableFeatureChain(chain)).isFalse();
        assertThat(this.queryServices.getInheritedFeatureChainValue(chain)).isEqualTo("green, red");
        assertThat(this.context.getOwnedFeature()).isEmpty();

        // WHEN both sources reference red, the two expressions still refer to the same literal
        reference.setMemberElement(this.red);

        // THEN red is selected without creating a local feature
        assertThat(this.queryServices.getEnumerationValue(chain)).isSameAs(this.red);
        assertThat(this.queryServices.isEnumerationSelectableFeatureChain(chain)).isTrue();
        assertThat(this.context.getOwnedFeature()).isEmpty();
    }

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
        MetamodelQueryElementService metamodelQueryElementService = new MetamodelQueryElementService();
        this.addDefaultReference(this.red);
        assertThat(metamodelQueryElementService.getValueExpression(this.attribute)
                .map(metamodelQueryElementService::getExpressionTextualRepresentation)).contains("Color::red");
        assertThat(this.queryServices.getEnumerationValueLabel(this.red)).isEqualTo("red");
        assertThat(this.queryServices.getInheritedFeatureChainValue(this.inheritedChain)).isEqualTo(this.queryServices.getEnumerationValueLabel(this.red));

        var localAttribute = this.mutationServices.setEnumerationValue(this.inheritedChain, this.green);
        var localChain = new ContextualFeatureChain(this.context, List.of(localAttribute));
        assertThat(this.queryServices.getInheritedFeatureChainValue(localChain)).isEqualTo(this.queryServices.getEnumerationValueLabel(this.red));
        assertThat(this.queryServices.getEnumerationValueLabel(this.queryServices.getLocalEnumerationValue(localChain))).isEqualTo("green");
        assertThat(metamodelQueryElementService.getValueExpression(localAttribute)
                .map(metamodelQueryElementService::getExpressionTextualRepresentation)).contains("Color::green");
        assertThat(metamodelQueryElementService.getValueExpression(this.attribute)
                .map(metamodelQueryElementService::getExpressionTextualRepresentation)).contains("Color::red");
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

    /**
     * Configures the enumeration attribute directly on its declaring definition, then changes the selected literal.
     * Both selections keep its row visible by creating and reusing a default FeatureValue without a redefinition.
     * Removing the default flag keeps the row visible and preserves the selected literal.
     */
    @Test
    @DisplayName("GIVEN a direct enumeration declaration on a definition, WHEN selecting literals then removing Default, THEN its row and selected literal remain available")
    public void keepsDirectDefinitionAttributeConfigurableAfterSelection() {
        // GIVEN Definition.color from the shared fixture without a local value
        Type definition = this.attribute.getOwningType();

        // WHEN selecting literals then removing Default, THEN the declaration stays visible in both value modes
        this.assertDirectAttributeRemainsConfigurable(definition);
    }

    /**
     * Moves the shared enumeration attribute to a directly owning usage and selects two successive literals.
     * The same declaration and FeatureValue remain available after the default flag is removed.
     */
    @Test
    @DisplayName("GIVEN a direct enumeration declaration on a usage, WHEN selecting literals then removing Default, THEN its row and selected literal remain available")
    public void keepsDirectUsageAttributeConfigurableAfterSelection() {
        // GIVEN part context { attribute color : Color; } with the shared Color enumeration
        FeatureMembership membership = SysmlFactory.eINSTANCE.createFeatureMembership();
        this.context.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(this.attribute);

        // WHEN selecting literals then removing Default, THEN the declaration stays visible in both value modes
        this.assertDirectAttributeRemainsConfigurable(this.context);
    }

    /**
     * Replaces a literal in an existing fixed FeatureValue through the mutation service.
     * Its existing flags and relationship identity are preserved, and the fixed declaration remains visible.
     */
    @Test
    @DisplayName("GIVEN an existing fixed enumeration value, WHEN replacing its literal, THEN its flags and configurable row are preserved")
    public void preservesExistingFixedValueFlags() {
        // GIVEN Definition.color = Color::red with an existing non-default, non-initial FeatureValue
        this.addDefaultReference(this.red);
        FeatureValue existingValue = new MetamodelQueryElementService().getFeatureValue(this.attribute);
        existingValue.setIsDefault(false);
        Type definition = this.attribute.getOwningType();
        var chain = new ContextualFeatureChain(definition, List.of(this.attribute));

        // WHEN replacing the literal through the service
        Feature configured = this.mutationServices.setEnumerationValue(chain, this.green);

        // THEN the same FeatureValue remains fixed and its declaration remains available for configuration
        assertThat(configured).isSameAs(this.attribute);
        assertThat(new MetamodelQueryElementService().getFeatureValue(configured)).isSameAs(existingValue);
        assertThat(existingValue.isIsDefault()).isFalse();
        assertThat(existingValue.isIsInitial()).isFalse();
        assertThat(this.queryServices.getLocalEnumerationValue(chain)).isSameAs(this.green);
        assertThat(this.queryServices.getConfigurableFeatureChains(definition)).containsExactly(chain);
    }

    /**
     * Configures an inherited enumeration attribute, removes Default from its local redefinition and changes its literal.
     * Its fixed row stays visible locally but is excluded from a further inheriting context.
     */
    @Test
    @DisplayName("GIVEN a locally redefined enumeration attribute with an inherited default, WHEN removing Default and selecting another literal, THEN its fixed row stays visible only locally")
    public void keepsLocalEnumerationOverrideVisibleAfterRemovingDefault() {
        // GIVEN enum def Color {
        //     enum red;
        //     enum green;
        // }
        // part def Definition {
        //     attribute color : Color default = Color::red;
        // }
        // part context : Definition;
        this.attribute.getOwningType().setDeclaredName("Definition");
        this.context.setDeclaredName("context");
        this.addDefaultReference(this.red);
        // Selecting green creates a local ':>> color default = Color::green;' redefinition.
        Feature localAttribute = this.mutationServices.setEnumerationValue(this.inheritedChain, this.green);
        ContextualFeatureChain localChain = new ContextualFeatureChain(this.context, List.of(localAttribute));
        FeatureValue localValue = new MetamodelQueryElementService().getFeatureValue(localAttribute);
        assertThat(localValue.isIsDefault()).isTrue();
        assertThat(localAttribute.getOwnedRedefinition()).hasSize(1);

        // WHEN removing Default from the local configuration
        localValue.setIsDefault(false);

        // THEN the local row and selected literal remain available despite the fixed value
        assertThat(this.queryServices.getConfigurableFeatureChains(this.context)).containsExactly(localChain);
        assertThat(this.queryServices.getLocalEnumerationValue(localChain)).isSameAs(this.green);

        // WHEN changing the literal while retaining the fixed value mode
        Feature updatedAttribute = this.mutationServices.setEnumerationValue(localChain, this.red);

        // THEN the same redefinition, value flags and row are preserved
        assertThat(updatedAttribute).isSameAs(localAttribute);
        assertThat(new MetamodelQueryElementService().getFeatureValue(updatedAttribute)).isSameAs(localValue);
        assertThat(localValue.isIsDefault()).isFalse();
        assertThat(this.queryServices.getConfigurableFeatureChains(this.context)).containsExactly(localChain);
        assertThat(this.queryServices.getLocalEnumerationValue(localChain)).isSameAs(this.red);

        // WHEN another occurrence inherits this fixed configuration: part inherited : context;
        PartUsage inherited = SysmlFactory.eINSTANCE.createPartUsage();
        inherited.setDeclaredName("inherited");
        this.addTyping(inherited, this.context);

        // THEN the fixed replacement hides the inherited row and the source default is unchanged
        assertThat(this.queryServices.getConfigurableFeatureChains(inherited)).isEmpty();
        assertThat(new MetamodelQueryElementService().getFeatureValue(this.attribute).isIsDefault()).isTrue();
    }

    /**
     * Configures an attribute typed by an enumeration containing anonymous numeric literals, as in SizeChoice.
     * Candidates have distinct value labels, and the same labels are used for inherited and selected values.
     */
    @Test
    @DisplayName("GIVEN anonymous numeric enumeration literals, WHEN reading candidates and selecting one, THEN their value expressions provide distinct labels")
    public void displaysAnonymousEnumerationValueExpressions() {
        // GIVEN this SysML model:
        // enum def SizeChoice {
        //     = 60.0;
        //     = 70.0;
        // }
        // part def Definition {
        //     attribute color : SizeChoice default = 60.0;
        // }
        // part context : Definition;
        this.attribute.getOwningType().setDeclaredName("Definition");
        this.context.setDeclaredName("context");
        EnumerationDefinition enumeration = (EnumerationDefinition) this.attribute.getType().getFirst();
        enumeration.setDeclaredName("SizeChoice");
        enumeration.getOwnedRelationship().clear();
        EnumerationUsage first = this.addAnonymousEnumerationValue(enumeration, 60.0);
        EnumerationUsage second = this.addAnonymousEnumerationValue(enumeration, 70.0);
        LiteralRational inheritedExpression = SysmlFactory.eINSTANCE.createLiteralRational();
        inheritedExpression.setValue(60.0);
        FeatureValue inheritedValue = SysmlFactory.eINSTANCE.createFeatureValue();
        inheritedValue.setIsDefault(true);
        inheritedValue.getOwnedRelatedElement().add(inheritedExpression);
        this.attribute.getOwnedRelationship().add(inheritedValue);

        // WHEN collecting labels for the offered enumeration candidates
        List<EnumerationUsage> candidates = this.queryServices.getEnumerationCandidates(this.inheritedChain);
        List<String> labels = candidates.stream().map(this.queryServices::getEnumerationValueLabel).toList();

        // THEN anonymous candidates are distinguished by their values, matching the inherited default label
        assertThat(candidates).containsExactly(first, second);
        assertThat(labels).containsExactly("60.0", "70.0");
        assertThat(this.queryServices.getInheritedFeatureChainValue(this.inheritedChain)).isEqualTo(labels.getFirst());
        assertThat(this.queryServices.isEnumerationSelectableFeatureChain(this.inheritedChain)).isTrue();
        assertThat(this.queryServices.isExpressionEditableFeatureChain(this.inheritedChain)).isFalse();
        assertThat(this.queryServices.getEnumerationValue(this.inheritedChain)).isSameAs(first);
        assertThat(this.context.getOwnedFeature()).isEmpty();

        // WHEN a second member temporarily declares the same numeric value
        EnumerationUsage duplicate = this.addAnonymousEnumerationValue(enumeration, 60.0);

        // THEN the choices remain available without preselecting either matching member
        assertThat(this.queryServices.isEnumerationSelectableFeatureChain(this.inheritedChain)).isTrue();
        assertThat(this.queryServices.getEnumerationValue(this.inheritedChain)).isNull();
        enumeration.getOwnedRelationship().remove(duplicate.getOwningRelationship());

        // WHEN the inherited expression temporarily evaluates to a number outside the enumeration
        inheritedExpression.setValue(65.0);

        // THEN the selector stays available and empty, with the original expression visible in Inherited Value
        assertThat(this.queryServices.getEnumerationValue(this.inheritedChain)).isNull();
        assertThat(this.queryServices.isEnumerationSelectableFeatureChain(this.inheritedChain)).isTrue();
        assertThat(this.queryServices.getInheritedFeatureChainValue(this.inheritedChain)).isEqualTo("65.0");
        inheritedExpression.setValue(60.0);

        // WHEN choosing the second anonymous literal
        Feature configured = this.mutationServices.setEnumerationValue(this.inheritedChain, second);
        ContextualFeatureChain localChain = new ContextualFeatureChain(this.context, List.of(configured));

        // THEN the local attribute owns a copy, and its value selects the second member
        MetamodelQueryElementService values = new MetamodelQueryElementService();
        Expression localExpression = values.getValueExpression(configured).orElseThrow();
        Expression memberExpression = values.getValueExpression(second).orElseThrow();
        assertThat(localExpression).isNotSameAs(memberExpression).isInstanceOfSatisfying(LiteralRational.class,
                literal -> assertThat(literal.getValue()).isEqualTo(70.0));
        assertThat(values.getValueExpression(second)).containsSame(memberExpression);
        assertThat(this.queryServices.getLocalEnumerationValue(localChain)).isSameAs(second);
        assertThat(this.queryServices.isEnumerationSelectableFeatureChain(localChain)).isTrue();
        assertThat(this.queryServices.getLocalFeatureChainValueLabel(localChain)).isEqualTo("70.0 (default)");
        assertThat(this.queryServices.getInheritedFeatureChainValue(localChain)).isEqualTo("60.0");

        // WHEN the second member's value later changes
        ((LiteralRational) memberExpression).setValue(75.0);

        // THEN the local value stays fixed and the selector remains available without a match
        assertThat(this.queryServices.getLocalFeatureChainValueLabel(localChain)).isEqualTo("70.0 (default)");
        assertThat(this.queryServices.getLocalEnumerationValue(localChain)).isNull();
        assertThat(this.queryServices.isEnumerationSelectableFeatureChain(localChain)).isTrue();
    }

    /**
     * Adds a value expression to a literal and assigns a name, then a short name only.
     * Both forms of name take precedence over the expression fallback.
     */
    @Test
    @DisplayName("GIVEN an enumeration literal with a value, WHEN assigning a name or short name, THEN its name takes precedence over its value label")
    public void prefersEnumerationNamesToValueExpressions() {
        // GIVEN an enumeration literal with numeric value 60.0 and an explicit name
        EnumerationUsage literal = this.addAnonymousEnumerationValue(this.attribute.getType().getFirst(), 60.0);
        literal.setDeclaredName("named");

        // WHEN formatting the named literal, THEN its name takes precedence over the numeric value
        assertThat(this.queryServices.getEnumerationValueLabel(literal)).isEqualTo("named");

        // WHEN replacing its name with only a short name
        literal.setDeclaredName(null);
        literal.setDeclaredShortName("short");

        // THEN the short name is displayed and selecting the member can store a reference to it
        assertThat(this.queryServices.getEnumerationValueLabel(literal)).isEqualTo("short");
        Feature configured = this.mutationServices.setEnumerationValue(this.inheritedChain, literal);
        assertThat(new MetamodelQueryElementService().getValueExpression(configured).orElseThrow())
                .isInstanceOfSatisfying(FeatureReferenceExpression.class, reference -> assertThat(reference.getReferent()).isSameAs(literal));
    }

    /**
     * Formats an anonymous enumeration literal that has no value expression.
     * The existing unnamed fallback remains available instead of returning an empty label.
     */
    @Test
    @DisplayName("GIVEN an anonymous enumeration literal without a value, WHEN formatting its label, THEN the unnamed fallback is preserved")
    public void preservesUnnamedFallbackWithoutValueExpression() {
        // GIVEN a literal without a name or value in the shared Color enumeration
        EnumerationUsage literal = this.addEnumerationValue(this.attribute.getType().getFirst(), null);

        // WHEN formatting its label
        String label = this.queryServices.getEnumerationValueLabel(literal);

        // THEN the label has a fallback, but no choice can be saved without a reference name or scalar value
        assertThat(label).isEqualTo("<unnamed>");
        assertThat(this.queryServices.getEnumerationCandidates(this.inheritedChain)).doesNotContain(literal);
        assertThat(this.mutationServices.setEnumerationValue(this.inheritedChain, literal)).isNull();
        assertThat(this.context.getOwnedFeature()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("inheritedLiteralValues")
    @DisplayName("GIVEN an inherited scalar literal, WHEN reading the selection, THEN the enumeration member is matched by value")
    public void selectsEnumerationCandidateByLiteralValue(String modelValues, LiteralExpression memberValue, LiteralExpression defaultValue) {
        // GIVEN this SysML model using the member and default expressions named by the test case
        // enum def Color {
        //     enum red = MEMBER_VALUE;
        //     enum green;
        // }
        // part def Definition {
        //     attribute color : Color default = DEFAULT_VALUE;
        // }
        // part context : Definition;
        this.attribute.getOwningType().setDeclaredName("Definition");
        this.context.setDeclaredName("context");
        FeatureValue redValue = SysmlFactory.eINSTANCE.createFeatureValue();
        this.red.getOwnedRelationship().add(redValue);
        redValue.getOwnedRelatedElement().add(memberValue);
        FeatureValue colorDefault = SysmlFactory.eINSTANCE.createFeatureValue();
        colorDefault.setIsDefault(true);
        this.attribute.getOwnedRelationship().add(colorDefault);
        colorDefault.getOwnedRelatedElement().add(defaultValue);

        // WHEN reading the inherited selection
        EnumerationUsage selected = this.queryServices.getEnumerationValue(this.inheritedChain);

        // THEN the selector resolves the value to red without materializing a local attribute
        assertThat(selected).as(modelValues).isSameAs(this.red);
        assertThat(this.context.getOwnedFeature()).isEmpty();
    }

    private static Stream<Arguments> inheritedLiteralValues() {
        LiteralInteger integer = SysmlFactory.eINSTANCE.createLiteralInteger();
        integer.setValue(60);
        LiteralRational rational = SysmlFactory.eINSTANCE.createLiteralRational();
        rational.setValue(60.0);
        LiteralBoolean booleanLiteral = SysmlFactory.eINSTANCE.createLiteralBoolean();
        booleanLiteral.setValue(true);
        LiteralString string = SysmlFactory.eINSTANCE.createLiteralString();
        string.setValue("auto");
        LiteralExpression infinity = SysmlFactory.eINSTANCE.createLiteralInfinity();
        return Stream.of(
                Arguments.of("member 60, default 60.0", integer, rational),
                Arguments.of("member true, default true", booleanLiteral, EcoreUtil.copy(booleanLiteral)),
                Arguments.of("member \"auto\", default \"auto\"", string, EcoreUtil.copy(string)),
                Arguments.of("member *, default *", infinity, EcoreUtil.copy(infinity)));
    }

    private EnumerationUsage addAnonymousEnumerationValue(Type enumeration, double number) {
        EnumerationUsage literal = this.addEnumerationValue(enumeration, null);
        LiteralRational expression = SysmlFactory.eINSTANCE.createLiteralRational();
        expression.setValue(number);
        FeatureValue value = SysmlFactory.eINSTANCE.createFeatureValue();
        literal.getOwnedRelationship().add(value);
        value.getOwnedRelatedElement().add(expression);
        return literal;
    }

    private void assertDirectAttributeRemainsConfigurable(Type owner) {
        var chain = new ContextualFeatureChain(owner, List.of(this.attribute));
        assertThat(this.queryServices.getConfigurableFeatureChains(owner)).containsExactly(chain);

        // WHEN choosing the first literal
        Feature configured = this.mutationServices.setEnumerationValue(chain, this.red);
        FeatureValue value = new MetamodelQueryElementService().getFeatureValue(configured);

        // THEN a new default value keeps the direct declaration available for configuration
        assertThat(configured).isSameAs(this.attribute);
        assertThat(value.isIsDefault()).isTrue();
        assertThat(value.isIsInitial()).isFalse();
        assertThat(this.attribute.getOwnedRedefinition()).isEmpty();
        assertThat(this.queryServices.getConfigurableFeatureChains(owner)).containsExactly(chain);

        // WHEN choosing another literal
        Feature updated = this.mutationServices.setEnumerationValue(chain, this.green);

        // THEN the same default value and row are preserved with the new literal
        assertThat(updated).isSameAs(configured);
        assertThat(new MetamodelQueryElementService().getFeatureValue(updated)).isSameAs(value);
        assertThat(value.isIsDefault()).isTrue();
        assertThat(this.queryServices.getLocalEnumerationValue(chain)).isSameAs(this.green);
        assertThat(this.queryServices.getConfigurableFeatureChains(owner)).containsExactly(chain);

        // WHEN removing Default from the directly declared attribute
        value.setIsDefault(false);

        // THEN its row remains available without losing the fixed value or creating a local redefinition
        assertThat(this.queryServices.getConfigurableFeatureChains(owner)).containsExactly(chain);
        assertThat(this.queryServices.getLocalEnumerationValue(chain)).isSameAs(this.green);
        assertThat(this.attribute.getOwnedRedefinition()).isEmpty();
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
