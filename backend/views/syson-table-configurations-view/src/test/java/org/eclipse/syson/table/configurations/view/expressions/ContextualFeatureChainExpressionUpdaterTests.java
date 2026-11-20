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
package org.eclipse.syson.table.configurations.view.expressions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.emf.common.command.BasicCommandStack;
import org.eclipse.emf.edit.domain.AdapterFactoryEditingDomain;
import org.eclipse.emf.edit.provider.ComposedAdapterFactory;
import org.eclipse.sirius.components.representations.Message;
import org.eclipse.sirius.components.representations.MessageLevel;
import org.eclipse.sirius.web.application.editingcontext.EditingContext;
import org.eclipse.syson.services.ContextualFeatureChain;
import org.eclipse.syson.sysml.AttributeUsage;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureMembership;
import org.eclipse.syson.sysml.FeatureTyping;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.LiteralInteger;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.Relationship;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.metamodel.services.MetamodelMutationElementService;
import org.eclipse.syson.sysml.metamodel.services.MetamodelQueryElementService;
import org.eclipse.syson.sysml.metamodel.services.redefine.FeatureChainRedefinitionResult;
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

    private static final String INVALID_EXPRESSION = "unknownParameter";

    private final EditingContext editingContext = new EditingContext(UUID.randomUUID().toString(),
            new AdapterFactoryEditingDomain(new ComposedAdapterFactory(), new BasicCommandStack()), Map.of(), List.of());

    private final ISysMLExpressionEditor expressionEditor = mock(ISysMLExpressionEditor.class);

    private final ExpressionCreationResult failure = new ExpressionCreationResult(null, List.of(new Message("Invalid expression", MessageLevel.ERROR)));

    private PartUsage context;

    private List<Feature> features;

    @BeforeEach
    public void setUp() {
        // part def Process { attribute first; part second { attribute third; } }
        // part context : Process;
        // Names only identify the elements involved in rollback checks.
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
        when(this.expressionEditor.createExpression(eq(this.editingContext), any(Element.class), eq(INVALID_EXPRESSION), isNull())).thenReturn(this.failure);
    }

    /**
     * Configures an inherited nested chain with an invalid expression and verifies that all new local features are removed.
     */
    @Test
    @DisplayName("GIVEN an inherited feature chain, WHEN configuring it with an invalid expression, THEN all new local features are removed")
    public void removesAllCreatedFeaturesAfterExpressionFailure() {
        // GIVEN the original relationships of the context
        List<Relationship> originalRelationships = List.copyOf(this.context.getOwnedRelationship());
        var path = new ContextualFeatureChain(this.context, List.of(this.features.get(1), this.features.get(2)));

        // WHEN expression creation fails after materializing the nested chain
        ExpressionCreationResult result = new ContextualFeatureChainExpressionUpdater(this.expressionEditor).updateExpression(this.editingContext, path, INVALID_EXPRESSION, null);

        // THEN the editor failure is returned and only the original model remains
        assertThat(result).isSameAs(this.failure);
        verify(this.expressionEditor).createExpression(eq(this.editingContext), any(Element.class), eq(INVALID_EXPRESSION), isNull());
        assertThat(this.context.getOwnedFeature()).isEmpty();
        assertThat(this.context.getOwnedRelationship()).containsExactlyElementsOf(originalRelationships);
    }

    /**
     * Configures a sibling beneath an already configured local parent with an invalid expression. The editor sees
     * the new child under the exact reused parent, then rollback detaches only that child while preserving the parent,
     * its configured sibling and the sibling's original value expression.
     */
    @Test
    @DisplayName("GIVEN a local parent with a configured child, WHEN configuring its inherited sibling fails, THEN the parent and configured child are preserved")
    public void preservesReusedParentAndSiblingValueAfterExpressionFailure() {
        // GIVEN an existing value beneath the local parent that the failed update must reuse
        // part def Process { attribute first; part second { attribute third; attribute configured; } }
        // part context : Process { part :>> second { attribute :>> configured = 42; } }
        // Names only identify the elements involved in rollback checks.
        AttributeUsage configured = SysmlFactory.eINSTANCE.createAttributeUsage();
        configured.setDeclaredName("configured");
        this.addFeature(this.features.get(1), configured);
        FeatureChainRedefinitionResult initial = new MetamodelMutationElementService().redefineFeatureChain(this.context, List.of(this.features.get(1), configured));
        assertThat(initial.isSuccess()).isTrue();
        Feature localParent = initial.chain().getFirst();
        Feature localConfigured = initial.chain().getLast();
        FeatureValue value = SysmlFactory.eINSTANCE.createFeatureValue();
        LiteralInteger expression = SysmlFactory.eINSTANCE.createLiteralInteger();
        expression.setValue(42);
        value.getOwnedRelatedElement().add(expression);
        localConfigured.getOwnedRelationship().add(value);
        List<Relationship> originalRelationships = List.copyOf(this.context.getOwnedRelationship());
        List<Relationship> originalParentRelationships = List.copyOf(localParent.getOwnedRelationship());
        List<Relationship> originalFeatureRelationships = List.copyOf(localConfigured.getOwnedRelationship());
        var path = new ContextualFeatureChain(this.context, List.of(this.features.get(1), this.features.get(2)));
        var attemptedFeature = new AtomicReference<Feature>();
        when(this.expressionEditor.createExpression(eq(this.editingContext), any(Element.class), eq(INVALID_EXPRESSION), isNull())).thenAnswer(invocation -> {
            Feature localThird = invocation.getArgument(1);
            assertThat(this.context.getOwnedFeature()).containsExactly(localParent);
            assertThat(localParent.getOwnedFeature()).containsExactly(localConfigured, localThird);
            assertThat(localThird.getOwningRelationship().eContainer()).isSameAs(localParent);
            assertThat(localThird.getOwnedRedefinition()).singleElement()
                    .satisfies(redefinition -> assertThat(redefinition.getRedefinedFeature()).isSameAs(this.features.get(2)));
            attemptedFeature.set(localThird);
            return this.failure;
        });

        // WHEN expression creation fails after adding the sibling under the existing local parent
        ExpressionCreationResult result = new ContextualFeatureChainExpressionUpdater(this.expressionEditor).updateExpression(this.editingContext, path, INVALID_EXPRESSION, null);

        // THEN only the new child is detached and the exact parent, configured sibling and value remain
        assertThat(result).isSameAs(this.failure);
        assertThat(attemptedFeature.get()).isNotNull();
        verify(this.expressionEditor).createExpression(this.editingContext, attemptedFeature.get(), INVALID_EXPRESSION, null);
        assertThat(attemptedFeature.get().getOwningRelationship().eContainer()).isNull();
        assertThat(this.context.getOwnedFeature()).containsExactly(localParent);
        assertThat(this.context.getOwnedRelationship()).containsExactlyElementsOf(originalRelationships);
        assertThat(localParent.getOwnedFeature()).containsExactly(localConfigured);
        assertThat(localParent.getOwnedRelationship()).containsExactlyElementsOf(originalParentRelationships);
        assertThat(localConfigured.getOwnedRelationship()).containsExactlyElementsOf(originalFeatureRelationships);
        assertThat(new MetamodelQueryElementService().getValueExpression(localConfigured)).containsSame(expression);
        assertThat(expression.getValue()).isEqualTo(42);
    }

    /**
     * Configures an inherited nested chain with an editor that throws after local redefinitions are attached and
     * verifies that the exception propagates and all new local features are removed.
     */
    @Test
    @DisplayName("GIVEN an inherited feature chain, WHEN the expression editor throws, THEN all new local features are removed and the exception propagates")
    public void removesAllCreatedFeaturesWhenEditorThrows() {
        // GIVEN an inherited nested path and an editor that fails after verifying its local redefinitions
        assertThat(this.context.getOwnedFeature()).isEmpty();
        List<Relationship> originalRelationships = List.copyOf(this.context.getOwnedRelationship());
        var path = new ContextualFeatureChain(this.context, List.of(this.features.get(1), this.features.get(2)));
        var editorFailure = new IllegalStateException("editor abort");
        when(this.expressionEditor.createExpression(eq(this.editingContext), any(Element.class), eq("1"), isNull())).thenAnswer(invocation -> {
            Feature localThird = invocation.getArgument(1);
            assertThat(this.context.getOwnedFeature()).singleElement().satisfies(localSecond -> {
                assertThat(localSecond).isNotSameAs(this.features.get(1));
                assertThat(localSecond.getOwnedRedefinition()).singleElement()
                        .satisfies(redefinition -> assertThat(redefinition.getRedefinedFeature()).isSameAs(this.features.get(1)));
                assertThat(localSecond.getOwnedFeature()).containsExactly(localThird);
            });
            assertThat(localThird).isNotSameAs(this.features.get(2));
            assertThat(localThird.getOwnedRedefinition()).singleElement()
                    .satisfies(redefinition -> assertThat(redefinition.getRedefinedFeature()).isSameAs(this.features.get(2)));
            throw editorFailure;
        });

        // WHEN expression creation throws after materializing the nested chain
        assertThatThrownBy(() -> new ContextualFeatureChainExpressionUpdater(this.expressionEditor).updateExpression(this.editingContext, path, "1", null))
                .isSameAs(editorFailure);

        // THEN the same context contains only its original relationships and no local redefinitions
        assertThat(this.context.getOwnedFeature()).isEmpty();
        assertThat(this.context.getOwnedRelationship()).containsExactlyElementsOf(originalRelationships);
    }

    private void addFeature(Type owner, Feature feature) {
        FeatureMembership membership = SysmlFactory.eINSTANCE.createFeatureMembership();
        owner.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(feature);
    }
}
