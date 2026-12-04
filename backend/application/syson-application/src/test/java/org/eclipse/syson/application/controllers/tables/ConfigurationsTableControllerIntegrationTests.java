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
package org.eclipse.syson.application.controllers.tables;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.sirius.components.tables.tests.TableEventPayloadConsumer.assertRefreshedTableThat;

import com.jayway.jsonpath.JsonPath;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.emf.common.util.EList;
import org.eclipse.sirius.components.collaborative.dto.CreateRepresentationInput;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.graphql.tests.RepresentationDescriptionsQueryRunner;
import org.eclipse.sirius.components.graphql.tests.api.GraphQLResult;
import org.eclipse.sirius.components.tables.Column;
import org.eclipse.sirius.components.tables.IconLabelCell;
import org.eclipse.sirius.components.tables.Line;
import org.eclipse.sirius.web.tests.services.api.IGivenCreatedTableSubscription;
import org.eclipse.sirius.web.tests.services.api.IGivenInitialServerState;
import org.eclipse.syson.AbstractIntegrationTests;
import org.eclipse.syson.application.controller.editingcontext.checkers.SemanticCheckerService;
import org.eclipse.syson.application.controllers.expressions.graphql.CreateExpressionMutationRunner;
import org.eclipse.syson.application.data.ModelConfigurationTestProjectData;
import org.eclipse.syson.services.SemanticRunnableFactory;
import org.eclipse.syson.sysml.AttributeUsage;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.dto.CreateExpressionInput;
import org.eclipse.syson.sysml.dto.CreateExpressionSuccessPayload;
import org.eclipse.syson.sysml.metamodel.services.MetamodelQueryElementService;
import org.eclipse.syson.table.configurations.view.customcells.CTVExpressionCell;
import org.eclipse.syson.tests.api.GivenSysONServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

/**
 * Creates a Configurations Table for {@code Example::part1}. This occurrence inherits {@code PD1}
 * and already selects variant {@code var1} through local shorthand redefinitions.
 * Checks the columns, configurable paths and inherited values. Configuring {@code partPD2.attr2_1} keeps its row in
 * place, refreshes its cell and creates local redefinitions while preserving PD2's original attribute and default.
 *
 * @author Jerome Gout
 */
@Transactional
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class ConfigurationsTableControllerIntegrationTests extends AbstractIntegrationTests {

    @Autowired
    private IGivenInitialServerState givenInitialServerState;

    @Autowired
    private RepresentationDescriptionsQueryRunner representationDescriptionsQueryRunner;

    @Autowired
    private IGivenCreatedTableSubscription givenCreatedTableSubscription;

    @Autowired
    private CreateExpressionMutationRunner createExpressionMutationRunner;

    @Autowired
    private SemanticRunnableFactory semanticRunnableFactory;

    @Autowired
    private IObjectSearchService objectSearchService;

    @BeforeEach
    public void setUp() {
        this.givenInitialServerState.initialize();
    }

    /**
     * Configures a nested inherited attribute through the expression mutation. The refreshed table retains the row
     * order and the inherited default, and the model contains the local redefinitions.
     */
    @Test
    @GivenSysONServer({ ModelConfigurationTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN part1's configuration table, WHEN configuring a nested attribute, THEN its local value and redefinitions are created")
    public void configureInheritedAttribute() {
        // GIVEN a subscribed configurations table with the inherited attribute between two other rows
        String editingContextId = ModelConfigurationTestProjectData.EDITING_CONTEXT_ID;
        GraphQLResult descriptions = this.representationDescriptionsQueryRunner.run(Map.of(
                "editingContextId", editingContextId, "objectId", ModelConfigurationTestProjectData.PART_1_ID));
        List<String> tableDescriptionIds = JsonPath.read(descriptions.data(),
                "$.data.viewer.editingContext.representationDescriptions.edges[?(@.node.label == 'Configurations Table View')].node.id");
        assertThat(tableDescriptionIds).hasSize(1);
        var input = new CreateRepresentationInput(UUID.randomUUID(), editingContextId, tableDescriptionIds.getFirst(),
                ModelConfigurationTestProjectData.PART_1_ID, "Part1 configurations");
        Flux<Object> flux = this.givenCreatedTableSubscription.createAndSubscribe(input).flux();
        var attributeCell = new AtomicReference<CTVExpressionCell>();

        var semanticChecker = new SemanticCheckerService(this.semanticRunnableFactory, this.objectSearchService,
                editingContextId, ModelConfigurationTestProjectData.PART_1_ID);

        StepVerifier.create(flux)
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    assertThat(table.getColumns()).extracting(Column::getHeaderLabel).containsExactly("Value", "Inherited Value");
                    assertThat(table.getLines()).extracting(Line::getHeaderLabel).containsExactly(
                            "^attr1_1", "^partPD2.^attr2_1", "partPD3.^attr3_1", "partPD3.variantPart", "partPD3.variantPart.^commonAttr", "partPD3.variantPart.attrVar1");
                    assertThat(table.getLines().subList(0, 3)).extracting(line -> ((CTVExpressionCell) line.getCells().getFirst()).value())
                            .containsExactly("", "", "");
                    assertThat(table.getLines().get(3).getCells().getFirst()).isInstanceOf(IconLabelCell.class);
                    assertThat(((CTVExpressionCell) table.getLines().get(5).getCells().getFirst()).value()).isEqualTo("10");
                    assertThat(table.getLines().subList(0, 3)).extracting(line -> ((IconLabelCell) line.getCells().get(1)).getValue())
                            .containsExactly("2", "\"value21\"", "\"value31\"");
                    attributeCell.set((CTVExpressionCell) table.getLines().get(1).getCells().getFirst());
                }))
                // WHEN the user creates a local expression on the inherited attribute
                .then(() -> {
                    var expressionInput = new CreateExpressionInput(UUID.randomUUID(), editingContextId,
                            attributeCell.get().getTargetObjectId(), "\"configured21\"");
                    GraphQLResult result = this.createExpressionMutationRunner.run(expressionInput);
                    assertThat(JsonPath.<String>read(result.data(), "$.data.createExpression.__typename"))
                            .isEqualTo(CreateExpressionSuccessPayload.class.getSimpleName());
                })
                // THEN the row keeps its slot and the table and model expose the local value alongside the inherited default
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    assertThat(table.getLines()).extracting(Line::getHeaderLabel).containsExactly(
                            "^attr1_1", "partPD2.attr2_1", "partPD3.^attr3_1", "partPD3.variantPart", "partPD3.variantPart.^commonAttr", "partPD3.variantPart.attrVar1");
                    Line configuredLine = table.getLines().get(1);
                    assertThat(((CTVExpressionCell) configuredLine.getCells().getFirst()).value()).isEqualTo("\"configured21\"");
                    assertThat(((IconLabelCell) configuredLine.getCells().get(1)).getValue()).isEqualTo("\"value21\"");
                }))
                .then(semanticChecker.checkElement(PartUsage.class, () -> ModelConfigurationTestProjectData.PART_1_ID, part -> {
                    List<Feature> localParts = part.getOwnedFeature().stream().filter(feature -> "partPD2".equals(feature.getName())).toList();
                    assertThat(localParts).hasSize(1);
                    assertThat(localParts.getFirst().getOwnedRedefinition()).singleElement()
                            .satisfies(redefinition -> assertThat(redefinition.getRedefinedFeature().getName()).isEqualTo("partPD2"));
                    EList<Feature> localAttributes = localParts.getFirst().getOwnedFeature();
                    assertThat(localAttributes).singleElement().isInstanceOf(AttributeUsage.class);
                    Feature attribute = localAttributes.getFirst();
                    assertThat(attribute.getName()).isEqualTo("attr2_1");
                    Feature inheritedAttribute = attribute.getOwnedRedefinition().getFirst().getRedefinedFeature();
                    var queryService = new MetamodelQueryElementService();
                    assertThat(queryService.getExpressionTextualRepresentation(queryService.getValueExpression(attribute).orElseThrow()))
                            .isEqualTo("\"configured21\"");
                    assertThat(queryService.getExpressionTextualRepresentation(queryService.getValueExpression(inheritedAttribute).orElseThrow()))
                            .isEqualTo("\"value21\"");
                }))
                .thenCancel()
                .verify(Duration.ofSeconds(20));
    }

    /**
     * Opens a configuration table on the fixture's part occurrence and checks its paths in declaration order and value
     * cells. The inherited common attribute precedes the attribute declared by the selected variant.
     */
    @Test
    @GivenSysONServer({ ModelConfigurationTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN part1, WHEN creating a configuration table, THEN its configurable paths are displayed with value columns")
    public void createConfigurationTable() {
        // GIVEN a part and its dynamically retrieved configurations table description
        String editingContextId = ModelConfigurationTestProjectData.EDITING_CONTEXT_ID;
        GraphQLResult descriptions = this.representationDescriptionsQueryRunner.run(Map.of(
                "editingContextId", editingContextId, "objectId", ModelConfigurationTestProjectData.PART_1_ID));
        assertThat(descriptions.errors()).isEmpty();
        List<String> availableLabels = JsonPath.read(descriptions.data(),
                "$.data.viewer.editingContext.representationDescriptions.edges[*].node.label");
        List<String> tableDescriptionIds = JsonPath.read(descriptions.data(),
                "$.data.viewer.editingContext.representationDescriptions.edges"
                        + "[?(@.node.label == 'Configurations Table View')].node.id");
        assertThat(tableDescriptionIds)
                .as("Configurations table description; available labels: %s", availableLabels)
                .hasSize(1);

        // WHEN creating the table and subscribing to its events
        CreateRepresentationInput input = new CreateRepresentationInput(UUID.randomUUID(), editingContextId, tableDescriptionIds.getFirst(),
                ModelConfigurationTestProjectData.PART_1_ID, "Part1 configurations");
        Flux<Object> flux = this.givenCreatedTableSubscription.createAndSubscribe(input).flux();

        // THEN all configurable paths are displayed in declaration order with their local and inherited value cells
        StepVerifier.create(flux)
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    assertThat(table.getColumns()).extracting(Column::getHeaderLabel).containsExactly("Value", "Inherited Value");
                    assertThat(table.getLines()).extracting(Line::getHeaderLabel).containsExactly(
                            "^attr1_1", "^partPD2.^attr2_1", "partPD3.^attr3_1", "partPD3.variantPart",
                            "partPD3.variantPart.^commonAttr", "partPD3.variantPart.attrVar1");
                    assertThat(table.getLines()).allSatisfy(line -> assertThat(line.getCells()).hasSize(2));
                    assertThat(table.getLines()).filteredOn(Line::getHeaderLabel, "^partPD2.^attr2_1").singleElement().satisfies(line -> {
                        assertThat(((CTVExpressionCell) line.getCells().getFirst()).value()).isEmpty();
                        assertThat(((IconLabelCell) line.getCells().get(1)).getValue()).isEqualTo("\"value21\"");
                    });
                    assertThat(table.getLines()).filteredOn(Line::getHeaderLabel, "partPD3.variantPart").singleElement().satisfies(line -> {
                        assertThat(((IconLabelCell) line.getCells().getFirst()).getValue()).isEqualTo("var1");
                        assertThat(((IconLabelCell) line.getCells().get(1)).getValue()).isEmpty();
                    });
                }))
                .thenCancel()
                .verify(Duration.ofSeconds(20));
    }
}
