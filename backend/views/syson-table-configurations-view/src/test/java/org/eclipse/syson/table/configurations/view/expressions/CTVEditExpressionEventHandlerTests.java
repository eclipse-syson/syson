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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.eclipse.emf.common.command.BasicCommandStack;
import org.eclipse.emf.edit.domain.AdapterFactoryEditingDomain;
import org.eclipse.emf.edit.provider.ComposedAdapterFactory;
import org.eclipse.sirius.components.collaborative.api.ChangeDescription;
import org.eclipse.sirius.components.collaborative.api.ChangeKind;
import org.eclipse.sirius.components.collaborative.messages.ICollaborativeMessageService;
import org.eclipse.sirius.components.core.api.ErrorPayload;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IIdentityService;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.core.api.IPayload;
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
import org.eclipse.syson.sysml.dto.EditExpressionInput;
import org.eclipse.syson.sysml.dto.EditExpressionSuccessPayload;
import org.eclipse.syson.sysml.dto.ExpressionPropertiesInput;
import org.eclipse.syson.sysml.dto.FeatureValueExpressionPropertiesInput;
import org.eclipse.syson.sysml.metamodel.services.MetamodelMutationElementService;
import org.eclipse.syson.sysml.metamodel.services.MetamodelQueryElementService;
import org.eclipse.syson.sysml.metamodel.services.redefine.FeatureChainRedefinitionResult;
import org.eclipse.syson.sysml.services.api.ExpressionCreationResult;
import org.eclipse.syson.sysml.services.api.ISysMLExpressionEditor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import reactor.core.publisher.Sinks;

/**
 * Checks expression editing through contextual feature chains, including semantic failures and rollback.
 *
 * @author Jerome Gout
 */
public class CTVEditExpressionEventHandlerTests {

    private final ISysMLExpressionEditor expressionEditor = mock(ISysMLExpressionEditor.class);

    private final Sinks.One<IPayload> payloadSink = Sinks.one();

    private final Sinks.Many<ChangeDescription> changeSink = Sinks.many().unicast().onBackpressureBuffer();

    private final ExpressionPropertiesInput properties = new ExpressionPropertiesInput(new FeatureValueExpressionPropertiesInput(true, false));

    private EditingContext editingContext;

    private PartDefinition definition;

    private PartUsage context;

    private PartUsage nestedPart;

    private AttributeUsage attribute;

    @BeforeEach
    public void setUp() {
        AdapterFactoryEditingDomain editingDomain = new AdapterFactoryEditingDomain(new ComposedAdapterFactory(), new BasicCommandStack());
        this.editingContext = new EditingContext(UUID.randomUUID().toString(), editingDomain, Map.of(), List.of());
        // part def Base { part nested { attribute value; } }
        // part context : Base;
        // These names describe the otherwise anonymous elements used by the fixture.
        this.definition = SysmlFactory.eINSTANCE.createPartDefinition();
        this.nestedPart = SysmlFactory.eINSTANCE.createPartUsage();
        this.attribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addFeature(this.definition, this.nestedPart);
        this.addFeature(this.nestedPart, this.attribute);
        this.context = SysmlFactory.eINSTANCE.createPartUsage();
        FeatureTyping typing = SysmlFactory.eINSTANCE.createFeatureTyping();
        this.context.getOwnedRelationship().add(typing);
        typing.setTypedFeature(this.context);
        typing.setType(this.definition);
    }

    /**
     * Edits an expression on an already materialized nested chain. The editor receives the existing local feature,
     * expression, text and properties, and the handler reports the replacement without creating more redefinitions.
     */
    @Test
    @DisplayName("GIVEN a locally configured feature chain, WHEN editing its expression, THEN local features are reused and a semantic change is reported")
    public void editsExistingLocalExpression() {
        // GIVEN local redefinitions of context.nested.value with an existing expression of 42
        ContextualFeatureChain path = new ContextualFeatureChain(this.context, List.of(this.nestedPart, this.attribute));
        FeatureChainRedefinitionResult redefinition = new MetamodelMutationElementService().redefineFeatureChain(path.context(), path.features());
        assertThat(redefinition.isSuccess()).isTrue();
        Feature localPart = redefinition.chain().getFirst();
        Feature localAttribute = redefinition.chain().getLast();
        LiteralInteger originalExpression = this.addValue(localAttribute, 42);
        List<Relationship> originalRelationships = List.copyOf(this.context.getOwnedRelationship());
        List<Relationship> originalPartRelationships = List.copyOf(localPart.getOwnedRelationship());
        LiteralInteger replacement = SysmlFactory.eINSTANCE.createLiteralInteger();
        replacement.setValue(43);
        List<Message> messages = List.of(new Message("Expression updated", MessageLevel.INFO));
        when(this.expressionEditor.editExpression(this.editingContext, localAttribute, originalExpression, "43", this.properties))
                .thenReturn(new ExpressionCreationResult(replacement, messages));
        EditExpressionInput input = new EditExpressionInput(UUID.randomUUID(), this.editingContext.getId(), "chain", "43", this.properties);

        // WHEN editing through the inherited chain identifier
        this.createHandler(path).handle(this.payloadSink, this.changeSink, this.editingContext, input);

        // THEN the existing local expression is edited and its replacement identity and messages are returned
        assertThat(this.payloadSink.asMono().block(Duration.ofSeconds(1)))
                .isEqualTo(new EditExpressionSuccessPayload(input.id(), replacement.getElementId(), messages));
        verify(this.expressionEditor).editExpression(this.editingContext, localAttribute, originalExpression, "43", this.properties);
        verifyNoMoreInteractions(this.expressionEditor);
        assertThat(this.context.getOwnedRelationship()).containsExactlyElementsOf(originalRelationships);
        assertThat(localPart.getOwnedRelationship()).containsExactlyElementsOf(originalPartRelationships);
        assertThat(localPart.getOwnedFeature()).containsExactly(localAttribute);
        assertThat(new MetamodelQueryElementService().getValueExpression(this.attribute)).isEmpty();
        this.assertChange(input, ChangeKind.SEMANTIC_CHANGE);
    }

    /**
     * Removes the context's typing after saving its nested chain. Editing this stale chain must return the
     * redefinition diagnostic as an error without invoking the expression editor or changing the model.
     */
    @Test
    @DisplayName("GIVEN an inaccessible feature chain, WHEN editing its expression, THEN an error is returned without invoking the editor or changing the model")
    public void rejectsInaccessibleChain() {
        // GIVEN a saved chain whose source definition is no longer accessible from its context
        ContextualFeatureChain path = new ContextualFeatureChain(this.context, List.of(this.nestedPart, this.attribute));
        this.context.getOwnedRelationship().clear();
        List<Relationship> definitionRelationships = List.copyOf(this.definition.getOwnedRelationship());
        List<Relationship> partRelationships = List.copyOf(this.nestedPart.getOwnedRelationship());
        EditExpressionInput input = new EditExpressionInput(UUID.randomUUID(), this.editingContext.getId(), "chain", "43", this.properties);

        // WHEN editing the stale chain resolved by the object search service
        this.createHandler(path).handle(this.payloadSink, this.changeSink, this.editingContext, input);

        // THEN the failed redefinition is translated to an error and no semantic mutation is reported
        IPayload payload = this.payloadSink.asMono().block(Duration.ofSeconds(1));
        assertThat(payload).isInstanceOf(ErrorPayload.class);
        ErrorPayload error = (ErrorPayload) payload;
        assertThat(error.id()).isEqualTo(input.id());
        assertThat(error.messages()).singleElement().satisfies(message -> {
            assertThat(message.level()).isEqualTo(MessageLevel.ERROR);
            assertThat(message.body()).contains("Cannot redefine segment 1", "the feature is not accessible from this context");
        });
        verifyNoInteractions(this.expressionEditor);
        assertThat(this.context.getOwnedRelationship()).isEmpty();
        assertThat(this.definition.getOwnedRelationship()).containsExactlyElementsOf(definitionRelationships);
        assertThat(this.nestedPart.getOwnedRelationship()).containsExactlyElementsOf(partRelationships);
        this.assertChange(input, ChangeKind.NOTHING);
    }

    /**
     * Creates local nested redefinitions before the expression editor rejects the input. All newly created
     * memberships must be detached while an unrelated configured attribute and its value remain unchanged.
     */
    @Test
    @DisplayName("GIVEN an inherited chain and existing configuration, WHEN expression creation fails, THEN new redefinitions are rolled back and existing configuration is preserved")
    public void rollsBackRedefinitionsAfterInvalidExpression() {
        // GIVEN the shared fixture with an additional local declaration: attribute configured = 42;
        AttributeUsage configured = SysmlFactory.eINSTANCE.createAttributeUsage();
        this.addFeature(this.context, configured);
        LiteralInteger existingExpression = this.addValue(configured, 42);
        List<Relationship> originalRelationships = List.copyOf(this.context.getOwnedRelationship());
        List<Relationship> configuredRelationships = List.copyOf(configured.getOwnedRelationship());
        List<Relationship> partRelationships = List.copyOf(this.nestedPart.getOwnedRelationship());
        ContextualFeatureChain path = new ContextualFeatureChain(this.context, List.of(this.nestedPart, this.attribute));
        List<Message> messages = List.of(new Message("Invalid expression", MessageLevel.ERROR));
        when(this.expressionEditor.createExpression(eq(this.editingContext), any(Element.class), eq("unknownParameter"), eq(this.properties)))
                .thenAnswer(invocation -> {
                    // The editor is reached after both inherited segments have been materialized locally.
                    Element localAttribute = invocation.getArgument(1);
                    assertThat(this.context.getOwnedFeature()).hasSize(2);
                    assertThat(localAttribute).isNotSameAs(this.attribute);
                    assertThat(localAttribute.getOwningNamespace()).isIn(this.context.getOwnedFeature());
                    return new ExpressionCreationResult(null, messages);
                });
        EditExpressionInput input = new EditExpressionInput(UUID.randomUUID(), this.editingContext.getId(), "chain", "unknownParameter", this.properties);

        // WHEN the expression editor rejects the new expression on the materialized chain
        this.createHandler(path).handle(this.payloadSink, this.changeSink, this.editingContext, input);

        // THEN only the original configuration remains and the handler reports the editor's error without a change
        assertThat(this.payloadSink.asMono().block(Duration.ofSeconds(1))).isEqualTo(new ErrorPayload(input.id(), messages));
        ArgumentCaptor<Element> createdAttribute = ArgumentCaptor.forClass(Element.class);
        verify(this.expressionEditor).createExpression(eq(this.editingContext), createdAttribute.capture(), eq("unknownParameter"), eq(this.properties));
        verifyNoMoreInteractions(this.expressionEditor);
        assertThat(createdAttribute.getValue().getOwningMembership().eContainer()).isNull();
        assertThat(this.context.getOwnedRelationship()).containsExactlyElementsOf(originalRelationships);
        assertThat(this.context.getOwnedFeature()).containsExactly(configured);
        assertThat(configured.getOwnedRelationship()).containsExactlyElementsOf(configuredRelationships);
        assertThat(new MetamodelQueryElementService().getValueExpression(configured)).containsSame(existingExpression);
        assertThat(existingExpression.getValue()).isEqualTo(42);
        assertThat(this.nestedPart.getOwnedRelationship()).containsExactlyElementsOf(partRelationships);
        this.assertChange(input, ChangeKind.NOTHING);
    }

    private void addFeature(Type owner, Feature feature) {
        FeatureMembership membership = SysmlFactory.eINSTANCE.createFeatureMembership();
        owner.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(feature);
    }

    private LiteralInteger addValue(Feature feature, int value) {
        LiteralInteger expression = SysmlFactory.eINSTANCE.createLiteralInteger();
        expression.setValue(value);
        FeatureValue featureValue = SysmlFactory.eINSTANCE.createFeatureValue();
        feature.getOwnedRelationship().add(featureValue);
        featureValue.getOwnedRelatedElement().add(expression);
        return expression;
    }

    private void assertChange(EditExpressionInput input, String expectedKind) {
        ChangeDescription change = this.changeSink.asFlux().next().block(Duration.ofSeconds(1));
        assertThat(change).isNotNull();
        assertThat(change.getKind()).isEqualTo(expectedKind);
        assertThat(change.getSourceId()).isEqualTo(this.editingContext.getId());
        assertThat(change.getCause()).isSameAs(input);
    }

    private CTVEditExpressionEventHandler createHandler(ContextualFeatureChain path) {
        return new CTVEditExpressionEventHandler(new ChainObjectSearchService(path), new ElementIdentityService(), new ICollaborativeMessageService.NoOp(),
                this.expressionEditor, new SimpleMeterRegistry());
    }

    /**
     * Resolves the chain identifier used by the expression mutation.
     *
     * @author Jerome Gout
     */
    private static final class ChainObjectSearchService extends IObjectSearchService.NoOp {

        private final ContextualFeatureChain path;

        private ChainObjectSearchService(ContextualFeatureChain path) {
            this.path = path;
        }

        @Override
        public Optional<Object> getObject(IEditingContext editingContext, String objectId) {
            assertThat(objectId).isEqualTo("chain");
            return Optional.of(this.path);
        }
    }

    /**
     * Uses model element identifiers for expression payloads.
     *
     * @author Jerome Gout
     */
    private static final class ElementIdentityService extends IIdentityService.NoOp {

        @Override
        public String getId(Object object) {
            return ((Element) object).getElementId();
        }
    }
}
