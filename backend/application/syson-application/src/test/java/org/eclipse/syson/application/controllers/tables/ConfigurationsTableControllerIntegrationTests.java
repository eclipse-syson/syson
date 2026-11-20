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
import org.eclipse.sirius.components.collaborative.tables.TableEventInput;
import org.eclipse.sirius.components.core.api.IIdentityService;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.graphql.tests.ExecuteEditingContextFunctionSuccessPayload;
import org.eclipse.sirius.components.graphql.tests.RepresentationDescriptionsQueryRunner;
import org.eclipse.sirius.components.graphql.tests.api.GraphQLResult;
import org.eclipse.sirius.components.tables.Column;
import org.eclipse.sirius.components.tables.IconLabelCell;
import org.eclipse.sirius.components.tables.Line;
import org.eclipse.sirius.components.tables.Table;
import org.eclipse.sirius.components.tables.tests.graphql.TableEventSubscriptionRunner;
import org.eclipse.sirius.web.tests.services.api.IGivenCreatedTableSubscription;
import org.eclipse.sirius.web.tests.services.api.IGivenInitialServerState;
import org.eclipse.syson.AbstractIntegrationTests;
import org.eclipse.syson.application.controller.editingcontext.checkers.SemanticCheckerService;
import org.eclipse.syson.application.controllers.expressions.graphql.CreateExpressionMutationRunner;
import org.eclipse.syson.application.data.ModelConfigurationTestProjectData;
import org.eclipse.syson.services.SemanticRunnableFactory;
import org.eclipse.syson.sysml.AttributeUsage;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureTyping;
import org.eclipse.syson.sysml.OwningMembership;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.dto.CreateExpressionInput;
import org.eclipse.syson.sysml.dto.CreateExpressionSuccessPayload;
import org.eclipse.syson.sysml.metamodel.services.MetamodelMutationElementService;
import org.eclipse.syson.sysml.metamodel.services.MetamodelQueryElementService;
import org.eclipse.syson.sysml.metamodel.services.data.SysMLTestModel;
import org.eclipse.syson.sysml.metamodel.services.redefine.FeatureChainRedefinitionResult;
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
 * Opening tables creates no local redefinitions, and configuring part1 leaves another occurrence unchanged.
 *
 * @author Jerome Gout
 */
@Transactional
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class ConfigurationsTableControllerIntegrationTests extends AbstractIntegrationTests {

    private static final String INHERITED_VALUE = "\"value21\"";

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

    @Autowired
    private IIdentityService identityService;

    @Autowired
    private TableEventSubscriptionRunner tableEventSubscriptionRunner;

    @BeforeEach
    public void setUp() {
        this.givenInitialServerState.initialize();
    }

    /**
     * Opens configuration tables for two occurrences of the same definition without creating local redefinitions.
     * Configures a nested inherited attribute of the first occurrence through the expression mutation, then reloads
     * both tables. Only the edited occurrence owns the new path and value; the other occurrence and source definition
     * retain their inherited configuration.
     */
    @Test
    @GivenSysONServer({ ModelConfigurationTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN two occurrences sharing a definition, WHEN opening both tables and configuring one occurrence, THEN opening creates no redefinitions and only the edited occurrence changes")
    public void configureInheritedAttribute() {
        // GIVEN two occurrences sharing PD1, neither of which locally redefines partPD2
        String editingContextId = ModelConfigurationTestProjectData.EDITING_CONTEXT_ID;
        String otherOccurrenceId = this.createUnconfiguredOccurrence(editingContextId);
        GraphQLResult descriptions = this.representationDescriptionsQueryRunner.run(Map.of(
                "editingContextId", editingContextId, "objectId", ModelConfigurationTestProjectData.PART_1_ID));
        List<String> tableDescriptionIds = JsonPath.read(descriptions.data(),
                "$.data.viewer.editingContext.representationDescriptions.edges[?(@.node.label == 'Configurations Table View')].node.id");
        assertThat(tableDescriptionIds).hasSize(1);
        var input = new CreateRepresentationInput(UUID.randomUUID(), editingContextId, tableDescriptionIds.getFirst(),
                ModelConfigurationTestProjectData.PART_1_ID, "Part1 configurations");
        Flux<Object> flux = this.givenCreatedTableSubscription.createAndSubscribe(input).flux();
        var otherInput = new CreateRepresentationInput(UUID.randomUUID(), editingContextId, tableDescriptionIds.getFirst(),
                otherOccurrenceId, "Unconfigured occurrence");
        Flux<Object> otherFlux = this.givenCreatedTableSubscription.createAndSubscribe(otherInput).flux();
        var attributeCell = new AtomicReference<CTVExpressionCell>();
        var tableId = new AtomicReference<String>();
        var otherTableId = new AtomicReference<String>();

        // WHEN opening and subscribing to both configuration tables
        StepVerifier.create(Flux.zip(flux.take(1), otherFlux.take(1)))
                .consumeNextWith(tables -> {
                    // THEN both rows expose only the inherited default and no local value
                    assertRefreshedTableThat(table -> {
                        this.assertInitialTable(table);
                        attributeCell.set((CTVExpressionCell) table.getLines().get(1).getCells().getFirst());
                        tableId.set(table.getId());
                    }).accept(tables.getT1());
                    assertRefreshedTableThat(table -> {
                        this.assertInheritedAttributeRow(table);
                        otherTableId.set(table.getId());
                    }).accept(tables.getT2());
                })
                .then(this.checkNoRedefinitionsAfterOpening(editingContextId, otherOccurrenceId))
                .expectComplete()
                .verify(Duration.ofSeconds(20));

        // WHEN creating a local expression using the target identifier from the first table
        var expressionInput = new CreateExpressionInput(UUID.randomUUID(), editingContextId,
                attributeCell.get().getTargetObjectId(), "\"configured21\"");
        GraphQLResult result = this.createExpressionMutationRunner.run(expressionInput);
        assertThat(result.errors()).isEmpty();
        assertThat(JsonPath.<String>read(result.data(), "$.data.createExpression.__typename"))
                .isEqualTo(CreateExpressionSuccessPayload.class.getSimpleName());
        var firstTableInput = new TableEventInput(UUID.randomUUID(), editingContextId, tableId.get());
        var secondTableInput = new TableEventInput(UUID.randomUUID(), editingContextId, otherTableId.get());

        // THEN fresh subscriptions show the edit only in the first occurrence and retain its row position and default
        StepVerifier.create(Flux.zip(this.tableEventSubscriptionRunner.run(firstTableInput).flux().take(1),
                this.tableEventSubscriptionRunner.run(secondTableInput).flux().take(1)))
                .consumeNextWith(tables -> {
                    assertRefreshedTableThat(table -> {
                        assertThat(table.getLines()).extracting(Line::getHeaderLabel).containsExactly(
                                "^attr1_1", "partPD2.attr2_1", "partPD3.^attr3_1", "partPD3.variantPart", "partPD3.variantPart.^commonAttr", "partPD3.variantPart.attrVar1");
                        Line configuredLine = table.getLines().get(1);
                        assertThat(((CTVExpressionCell) configuredLine.getCells().getFirst()).value()).isEqualTo("\"configured21\"");
                        assertThat(((CTVExpressionCell) configuredLine.getCells().getFirst()).hasLocalExpression()).isTrue();
                        assertThat(((IconLabelCell) configuredLine.getCells().get(1)).getValue()).isEqualTo(INHERITED_VALUE);
                    }).accept(tables.getT1());
                    assertRefreshedTableThat(this::assertInheritedAttributeRow).accept(tables.getT2());
                })
                .then(this.checkIsolatedConfiguration(editingContextId, otherOccurrenceId))
                .expectComplete()
                .verify(Duration.ofSeconds(20));
    }

    /**
     * Checks the initial columns, declaration order and inherited values of part1's table.
     *
     * @param table
     *            the table rendered before any configuration
     */
    private void assertInitialTable(Table table) {
        assertThat(table.getColumns()).extracting(Column::getHeaderLabel).containsExactly("Value", "Inherited Value");
        assertThat(table.getLines()).extracting(Line::getHeaderLabel).containsExactly(
                "^attr1_1", "^partPD2.^attr2_1", "partPD3.^attr3_1", "partPD3.variantPart", "partPD3.variantPart.^commonAttr", "partPD3.variantPart.attrVar1");
        assertThat(table.getLines().subList(0, 3)).extracting(line -> ((CTVExpressionCell) line.getCells().getFirst()).value())
                .containsExactly("", "", "");
        assertThat(table.getLines().get(3).getCells().getFirst()).isInstanceOf(IconLabelCell.class);
        assertThat(((CTVExpressionCell) table.getLines().get(5).getCells().getFirst()).value()).isEqualTo("10");
        assertThat(table.getLines().subList(0, 3)).extracting(line -> ((IconLabelCell) line.getCells().get(1)).getValue())
                .containsExactly("2", INHERITED_VALUE, "\"value31\"");
        this.assertInheritedAttributeRow(table);
    }

    /**
     * Checks that a table row still inherits its default without owning a local expression.
     *
     * @param table
     *            the table of the unconfigured occurrence
     */
    private void assertInheritedAttributeRow(Table table) {
        assertThat(table.getLines()).filteredOn(Line::getHeaderLabel, "^partPD2.^attr2_1").singleElement().satisfies(line -> {
            assertThat(((CTVExpressionCell) line.getCells().getFirst()).value()).isEmpty();
            assertThat(((CTVExpressionCell) line.getCells().getFirst()).hasLocalExpression()).isFalse();
            assertThat(((IconLabelCell) line.getCells().get(1)).getValue()).isEqualTo(INHERITED_VALUE);
        });
    }

    /**
     * Checks the model after both tables have rendered and before submitting an expression.
     *
     * @param editingContextId
     *            the shared editing context
     * @param otherOccurrenceId
     *            the identifier of the newly created unconfigured occurrence
     * @return the semantic verification to execute after opening both tables
     */
    private Runnable checkNoRedefinitionsAfterOpening(String editingContextId, String otherOccurrenceId) {
        var checker = new SemanticCheckerService(this.semanticRunnableFactory, this.objectSearchService, editingContextId, otherOccurrenceId);
        return checker.checkElement(PartUsage.class, () -> otherOccurrenceId, other -> {
            SysMLTestModel model = new SysMLTestModel(other.eResource());
            PartUsage first = model.get(PartUsage.class, "Example::part1");
            PartDefinition definition = model.get(PartDefinition.class, "Example::PD1");
            Feature sourcePart = model.get(Feature.class, "Example::PD1::partPD2");
            assertThat(first.getDefinition()).contains(definition);
            assertThat(other.getDefinition()).contains(definition);
            assertThat(first.getOwnedFeature()).extracting(Feature::getName).containsExactly("partPD3");
            assertThat(first.getOwnedFeature()).filteredOn(feature -> feature.redefines(sourcePart)).isEmpty();
            assertThat(other.getOwnedFeature()).isEmpty();
        });
    }

    /**
     * Checks that the edited occurrence alone owns the new path and value and that the source default survives.
     *
     * @param editingContextId
     *            the shared editing context
     * @param otherOccurrenceId
     *            the identifier of the occurrence that must remain unconfigured
     * @return the semantic verification to execute after the expression mutation
     */
    private Runnable checkIsolatedConfiguration(String editingContextId, String otherOccurrenceId) {
        var checker = new SemanticCheckerService(this.semanticRunnableFactory, this.objectSearchService, editingContextId, otherOccurrenceId);
        return checker.checkElement(PartUsage.class, () -> otherOccurrenceId, other -> {
            SysMLTestModel model = new SysMLTestModel(other.eResource());
            PartUsage first = model.get(PartUsage.class, "Example::part1");
            Feature sourcePart = model.get(Feature.class, "Example::PD1::partPD2");
            Feature sourceAttribute = model.get(Feature.class, "Example::PD2::attr2_1");
            List<Feature> localParts = first.getOwnedFeature().stream().filter(feature -> feature.redefines(sourcePart)).toList();
            assertThat(localParts).hasSize(1);
            assertThat(localParts.getFirst().getOwnedRedefinition()).singleElement()
                    .satisfies(redefinition -> assertThat(redefinition.getRedefinedFeature()).isSameAs(sourcePart));
            EList<Feature> localAttributes = localParts.getFirst().getOwnedFeature();
            assertThat(localAttributes).singleElement().isInstanceOf(AttributeUsage.class);
            Feature localAttribute = localAttributes.getFirst();
            assertThat(localAttribute.getName()).isEqualTo("attr2_1");
            assertThat(localAttribute.getOwnedRedefinition()).singleElement()
                    .satisfies(redefinition -> assertThat(redefinition.getRedefinedFeature()).isSameAs(sourceAttribute));
            var queryService = new MetamodelQueryElementService();
            assertThat(queryService.getExpressionTextualRepresentation(queryService.getValueExpression(localAttribute).orElseThrow()))
                    .isEqualTo("\"configured21\"");
            assertThat(queryService.getExpressionTextualRepresentation(queryService.getValueExpression(sourceAttribute).orElseThrow()))
                    .isEqualTo(INHERITED_VALUE);
            assertThat(other.getOwnedFeature()).isEmpty();
        });
    }

    /**
     * Adds an occurrence sharing part1's definition without copying its existing redefinitions.
     *
     * @param editingContextId
     *            the editing context containing the imported model
     * @return the identifier of the new occurrence
     */
    private String createUnconfiguredOccurrence(String editingContextId) {
        var occurrenceId = new AtomicReference<String>();
        this.semanticRunnableFactory.createMutationRunnable(editingContextId, (editingContext, input) -> {
            // Fixture addition: package Example { part unconfiguredOccurrence : PD1; }
            // The name distinguishes this occurrence from the imported, already configured part2.
            Element root = (Element) this.objectSearchService.getObject(editingContext, ModelConfigurationTestProjectData.PACKAGE_ID).orElseThrow();
            SysMLTestModel model = new SysMLTestModel(root.eResource());
            PartUsage occurrence = SysmlFactory.eINSTANCE.createPartUsage();
            occurrence.setDeclaredName("unconfiguredOccurrence");
            OwningMembership membership = SysmlFactory.eINSTANCE.createOwningMembership();
            root.getOwnedRelationship().add(membership);
            membership.getOwnedRelatedElement().add(occurrence);
            FeatureTyping typing = SysmlFactory.eINSTANCE.createFeatureTyping();
            occurrence.getOwnedRelationship().add(typing);
            typing.setTypedFeature(occurrence);
            typing.setType(model.get(Type.class, "Example::PD1"));
            occurrenceId.set(this.identityService.getId(occurrence));
            return new ExecuteEditingContextFunctionSuccessPayload(input.id(), true);
        }).run();
        return occurrenceId.get();
    }

    /**
     * Creates a configuration table on the fixture's part occurrence and checks its paths in declaration order and
     * value cells. Then redefines an inherited nested attribute through the semantic mutation handler and
     * checks that the subscribed table replaces its row at the same index on the next refresh.
     */
    @Test
    @GivenSysONServer({ ModelConfigurationTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN a configuration table on part1, WHEN redefining an inherited nested attribute, THEN the refreshed row keeps its position and value columns")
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

        // THEN all configurable paths are displayed in declaration order with value cells
        StepVerifier.create(flux)
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    assertThat(table.getColumns()).extracting(Column::getHeaderLabel).containsExactly("Value", "Inherited Value");
                    assertThat(table.getLines()).extracting(Line::getHeaderLabel).containsExactly(
                            "^attr1_1", "^partPD2.^attr2_1", "partPD3.^attr3_1", "partPD3.variantPart",
                            "partPD3.variantPart.^commonAttr", "partPD3.variantPart.attrVar1");
                    assertThat(table.getLines()).allSatisfy(line -> {
                        assertThat(line.getCells()).hasSize(2);
                    });
                    assertThat(table.getLines()).filteredOn(Line::getHeaderLabel, "^partPD2.^attr2_1").singleElement().satisfies(line -> {
                        assertThat(((CTVExpressionCell) line.getCells().getFirst()).value()).isEmpty();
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
                    assertThat(replacement.getCells()).hasSize(2);
                    assertThat(((CTVExpressionCell) replacement.getCells().getFirst()).value()).isEmpty();
                    assertThat(((IconLabelCell) replacement.getCells().get(1)).getValue()).isEqualTo("\"value21\"");
                }))
                .thenCancel()
                .verify(Duration.ofSeconds(20));
    }
}
