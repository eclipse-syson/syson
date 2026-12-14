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
package org.eclipse.syson.application.controllers.diagrams.general.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.sirius.components.diagrams.tests.DiagramEventPayloadConsumer.assertRefreshedDiagramThat;

import com.jayway.jsonpath.JsonPath;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.sirius.components.collaborative.diagrams.dto.DiagramEventInput;
import org.eclipse.sirius.components.collaborative.diagrams.dto.DiagramRefreshedEventPayload;
import org.eclipse.sirius.components.collaborative.diagrams.dto.InvokeSingleClickOnDiagramElementToolInput;
import org.eclipse.sirius.components.core.api.IIdentityService;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.datatree.DataTree;
import org.eclipse.sirius.components.diagrams.Edge;
import org.eclipse.sirius.components.diagrams.Node;
import org.eclipse.sirius.components.diagrams.tests.graphql.InvokeSingleClickOnDiagramElementToolMutationRunner;
import org.eclipse.sirius.components.diagrams.tests.graphql.PaletteQueryRunner;
import org.eclipse.sirius.components.diagrams.tests.navigation.DiagramNavigator;
import org.eclipse.sirius.components.graphql.tests.ExecuteEditingContextFunctionSuccessPayload;
import org.eclipse.sirius.components.graphql.tests.api.GraphQLResult;
import org.eclipse.sirius.components.graphql.tests.api.IGraphQLRequestor;
import org.eclipse.sirius.web.tests.services.api.IGivenInitialServerState;
import org.eclipse.syson.AbstractIntegrationTests;
import org.eclipse.syson.application.data.GeneralViewEdgeOnEdgeTestProjectData;
import org.eclipse.syson.application.data.GeneralViewItemAndAttributeProjectData;
import org.eclipse.syson.services.SemanticRunnableFactory;
import org.eclipse.syson.services.diagrams.api.IGivenDiagramSubscription;
import org.eclipse.syson.standard.diagrams.view.tools.DeleteWithImpactAnalysisDiagramTool;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureDirectionKind;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.ItemUsage;
import org.eclipse.syson.sysml.LiteralInteger;
import org.eclipse.syson.sysml.Membership;
import org.eclipse.syson.sysml.Package;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.tests.api.GivenSysONServer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.annotation.Transactional;

import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

import tools.jackson.databind.ObjectMapper;

/**
 * GraphQL coverage of semantic deletion with impact analysis from a diagram.
 *
 * @author Jerome Gout
 */
@Transactional
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class GVDeleteWithImpactAnalysisTests extends AbstractIntegrationTests {

    private static final String EDITING_CONTEXT_ID = GeneralViewEdgeOnEdgeTestProjectData.EDITING_CONTEXT_ID;

    private static final String DIAGRAM_ID = GeneralViewEdgeOnEdgeTestProjectData.GraphicalIds.DIAGRAM_ID;

    private static final String DEPENDENCY_EDGE_ID = GeneralViewEdgeOnEdgeTestProjectData.GraphicalIds.DEPENDENCY_1_ID;

    private static final String PACKAGE_OBJECT_ID = "24db5833-6324-429d-9077-5fb9a865c0dd";

    private static final String SOURCE_NAME = "part1";

    private static final String TARGET_NAME = "part2";

    private static final String DEPENDENCY_NAME = "dependency1";

    private static final String REDEFINING_PART_NAME = "redefiningPart";

    private static final String TOOL_ID = DeleteWithImpactAnalysisDiagramTool.TOOL_ID;

    private static final String IMPACT_REPORT_QUERY = """
            query previewDiagramDeletion($editingContextId: ID!, $representationId: ID!, $toolId: ID!, $diagramElementId: ID!) {
              viewer {
                editingContext(editingContextId: $editingContextId) {
                  representation(representationId: $representationId) {
                    description {
                      ... on DiagramDescription {
                        diagramImpactAnalysisReport(toolId: $toolId, diagramElementId: $diagramElementId, variables: []) {
                          nbElementModified
                          nbElementDeleted
                          additionalReports
                          impactTree {
                            id
                            nodes {
                              id
                              parentId
                              label {
                                styledStringFragments {
                                  text
                                }
                              }
                              iconURLs
                              endIconsURLs
                            }
                          }
                        }
                      }
                    }
                  }
                }
              }
            }
            """;

    private static final String REPORT_PATH = "$.data.viewer.editingContext.representation.description.diagramImpactAnalysisReport";

    @Autowired
    private IGivenInitialServerState givenInitialServerState;

    @Autowired
    private IGivenDiagramSubscription givenDiagramSubscription;

    @Autowired
    private PaletteQueryRunner paletteQueryRunner;

    @Autowired
    private IGraphQLRequestor graphQLRequestor;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private InvokeSingleClickOnDiagramElementToolMutationRunner mutationRunner;

    @Autowired
    private SemanticRunnableFactory semanticRunnableFactory;

    @Autowired
    private IObjectSearchService objectSearchService;

    @Autowired
    private IIdentityService identityService;

    @DisplayName("GIVEN a part with a dependent redefinition, WHEN deleting its diagram node, THEN preview preserves the model and confirmation removes the part and its dependents")
    @GivenSysONServer({ GeneralViewEdgeOnEdgeTestProjectData.SCRIPT_PATH })
    @Test
    public void previewAndConfirmSourceNodeDeletion() {
        // GIVEN the relevant SysML declarations in the fixture:
        // package Package1 {
        //     part part1;
        //     part part2;
        //     dependency dependency1 from part1 to part2;
        //     part redefiningPart redefines part1;
        // }
        // The fixture deliberately includes a package-level redefinition.
        // The dependency's membership stays unnamed so its label must identify dependency1, even during a cascade.
        this.givenInitialServerState.initialize();
        DiagramEventInput diagramInput = new DiagramEventInput(UUID.randomUUID(), EDITING_CONTEXT_ID, DIAGRAM_ID);
        Flux<DiagramRefreshedEventPayload> diagramEvents = this.givenDiagramSubscription.subscribe(diagramInput);
        // The helper commits the diagram migration and starts a fresh transaction. Close it before exercising the tool.
        TestTransaction.end();
        String redefiningPartId = this.prepareDeletionFixture();
        AtomicReference<String> part1NodeId = new AtomicReference<>();
        AtomicReference<String> dependency1Id = new AtomicReference<>();
        AtomicReference<String> part1Id = new AtomicReference<>();
        AtomicReference<String> part2Id = new AtomicReference<>();

        StepVerifier.create(diagramEvents)
                .consumeNextWith(assertRefreshedDiagramThat(diagram -> {
                    DiagramNavigator navigator = new DiagramNavigator(diagram);
                    Edge dependency1Edge = navigator.edgeWithId(DEPENDENCY_EDGE_ID).getEdge();
                    Node part1Node = navigator.nodeWithId(dependency1Edge.getSourceId()).getNode();
                    Node part2Node = navigator.nodeWithId(dependency1Edge.getTargetId()).getNode();
                    part1NodeId.set(part1Node.getId());
                    dependency1Id.set(dependency1Edge.getTargetObjectId());
                    part1Id.set(part1Node.getTargetObjectId());
                    part2Id.set(part2Node.getTargetObjectId());
                }))
                .then(() -> {
                    // GIVEN the deletion tool is available for the selected diagram element
                    this.assertToolAvailability(part1NodeId.get(), true);
                    this.assertToolAvailability(DIAGRAM_ID, false);
                    // WHEN the tool previews the selected deletion, THEN the report lists exactly the expected removals
                    this.assertImpactReport(part1NodeId.get(), List.of("ownedRelationship: part1 (part1)", "ownedRelationship: OwningMembership (dependency1)",
                            "ownedRelationship: redefiningPart (redefiningPart)"));
                    // THEN dismissing the report keeps the parts, the redefinition, and the dependency in the model.
                    this.assertSemanticState(dependency1Id.get(), part1Id.get(), part2Id.get(), redefiningPartId, true, true);
                    this.assertToolAvailability(part1NodeId.get(), true);
                })
                // WHEN the same tool is confirmed, THEN the diagram and model reflect the deletion
                .then(() -> this.confirmDeletion(EDITING_CONTEXT_ID, DIAGRAM_ID, part1NodeId.get()))
                .consumeNextWith(assertRefreshedDiagramThat(diagram -> assertThat(diagram.getEdges()).noneMatch(edge -> dependency1Id.get().equals(edge.getTargetObjectId()))))
                .then(() -> this.assertSemanticState(dependency1Id.get(), part1Id.get(), part2Id.get(), redefiningPartId, false, false))
                .thenCancel()
                .verify(Duration.ofSeconds(30));
    }

    @DisplayName("GIVEN a dependency and a redefining part, WHEN deleting the dependency edge, THEN preview preserves the model and confirmation removes only the dependency")
    @GivenSysONServer({ GeneralViewEdgeOnEdgeTestProjectData.SCRIPT_PATH })
    @Test
    public void previewAndConfirmDependencyEdgeDeletion() {
        // GIVEN the relevant SysML declarations in the fixture:
        // package Package1 {
        //     part part1;
        //     part part2;
        //     dependency dependency1 from part1 to part2;
        //     part redefiningPart redefines part1;
        // }
        // The fixture deliberately includes a package-level redefinition.
        // The dependency's membership stays unnamed, matching the cascade deletion scenario.
        this.givenInitialServerState.initialize();
        DiagramEventInput diagramInput = new DiagramEventInput(UUID.randomUUID(), EDITING_CONTEXT_ID, DIAGRAM_ID);
        Flux<DiagramRefreshedEventPayload> diagramEvents = this.givenDiagramSubscription.subscribe(diagramInput);
        // The helper commits the diagram migration and starts a fresh transaction. Close it before exercising the tool.
        TestTransaction.end();
        String redefiningPartId = this.prepareDeletionFixture();
        AtomicReference<String> dependency1EdgeId = new AtomicReference<>();
        AtomicReference<String> dependency1Id = new AtomicReference<>();
        AtomicReference<String> part1Id = new AtomicReference<>();
        AtomicReference<String> part2Id = new AtomicReference<>();

        StepVerifier.create(diagramEvents)
                .consumeNextWith(assertRefreshedDiagramThat(diagram -> {
                    DiagramNavigator navigator = new DiagramNavigator(diagram);
                    Edge dependency1Edge = navigator.edgeWithId(DEPENDENCY_EDGE_ID).getEdge();
                    Node part1Node = navigator.nodeWithId(dependency1Edge.getSourceId()).getNode();
                    Node part2Node = navigator.nodeWithId(dependency1Edge.getTargetId()).getNode();
                    dependency1EdgeId.set(dependency1Edge.getId());
                    dependency1Id.set(dependency1Edge.getTargetObjectId());
                    part1Id.set(part1Node.getTargetObjectId());
                    part2Id.set(part2Node.getTargetObjectId());
                }))
                .then(() -> {
                    // GIVEN the deletion tool is available for the selected diagram element
                    this.assertToolAvailability(dependency1EdgeId.get(), true);
                    this.assertToolAvailability(DIAGRAM_ID, false);
                    // WHEN the tool previews the selected deletion, THEN the report lists exactly the expected removals
                    this.assertImpactReport(dependency1EdgeId.get(), List.of("ownedRelationship: OwningMembership (dependency1)"));
                    // THEN dismissing the report keeps the parts, the redefinition, and the dependency in the model.
                    this.assertSemanticState(dependency1Id.get(), part1Id.get(), part2Id.get(), redefiningPartId, true, true);
                    this.assertToolAvailability(dependency1EdgeId.get(), true);
                })
                // WHEN the same tool is confirmed, THEN the diagram and model reflect the deletion
                .then(() -> this.confirmDeletion(EDITING_CONTEXT_ID, DIAGRAM_ID, dependency1EdgeId.get()))
                .consumeNextWith(assertRefreshedDiagramThat(diagram -> assertThat(diagram.getEdges()).noneMatch(edge -> dependency1Id.get().equals(edge.getTargetObjectId()))))
                .then(() -> this.assertSemanticState(dependency1Id.get(), part1Id.get(), part2Id.get(), redefiningPartId, false, true))
                .thenCancel()
                .verify(Duration.ofSeconds(30));
    }

    @Test
    @GivenSysONServer({ GeneralViewItemAndAttributeProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN a local input shown on a diagram, WHEN its deletion is previewed and then confirmed, THEN the local value is cleared only on confirmation")
    public void previewAndConfirmParameterClearingOnDiagram() {
        // GIVEN the relevant part of the SysML fixture after adding p2, p3, explicit mappings and local data:
        // action a0 {
        //     in item p2;
        //     in item p3;
        // }
        // action a1 :> a0 {
        //     in item a1_1;
        //     in item <m> a1_2 redefines a0::p2 = 42;
        //     in item a1_3 redefines a0::p3;
        // }
        // Java variables a1Input2 and a1Input3 refer to a1_2 and a1_3.
        String contextId = GeneralViewItemAndAttributeProjectData.EDITING_CONTEXT_ID;
        String diagramId = GeneralViewItemAndAttributeProjectData.GraphicalIds.DIAGRAM_ID;
        String a1Input2Id = GeneralViewItemAndAttributeProjectData.SemanticIds.A1_2_ID;
        String a1Input2NodeId = GeneralViewItemAndAttributeProjectData.GraphicalIds.A1_2_BORDERED_NODE_ID;
        this.givenInitialServerState.initialize();
        Flux<DiagramRefreshedEventPayload> events = this.givenDiagramSubscription.subscribe(new DiagramEventInput(UUID.randomUUID(), contextId, diagramId));
        TestTransaction.end();
        AtomicReference<List<String>> originalSlots = new AtomicReference<>();
        AtomicReference<String> a1Input3RedefinitionId = new AtomicReference<>();
        this.semanticRunnableFactory.createMutationRunnable(contextId, (context, input) -> {
            Feature a0 = (Feature) this.objectSearchService.getObject(context, GeneralViewItemAndAttributeProjectData.SemanticIds.A0_ID).orElseThrow();
            Feature a1Input2 = (Feature) this.objectSearchService.getObject(context, a1Input2Id).orElseThrow();
            Feature a1Input3 = (Feature) this.objectSearchService.getObject(context, GeneralViewItemAndAttributeProjectData.SemanticIds.A1_3_ID).orElseThrow();
            this.addInputRedefinition(a0, a1Input2, "p2");
            Redefinition a1Input3Redefinition = this.addInputRedefinition(a0, a1Input3, "p3");
            a1Input2.setDeclaredShortName("m");
            FeatureValue a1Input2Value = SysmlFactory.eINSTANCE.createFeatureValue();
            LiteralInteger literal = SysmlFactory.eINSTANCE.createLiteralInteger();
            literal.setValue(42);
            a1Input2Value.getOwnedRelatedElement().add(literal);
            a1Input2.getOwnedRelationship().add(a1Input2Value);
            originalSlots.set(a1Input2.getOwningType().getOwnedFeature().stream().map(this.identityService::getId).toList());
            a1Input3RedefinitionId.set(this.identityService.getId(a1Input3Redefinition));
            return new ExecuteEditingContextFunctionSuccessPayload(input.id(), a1Input2);
        }).run();

        StepVerifier.create(events)
                .consumeNextWith(assertRefreshedDiagramThat(diagram -> assertThat(new DiagramNavigator(diagram).nodeWithId(a1Input2NodeId).getNode().getTargetObjectId()).isEqualTo(a1Input2Id)))
                // WHEN the user previews and dismisses the impact analysis, THEN the original local configuration survives.
                .then(() -> {
                    GraphQLResult preview = this.graphQLRequestor.execute(IMPACT_REPORT_QUERY, Map.of(
                            "editingContextId", contextId, "representationId", diagramId, "toolId", TOOL_ID, "diagramElementId", a1Input2NodeId));
                    int modified = JsonPath.read(preview.data(), REPORT_PATH + ".nbElementModified");
                    assertThat(modified).isPositive();
                    DataTree impactTree = this.objectMapper.convertValue(JsonPath.parse(preview.data()).read(REPORT_PATH + ".impactTree"), DataTree.class);
                    assertThat(impactTree.nodes()).as("Removal of the selected parameter's value").anySatisfy(node -> {
                        assertThat(node.parentId()).isEqualTo(a1Input2Id);
                        assertThat(node.label().toString()).isEqualTo("ownedRelationship: FeatureValue (42)");
                        assertThat(node.iconURLs()).anyMatch(icon -> icon.endsWith("/FeatureValue.svg"));
                        assertThat(node.endIconsURLs().stream().flatMap(List::stream)).anyMatch(icon -> icon.endsWith("/FeatureDeletion.svg"));
                    });
                    this.assertParameterState(contextId, a1Input2Id, originalSlots.get(), a1Input3RedefinitionId.get(), false);
                })
                // WHEN the same diagram tool is confirmed, THEN only the selected slot's local data is cleared.
                .then(() -> this.confirmDeletion(contextId, diagramId, a1Input2NodeId))
                .then(() -> this.assertParameterState(contextId, a1Input2Id, originalSlots.get(), a1Input3RedefinitionId.get(), true))
                .thenCancel()
                .verify(Duration.ofSeconds(30));
    }

    /**
     * Adds an input to the existing general action and the indicated explicit mapping to a local input.
     * <pre>
     * in item $name;
     * in item $local redefines $parent::$name;
     * </pre>
     * The first declaration is new. The second gains only its redefinition clause.
     *
     * @param parent
     *            the action receiving the new original input
     * @param local
     *            the existing local input
     * @param name
     *            the declared name of the new original input
     * @return the stored explicit relationship
     */
    private Redefinition addInputRedefinition(Feature parent, Feature local, String name) {
        ItemUsage original = SysmlFactory.eINSTANCE.createItemUsage();
        original.setDeclaredName(name);
        original.setDirection(FeatureDirectionKind.IN);
        Membership membership = SysmlFactory.eINSTANCE.createFeatureMembership();
        parent.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(original);
        Redefinition relationship = SysmlFactory.eINSTANCE.createRedefinition();
        local.getOwnedRelationship().add(relationship);
        relationship.setRedefiningFeature(local);
        relationship.setRedefinedFeature(original);
        return relationship;
    }

    /**
     * Checks that the action's owned feature IDs remain in their original order and that a1_3 still redefines p3.
     * Checks a1_2's local names and value presence before or after clearing in the requested editing context.
     *
     * @param contextId
     *            the editing context containing the action
     * @param a1Input2Id
     *            the semantic ID of the local input a1_2 retained in its slot
     * @param expectedSlots
     *            the semantic IDs of the action's owned features in their expected order
     * @param a1Input3RedefinitionId
     *            the semantic ID of the existing redefinition from a1_3 to p3
     * @param cleared
     *            whether a1_2 must have no local name, short name or value; otherwise its names and value must remain
     */
    private void assertParameterState(String contextId, String a1Input2Id, List<String> expectedSlots, String a1Input3RedefinitionId, boolean cleared) {
        this.semanticRunnableFactory.createQueryRunnable(contextId, (context, input) -> {
            Feature a1Input2 = (Feature) this.objectSearchService.getObject(context, a1Input2Id).orElseThrow();
            assertThat(a1Input2.getOwningType().getOwnedFeature()).extracting(this.identityService::getId).containsExactlyElementsOf(expectedSlots);
            Redefinition a1Input3Redefinition = (Redefinition) this.objectSearchService.getObject(context, a1Input3RedefinitionId).orElseThrow();
            assertThat(a1Input3Redefinition.getRedefinedFeature().getDeclaredName()).isEqualTo("p3");
            if (cleared) {
                assertThat(a1Input2.getDeclaredName()).isNull();
                assertThat(a1Input2.getDeclaredShortName()).isNull();
                assertThat(a1Input2.getOwnedRelationship()).noneMatch(FeatureValue.class::isInstance);
            } else {
                assertThat(a1Input2.getDeclaredName()).isEqualTo("a1_2");
                assertThat(a1Input2.getDeclaredShortName()).isEqualTo("m");
                assertThat(a1Input2.getOwnedRelationship()).anyMatch(FeatureValue.class::isInstance);
            }
            return new ExecuteEditingContextFunctionSuccessPayload(input.id(), a1Input2);
        }).run();
    }

    /**
     * Adds this declaration inside the existing package:
     * <pre>
     * part redefiningPart redefines part1;
     * </pre>
     * The existing part1 belongs to the same package.
     * Names the part memberships and leaves the dependency's membership unnamed to exercise member identification.
     *
     * @return the new part's object ID
     */
    private String prepareDeletionFixture() {
        AtomicReference<String> redefiningPartId = new AtomicReference<>();
        this.semanticRunnableFactory.createMutationRunnable(EDITING_CONTEXT_ID, (editingContext, input) -> {
            Package owner = (Package) this.objectSearchService.getObject(editingContext, PACKAGE_OBJECT_ID).orElseThrow();
            // Part memberships have explicit names; the dependency must be identified through its member.
            for (Element member : owner.getOwnedMember()) {
                String name = member.getDeclaredName();
                if (SOURCE_NAME.equals(name) || TARGET_NAME.equals(name)) {
                    member.getOwningMembership().setDeclaredName(name);
                } else if (DEPENDENCY_NAME.equals(name)) {
                    member.getOwningMembership().setDeclaredName(null);
                    member.getOwningMembership().setDeclaredShortName(null);
                }
            }
            Feature part1 = owner.getOwnedMember().stream().filter(member -> SOURCE_NAME.equals(member.getDeclaredName()))
                    .filter(Feature.class::isInstance).map(Feature.class::cast).findFirst().orElseThrow();
            PartUsage redefiningPart = SysmlFactory.eINSTANCE.createPartUsage();
            redefiningPart.setDeclaredName(REDEFINING_PART_NAME);
            Membership membership = SysmlFactory.eINSTANCE.createOwningMembership();
            membership.setDeclaredName(REDEFINING_PART_NAME);
            owner.getOwnedRelationship().add(membership);
            membership.getOwnedRelatedElement().add(redefiningPart);
            Redefinition redefiningPartRedefinition = SysmlFactory.eINSTANCE.createRedefinition();
            redefiningPart.getOwnedRelationship().add(redefiningPartRedefinition);
            redefiningPartRedefinition.setRedefiningFeature(redefiningPart);
            redefiningPartRedefinition.setRedefinedFeature(part1);
            redefiningPartId.set(this.identityService.getId(redefiningPart));
            return new ExecuteEditingContextFunctionSuccessPayload(input.id(), owner);
        }).run();
        return redefiningPartId.get();
    }

    /**
     * Checks the impact-analysis deletion tool's presence in the quick-access toolbar and Edit section.
     * The quick-access tool must expose Alt+Delete when available, while the Edit entry has no key binding.
     *
     * @param diagramElementId
     *            the graphical ID of the selected node, edge or diagram background
     * @param expected
     *            whether the tool must be available for that selection
     */
    private void assertToolAvailability(String diagramElementId, boolean expected) {
        GraphQLResult palette = this.paletteQueryRunner.run(Map.of(
                "editingContextId", EDITING_CONTEXT_ID, "representationId", DIAGRAM_ID, "diagramElementIds", List.of(diagramElementId)));
        String palettePath = "$.data.viewer.editingContext.representation.description.palette";
        List<String> quickAccessToolIds = JsonPath.read(palette.data(), palettePath + ".quickAccessTools[*].id");
        List<String> editToolIds = JsonPath.read(palette.data(), palettePath + ".paletteEntries[?(@.id == 'edit-section')].tools[*].id");
        assertThat(quickAccessToolIds.contains(TOOL_ID)).as("availability in the quick-access toolbar").isEqualTo(expected);
        assertThat(editToolIds.contains(TOOL_ID)).as("availability in the Edit section").isEqualTo(expected);
        String impactToolFilter = "[?(@.id == '" + TOOL_ID + "')]";
        List<String> quickAccessKeys = JsonPath.read(palette.data(), palettePath + ".quickAccessTools" + impactToolFilter + ".keyBindings[?(@.isAlt == true)].key");
        List<String> editKeys = JsonPath.read(palette.data(), palettePath + ".paletteEntries[?(@.id == 'edit-section')].tools" + impactToolFilter + ".keyBindings[*].key");
        if (expected) {
            assertThat(quickAccessKeys).containsExactlyElementsOf(List.of("Delete"));
        } else {
            assertThat(quickAccessKeys).containsExactlyElementsOf(List.of());
        }
        assertThat(editKeys).isEmpty();
    }

    /**
     * Requests a deletion preview and checks its reported membership removals directly under Package1.
     * Also checks that modification and deletion counts are positive and that no additional report is returned.
     *
     * @param diagramElementId
     *            the graphical ID of the node or edge selected for deletion
     * @param expectedRemovalLabels
     *            the labels of the membership removals expected under Package1, compared without ordering
     */
    private void assertImpactReport(String diagramElementId, List<String> expectedRemovalLabels) {
        GraphQLResult result = this.graphQLRequestor.execute(IMPACT_REPORT_QUERY, Map.of(
                "editingContextId", EDITING_CONTEXT_ID, "representationId", DIAGRAM_ID, "toolId", TOOL_ID, "diagramElementId", diagramElementId));
        List<String> additionalReports = JsonPath.read(result.data(), REPORT_PATH + ".additionalReports");
        int modified = JsonPath.read(result.data(), REPORT_PATH + ".nbElementModified");
        int deleted = JsonPath.read(result.data(), REPORT_PATH + ".nbElementDeleted");
        assertThat(additionalReports).isEmpty();
        assertThat(modified).isPositive();
        assertThat(deleted).isPositive();
        DataTree impactTree = this.objectMapper.convertValue(JsonPath.parse(result.data()).read(REPORT_PATH + ".impactTree"), DataTree.class);
        List<String> removalLabels = impactTree.nodes().stream()
                .filter(node -> PACKAGE_OBJECT_ID.equals(node.parentId()))
                .filter(node -> node.iconURLs().stream().anyMatch(icon -> icon.endsWith("/OwningMembership.svg")))
                .filter(node -> node.endIconsURLs().stream().flatMap(List::stream).anyMatch(icon -> icon.endsWith("/FeatureDeletion.svg")))
                .map(node -> node.label().toString())
                .toList();
        assertThat(removalLabels).as("Membership removals reported under Package1").containsExactlyInAnyOrderElementsOf(expectedRemovalLabels);
    }

    /**
     * Executes the deletion tool for one diagram element and checks that the mutation returns a success payload.
     * Semantic effects are checked separately by the calling test.
     *
     * @param editingContextId
     *            the editing context in which the deletion is executed
     * @param diagramId
     *            the representation containing the selected graphical element
     * @param diagramElementId
     *            the graphical ID of the node or edge whose semantic element is to be deleted
     */
    private void confirmDeletion(String editingContextId, String diagramId, String diagramElementId) {
        InvokeSingleClickOnDiagramElementToolInput input = new InvokeSingleClickOnDiagramElementToolInput(
                UUID.randomUUID(), editingContextId, diagramId, List.of(diagramElementId), TOOL_ID, 0, 0, List.of());
        GraphQLResult result = this.mutationRunner.run(input);
        String typename = JsonPath.read(result.data(), "$.data.invokeSingleClickOnDiagramElementTool.__typename");
        assertThat(typename).isEqualTo("InvokeSingleClickOnDiagramElementToolSuccessPayload");
    }

    /**
     * Checks the presence of the dependency, part1 and its redefining part, while requiring part2 to survive.
     * When part1 survives, also checks that the redefining part still redefines it.
     *
     * @param dependencyId
     *            the semantic ID of dependency1
     * @param sourceId
     *            the semantic ID of part1, the dependency's source
     * @param targetId
     *            the semantic ID of part2, the dependency's target that must remain present
     * @param redefiningId
     *            the semantic ID of redefiningPart, whose presence must match part1's
     * @param dependencyExists
     *            whether dependency1 must remain present
     * @param sourceExists
     *            whether part1 and redefiningPart must remain present
     */
    private void assertSemanticState(String dependencyId, String sourceId, String targetId, String redefiningId, boolean dependencyExists, boolean sourceExists) {
        this.semanticRunnableFactory.createQueryRunnable(EDITING_CONTEXT_ID, (editingContext, input) -> {
            Object target = this.objectSearchService.getObject(editingContext, targetId).orElseThrow();
            assertThat(this.objectSearchService.getObject(editingContext, sourceId).isPresent()).isEqualTo(sourceExists);
            assertThat(this.objectSearchService.getObject(editingContext, redefiningId).isPresent()).isEqualTo(sourceExists);
            if (sourceExists) {
                Feature redefining = (Feature) this.objectSearchService.getObject(editingContext, redefiningId).orElseThrow();
                Feature source = (Feature) this.objectSearchService.getObject(editingContext, sourceId).orElseThrow();
                assertThat(redefining.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(source);
            }
            assertThat(this.objectSearchService.getObject(editingContext, dependencyId).isPresent()).isEqualTo(dependencyExists);
            return new ExecuteEditingContextFunctionSuccessPayload(input.id(), target);
        }).run();
    }
}
