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
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.mock;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import org.eclipse.emf.common.command.BasicCommandStack;
import org.eclipse.emf.edit.domain.AdapterFactoryEditingDomain;
import org.eclipse.emf.edit.provider.ComposedAdapterFactory;
import org.eclipse.sirius.components.collaborative.api.ChangeDescription;
import org.eclipse.sirius.components.collaborative.api.ChangeKind;
import org.eclipse.sirius.components.collaborative.api.IEditingContextEventHandler;
import org.eclipse.sirius.components.collaborative.messages.ICollaborativeMessageService;
import org.eclipse.sirius.components.core.api.ErrorPayload;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IFeedbackMessageService;
import org.eclipse.sirius.components.core.api.IIdentityService;
import org.eclipse.sirius.components.core.api.IInput;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.core.api.IPayload;
import org.eclipse.sirius.components.core.api.SuccessPayload;
import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.sirius.web.application.editingcontext.EditingContext;
import org.eclipse.syson.application.expressions.dto.DeleteExpressionInput;
import org.eclipse.syson.application.expressions.dto.ExpressionTextualRepresentationInput;
import org.eclipse.syson.application.expressions.dto.ExpressionTextualRepresentationPayload;
import org.eclipse.syson.application.expressions.dto.FeatureValueExpressionPropertiesPayload;
import org.eclipse.syson.application.expressions.services.DeleteExpressionEventHandler;
import org.eclipse.syson.application.expressions.services.ExpressionTextualRepresentationEventHandler;
import org.eclipse.syson.services.ContextualFeatureChain;
import org.eclipse.syson.services.DeleteService;
import org.eclipse.syson.services.api.IDeletionMessageService;
import org.eclipse.syson.sysml.AttributeUsage;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Expression;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureMembership;
import org.eclipse.syson.sysml.FeatureTyping;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.LiteralInteger;
import org.eclipse.syson.sysml.OwningMembership;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.dto.CreateExpressionInput;
import org.eclipse.syson.sysml.dto.CreateExpressionSuccessPayload;
import org.eclipse.syson.sysml.dto.EditExpressionInput;
import org.eclipse.syson.sysml.dto.ExpressionPropertiesInput;
import org.eclipse.syson.sysml.metamodel.services.MetamodelMutationElementService;
import org.eclipse.syson.sysml.metamodel.services.MetamodelQueryElementService;
import org.eclipse.syson.sysml.services.CreateExpressionEventHandler;
import org.eclipse.syson.sysml.services.EditExpressionEventHandler;
import org.eclipse.syson.sysml.services.api.ExpressionCreationResult;
import org.eclipse.syson.sysml.services.api.ISysMLExpressionEditor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import reactor.core.publisher.Sinks;

/**
 * Verifies exclusive expression handler selection and configuration table mutations.
 *
 * @author Jerome Gout
 */
public class CTVExpressionEventHandlersTest {

    private static final String TARGET_ID = "target";

    private final EditingContext editingContext = new EditingContext(UUID.randomUUID().toString(),
            new AdapterFactoryEditingDomain(new ComposedAdapterFactory(), new BasicCommandStack()), Map.of(), List.of());

    /**
     * Resolves a model element for every expression request and checks that only its historical handler accepts it.
     */
    @Test
    @DisplayName("GIVEN a model element, WHEN selecting an expression handler, THEN only the historical handler accepts it")
    public void selectsHistoricalHandlersForElements() {
        // GIVEN a regular model element
        AttributeUsage attribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        // WHEN selecting handlers for create, edit, delete and read requests
        // THEN each request is accepted exclusively by its historical handler
        this.assertRouting(attribute, true, false);
    }

    /**
     * Resolves a contextual chain for every expression request and checks that only its table handler accepts it.
     */
    @Test
    @DisplayName("GIVEN a contextual feature chain, WHEN selecting an expression handler, THEN only the table handler accepts it")
    public void selectsTableHandlersForChains() {
        // GIVEN a contextual chain containing a single attribute
        ContextualFeatureChain chain = new ContextualFeatureChain(SysmlFactory.eINSTANCE.createPartDefinition(), List.of(SysmlFactory.eINSTANCE.createAttributeUsage()));
        // WHEN selecting handlers for create, edit, delete and read requests
        // THEN each request is accepted exclusively by its table handler
        this.assertRouting(chain, false, true);
    }

    /**
     * Resolves no object for the requests and verifies that the historical handlers still handle missing identifiers.
     */
    @Test
    @DisplayName("GIVEN an unknown identifier, WHEN selecting an expression handler, THEN the historical handler retains error handling")
    public void retainsHistoricalHandlersForMissingTargets() {
        // GIVEN an object search service that cannot resolve the identifier
        // WHEN selecting handlers for create, edit, delete and read requests
        // THEN the historical handlers remain responsible for their existing missing-target responses
        this.assertRouting(null, true, false);
    }

    /**
     * Configures an inherited attribute through Create, then deletes its local expression. The inherited value survives both operations.
     */
    @Test
    @DisplayName("GIVEN an inherited default, WHEN creating and deleting a table configuration, THEN only the local value changes")
    public void createsAndDeletesOnlyLocalValues() {
        // GIVEN part def Base { attribute speed default = 1; } part context : Base;
        // Textual names identify the Java variables; the model declarations remain anonymous.
        PartDefinition definition = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage attribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        FeatureMembership membership = SysmlFactory.eINSTANCE.createFeatureMembership();
        definition.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(attribute);
        FeatureValue inheritedValue = SysmlFactory.eINSTANCE.createFeatureValue();
        inheritedValue.setIsDefault(true);
        LiteralInteger inheritedExpression = SysmlFactory.eINSTANCE.createLiteralInteger();
        inheritedExpression.setValue(1);
        attribute.getOwnedRelationship().add(inheritedValue);
        inheritedValue.getOwnedRelatedElement().add(inheritedExpression);
        PartUsage context = SysmlFactory.eINSTANCE.createPartUsage();
        FeatureTyping typing = SysmlFactory.eINSTANCE.createFeatureTyping();
        context.getOwnedRelationship().add(typing);
        typing.setTypedFeature(context);
        typing.setType(definition);
        ContextualFeatureChain chain = new ContextualFeatureChain(context, List.of(attribute));
        IObjectSearchService searchService = new TargetObjectSearchService(chain);
        ICollaborativeMessageService messageService = new ICollaborativeMessageService.NoOp();
        CTVCreateExpressionEventHandler createHandler = new CTVCreateExpressionEventHandler(searchService, new ElementIdentityService(), messageService,
                new IntegerExpressionEditor(), new SimpleMeterRegistry());
        CTVDeleteExpressionEventHandler deleteHandler = new CTVDeleteExpressionEventHandler(searchService, messageService, new DeleteService(new IFeedbackMessageService.NoOp(), mock(IDeletionMessageService.class)));
        CreateExpressionInput createInput = new CreateExpressionInput(UUID.randomUUID(), this.editingContext.getId(), TARGET_ID, "2", null);
        Sinks.One<IPayload> createPayload = Sinks.one();
        Sinks.Many<ChangeDescription> createChanges = Sinks.many().unicast().onBackpressureBuffer();

        // WHEN creating a configuration through the inherited chain
        createHandler.handle(createPayload, createChanges, this.editingContext, createInput);

        // THEN the value is created on a new local redefinition and the inherited default is preserved
        Expression localExpression = new MetamodelQueryElementService().getValueExpression(chain.getLastLocalFeature().orElseThrow()).orElseThrow();
        assertThat(createPayload.asMono().block(Duration.ofSeconds(1)))
                .isEqualTo(new CreateExpressionSuccessPayload(createInput.id(), localExpression.getElementId(), List.of()));
        assertThat(createChanges.asFlux().next().block(Duration.ofSeconds(1)).getKind()).isEqualTo(ChangeKind.SEMANTIC_CHANGE);
        assertThat(new MetamodelQueryElementService().getValueExpression(attribute)).containsSame(inheritedExpression);
        DeleteExpressionInput deleteInput = new DeleteExpressionInput(UUID.randomUUID(), this.editingContext.getId(), TARGET_ID);
        Sinks.One<IPayload> deletePayload = Sinks.one();
        Sinks.Many<ChangeDescription> deleteChanges = Sinks.many().unicast().onBackpressureBuffer();

        // WHEN deleting the local configuration through the same chain
        deleteHandler.handle(deletePayload, deleteChanges, this.editingContext, deleteInput);

        // THEN only the local expression is deleted and the inherited default remains unchanged
        assertThat(deletePayload.asMono().block(Duration.ofSeconds(1))).isEqualTo(new SuccessPayload(deleteInput.id()));
        assertThat(deleteChanges.asFlux().next().block(Duration.ofSeconds(1)).getKind()).isEqualTo(ChangeKind.SEMANTIC_CHANGE);
        assertThat(new MetamodelQueryElementService().getValueExpression(chain.getLastLocalFeature().orElseThrow())).isEmpty();
        assertThat(new MetamodelQueryElementService().getValueExpression(attribute)).containsSame(inheritedExpression);

        // WHEN deleting again while only the inherited value remains
        Sinks.One<IPayload> repeatedDeletePayload = Sinks.one();
        deleteHandler.handle(repeatedDeletePayload, Sinks.many().unicast().onBackpressureBuffer(), this.editingContext, deleteInput);

        // THEN the inherited default is protected and a missing local expression is reported
        assertThat(repeatedDeletePayload.asMono().block(Duration.ofSeconds(1))).isInstanceOf(ErrorPayload.class);
        assertThat(new MetamodelQueryElementService().getValueExpression(attribute)).containsSame(inheritedExpression);
    }

    /**
     * Reads and deletes a local value through an inherited chain identifier, alongside an unrelated owned
     * expression. The editor uses the local value's text and flags, deletion preserves unrelated and inherited
     * expressions, and reopening the editor falls back to the inherited default.
     *
     * @param localExpression
     *            the value expression to read and delete
     */
    @ParameterizedTest
    @MethodSource("localValueExpressions")
    @DisplayName("GIVEN a local value and an inherited default, WHEN reading and deleting the value, THEN only the FeatureValue expression is used")
    public void readsAndDeletesOnlyLocalFeatureValues(Expression localExpression) {
        // GIVEN a local initializer redefining an inherited default, alongside another owned expression
        // part def Base { attribute speed default = 1; }
        // part context : Base { attribute speed :>> Base::speed := 2; }
        // The BooleanExpression alternative is constructed directly at metamodel level.
        // The unrelated expression is an owned literal 99 outside the FeatureValue.
        // Names only identify the otherwise anonymous fixture elements.
        PartDefinition definition = SysmlFactory.eINSTANCE.createPartDefinition();
        AttributeUsage attribute = SysmlFactory.eINSTANCE.createAttributeUsage();
        FeatureMembership membership = SysmlFactory.eINSTANCE.createFeatureMembership();
        definition.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(attribute);
        LiteralInteger inheritedExpression = SysmlFactory.eINSTANCE.createLiteralInteger();
        inheritedExpression.setValue(1);
        this.addValue(attribute, inheritedExpression).setIsDefault(true);
        PartUsage context = SysmlFactory.eINSTANCE.createPartUsage();
        FeatureTyping typing = SysmlFactory.eINSTANCE.createFeatureTyping();
        context.getOwnedRelationship().add(typing);
        typing.setTypedFeature(context);
        typing.setType(definition);
        Feature localAttribute = new MetamodelMutationElementService().redefineFeatureChain(context, List.of(attribute)).chain().getLast();
        this.addValue(localAttribute, localExpression).setIsInitial(true);
        OwningMembership otherMembership = SysmlFactory.eINSTANCE.createOwningMembership();
        LiteralInteger unrelatedExpression = SysmlFactory.eINSTANCE.createLiteralInteger();
        unrelatedExpression.setValue(99);
        localAttribute.getOwnedRelationship().add(otherMembership);
        otherMembership.getOwnedRelatedElement().add(unrelatedExpression);
        var chain = new ContextualFeatureChain(context, List.of(attribute));
        IObjectSearchService searchService = new TargetObjectSearchService(chain);
        var readHandler = new CTVExpressionTextualRepresentationEventHandler(searchService);
        CTVDeleteExpressionEventHandler deleteHandler = new CTVDeleteExpressionEventHandler(searchService, new ICollaborativeMessageService.NoOp(), new DeleteService(new IFeedbackMessageService.NoOp(), mock(IDeletionMessageService.class)));
        var queryService = new MetamodelQueryElementService();
        ExpressionTextualRepresentationInput readInput = new ExpressionTextualRepresentationInput(UUID.randomUUID(), this.editingContext.getId(), TARGET_ID);
        Sinks.One<IPayload> readPayload = Sinks.one();

        // WHEN loading the local expression through the inherited chain identifier
        readHandler.handle(readPayload, Sinks.many().unicast().onBackpressureBuffer(), this.editingContext, readInput);

        // THEN the text and flags both come from the local FeatureValue, including for a BooleanExpression
        assertThat(readPayload.asMono().block(Duration.ofSeconds(1)))
                .isEqualTo(new ExpressionTextualRepresentationPayload(readInput.id(), queryService.getExpressionTextualRepresentation(localExpression),
                        new FeatureValueExpressionPropertiesPayload(false, true)));
        assertThat(queryService.getValueExpression(localAttribute)).containsSame(localExpression);
        DeleteExpressionInput deleteInput = new DeleteExpressionInput(UUID.randomUUID(), this.editingContext.getId(), TARGET_ID);
        Sinks.One<IPayload> deletePayload = Sinks.one();
        Sinks.Many<ChangeDescription> deleteChanges = Sinks.many().unicast().onBackpressureBuffer();

        // WHEN deleting the local value
        deleteHandler.handle(deletePayload, deleteChanges, this.editingContext, deleteInput);

        // THEN the local value alone is deleted and the inherited default and unrelated expression are preserved
        assertThat(deletePayload.asMono().block(Duration.ofSeconds(1))).isEqualTo(new SuccessPayload(deleteInput.id()));
        assertThat(deleteChanges.asFlux().next().block(Duration.ofSeconds(1)).getKind()).isEqualTo(ChangeKind.SEMANTIC_CHANGE);
        assertThat(queryService.getValueExpression(localAttribute)).isEmpty();
        assertThat(localAttribute.getOwnedRelationship()).doesNotContain(localExpression.getOwningRelationship());
        assertThat(queryService.getValueExpression(attribute)).containsSame(inheritedExpression);
        assertThat(localAttribute.getOwnedRelationship()).contains(otherMembership);
        assertThat(otherMembership.getOwnedRelatedElement()).containsExactly(unrelatedExpression);

        // WHEN reopening the editor and attempting to delete again without a local value
        Sinks.One<IPayload> inheritedReadPayload = Sinks.one();
        readHandler.handle(inheritedReadPayload, Sinks.many().unicast().onBackpressureBuffer(), this.editingContext, readInput);
        Sinks.One<IPayload> repeatedDeletePayload = Sinks.one();
        deleteHandler.handle(repeatedDeletePayload, Sinks.many().unicast().onBackpressureBuffer(), this.editingContext, deleteInput);

        // THEN the inherited default is preloaded with table defaults and no other expression is deleted
        assertThat(inheritedReadPayload.asMono().block(Duration.ofSeconds(1)))
                .isEqualTo(new ExpressionTextualRepresentationPayload(readInput.id(), "1", new FeatureValueExpressionPropertiesPayload(true, false)));
        assertThat(repeatedDeletePayload.asMono().block(Duration.ofSeconds(1))).isInstanceOf(ErrorPayload.class);
        assertThat(queryService.getValueExpression(attribute)).containsSame(inheritedExpression);
        assertThat(otherMembership.getOwnedRelatedElement()).containsExactly(unrelatedExpression);
    }

    /**
     * Supplies distinct value expressions.
     *
     * @return an integer literal and a BooleanExpression
     */
    private static Stream<Expression> localValueExpressions() {
        LiteralInteger integer = SysmlFactory.eINSTANCE.createLiteralInteger();
        integer.setValue(2);
        return Stream.of(integer, SysmlFactory.eINSTANCE.createBooleanExpression());
    }

    /**
     * Attaches an expression as the value of the given feature.
     *
     * @param feature
     *            the feature owning the value
     * @param expression
     *            the expression to attach
     * @return the new feature value whose flags can be configured
     */
    private FeatureValue addValue(Feature feature, Expression expression) {
        FeatureValue value = SysmlFactory.eINSTANCE.createFeatureValue();
        feature.getOwnedRelationship().add(value);
        value.getOwnedRelatedElement().add(expression);
        return value;
    }

    private void assertRouting(Object target, boolean historicalExpected, boolean tableExpected) {
        IObjectSearchService searchService = new TargetObjectSearchService(target);
        IIdentityService identityService = new IIdentityService.NoOp();
        ICollaborativeMessageService messageService = new ICollaborativeMessageService.NoOp();
        ISysMLExpressionEditor expressionEditor = new IntegerExpressionEditor();
        var registry = new SimpleMeterRegistry();
        List<IEditingContextEventHandler> historicalHandlers = List.of(
                new CreateExpressionEventHandler(searchService, identityService, expressionEditor, messageService, registry),
                new EditExpressionEventHandler(searchService, identityService, messageService, expressionEditor, registry),
                new DeleteExpressionEventHandler(searchService, messageService, new DeleteService(new IFeedbackMessageService.NoOp(), mock(IDeletionMessageService.class))),
                new ExpressionTextualRepresentationEventHandler(searchService));
        List<IEditingContextEventHandler> tableHandlers = List.of(
                new CTVCreateExpressionEventHandler(searchService, identityService, messageService, expressionEditor, registry),
                new CTVEditExpressionEventHandler(searchService, identityService, messageService, expressionEditor, registry),
                new CTVDeleteExpressionEventHandler(searchService, messageService, new DeleteService(new IFeedbackMessageService.NoOp(), mock(IDeletionMessageService.class))),
                new CTVExpressionTextualRepresentationEventHandler(searchService));
        List<IInput> inputs = List.of(
                new CreateExpressionInput(UUID.randomUUID(), this.editingContext.getId(), TARGET_ID, "2", null),
                new EditExpressionInput(UUID.randomUUID(), this.editingContext.getId(), TARGET_ID, "2", null),
                new DeleteExpressionInput(UUID.randomUUID(), this.editingContext.getId(), TARGET_ID),
                new ExpressionTextualRepresentationInput(UUID.randomUUID(), this.editingContext.getId(), TARGET_ID));
        for (int handlerIndex = 0; handlerIndex < inputs.size(); handlerIndex++) {
            for (int inputIndex = 0; inputIndex < inputs.size(); inputIndex++) {
                IInput input = inputs.get(inputIndex);
                assertThat(historicalHandlers.get(handlerIndex).canHandle(this.editingContext, input))
                        .as("Historical handler %s with %s", handlerIndex, input.getClass().getSimpleName())
                        .isEqualTo(handlerIndex == inputIndex && historicalExpected);
                assertThat(tableHandlers.get(handlerIndex).canHandle(this.editingContext, input))
                        .as("Table handler %s with %s", handlerIndex, input.getClass().getSimpleName())
                        .isEqualTo(handlerIndex == inputIndex && tableExpected);
            }
        }
        IEditingContext nonEMFContext = new IEditingContext.NoOp();
        for (int index = 0; index < 2; index++) {
            assertThat(historicalHandlers.get(index).canHandle(nonEMFContext, inputs.get(index))).isFalse();
            assertThat(tableHandlers.get(index).canHandle(nonEMFContext, inputs.get(index))).isFalse();
        }
    }

    /**
     * Resolves the selected target without requiring a persisted model.
     *
     * @author Jerome Gout
     */
    private static final class TargetObjectSearchService extends IObjectSearchService.NoOp {

        private final Object target;

        private TargetObjectSearchService(Object target) {
            this.target = target;
        }

        @Override
        public Optional<Object> getObject(IEditingContext editingContext, String objectId) {
            assertThat(objectId).isEqualTo(TARGET_ID);
            return Optional.ofNullable(this.target);
        }
    }

    /**
     * Uses model identifiers in mutation success payloads.
     *
     * @author Jerome Gout
     */
    private static final class ElementIdentityService extends IIdentityService.NoOp {

        @Override
        public String getId(Object object) {
            return ((Element) object).getElementId();
        }
    }

    /**
     * Creates integer values on the feature selected by the updater.
     *
     * @author Jerome Gout
     */
    private static final class IntegerExpressionEditor implements ISysMLExpressionEditor {

        @Override
        public ExpressionCreationResult createExpression(IEMFEditingContext editingContext, Element parentElement, String text, ExpressionPropertiesInput properties) {
            LiteralInteger expression = SysmlFactory.eINSTANCE.createLiteralInteger();
            expression.setValue(Integer.parseInt(text));
            FeatureValue value = SysmlFactory.eINSTANCE.createFeatureValue();
            parentElement.getOwnedRelationship().add(value);
            value.getOwnedRelatedElement().add(expression);
            return new ExpressionCreationResult(expression, List.of());
        }

        @Override
        public ExpressionCreationResult editExpression(IEMFEditingContext editingContext, Element parentElement, Expression expression, String text, ExpressionPropertiesInput properties) {
            return fail("This fixture only creates expressions");
        }
    }
}
