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
import org.eclipse.syson.services.SemanticRunnableFactory;
import org.eclipse.syson.services.diagrams.api.IGivenDiagramSubscription;
import org.eclipse.syson.standard.diagrams.view.tools.DeleteWithImpactAnalysisDiagramTool;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Package;
import org.eclipse.syson.tests.api.GivenSysONServer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

    /**
     * Previews deletion of a dependency edge or its source node in a diagram with two part usages. Checks that the
     * report lists the expected removals and that the model changes only after confirmation.
     */
    @DisplayName("GIVEN a diagram with a dependency, WHEN a node or edge deletion is previewed and confirmed, THEN the report lists the expected removals and only confirmation applies them")
    @GivenSysONServer({ GeneralViewEdgeOnEdgeTestProjectData.SCRIPT_PATH })
    @ParameterizedTest(name = "Delete the dependency from its {0}")
    @ValueSource(strings = { "source node", "edge" })
    public void testDeleteWithImpactAnalysis(String selection) {
        // GIVEN a diagram with a dependency between two part usages
        this.givenInitialServerState.initialize();
        DiagramEventInput diagramInput = new DiagramEventInput(UUID.randomUUID(), EDITING_CONTEXT_ID, DIAGRAM_ID);
        Flux<DiagramRefreshedEventPayload> diagramEvents = this.givenDiagramSubscription.subscribe(diagramInput);
        // The helper commits the diagram migration and starts a fresh transaction. Close it before exercising the tool.
        TestTransaction.end();
        this.nameMembershipsForImpactReport();
        AtomicReference<String> selectedId = new AtomicReference<>();
        AtomicReference<String> dependencyId = new AtomicReference<>();
        AtomicReference<String> sourceId = new AtomicReference<>();
        AtomicReference<String> targetId = new AtomicReference<>();
        boolean isEdgeSelected = "edge".equals(selection);

        StepVerifier.create(diagramEvents)
                .consumeNextWith(assertRefreshedDiagramThat(diagram -> {
                    DiagramNavigator navigator = new DiagramNavigator(diagram);
                    Edge dependency = navigator.edgeWithId(DEPENDENCY_EDGE_ID).getEdge();
                    Node source = navigator.nodeWithId(dependency.getSourceId()).getNode();
                    Node target = navigator.nodeWithId(dependency.getTargetId()).getNode();
                    String id = source.getId();
                    if (isEdgeSelected) {
                        id = dependency.getId();
                    }
                    selectedId.set(id);
                    dependencyId.set(dependency.getTargetObjectId());
                    sourceId.set(source.getTargetObjectId());
                    targetId.set(target.getTargetObjectId());
                }))
                .then(() -> {
                    // GIVEN the deletion tool is available for the selected diagram element
                    this.assertToolAvailability(selectedId.get(), true);
                    this.assertToolAvailability(DIAGRAM_ID, false);
                    List<String> expectedRemovedNames = List.of(DEPENDENCY_NAME);
                    if (!isEdgeSelected) {
                        expectedRemovedNames = List.of(SOURCE_NAME, DEPENDENCY_NAME);
                    }
                    // WHEN the tool previews the selected deletion, THEN the report lists exactly the expected removals
                    this.assertImpactReport(selectedId.get(), expectedRemovedNames);
                    // THEN both parts and the dependency are still present in the model
                    this.assertSemanticState(dependencyId.get(), sourceId.get(), targetId.get(), true, true);
                    this.assertToolAvailability(selectedId.get(), true);
                })
                // WHEN the same tool is confirmed, THEN the diagram and model reflect the deletion
                .then(() -> this.confirmDeletion(selectedId.get()))
                .consumeNextWith(assertRefreshedDiagramThat(diagram -> assertThat(diagram.getEdges()).noneMatch(edge -> dependencyId.get().equals(edge.getTargetObjectId()))))
                .then(() -> this.assertSemanticState(dependencyId.get(), sourceId.get(), targetId.get(), false, isEdgeSelected))
                .thenCancel()
                .verify(Duration.ofSeconds(30));
    }

    private void nameMembershipsForImpactReport() {
        this.semanticRunnableFactory.createMutationRunnable(EDITING_CONTEXT_ID, (editingContext, input) -> {
            Package owner = (Package) this.objectSearchService.getObject(editingContext, PACKAGE_OBJECT_ID).orElseThrow();
            // The report uses the names of the removed OwningMemberships.
            for (Element member : owner.getOwnedMember()) {
                String name = member.getDeclaredName();
                if (SOURCE_NAME.equals(name) || TARGET_NAME.equals(name) || DEPENDENCY_NAME.equals(name)) {
                    member.getOwningMembership().setDeclaredName(name);
                }
            }
            return new ExecuteEditingContextFunctionSuccessPayload(input.id(), owner);
        }).run();
    }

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

    private void assertImpactReport(String diagramElementId, List<String> expectedRemovedNames) {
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
        List<String> expectedRemovalLabels = expectedRemovedNames.stream().map(name -> "ownedRelationship: " + name).toList();
        assertThat(removalLabels).as("Membership removals reported under Package1").containsExactlyInAnyOrderElementsOf(expectedRemovalLabels);
    }

    private void confirmDeletion(String diagramElementId) {
        InvokeSingleClickOnDiagramElementToolInput input = new InvokeSingleClickOnDiagramElementToolInput(
                UUID.randomUUID(), EDITING_CONTEXT_ID, DIAGRAM_ID, List.of(diagramElementId), TOOL_ID, 0, 0, List.of());
        GraphQLResult result = this.mutationRunner.run(input);
        String typename = JsonPath.read(result.data(), "$.data.invokeSingleClickOnDiagramElementTool.__typename");
        assertThat(typename).isEqualTo("InvokeSingleClickOnDiagramElementToolSuccessPayload");
    }

    private void assertSemanticState(String dependencyId, String sourceId, String targetId, boolean dependencyExists, boolean sourceExists) {
        this.semanticRunnableFactory.createQueryRunnable(EDITING_CONTEXT_ID, (editingContext, input) -> {
            Object target = this.objectSearchService.getObject(editingContext, targetId).orElseThrow();
            assertThat(this.objectSearchService.getObject(editingContext, sourceId).isPresent()).isEqualTo(sourceExists);
            assertThat(this.objectSearchService.getObject(editingContext, dependencyId).isPresent()).isEqualTo(dependencyExists);
            return new ExecuteEditingContextFunctionSuccessPayload(input.id(), target);
        }).run();
    }
}
