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

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.emf.common.util.EList;
import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.sirius.components.collaborative.dto.CreateRepresentationInput;
import org.eclipse.sirius.components.collaborative.tables.TableEventInput;
import org.eclipse.sirius.components.core.api.IIdentityService;
import org.eclipse.sirius.components.collaborative.tables.dto.EditSelectCellInput;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.graphql.tests.ExecuteEditingContextFunctionSuccessPayload;
import org.eclipse.sirius.components.graphql.tests.RepresentationDescriptionsQueryRunner;
import org.eclipse.sirius.components.graphql.tests.api.GraphQLResult;
import org.eclipse.sirius.components.tables.Column;
import org.eclipse.sirius.components.tables.IconLabelCell;
import org.eclipse.sirius.components.tables.Line;
import org.eclipse.sirius.components.tables.Table;
import org.eclipse.sirius.components.tables.SelectCell;
import org.eclipse.sirius.components.tables.SelectCellOption;
import org.eclipse.sirius.components.tables.tests.graphql.EditSelectCellMutationRunner;
import org.eclipse.sirius.components.tables.tests.graphql.TableEventSubscriptionRunner;
import org.eclipse.sirius.web.application.document.services.LoadingReport;
import org.eclipse.sirius.web.application.document.services.api.ExternalResourceLoadingResult;
import org.eclipse.sirius.web.tests.services.api.IGivenCreatedTableSubscription;
import org.eclipse.sirius.web.tests.services.api.IGivenInitialServerState;
import org.eclipse.syson.AbstractIntegrationTests;
import org.eclipse.syson.application.controller.editingcontext.checkers.SemanticCheckerService;
import org.eclipse.syson.application.controllers.expressions.graphql.CreateExpressionMutationRunner;
import org.eclipse.syson.application.data.ModelConfigurationTestProjectData;
import org.eclipse.syson.application.imports.MutationInsertTextualSysMLv2DataRunner;
import org.eclipse.syson.services.ContextualFeatureChain;
import org.eclipse.syson.services.SemanticRunnableFactory;
import org.eclipse.syson.sysml.AttributeUsage;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.EnumerationDefinition;
import org.eclipse.syson.sysml.EnumerationUsage;
import org.eclipse.syson.sysml.Expression;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureTyping;
import org.eclipse.syson.sysml.OwningMembership;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.FeatureReferenceExpression;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.LiteralRational;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.PortUsage;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.dto.CreateExpressionInput;
import org.eclipse.syson.sysml.dto.CreateExpressionSuccessPayload;
import org.eclipse.syson.sysml.dto.InsertTextualSysMLv2Input;
import org.eclipse.syson.sysml.metamodel.services.MetamodelMutationElementService;
import org.eclipse.syson.sysml.metamodel.services.MetamodelQueryElementService;
import org.eclipse.syson.sysml.metamodel.services.data.SysMLTestModel;
import org.eclipse.syson.sysml.metamodel.services.redefine.FeatureChainRedefinitionResult;
import org.eclipse.syson.sysml.metamodel.services.textual.SysONTextSerializer;
import org.eclipse.syson.sysml.upload.SysMLExternalResourceLoaderService;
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
 * Creates a Configurations Table for {@code Package1::Example::part1}. This occurrence inherits {@code PD1}
 * and already selects variant {@code var1} through local part redefinitions.
 * Checks the columns, configurable paths and inherited values. Configuring {@code partPD2.attr2_1} keeps its row in
 * place, refreshes its cell and creates local redefinitions while preserving PD2's original attribute and default.
 * Opening tables creates no local redefinitions, and configuring part1 leaves another occurrence unchanged.
 * Also checks action parameter redefinitions using the persisted table on {@code Package1::Example::part3}.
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
    private EditSelectCellMutationRunner editSelectCellMutationRunner;

    @Autowired
    private TableEventSubscriptionRunner tableEventSubscriptionRunner;

    @Autowired
    private SemanticRunnableFactory semanticRunnableFactory;

    @Autowired
    private IObjectSearchService objectSearchService;

    @Autowired
    private IIdentityService identityService;

    @Autowired
    private MutationInsertTextualSysMLv2DataRunner insertTextRunner;

    @Autowired
    private SysMLExternalResourceLoaderService sysmlLoader;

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
                                "^attr1_1", "partPD2.attr2_1", "partPD3.^attr3_1", "partPD3.variantPart", "partPD3.variantPart.^commonAttr", "partPD3.variantPart.attrVar1",
                                "partPD3.^a1.^p1.p1a1", "partPD3.^a1.^p2.p2a1", "partPD3.^a1.^p3.p3a1", "partPD3.^a2.^p11.p12a1");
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
     * Checks the initial columns, declaration order and inherited values of part1's first page, excluding its inherited fixed formula.
     *
     * @param table
     *            the table rendered before any configuration
     */
    private void assertInitialTable(Table table) {
        assertThat(table.getColumns()).extracting(Column::getHeaderLabel).containsExactly("Value", "Inherited Value");
        // The inherited fixed formula attr1_2 is excluded; the local fixed value attrVar1 remains visible.
        assertThat(table.getLines()).extracting(Line::getHeaderLabel).containsExactly(
                "^attr1_1", "^partPD2.^attr2_1", "partPD3.^attr3_1", "partPD3.variantPart", "partPD3.variantPart.^commonAttr", "partPD3.variantPart.attrVar1",
                "partPD3.^a1.^p1.p1a1", "partPD3.^a1.^p2.p2a1", "partPD3.^a1.^p3.p3a1", "partPD3.^a2.^p11.p12a1");
        assertThat(table.getLines().subList(0, 3)).extracting(line -> ((CTVExpressionCell) line.getCells().getFirst()).value())
                .containsExactly("2", INHERITED_VALUE, "\"value31\"");
        assertThat(table.getLines().get(3).getCells().getFirst()).isInstanceOf(SelectCell.class);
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
            assertThat(((CTVExpressionCell) line.getCells().getFirst()).value()).isEqualTo(INHERITED_VALUE);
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
            PartUsage first = model.get(PartUsage.class, "Package1::Example::part1");
            PartDefinition definition = model.get(PartDefinition.class, "Package1::Example::PD1");
            Feature sourcePart = model.get(Feature.class, "Package1::Example::PD1::partPD2");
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
            PartUsage first = model.get(PartUsage.class, "Package1::Example::part1");
            Feature sourcePart = model.get(Feature.class, "Package1::Example::PD1::partPD2");
            Feature sourceAttribute = model.get(Feature.class, "Package1::Example::PD2::attr2_1");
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
            typing.setType(model.get(Type.class, "Package1::Example::PD1"));
            occurrenceId.set(this.identityService.getId(occurrence));
            return new ExecuteEditingContextFunctionSuccessPayload(input.id(), true);
        }).run();
        return occurrenceId.get();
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
                        // THEN part1 displays the inherited enum1 default before any local configuration.
                        assertThat(cell.get().getValue()).isEqualTo(cell.get().getOptions().getFirst().getId());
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

    @Test
    @GivenSysONServer({ ModelConfigurationTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN an inherited numeric enumeration default, WHEN choosing a literal in the table, THEN its value stays selected after export and reimport")
    public void selectsAnonymousEnumerationLiteralFromTable() {
        // GIVEN this model inserted in the fixture's Example package
        String editingContextId = ModelConfigurationTestProjectData.EDITING_CONTEXT_ID;
        String packageId = ModelConfigurationTestProjectData.PACKAGE_ID;
        InsertTextualSysMLv2Input modelInput = new InsertTextualSysMLv2Input(UUID.randomUUID(), editingContextId, packageId, """
                package Sizes {
                    private import ScalarValues::*;
                    enum def SizeChoice :> Real {
                        = 60.0;
                        = 70.0;
                    }
                    part def SizedPart {
                        attribute size : SizeChoice default = 60.0;
                    }
                    part sized : SizedPart;
                }
                """);
        GraphQLResult insertion = this.insertTextRunner.run(modelInput);
        assertThat(JsonPath.<String>read(insertion.data(), "$.data.insertTextualSysMLv2.__typename")).isEqualTo("SuccessPayload");
        AtomicReference<String> sizedId = new AtomicReference<>();
        this.semanticRunnableFactory.createQueryRunnable(editingContextId, (editingContext, input) -> {
            Element example = (Element) this.objectSearchService.getObject(editingContext, packageId).orElseThrow();
            PartUsage sized = new SysMLTestModel(example.eResource()).get(PartUsage.class, "Package1::Example::Sizes::sized");
            sizedId.set(this.identityService.getId(sized));
            return new ExecuteEditingContextFunctionSuccessPayload(input.id(), true);
        }).run();
        GraphQLResult descriptions = this.representationDescriptionsQueryRunner.run(Map.of("editingContextId", editingContextId, "objectId", sizedId.get()));
        List<String> tableDescriptionIds = JsonPath.read(descriptions.data(),
                "$.data.viewer.editingContext.representationDescriptions.edges[?(@.node.label == 'Configurations Table View')].node.id");
        assertThat(tableDescriptionIds).hasSize(1);
        CreateRepresentationInput tableInput = new CreateRepresentationInput(UUID.randomUUID(), editingContextId, tableDescriptionIds.getFirst(), sizedId.get(),
                "Anonymous enumeration configuration");
        Flux<Object> events = this.givenCreatedTableSubscription.createAndSubscribe(tableInput).flux();
        AtomicReference<EditSelectCellInput> selection = new AtomicReference<>();
        SemanticCheckerService checker = new SemanticCheckerService(this.semanticRunnableFactory, this.objectSearchService, editingContextId, sizedId.get());

        StepVerifier.create(events)
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    Line row = table.getLines().getFirst();
                    SelectCell value = (SelectCell) row.getCells().getFirst();
                    assertThat(value.getOptions()).extracting(SelectCellOption::getLabel).containsExactly("60.0", "70.0");
                    assertThat(value.getValue()).isEqualTo(value.getOptions().getFirst().getId());
                    selection.set(new EditSelectCellInput(UUID.randomUUID(), editingContextId, table.getId(), table.getId(), value.getId(),
                            value.getOptions().get(1).getId()));
                }))
                // WHEN selecting 70.0 through the table cell mutation
                .then(() -> {
                    GraphQLResult result = this.editSelectCellMutationRunner.run(selection.get());
                    assertThat(JsonPath.<String>read(result.data(), "$.data.editSelectCell.__typename")).isEqualTo("SuccessPayload");
                })
                // THEN the row displays the local choice and preserves the inherited numeric default
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    Line row = table.getLines().getFirst();
                    SelectCell value = (SelectCell) row.getCells().getFirst();
                    assertThat(value.getValue()).isEqualTo(selection.get().newValue());
                    assertThat(((IconLabelCell) row.getCells().get(1)).getValue()).isEqualTo("60.0");
                }))
                .then(checker.checkElement(PartUsage.class, sizedId::get, sized -> {
                    EnumerationDefinition sizeChoice = new SysMLTestModel(sized.eResource())
                            .get(EnumerationDefinition.class, "Package1::Example::Sizes::SizeChoice");
                    Feature size = sized.getOwnedFeature().getFirst();
                    MetamodelQueryElementService query = new MetamodelQueryElementService();
                    Expression expression = query.getValueExpression(size).orElseThrow();
                    // The local attribute owns a fresh numeric expression, leaving the member's expression in place.
                    assertThat(expression).isInstanceOfSatisfying(LiteralRational.class, literal -> assertThat(literal.getValue()).isEqualTo(70.0));
                    assertThat(query.getValueExpression(sizeChoice.getEnumeratedValue().get(1)).orElseThrow()).isNotSameAs(expression);
                    this.assertSelectionAfterExportAndReimport(sized);
                }))
                .thenCancel()
                .verify(Duration.ofSeconds(20));
    }

    /**
     * Opens a configuration table on the fixture's part occurrence and checks its first page in declaration order and value
     * cells. Then redefines an inherited nested attribute through the semantic mutation handler and checks that the
     * subscribed table replaces its row at the same index on the next refresh.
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
            Type context = model.get(Type.class, "Package1::Example::part1");
            Feature child = model.get(Feature.class, "Package1::Example::PD1::partPD2");
            Feature attribute = model.get(Feature.class, "Package1::Example::PD2::attr2_1");
            FeatureChainRedefinitionResult result = new MetamodelMutationElementService().redefineFeatureChain(context, List.of(child, attribute));
            assertThat(result.isSuccess()).as("Unexpected failure: %s", result.messages()).isTrue();
            return new ExecuteEditingContextFunctionSuccessPayload(eventInput.id(), true);
        });

        // THEN the first page displays configurable paths in declaration order with their local and inherited value cells
        StepVerifier.create(flux)
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    assertThat(table.getColumns()).extracting(Column::getHeaderLabel).containsExactly("Value", "Inherited Value");
                    assertThat(table.getLines()).extracting(Line::getHeaderLabel).containsExactly(
                            "^attr1_1", "^partPD2.^attr2_1", "partPD3.^attr3_1", "partPD3.variantPart",
                            "partPD3.variantPart.^commonAttr", "partPD3.variantPart.attrVar1",
                            "partPD3.^a1.^p1.p1a1", "partPD3.^a1.^p2.p2a1", "partPD3.^a1.^p3.p3a1", "partPD3.^a2.^p11.p12a1");
                    assertThat(table.getLines()).allSatisfy(line -> assertThat(line.getCells()).hasSize(2));
                    assertThat(table.getLines()).filteredOn(Line::getHeaderLabel, "^partPD2.^attr2_1").singleElement().satisfies(line -> {
                        assertThat(((CTVExpressionCell) line.getCells().getFirst()).value()).isEqualTo(INHERITED_VALUE);
                        assertThat(((IconLabelCell) line.getCells().get(1)).getValue()).isEqualTo("\"value21\"");
                    });
                    Line selectedVariation = table.getLines().get(3);
                    SelectCell variationCell = (SelectCell) selectedVariation.getCells().getFirst();
                    assertThat(variationCell.getOptions()).filteredOn(option -> option.getId().equals(variationCell.getValue()))
                            .extracting(SelectCellOption::getLabel).containsExactly("var1");
                    assertThat(((IconLabelCell) selectedVariation.getCells().get(1)).getValue()).isEmpty();
                }))
                .then(redefineFeatureChain)
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    // THEN the replacement remains at index 1 and every other row keeps its relative position
                    assertThat(table.getLines()).extracting(Line::getHeaderLabel).containsExactly(
                            "^attr1_1", "partPD2.attr2_1", "partPD3.^attr3_1", "partPD3.variantPart",
                            "partPD3.variantPart.^commonAttr", "partPD3.variantPart.attrVar1",
                            "partPD3.^a1.^p1.p1a1", "partPD3.^a1.^p2.p2a1", "partPD3.^a1.^p3.p3a1", "partPD3.^a2.^p11.p12a1");
                    Line replacement = table.getLines().get(1);
                    assertThat(replacement.getCells()).hasSize(2);
                    assertThat(((CTVExpressionCell) replacement.getCells().getFirst()).value()).isEmpty();
                    assertThat(((IconLabelCell) replacement.getCells().get(1)).getValue()).isEqualTo("\"value21\"");
                }))
                .thenCancel()
                .verify(Duration.ofSeconds(20));
    }

    /**
     * Opens part3's table, whose action and ports are already locally redefined, and redefines p1's inherited
     * attribute without assigning a value. The new local attribute and the existing p2 and p3 attributes remain
     * visible with empty values, and the action retains its three local ports.
     */
    @Test
    @GivenSysONServer({ ModelConfigurationTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN part3's local ports, WHEN redefining a1.p1.p1a1, THEN its attribute becomes local without an expression")
    public void redefinePortAttributeWithoutExpression() {
        // GIVEN the persisted table on part3, filtered to the attributes of a1's three local ports
        String editingContextId = ModelConfigurationTestProjectData.EDITING_CONTEXT_ID;
        Flux<Object> flux = this.subscribeToPart3ConfigurationTable("a1.");
        AtomicReference<CTVExpressionCell> selectedCell = new AtomicReference<>();
        SemanticCheckerService semanticChecker = new SemanticCheckerService(this.semanticRunnableFactory, this.objectSearchService,
                editingContextId, ModelConfigurationTestProjectData.PART_3_ID);

        StepVerifier.create(flux)
                // THEN p1's attribute is inherited while p2 and p3 already own their attribute redefinitions
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    assertThat(table.getId()).isEqualTo(ModelConfigurationTestProjectData.PART_3_TABLE_ID);
                    assertThat(table.getTargetObjectId()).isEqualTo(ModelConfigurationTestProjectData.PART_3_ID);
                    assertThat(table.getLines()).extracting(Line::getHeaderLabel).containsExactly(
                            "partPD3.a1.p1.^p1a1", "partPD3.a1.p2.p2a1", "partPD3.a1.p3.p3a1");
                    CTVExpressionCell cell = (CTVExpressionCell) table.getLines().getFirst().getCells().getFirst();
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
                // THEN all three attributes are local and their value cells remain empty
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    assertThat(table.getLines()).extracting(Line::getHeaderLabel).containsExactly(
                            "partPD3.a1.p1.p1a1", "partPD3.a1.p2.p2a1", "partPD3.a1.p3.p3a1");
                    assertThat(table.getLines()).allSatisfy(line ->
                            assertThat(((CTVExpressionCell) line.getCells().getFirst()).value()).isEmpty());
                }))
                // THEN the existing ports are preserved and p1 owns the new attribute redefinition without a value
                .then(semanticChecker.checkElement(PartUsage.class, () -> ModelConfigurationTestProjectData.PART_3_ID, part -> {
                    SysMLTestModel model = new SysMLTestModel(part.eResource());
                    Feature action = model.get(Feature.class, "Package1::Example::part3::partPD3::a1");
                    assertThat(action.getOwnedFeature()).extracting(Feature::getName).containsExactly("p1", "p2", "p3");
                    Feature p1 = model.get(Feature.class, "Package1::Example::part3::partPD3::a1::p1");
                    Feature p2 = model.get(Feature.class, "Package1::Example::part3::partPD3::a1::p2");
                    assertThat(p1.allRedefinedFeatures()).contains(model.get(Feature.class, "Package1::Example::A1::p1"));
                    assertThat(p2.allRedefinedFeatures()).contains(model.get(Feature.class, "Package1::Example::A1::p2"));
                    AttributeUsage attribute = model.get(AttributeUsage.class, "Package1::Example::part3::partPD3::a1::p1::p1a1");
                    assertThat(p1.getOwnedFeature()).containsExactly(attribute);
                    assertThat(attribute.allRedefinedFeatures()).contains(model.get(Feature.class, "Package1::Example::A1::p1::p1a1"));
                    MetamodelQueryElementService queryService = new MetamodelQueryElementService();
                    assertThat(queryService.getValueExpression(attribute)).isEmpty();
                    assertThat(action.getOwnedFeature()).allSatisfy(parameter -> {
                        assertThat(parameter).isInstanceOf(PortUsage.class);
                        assertThat(parameter.getOwningType()).isSameAs(action);
                        assertThat(queryService.getValueExpression(parameter)).isEmpty();
                    });
                }))
                .thenCancel()
                .verify(Duration.ofSeconds(20));
    }

    /**
     * Opens the configuration table on part3 and assigns 42 to partPD3.a12.p2.p2a1 through the expression mutation.
     * Multiple inheritance must materialize the complete positional signature: local p1 covers A1.p1 and A2.p11,
     * local p2 covers A1.p2 and A2.p12, and local p3 covers A1.p3. Their unselected attributes remain inherited,
     * and only the selected attribute must have the assigned value.
     */
    @Test
    @GivenSysONServer({ ModelConfigurationTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN a12 typed by A1 and A2, WHEN assigning a value to p2.p2a1, THEN all port positions are local and its attribute has the value")
    public void configureMultiplyTypedActionParameter() {
        // GIVEN the persisted table on part3 and both inherited port signatures of a12
        String editingContextId = ModelConfigurationTestProjectData.EDITING_CONTEXT_ID;
        Flux<Object> flux = this.subscribeToPart3ConfigurationTable("a12.");
        AtomicReference<CTVExpressionCell> selectedCell = new AtomicReference<>();
        SemanticCheckerService semanticChecker = new SemanticCheckerService(this.semanticRunnableFactory, this.objectSearchService,
                editingContextId, ModelConfigurationTestProjectData.PART_3_ID);

        StepVerifier.create(flux)
                // THEN the initial page displays all five inherited port attributes without local values
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    assertThat(table.getId()).isEqualTo(ModelConfigurationTestProjectData.PART_3_TABLE_ID);
                    assertThat(table.getTargetObjectId()).isEqualTo(ModelConfigurationTestProjectData.PART_3_ID);
                    assertThat(table.getLines()).extracting(Line::getHeaderLabel).containsExactly(
                            "partPD3.^a12.^p1.p1a1", "partPD3.^a12.^p2.p2a1", "partPD3.^a12.^p3.p3a1",
                            "partPD3.^a12.^p11.p12a1", "partPD3.^a12.^p12.p12a1");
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
                // THEN each port is local, its inherited attributes remain visible and p2a1 retains the assigned value
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    assertThat(table.getLines()).extracting(Line::getHeaderLabel).containsExactly(
                            "partPD3.a12.p1.^p1a1", "partPD3.a12.p1.^p12a1",
                            "partPD3.a12.p2.p2a1", "partPD3.a12.p2.^p12a1", "partPD3.a12.p3.^p3a1");
                    assertThat(table.getLines()).extracting(line -> ((CTVExpressionCell) line.getCells().getFirst()).value())
                            .containsExactly("", "", "42", "", "");
                }))
                // THEN all five source ports are covered by local redefinitions and only p2's local attribute owns a value
                .then(semanticChecker.checkElement(PartUsage.class, () -> ModelConfigurationTestProjectData.PART_3_ID, part -> {
                    SysMLTestModel model = new SysMLTestModel(part.eResource());
                    Feature action = model.get(Feature.class, "Package1::Example::part3::partPD3::a12");
                    assertThat(action.getOwnedFeature()).extracting(Feature::getName).containsExactly("p1", "p2", "p3");
                    Feature p1 = model.get(Feature.class, "Package1::Example::part3::partPD3::a12::p1");
                    Feature p2 = model.get(Feature.class, "Package1::Example::part3::partPD3::a12::p2");
                    Feature p3 = model.get(Feature.class, "Package1::Example::part3::partPD3::a12::p3");
                    assertThat(p1.allRedefinedFeatures()).contains(
                            model.get(Feature.class, "Package1::Example::A1::p1"), model.get(Feature.class, "Package1::Example::A2::p11"));
                    assertThat(p2.allRedefinedFeatures()).contains(
                            model.get(Feature.class, "Package1::Example::A1::p2"), model.get(Feature.class, "Package1::Example::A2::p12"));
                    assertThat(p3.allRedefinedFeatures()).contains(model.get(Feature.class, "Package1::Example::A1::p3"));
                    MetamodelQueryElementService queryService = new MetamodelQueryElementService();
                    assertThat(action.getOwnedFeature()).allSatisfy(parameter -> {
                        assertThat(parameter).isInstanceOf(PortUsage.class);
                        assertThat(parameter.getOwningType()).isSameAs(action);
                    });
                    AttributeUsage attribute = model.get(AttributeUsage.class, "Package1::Example::part3::partPD3::a12::p2::p2a1");
                    assertThat(p2.getOwnedFeature()).containsExactly(attribute);
                    assertThat(attribute.allRedefinedFeatures()).contains(model.get(Feature.class, "Package1::Example::A1::p2::p2a1"));
                    assertThat(queryService.getExpressionTextualRepresentation(queryService.getValueExpression(attribute).orElseThrow())).isEqualTo("42");
                    assertThat(queryService.getValueExpression(p2)).isEmpty();
                    assertThat(queryService.getValueExpression(p1)).isEmpty();
                    assertThat(queryService.getValueExpression(p3)).isEmpty();
                }))
                .thenCancel()
                .verify(Duration.ofSeconds(20));
    }

    private void assertSelectionAfterExportAndReimport(PartUsage sized) {
        // WHEN exporting the Sizes package to SysML text and loading it under the root namespace
        String exported = new SysONTextSerializer().serialize(sized.getOwningNamespace());
        assertThat(exported).contains("default = 70.0");
        ResourceSet resourceSet = sized.eResource().getResourceSet();
        ByteArrayInputStream contents = new ByteArrayInputStream(exported.getBytes(StandardCharsets.UTF_8));
        ExternalResourceLoadingResult reloaded = this.sysmlLoader
                .getResource(contents, URI.createURI("memory:/configuration-roundtrip.sysml"), resourceSet, false)
                .orElseThrow();
        try {
            // THEN the reloaded table query still resolves the second member and displays the inherited default
            assertThat(((LoadingReport) reloaded.loadingReport()).content()).isEmpty();
            SysMLTestModel model = new SysMLTestModel(reloaded.resource());
            PartUsage reloadedSized = model.get(PartUsage.class, "Sizes::sized");
            EnumerationDefinition sizeChoice = model.get(EnumerationDefinition.class, "Sizes::SizeChoice");
            ContextualFeatureChain chain = new ContextualFeatureChain(reloadedSized, List.of(reloadedSized.getOwnedFeature().getFirst()));
            CTVQueryServices query = new CTVQueryServices();
            assertThat(query.isEnumerationSelectableFeatureChain(chain)).isTrue();
            assertThat(query.getEnumerationValue(chain)).isSameAs(sizeChoice.getEnumeratedValue().get(1));
            assertThat(query.getInheritedFeatureChainValue(chain)).isEqualTo("60.0");
        } finally {
            resourceSet.getResources().remove(reloaded.resource());
        }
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
