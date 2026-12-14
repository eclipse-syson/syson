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

package org.eclipse.syson.application.controllers.diagrams.actionflow.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.sirius.components.diagrams.tests.DiagramEventPayloadConsumer.assertRefreshedDiagramThat;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.eclipse.sirius.components.collaborative.api.ChangeDescription;
import org.eclipse.sirius.components.collaborative.api.ChangeKind;
import org.eclipse.sirius.components.collaborative.diagrams.dto.DiagramEventInput;
import org.eclipse.sirius.components.collaborative.diagrams.dto.DiagramRefreshedEventPayload;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.core.api.IPayload;
import org.eclipse.sirius.components.diagrams.Diagram;
import org.eclipse.sirius.components.diagrams.Node;
import org.eclipse.sirius.components.diagrams.ViewModifier;
import org.eclipse.sirius.components.diagrams.tests.navigation.DiagramNavigator;
import org.eclipse.sirius.components.graphql.tests.ExecuteEditingContextFunctionInput;
import org.eclipse.sirius.components.graphql.tests.ExecuteEditingContextFunctionSuccessPayload;
import org.eclipse.sirius.components.graphql.tests.api.IExecuteEditingContextFunctionRunner;
import org.eclipse.sirius.components.view.emf.diagram.IDiagramIdProvider;
import org.eclipse.sirius.web.tests.services.api.IGivenInitialServerState;
import org.eclipse.syson.AbstractIntegrationTests;
import org.eclipse.syson.application.controllers.diagrams.checkers.CheckDiagramElementCount;
import org.eclipse.syson.application.controllers.diagrams.checkers.CheckNodeOnDiagram;
import org.eclipse.syson.application.controllers.diagrams.testers.ToolTester;
import org.eclipse.syson.application.data.ActionFlowViewInsideActionUsageEmptyTestProjectData;
import org.eclipse.syson.services.SemanticRunnableFactory;
import org.eclipse.syson.services.diagrams.DiagramComparator;
import org.eclipse.syson.services.diagrams.DiagramDescriptionIdProvider;
import org.eclipse.syson.services.diagrams.api.IGivenDiagramDescription;
import org.eclipse.syson.services.diagrams.api.IGivenDiagramSubscription;
import org.eclipse.syson.standard.diagrams.view.SDVDescriptionNameGenerator;
import org.eclipse.syson.sysml.ActionUsage;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.SysmlPackage;
import org.eclipse.syson.sysml.ViewUsage;
import org.eclipse.syson.tests.api.GivenSysONServer;
import org.eclipse.syson.util.NodeFinder;
import org.eclipse.syson.util.SysONRepresentationDescriptionIdentifiers;
import org.eclipse.syson.util.ViewConstants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

/**
 * Tests the creation of control nodes (Decision, Fork, Join and Merge) as well as Start and Done actions in a Action Flow view diagram background when it is contained by an ActionUsage.
 *
 * @author Jerome Gout
 */
@Transactional
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class AFVAddTopControlNodeActionTests extends AbstractIntegrationTests {

    @Autowired
    private IGivenInitialServerState givenInitialServerState;

    @Autowired
    private IGivenDiagramDescription givenDiagramDescription;

    @Autowired
    private IGivenDiagramSubscription givenDiagramSubscription;

    @Autowired
    private IDiagramIdProvider diagramIdProvider;

    @Autowired
    private ToolTester toolTester;

    @Autowired
    private DiagramComparator diagramComparator;

    @Autowired
    private SemanticRunnableFactory semanticRunnableFactory;

    @Autowired
    private IObjectSearchService objectSearchService;

    /**
     * @technical-debt The use of this attribute should be replaced in favor of the {@link SemanticRunnableFactory} when
     *                 it will be possible to provide a change description with ChangeKind.SEMANTIC_CHANGE.
     */
    @Autowired
    private IExecuteEditingContextFunctionRunner executeEditingContextFunctionRunner;

    private final SDVDescriptionNameGenerator descriptionNameGenerator = new SDVDescriptionNameGenerator();

    private static Stream<Arguments> topControlNodeParameters() {
        return Stream.of(
                Arguments.of("New Start Action", "StartAction"),
                Arguments.of("New Done Action", "DoneAction"),
                Arguments.of("New Decision", SysmlPackage.eINSTANCE.getDecisionNode().getName()),
                Arguments.of("New Fork", SysmlPackage.eINSTANCE.getForkNode().getName()),
                Arguments.of("New Join", SysmlPackage.eINSTANCE.getJoinNode().getName()),
                Arguments.of("New Merge", SysmlPackage.eINSTANCE.getMergeNode().getName())
        );
    }

    private Flux<DiagramRefreshedEventPayload> givenSubscriptionToDiagram() {
        var diagramEventInput = new DiagramEventInput(UUID.randomUUID(),
                ActionFlowViewInsideActionUsageEmptyTestProjectData.EDITING_CONTEXT_ID,
                ActionFlowViewInsideActionUsageEmptyTestProjectData.GraphicalIds.AFV_IN_ACTION_DIAGRAM_ID);
        return this.givenDiagramSubscription.subscribe(diagramEventInput);
    }

    @BeforeEach
    public void beforeEach() {
        this.givenInitialServerState.initialize();
    }

    /**
     * Checks that each action created from a nested Action Flow View node appears in its owner's action flow.
     */
    @DisplayName("GIVEN an Action Flow View with nested actions, WHEN New Action is invoked on a nested action, THEN the new action is visible only in its owner's action flow compartment")
    @GivenSysONServer({ ActionFlowViewInsideActionUsageEmptyTestProjectData.SCRIPT_PATH })
    @Test
    public void createActionInNestedActionFlow() {
        var editingContextId = ActionFlowViewInsideActionUsageEmptyTestProjectData.EDITING_CONTEXT_ID;
        var diagramDescription = this.givenDiagramDescription.getDiagramDescription(editingContextId, SysONRepresentationDescriptionIdentifiers.GENERAL_VIEW_DIAGRAM_DESCRIPTION_ID);
        var descriptionIdProvider = new DiagramDescriptionIdProvider(diagramDescription, this.diagramIdProvider);
        var backgroundToolId = descriptionIdProvider.getDiagramCreationToolId("New Action");
        var nodeToolId = descriptionIdProvider.getNodeToolId(this.descriptionNameGenerator.getNodeName(SysmlPackage.eINSTANCE.getActionUsage()), "New Action");
        var initialDiagram = new AtomicReference<Diagram>();
        var owner = new AtomicReference<Node>();

        StepVerifier.create(this.givenSubscriptionToDiagram())
                .consumeNextWith(assertRefreshedDiagramThat(initialDiagram::set))
                .then(() -> this.toolTester.invokeTool(editingContextId, initialDiagram, backgroundToolId))
                .consumeNextWith(assertRefreshedDiagramThat(diagram -> assertThat(diagram.getNodes()).singleElement().satisfies(owner::set)))
                .then(() -> this.toolTester.invokeTool(editingContextId, initialDiagram.get().getId(), owner.get().getId(), nodeToolId, List.of()))
                .consumeNextWith(assertRefreshedDiagramThat(diagram -> owner.set(this.checkActionInOwnerCompartment(diagram, owner.get()))))
                .then(() -> this.toolTester.invokeTool(editingContextId, initialDiagram.get().getId(), owner.get().getId(), nodeToolId, List.of()))
                .consumeNextWith(assertRefreshedDiagramThat(diagram -> this.checkActionInOwnerCompartment(diagram, owner.get())))
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    /**
     * Checks the visibility of the action created inside the given owner and returns the nested node.
     */
    private Node checkActionInOwnerCompartment(Diagram diagram, Node owner) {
        var compartment = new DiagramNavigator(diagram).nodeWithId(owner.getId()).childNodeWithLabel("action flow").getNode();
        assertThat(compartment.getChildNodes()).hasSize(1);
        var action = compartment.getChildNodes().get(0);
        assertThat(action.getState()).isEqualTo(ViewModifier.Normal);
        var visibleCopies = new NodeFinder(diagram).getAllNodesMatching(node -> node.getTargetObjectId().equals(action.getTargetObjectId())
                && node.getDescriptionId().equals(action.getDescriptionId()) && node.getState() != ViewModifier.Hidden);
        assertThat(visibleCopies).containsExactly(action);
        return action;
    }

    @DisplayName("GIVEN an ActionFlow View diagram, WHEN control node creation tool is requested on digram background, THEN a new control node is created")
    @GivenSysONServer({ ActionFlowViewInsideActionUsageEmptyTestProjectData.SCRIPT_PATH })
    @ParameterizedTest
    @MethodSource("topControlNodeParameters")
    public void givenAnAFVDiagramWhenControlNodeCreationToolIsRequestedOnDiagramBackgroundThenANewControlNodeIsCreated(String toolLabel, String nodeName) {
        var flux = this.givenSubscriptionToDiagram();

        var diagramDescription = this.givenDiagramDescription.getDiagramDescription(ActionFlowViewInsideActionUsageEmptyTestProjectData.EDITING_CONTEXT_ID,
                SysONRepresentationDescriptionIdentifiers.GENERAL_VIEW_DIAGRAM_DESCRIPTION_ID);
        var diagramDescriptionIdProvider = new DiagramDescriptionIdProvider(diagramDescription, this.diagramIdProvider);

        String creationToolId = diagramDescriptionIdProvider.getDiagramCreationToolId(toolLabel);
        assertThat(creationToolId).as("The tool '" + toolLabel + "' should exist on diagram background").isNotNull();

        var diagram = new AtomicReference<Diagram>();

        Consumer<Object> initialDiagramContentConsumer = assertRefreshedDiagramThat(diagram::set);

        Runnable createNodeRunnable = () -> {
            this.toolTester.invokeTool(ActionFlowViewInsideActionUsageEmptyTestProjectData.EDITING_CONTEXT_ID, diagram, null, creationToolId);
        };

        Consumer<Object> diagramCheck = assertRefreshedDiagramThat(newDiagram -> {
            var initialDiagram = diagram.get();
            new CheckDiagramElementCount(this.diagramComparator)
                    .hasNewEdgeCount(0)
                    .hasNewNodeCount(1)
                    .check(initialDiagram, newDiagram);

            new CheckNodeOnDiagram(diagramDescriptionIdProvider, this.diagramComparator)
                    .hasNodeDescriptionName(this.descriptionNameGenerator.getNodeName(nodeName))
                    .check(initialDiagram, newDiagram);
        });

        StepVerifier.create(flux)
                .consumeNextWith(initialDiagramContentConsumer)
                .then(createNodeRunnable)
                .consumeNextWith(diagramCheck)
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    @DisplayName("GIVEN an empty Action Flow View on an ActionUsage containing a PartUsage, WHEN Add existing elements is invoked on the diagram background, THEN the PartUsage is not exposed")
    @GivenSysONServer({ ActionFlowViewInsideActionUsageEmptyTestProjectData.SCRIPT_PATH })
    @Test
    public void addExistingElementsShouldNotExposeUnsupportedElements() {
        var flux = this.givenSubscriptionToDiagram();

        var diagramDescription = this.givenDiagramDescription.getDiagramDescription(ActionFlowViewInsideActionUsageEmptyTestProjectData.EDITING_CONTEXT_ID,
                SysONRepresentationDescriptionIdentifiers.GENERAL_VIEW_DIAGRAM_DESCRIPTION_ID);
        var diagramDescriptionIdProvider = new DiagramDescriptionIdProvider(diagramDescription, this.diagramIdProvider);
        var creationToolId = diagramDescriptionIdProvider.getDiagramCreationToolId("Add existing elements");

        var diagram = new AtomicReference<Diagram>();
        var initialBackground = new AtomicReference<String>();
        Consumer<Object> initialDiagramConsumer = assertRefreshedDiagramThat(initialDiagram -> {
            diagram.set(initialDiagram);
            assertThat(initialDiagram.getNodes()).isEmpty();
            initialBackground.set(initialDiagram.getStyle().getBackground());
            assertThat(initialBackground.get()).isNotEqualTo(ViewConstants.DEFAULT_BACKGROUND_COLOR);
        });

        Runnable createPartInActionRunnable = this.createPartUsageInAction();

        Consumer<Object> diagramRefreshAfterSemanticCreation = assertRefreshedDiagramThat(newDiagram -> {
            assertThat(newDiagram.getNodes()).isEmpty();
            assertThat(newDiagram.getStyle().getBackground()).isNotEqualTo(ViewConstants.DEFAULT_BACKGROUND_COLOR);
            diagram.set(newDiagram);
        });

        Runnable addExistingElements = () -> this.toolTester.invokeTool(ActionFlowViewInsideActionUsageEmptyTestProjectData.EDITING_CONTEXT_ID, diagram, null, creationToolId);
        Consumer<Object> updatedDiagramConsumer = assertRefreshedDiagramThat(updatedDiagram -> {
            assertThat(updatedDiagram.getNodes()).isEmpty();
            assertThat(updatedDiagram.getStyle().getBackground()).isEqualTo(initialBackground.get());
        });
        Runnable exposedElementsChecker = this.semanticRunnableFactory.createQueryRunnable(ActionFlowViewInsideActionUsageEmptyTestProjectData.EDITING_CONTEXT_ID,
                (editingContext, input) -> {
                    var viewUsage = this.objectSearchService.getObject(editingContext, ActionFlowViewInsideActionUsageEmptyTestProjectData.SemanticIds.AFV_IN_ACTION_VIE_ID)
                            .filter(ViewUsage.class::isInstance)
                            .map(ViewUsage.class::cast)
                            .orElseThrow();
                    assertThat(viewUsage.getExposedElement()).isEmpty();
                    return new ExecuteEditingContextFunctionSuccessPayload(input.id(), true);
                });

        StepVerifier.create(flux)
                .consumeNextWith(initialDiagramConsumer)
                .then(createPartInActionRunnable)
                .consumeNextWith(diagramRefreshAfterSemanticCreation)
                .then(addExistingElements)
                .consumeNextWith(updatedDiagramConsumer)
                .then(exposedElementsChecker)
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    private Runnable createPartUsageInAction() {
        return () -> {
            var inputId = UUID.randomUUID();
            var executeEditingContextFunctionInput = new ExecuteEditingContextFunctionInput(inputId, ActionFlowViewInsideActionUsageEmptyTestProjectData.EDITING_CONTEXT_ID, (editingContext, input) -> {
                ActionUsage actionUsage = this.objectSearchService.getObject(editingContext, ActionFlowViewInsideActionUsageEmptyTestProjectData.SemanticIds.ACTION_ACT_ID)
                        .filter(ActionUsage.class::isInstance)
                        .map(ActionUsage.class::cast)
                        .orElseThrow();
                var membership = SysmlFactory.eINSTANCE.createFeatureMembership();
                var partUsage = SysmlFactory.eINSTANCE.createPartUsage();
                partUsage.setDeclaredName("part");
                actionUsage.getOwnedRelationship().add(membership);
                membership.getOwnedRelatedElement().add(partUsage);
                assertThat(actionUsage.getNestedUsage()).contains(partUsage);
                return new ExecuteEditingContextFunctionSuccessPayload(input.id(), true);
            },
                    new ChangeDescription(ChangeKind.SEMANTIC_CHANGE, ActionFlowViewInsideActionUsageEmptyTestProjectData.EDITING_CONTEXT_ID, () -> inputId));
            Mono<IPayload> result = this.executeEditingContextFunctionRunner.execute(executeEditingContextFunctionInput);
            var payload = result.block();
            assertThat(payload).isInstanceOf(ExecuteEditingContextFunctionSuccessPayload.class);
        };
    }
}
