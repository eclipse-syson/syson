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
package org.eclipse.syson.sysml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.sirius.components.representations.Message;
import org.eclipse.sirius.components.representations.MessageLevel;
import org.eclipse.syson.services.ContextualFeatureChain;
import org.eclipse.syson.sysml.metamodel.services.MetamodelMutationElementService;
import org.eclipse.syson.sysml.metamodel.services.MetamodelQueryElementService;
import org.eclipse.syson.sysml.metamodel.services.redefine.FeatureChainRedefinitionResult;
import org.eclipse.syson.sysml.services.ContextualFeatureChainExpressionUpdater;
import org.eclipse.syson.sysml.services.api.ExpressionCreationResult;
import org.eclipse.syson.sysml.services.api.ISysMLExpressionEditor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Checks that failed expression updates undo every newly materialized feature while preserving existing configuration.
 *
 * @author Jerome Gout
 */
public class ContextualFeatureChainExpressionUpdaterTests {

    private final IEMFEditingContext editingContext = mock(IEMFEditingContext.class);

    private final ISysMLExpressionEditor expressionEditor = mock(ISysMLExpressionEditor.class);

    private final ExpressionCreationResult failure = new ExpressionCreationResult(null, List.of(new Message("Invalid expression", MessageLevel.ERROR)));

    private PartUsage context;

    private List<Feature> features;

    @BeforeEach
    public void setUp() {
        PartDefinition definition = SysmlFactory.eINSTANCE.createPartDefinition();
        definition.setDeclaredName("Process");
        AttributeUsage first = SysmlFactory.eINSTANCE.createAttributeUsage();
        first.setDeclaredName("first");
        PartUsage second = SysmlFactory.eINSTANCE.createPartUsage();
        second.setDeclaredName("second");
        AttributeUsage third = SysmlFactory.eINSTANCE.createAttributeUsage();
        third.setDeclaredName("third");
        this.addFeature(definition, first);
        this.addFeature(definition, second);
        this.addFeature(second, third);
        this.features = List.of(first, second, third);
        this.context = SysmlFactory.eINSTANCE.createPartUsage();
        FeatureTyping typing = SysmlFactory.eINSTANCE.createFeatureTyping();
        this.context.getOwnedRelationship().add(typing);
        typing.setTypedFeature(this.context);
        typing.setType(definition);
        when(this.expressionEditor.createExpression(eq(this.editingContext), any(Element.class), eq("unknownParameter"), isNull())).thenReturn(this.failure);
    }

    @Test
    @DisplayName("GIVEN an inherited feature chain, WHEN configuring it with an invalid expression, THEN all new local features are removed")
    public void removesAllCreatedFeaturesAfterExpressionFailure() {
        List<Relationship> originalRelationships = List.copyOf(this.context.getOwnedRelationship());
        var path = new ContextualFeatureChain(this.context, List.of(this.features.get(1), this.features.get(2)));

        ExpressionCreationResult result = new ContextualFeatureChainExpressionUpdater(this.expressionEditor).updateExpression(this.editingContext, path, "unknownParameter", null);

        assertThat(result).isSameAs(this.failure);
        verify(this.expressionEditor).createExpression(eq(this.editingContext), any(Element.class), eq("unknownParameter"), isNull());
        assertThat(this.context.getOwnedFeature()).isEmpty();
        assertThat(this.context.getOwnedRelationship()).containsExactlyElementsOf(originalRelationships);
    }

    @Test
    @DisplayName("GIVEN a configured attribute, WHEN configuring another feature chain with an invalid expression, THEN only the pre-existing configuration remains")
    public void preservesExistingFeatureAndValueAfterExpressionFailure() {
        FeatureChainRedefinitionResult initial = new MetamodelMutationElementService().redefineFeatureChain(this.context, List.of(this.features.getFirst()));
        assertThat(initial.isSuccess()).isTrue();
        Feature first = initial.chain().getFirst();
        FeatureValue value = SysmlFactory.eINSTANCE.createFeatureValue();
        LiteralInteger expression = SysmlFactory.eINSTANCE.createLiteralInteger();
        expression.setValue(42);
        value.getOwnedRelatedElement().add(expression);
        first.getOwnedRelationship().add(value);
        List<Relationship> originalRelationships = List.copyOf(this.context.getOwnedRelationship());
        List<Relationship> originalFeatureRelationships = List.copyOf(first.getOwnedRelationship());
        var path = new ContextualFeatureChain(this.context, List.of(this.features.get(1), this.features.get(2)));

        ExpressionCreationResult result = new ContextualFeatureChainExpressionUpdater(this.expressionEditor).updateExpression(this.editingContext, path, "unknownParameter", null);

        assertThat(result).isSameAs(this.failure);
        verify(this.expressionEditor).createExpression(eq(this.editingContext), any(Element.class), eq("unknownParameter"), isNull());
        assertThat(this.context.getOwnedFeature()).containsExactly(first);
        assertThat(this.context.getOwnedRelationship()).containsExactlyElementsOf(originalRelationships);
        assertThat(first.getOwnedRelationship()).containsExactlyElementsOf(originalFeatureRelationships);
        assertThat(new MetamodelQueryElementService().getValueExpression(first)).containsSame(expression);
        assertThat(expression.getValue()).isEqualTo(42);
    }

    private void addFeature(Type owner, Feature feature) {
        FeatureMembership membership = SysmlFactory.eINSTANCE.createFeatureMembership();
        owner.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(feature);
    }
}
