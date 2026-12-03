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

import org.eclipse.sirius.components.collaborative.dto.CreateRepresentationInput;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.graphql.tests.ExecuteEditingContextFunctionSuccessPayload;
import org.eclipse.sirius.components.graphql.tests.RepresentationDescriptionsQueryRunner;
import org.eclipse.sirius.components.graphql.tests.api.GraphQLResult;
import org.eclipse.sirius.components.tables.Column;
import org.eclipse.sirius.components.tables.IconLabelCell;
import org.eclipse.sirius.components.tables.Line;
import org.eclipse.sirius.web.tests.services.api.IGivenCreatedTableSubscription;
import org.eclipse.sirius.web.tests.services.api.IGivenInitialServerState;
import org.eclipse.syson.AbstractIntegrationTests;
import org.eclipse.syson.application.data.ModelConfigurationTestProjectData;
import org.eclipse.syson.services.SemanticRunnableFactory;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.metamodel.services.MetamodelMutationElementService;
import org.eclipse.syson.sysml.metamodel.services.data.SysMLTestModel;
import org.eclipse.syson.sysml.metamodel.services.redefine.FeatureChainRedefinitionResult;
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
 * Checks the read-only value columns and the configurable paths.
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
    private IObjectSearchService objectSearchService;

    @Autowired
    private SemanticRunnableFactory semanticRunnableFactory;

    @BeforeEach
    public void setUp() {
        this.givenInitialServerState.initialize();
    }

    /**
     * Creates a configuration table on the fixture's part occurrence and checks its paths in declaration order and
     * read-only value cells. Then redefines an inherited nested attribute through the semantic mutation handler and
     * checks that the subscribed table replaces its row at the same index on the next refresh.
     */
    @Test
    @GivenSysONServer({ ModelConfigurationTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN a configuration table on part1, WHEN redefining an inherited nested attribute, THEN the refreshed row keeps its position and read-only value columns")
    public void refreshConfigurationTableAfterRedefinition() {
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

        Runnable redefineFeatureChain = this.semanticRunnableFactory.createMutationRunnable(editingContextId, (editingContext, eventInput) -> {
            // WHEN materializing ^partPD2.^attr2_1 locally after the table's initial render
            Element root = (Element) this.objectSearchService.getObject(editingContext, ModelConfigurationTestProjectData.PACKAGE_ID).orElseThrow();
            SysMLTestModel model = new SysMLTestModel(root.eResource());
            Type context = model.get(Type.class, "Example::part1");
            Feature child = model.get(Feature.class, "Example::PD1::partPD2");
            Feature attribute = model.get(Feature.class, "Example::PD2::attr2_1");
            FeatureChainRedefinitionResult result = new MetamodelMutationElementService().redefineFeatureChain(context, List.of(child, attribute));
            assertThat(result.isSuccess()).as("Unexpected failure: %s", result.messages()).isTrue();
            return new ExecuteEditingContextFunctionSuccessPayload(eventInput.id(), true);
        });

        // THEN all configurable paths are displayed in declaration order with read-only value cells
        StepVerifier.create(flux)
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    assertThat(table.getColumns()).extracting(Column::getHeaderLabel).containsExactly("Value", "Inherited Value");
                    assertThat(table.getLines()).extracting(Line::getHeaderLabel).containsExactly(
                            "^attr1_1", "^partPD2.^attr2_1", "partPD3.^attr3_1", "partPD3.variantPart",
                            "partPD3.variantPart.^commonAttr", "partPD3.variantPart.attrVar1");
                    assertThat(table.getLines()).allSatisfy(line -> {
                        assertThat(line.getCells()).hasSize(2).allSatisfy(cell -> assertThat(cell).isInstanceOf(IconLabelCell.class));
                    });
                    assertThat(table.getLines()).filteredOn(Line::getHeaderLabel, "^partPD2.^attr2_1").singleElement().satisfies(line -> {
                        assertThat(((IconLabelCell) line.getCells().getFirst()).getValue()).isEmpty();
                        assertThat(((IconLabelCell) line.getCells().get(1)).getValue()).isEqualTo("\"value21\"");
                    });
                    assertThat(table.getLines()).filteredOn(Line::getHeaderLabel, "partPD3.variantPart").singleElement().satisfies(line -> {
                        assertThat(((IconLabelCell) line.getCells().getFirst()).getValue()).isEqualTo("var1");
                        assertThat(((IconLabelCell) line.getCells().get(1)).getValue()).isEmpty();
                    });
                }))
                .then(redefineFeatureChain)
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    // THEN the replacement remains at index 1 and every other row keeps its relative position
                    assertThat(table.getLines()).extracting(Line::getHeaderLabel).containsExactly(
                            "^attr1_1", "partPD2.attr2_1", "partPD3.^attr3_1", "partPD3.variantPart",
                            "partPD3.variantPart.^commonAttr", "partPD3.variantPart.attrVar1");
                    Line replacement = table.getLines().get(1);
                    assertThat(replacement.getCells()).hasSize(2).allSatisfy(cell -> assertThat(cell).isInstanceOf(IconLabelCell.class));
                    assertThat(((IconLabelCell) replacement.getCells().getFirst()).getValue()).isEmpty();
                    assertThat(((IconLabelCell) replacement.getCells().get(1)).getValue()).isEqualTo("\"value21\"");
                }))
                .thenCancel()
                .verify(Duration.ofSeconds(20));
    }
}
