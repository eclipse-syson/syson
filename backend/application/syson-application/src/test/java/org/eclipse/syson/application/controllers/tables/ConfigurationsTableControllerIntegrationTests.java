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
import org.eclipse.sirius.components.collaborative.tables.dto.EditSelectCellInput;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.graphql.tests.ExecuteEditingContextFunctionSuccessPayload;
import org.eclipse.sirius.components.graphql.tests.RepresentationDescriptionsQueryRunner;
import org.eclipse.sirius.components.graphql.tests.api.GraphQLResult;
import org.eclipse.sirius.components.tables.Column;
import org.eclipse.sirius.components.tables.IconLabelCell;
import org.eclipse.sirius.components.tables.Line;
import org.eclipse.sirius.components.tables.SelectCell;
import org.eclipse.sirius.components.tables.SelectCellOption;
import org.eclipse.sirius.components.tables.tests.graphql.EditSelectCellMutationRunner;
import org.eclipse.sirius.components.tables.tests.graphql.TableEventSubscriptionRunner;
import org.eclipse.sirius.web.tests.services.api.IGivenCreatedTableSubscription;
import org.eclipse.sirius.web.tests.services.api.IGivenInitialServerState;
import org.eclipse.syson.AbstractIntegrationTests;
import org.eclipse.syson.application.controller.editingcontext.checkers.SemanticCheckerService;
import org.eclipse.syson.application.controllers.expressions.graphql.CreateExpressionMutationRunner;
import org.eclipse.syson.application.data.ModelConfigurationTestProjectData;
import org.eclipse.syson.services.ContextualFeatureChain;
import org.eclipse.syson.services.SemanticRunnableFactory;
import org.eclipse.syson.sysml.AttributeUsage;
import org.eclipse.syson.sysml.EnumerationUsage;
import org.eclipse.syson.sysml.Expression;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureReferenceExpression;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.dto.CreateExpressionInput;
import org.eclipse.syson.sysml.dto.CreateExpressionSuccessPayload;
import org.eclipse.syson.sysml.metamodel.services.MetamodelMutationElementService;
import org.eclipse.syson.sysml.metamodel.services.MetamodelQueryElementService;
import org.eclipse.syson.sysml.metamodel.services.data.SysMLTestModel;
import org.eclipse.syson.sysml.metamodel.services.redefine.FeatureChainRedefinitionResult;
import org.eclipse.syson.table.configurations.view.customcells.CTVExpressionCell;
import org.eclipse.syson.table.configurations.view.services.CTVQueryServices;
import org.eclipse.syson.tests.api.GivenSysONServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.annotation.Transactional;

import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

/**
 * Creates a Configurations Table for {@code Example::part1}. This occurrence inherits {@code PD1}
 * and already selects variant {@code var1} through local part redefinitions.
 * Checks the columns, configurable paths and inherited values. Configuring {@code partPD2.attr2_1} keeps its row in
 * place, refreshes its cell and creates local redefinitions while preserving PD2's original attribute and default.
 * Also checks action parameter redefinitions using the persisted table on {@code Example::part3}.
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
    private EditSelectCellMutationRunner editSelectCellMutationRunner;

    @Autowired
    private TableEventSubscriptionRunner tableEventSubscriptionRunner;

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
                            "^attr1_1", "^partPD2.^attr2_1", "partPD3.^attr3_1", "partPD3.variantPart", "partPD3.variantPart.^commonAttr", "partPD3.variantPart.attrVar1",
                            "partPD3.^a1.^p1", "partPD3.^a1.^p2", "partPD3.^a1.^p3", "partPD3.^a2.^p11");
                    assertThat(table.getLines().subList(0, 3)).extracting(line -> ((CTVExpressionCell) line.getCells().getFirst()).value())
                            .containsExactly("", "", "");
                    assertThat(table.getLines().get(3).getCells().getFirst()).isInstanceOf(SelectCell.class);
                    assertThat(((CTVExpressionCell) table.getLines().get(5).getCells().getFirst()).value()).isEqualTo("10");
                    assertThat(table.getLines().get(4).getCells().getFirst()).isInstanceOf(SelectCell.class);
                    assertThat(table.getLines()).extracting(line -> ((IconLabelCell) line.getCells().get(1)).getValue())
                            .containsExactly("2", "\"value21\"", "\"value31\"", "", "enum1", "", "", "", "", "");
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
                            "^attr1_1", "partPD2.attr2_1", "partPD3.^attr3_1", "partPD3.variantPart", "partPD3.variantPart.^commonAttr", "partPD3.variantPart.attrVar1",
                            "partPD3.^a1.^p1", "partPD3.^a1.^p2", "partPD3.^a1.^p3", "partPD3.^a2.^p11");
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
     * Selects enumeration values on the fixture's inherited or locally configured attribute and checks that only its local value changes.
     */
    @ParameterizedTest
    @ValueSource(strings = { ModelConfigurationTestProjectData.PART_1_ID, ModelConfigurationTestProjectData.PART_2_ID })
    @GivenSysONServer({ ModelConfigurationTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN an enumeration feature, WHEN selecting values, THEN only its local configuration changes")
    public void configureEnumerationAttribute(String partId) {
        // GIVEN a subscribed table on an inherited or locally configured enumeration attribute
        String editingContextId = ModelConfigurationTestProjectData.EDITING_CONTEXT_ID;
        GraphQLResult descriptions = this.representationDescriptionsQueryRunner.run(Map.of("editingContextId", editingContextId, "objectId", partId));
        List<String> tableDescriptionIds = JsonPath.read(descriptions.data(),
                "$.data.viewer.editingContext.representationDescriptions.edges[?(@.node.label == 'Configurations Table View')].node.id");
        assertThat(tableDescriptionIds).hasSize(1);
        var input = new CreateRepresentationInput(UUID.randomUUID(), editingContextId, tableDescriptionIds.getFirst(), partId, "Enumeration configuration");
        Flux<Object> flux = this.givenCreatedTableSubscription.createAndSubscribe(input).flux();
        var tableId = new AtomicReference<String>();
        var cell = new AtomicReference<SelectCell>();
        var semanticChecker = new SemanticCheckerService(this.semanticRunnableFactory, this.objectSearchService, editingContextId, partId);

        StepVerifier.create(flux)
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    tableId.set(table.getId());
                    Line line = table.getLines().stream().filter(candidate -> candidate.getHeaderLabel().endsWith("commonAttr")).findFirst().orElseThrow();
                    assertThat(line.getCells().getFirst()).isInstanceOf(SelectCell.class);
                    cell.set((SelectCell) line.getCells().getFirst());
                    assertThat(cell.get().getOptions()).extracting(SelectCellOption::getLabel).containsExactly("enum1", "enum2");
                    assertThat(cell.get().getOptions()).extracting(SelectCellOption::getId).doesNotHaveDuplicates();
                    if (ModelConfigurationTestProjectData.PART_1_ID.equals(partId)) {
                        assertThat(cell.get().getValue()).isEmpty();
                    } else {
                        assertThat(cell.get().getValue()).isEqualTo(cell.get().getOptions().get(1).getId());
                    }
                    assertThat(((IconLabelCell) line.getCells().get(1)).getValue()).isEqualTo(cell.get().getOptions().getFirst().getLabel());
                }))
                // WHEN selecting the first enumeration value
                .then(() -> this.selectEnumerationValue(editingContextId, tableId.get(), cell.get(), 0))
                // THEN the local selection is updated and the inherited value is preserved
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    Line line = table.getLines().stream().filter(candidate -> candidate.getHeaderLabel().endsWith("commonAttr")).findFirst().orElseThrow();
                    cell.set((SelectCell) line.getCells().getFirst());
                    assertThat(cell.get().getValue()).isEqualTo(cell.get().getOptions().getFirst().getId());
                    assertThat(((IconLabelCell) line.getCells().get(1)).getValue()).isEqualTo(cell.get().getOptions().getFirst().getLabel());
                }))
                // WHEN selecting the second enumeration value
                .then(() -> this.selectEnumerationValue(editingContextId, tableId.get(), cell.get(), 1))
                // THEN the same local attribute is updated without changing its inherited value
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    List<Line> lines = table.getLines().stream().filter(candidate -> candidate.getHeaderLabel().endsWith("commonAttr")).toList();
                    assertThat(lines).hasSize(1);
                    SelectCell selectedCell = (SelectCell) lines.getFirst().getCells().getFirst();
                    assertThat(selectedCell.getValue()).isEqualTo(selectedCell.getOptions().get(1).getId());
                    assertThat(((IconLabelCell) lines.getFirst().getCells().get(1)).getValue()).isEqualTo(selectedCell.getOptions().getFirst().getLabel());
                }))
                .then(semanticChecker.checkElement(PartUsage.class, () -> partId, part -> {
                    var queryServices = new CTVQueryServices();
                    ContextualFeatureChain chain = queryServices.getPaginatedConfigurableFeatureChains(part, "", null, "NEXT", 100).rows().stream()
                            .map(ContextualFeatureChain.class::cast)
                            .filter(candidate -> "commonAttr".equals(candidate.features().getLast().getName())).findFirst().orElseThrow();
                    Feature attribute = chain.features().getLast();
                    assertThat(attribute.getOwningType().getOwnedFeature().stream()
                            .filter(candidate -> "commonAttr".equals(candidate.getName()))).containsExactly(attribute);
                    assertThat(attribute.getOwnedRedefinition()).hasSize(1);
                    assertThat(attribute.getOwnedRelationship().stream().filter(FeatureValue.class::isInstance)).hasSize(1);
                    MetamodelQueryElementService metamodelQuery = new MetamodelQueryElementService();
                    Expression expression = metamodelQuery.getValueExpression(attribute).orElseThrow();
                    assertThat(expression).isInstanceOf(FeatureReferenceExpression.class);
                    assertThat(((FeatureReferenceExpression) expression).getReferent().getName()).isEqualTo("enum2");
                    Feature inheritedAttribute = attribute.getOwnedRedefinition().getFirst().getRedefinedFeature();
                    Expression inheritedValue = metamodelQuery.getValueExpression(inheritedAttribute).orElseThrow();
                    assertThat(inheritedValue).isInstanceOf(FeatureReferenceExpression.class);
                    Feature inheritedLiteral = ((FeatureReferenceExpression) inheritedValue).getReferent();
                    assertThat(inheritedLiteral).isInstanceOf(EnumerationUsage.class);
                    assertThat(inheritedLiteral.getName()).isEqualTo("enum1");
                    assertThat(inheritedLiteral.getOwningNamespace()).isIn(inheritedAttribute.getType());
                }))
                .thenCancel()
                .verify(Duration.ofSeconds(20));
    }

    /**
     * Opens a configuration table on the fixture's part occurrence and checks its first page in declaration order and value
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

        // THEN the first page displays configurable paths in declaration order with their local and inherited value cells
        StepVerifier.create(flux)
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    assertThat(table.getColumns()).extracting(Column::getHeaderLabel).containsExactly("Value", "Inherited Value");
                    assertThat(table.getLines()).extracting(Line::getHeaderLabel).containsExactly(
                            "^attr1_1", "^partPD2.^attr2_1", "partPD3.^attr3_1", "partPD3.variantPart",
                            "partPD3.variantPart.^commonAttr", "partPD3.variantPart.attrVar1",
                            "partPD3.^a1.^p1", "partPD3.^a1.^p2", "partPD3.^a1.^p3", "partPD3.^a2.^p11");
                    assertThat(table.getLines()).allSatisfy(line -> assertThat(line.getCells()).hasSize(2));
                    assertThat(table.getLines()).filteredOn(Line::getHeaderLabel, "^partPD2.^attr2_1").singleElement().satisfies(line -> {
                        assertThat(((CTVExpressionCell) line.getCells().getFirst()).value()).isEmpty();
                        assertThat(((IconLabelCell) line.getCells().get(1)).getValue()).isEqualTo("\"value21\"");
                    });
                    Line selectedVariation = table.getLines().get(3);
                    SelectCell variationCell = (SelectCell) selectedVariation.getCells().getFirst();
                    assertThat(variationCell.getOptions()).filteredOn(option -> option.getId().equals(variationCell.getValue()))
                            .extracting(SelectCellOption::getLabel).containsExactly("var1");
                    assertThat(((IconLabelCell) selectedVariation.getCells().get(1)).getValue()).isEmpty();
                }))
                .thenCancel()
                .verify(Duration.ofSeconds(20));
    }

    /**
     * Opens the configuration table on part3 and redefines partPD3.a1.p2 without assigning a value.
     * The table must display local p1 and p2, while p3 stays inherited. The model must contain both prefix
     * redefinitions with no value expression, including the automatically materialized p1.
     */
    @Test
    @GivenSysONServer({ ModelConfigurationTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN part3's persisted table, WHEN redefining a1.p2, THEN a1.p1 is also redefined without an expression")
    public void redefineActionParameterWithoutExpression() {
        // GIVEN the persisted table on unconfigured part3, filtered to the three parameters of a1
        String editingContextId = ModelConfigurationTestProjectData.EDITING_CONTEXT_ID;
        Flux<Object> flux = this.subscribeToPart3ConfigurationTable("a1.");
        AtomicReference<CTVExpressionCell> selectedCell = new AtomicReference<>();
        SemanticCheckerService semanticChecker = new SemanticCheckerService(this.semanticRunnableFactory, this.objectSearchService,
                editingContextId, ModelConfigurationTestProjectData.PART_3_ID);

        StepVerifier.create(flux)
                // THEN the initial page displays all three inherited parameters and p2 has no local expression
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    assertThat(table.getId()).isEqualTo(ModelConfigurationTestProjectData.PART_3_TABLE_ID);
                    assertThat(table.getTargetObjectId()).isEqualTo(ModelConfigurationTestProjectData.PART_3_ID);
                    assertThat(table.getLines()).extracting(Line::getHeaderLabel).containsExactly(
                            "^partPD3.^a1.^p1", "^partPD3.^a1.^p2", "^partPD3.^a1.^p3");
                    CTVExpressionCell cell = (CTVExpressionCell) table.getLines().get(1).getCells().getFirst();
                    assertThat(cell.value()).isEmpty();
                    selectedCell.set(cell);
                }))
                // WHEN redefining the selected chain through the application's semantic mutation handler
                .then(this.semanticRunnableFactory.createMutationRunnable(editingContextId, (editingContext, eventInput) -> {
                    Object target = this.objectSearchService.getObject(editingContext, selectedCell.get().getTargetObjectId()).orElseThrow();
                    assertThat(target).isInstanceOf(ContextualFeatureChain.class);
                    ContextualFeatureChain chain = (ContextualFeatureChain) target;
                    MetamodelMutationElementService mutationService = new MetamodelMutationElementService();
                    FeatureChainRedefinitionResult result = mutationService.redefineFeatureChain(chain.context(), chain.features());
                    assertThat(result.isSuccess()).as("Unexpected failure: %s", result.messages()).isTrue();
                    return new ExecuteEditingContextFunctionSuccessPayload(eventInput.id(), true);
                }))
                // THEN p1 and p2 are local with empty cells, while the unselected suffix p3 remains inherited
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    assertThat(table.getLines()).extracting(Line::getHeaderLabel).containsExactly(
                            "partPD3.a1.p1", "partPD3.a1.p2", "partPD3.a1.^p3");
                    assertThat(table.getLines()).allSatisfy(line ->
                            assertThat(((CTVExpressionCell) line.getCells().getFirst()).value()).isEmpty());
                }))
                // THEN the local prefix redefines the source parameters and owns no value expressions
                .then(semanticChecker.checkElement(PartUsage.class, () -> ModelConfigurationTestProjectData.PART_3_ID, part -> {
                    SysMLTestModel model = new SysMLTestModel(part.eResource());
                    Feature action = model.get(Feature.class, "Example::part3::partPD3::a1");
                    assertThat(action.getOwnedFeature()).extracting(Feature::getName).containsExactly("p1", "p2");
                    Feature p1 = model.get(Feature.class, "Example::part3::partPD3::a1::p1");
                    Feature p2 = model.get(Feature.class, "Example::part3::partPD3::a1::p2");
                    assertThat(p1.allRedefinedFeatures()).contains(model.get(Feature.class, "Example::A1::p1"));
                    assertThat(p2.allRedefinedFeatures()).contains(model.get(Feature.class, "Example::A1::p2"));
                    MetamodelQueryElementService queryService = new MetamodelQueryElementService();
                    assertThat(action.getOwnedFeature()).allSatisfy(parameter -> {
                        assertThat(parameter).isInstanceOf(AttributeUsage.class);
                        assertThat(parameter.getOwningType()).isSameAs(action);
                        assertThat(queryService.getValueExpression(parameter)).isEmpty();
                    });
                }))
                .thenCancel()
                .verify(Duration.ofSeconds(20));
    }

    /**
     * Opens the configuration table on part3 and assigns 42 to partPD3.a12.p2 through the expression mutation.
     * Multiple inheritance must materialize the complete positional signature: local p1 covers A1.p1 and A2.p11,
     * local p2 covers A1.p2 and A2.p12, and local p3 covers A1.p3. All displayed paths must lose their inherited
     * markers, and only the selected parameter must have the assigned value.
     */
    @Test
    @GivenSysONServer({ ModelConfigurationTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN a12 typed by A1 and A2, WHEN assigning a value to p2, THEN all parameter positions are local and p2 has its value")
    public void configureMultiplyTypedActionParameter() {
        // GIVEN the persisted table on unconfigured part3 and both inherited parameter signatures of a12
        String editingContextId = ModelConfigurationTestProjectData.EDITING_CONTEXT_ID;
        Flux<Object> flux = this.subscribeToPart3ConfigurationTable("a12.");
        AtomicReference<CTVExpressionCell> selectedCell = new AtomicReference<>();
        SemanticCheckerService semanticChecker = new SemanticCheckerService(this.semanticRunnableFactory, this.objectSearchService,
                editingContextId, ModelConfigurationTestProjectData.PART_3_ID);

        StepVerifier.create(flux)
                // THEN the initial page displays all five inherited source attributes and p2 has no local value
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    assertThat(table.getId()).isEqualTo(ModelConfigurationTestProjectData.PART_3_TABLE_ID);
                    assertThat(table.getTargetObjectId()).isEqualTo(ModelConfigurationTestProjectData.PART_3_ID);
                    assertThat(table.getLines()).extracting(Line::getHeaderLabel).containsExactly(
                            "^partPD3.^a12.^p1", "^partPD3.^a12.^p2", "^partPD3.^a12.^p3",
                            "^partPD3.^a12.^p11", "^partPD3.^a12.^p12");
                    CTVExpressionCell cell = (CTVExpressionCell) table.getLines().get(1).getCells().getFirst();
                    assertThat(cell.value()).isEmpty();
                    selectedCell.set(cell);
                }))
                // WHEN assigning a local value through the same expression mutation used by the table editor
                .then(() -> {
                    CreateExpressionInput input = new CreateExpressionInput(UUID.randomUUID(), editingContextId,
                            selectedCell.get().getTargetObjectId(), "42");
                    GraphQLResult result = this.createExpressionMutationRunner.run(input);
                    assertThat(result.errors()).isEmpty();
                    assertThat(JsonPath.<String>read(result.data(), "$.data.createExpression.__typename"))
                            .isEqualTo(CreateExpressionSuccessPayload.class.getSimpleName());
                })
                // THEN every displayed parameter is local and p2 retains the assigned value
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    assertThat(table.getLines()).extracting(Line::getHeaderLabel).containsExactly(
                            "partPD3.a12.p1", "partPD3.a12.p2", "partPD3.a12.p3");
                    assertThat(table.getLines()).extracting(line -> ((CTVExpressionCell) line.getCells().getFirst()).value())
                            .containsExactly("", "42", "");
                }))
                // THEN all five source attributes are covered by local redefinitions and only local p2 owns a value
                .then(semanticChecker.checkElement(PartUsage.class, () -> ModelConfigurationTestProjectData.PART_3_ID, part -> {
                    SysMLTestModel model = new SysMLTestModel(part.eResource());
                    Feature action = model.get(Feature.class, "Example::part3::partPD3::a12");
                    assertThat(action.getOwnedFeature()).extracting(Feature::getName).containsExactly("p1", "p2", "p3");
                    Feature p1 = model.get(Feature.class, "Example::part3::partPD3::a12::p1");
                    Feature p2 = model.get(Feature.class, "Example::part3::partPD3::a12::p2");
                    Feature p3 = model.get(Feature.class, "Example::part3::partPD3::a12::p3");
                    assertThat(p1.allRedefinedFeatures()).contains(
                            model.get(Feature.class, "Example::A1::p1"), model.get(Feature.class, "Example::A2::p11"));
                    assertThat(p2.allRedefinedFeatures()).contains(
                            model.get(Feature.class, "Example::A1::p2"), model.get(Feature.class, "Example::A2::p12"));
                    assertThat(p3.allRedefinedFeatures()).contains(model.get(Feature.class, "Example::A1::p3"));
                    MetamodelQueryElementService queryService = new MetamodelQueryElementService();
                    assertThat(action.getOwnedFeature()).allSatisfy(parameter -> {
                        assertThat(parameter).isInstanceOf(AttributeUsage.class);
                        assertThat(parameter.getOwningType()).isSameAs(action);
                    });
                    assertThat(queryService.getExpressionTextualRepresentation(queryService.getValueExpression(p2).orElseThrow())).isEqualTo("42");
                    assertThat(queryService.getValueExpression(p1)).isEmpty();
                    assertThat(queryService.getValueExpression(p3)).isEmpty();
                }))
                .thenCancel()
                .verify(Duration.ofSeconds(20));
    }

    private Flux<Object> subscribeToPart3ConfigurationTable(String filter) {
        String representationId = ModelConfigurationTestProjectData.PART_3_TABLE_ID + "?globalFilter=" + filter;
        TableEventInput input = new TableEventInput(UUID.randomUUID(), ModelConfigurationTestProjectData.EDITING_CONTEXT_ID,
                representationId);
        Flux<Object> flux = this.tableEventSubscriptionRunner.run(input).flux();
        TestTransaction.flagForCommit();
        TestTransaction.end();
        TestTransaction.start();
        return flux;
    }

    private void selectEnumerationValue(String editingContextId, String tableId, SelectCell cell, int optionIndex) {
        var input = new EditSelectCellInput(UUID.randomUUID(), editingContextId, tableId, tableId, cell.getId(), cell.getOptions().get(optionIndex).getId());
        GraphQLResult result = this.editSelectCellMutationRunner.run(input);
        assertThat(JsonPath.<String>read(result.data(), "$.data.editSelectCell.__typename")).isEqualTo("SuccessPayload");
    }
}
