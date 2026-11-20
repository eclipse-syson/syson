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

import org.eclipse.sirius.components.collaborative.dto.CreateRepresentationInput;
import org.eclipse.sirius.components.collaborative.tables.dto.EditSelectCellInput;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.graphql.tests.RepresentationDescriptionsQueryRunner;
import org.eclipse.sirius.components.tables.IconLabelCell;
import org.eclipse.sirius.components.tables.SelectCell;
import org.eclipse.sirius.components.tables.SelectCellOption;
import org.eclipse.sirius.components.tables.Table;
import org.eclipse.sirius.components.tables.tests.graphql.EditSelectCellMutationRunner;
import org.eclipse.sirius.web.tests.services.api.IGivenCreatedTableSubscription;
import org.eclipse.sirius.web.tests.services.api.IGivenInitialServerState;
import org.eclipse.syson.AbstractIntegrationTests;
import org.eclipse.syson.application.controller.editingcontext.checkers.SemanticCheckerService;
import org.eclipse.syson.application.data.ModelConfigurationTestProjectData;
import org.eclipse.syson.services.ContextualFeatureChain;
import org.eclipse.syson.services.SemanticRunnableFactory;
import org.eclipse.syson.sysml.EnumerationUsage;
import org.eclipse.syson.sysml.Expression;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureReferenceExpression;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.VariantMembership;
import org.eclipse.syson.sysml.metamodel.services.MetamodelQueryElementService;
import org.eclipse.syson.table.configurations.view.services.CTVQueryServices;
import org.eclipse.syson.tests.api.GivenSysONServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;
import reactor.test.StepVerifier;

/**
 * Checks variation Select cells using {@code /models/accessible-feature-chains/ccp-example.sysml}.
 * PD3.variantPart declares var1 and var2; part1 and part2 already select them through shorthand redefinitions.
 * PD1.partPD3 is an unconfigured occurrence of PD3, used to exercise the first local selection.
 *
 * @author Jerome Gout
 */
@Transactional
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class ConfigurationsTableVariationControllerIntegrationTests extends AbstractIntegrationTests {

    private static final String VARIANT_1 = "var1";

    private static final String VARIANT_2 = "var2";

    private static final String VARIATION_NAME = "variantPart";

    @Autowired
    private IGivenInitialServerState givenInitialServerState;

    @Autowired
    private RepresentationDescriptionsQueryRunner representationDescriptionsQueryRunner;

    @Autowired
    private IGivenCreatedTableSubscription givenCreatedTableSubscription;

    @Autowired
    private EditSelectCellMutationRunner editSelectCellMutationRunner;

    @Autowired
    private SemanticRunnableFactory semanticRunnableFactory;

    @Autowired
    private IObjectSearchService objectSearchService;

    @BeforeEach
    public void setUp() {
        this.givenInitialServerState.initialize();
    }

    /**
     * Starts without a local selection, then selects var1, var2 and var1 again. Variant-specific rows follow the
     * selection, the common attribute appears once, and only one local redefinition and selection remain.
     * The source variation and its variants are preserved; a selection is a subsetting, not a FeatureValue.
     *
     * <pre>
     * part def PD3 {
     *     variation part variantPart : AbstractVariant {
     *         variant part var1 : Var1;
     *         variant part var2 : Var2;
     *     }
     * }
     * // Table context: PD1.partPD3, declared as part partPD3 : PD3;
     * </pre>
     */
    @Test
    @GivenSysONServer({ ModelConfigurationTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN an unconfigured variation, WHEN selecting variants, THEN local subsetting and visible rows follow the selection")
    public void configureVariationWithoutLocalSelection() {
        String partId = ModelConfigurationTestProjectData.PART_PD3_ID;
        Flux<Object> flux = this.createTableSubscription(partId);
        var tableId = new AtomicReference<String>();
        var cell = new AtomicReference<SelectCell>();

        StepVerifier.create(flux)
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    tableId.set(table.getId());
                    cell.set(this.getVariationCell(table));
                    assertThat(cell.get().getOptions()).extracting(SelectCellOption::getLabel).containsExactly(VARIANT_1, VARIANT_2);
                    assertThat(cell.get().getOptions()).extracting(SelectCellOption::getId).doesNotHaveDuplicates();
                    assertThat(cell.get().getValue()).isEmpty();
                    assertThat(this.getRowLabels(table)).containsExactly(
                            "attr3_1", VARIATION_NAME, "variantPart.commonAttr",
                            "a1.p1.p1a1", "a1.p2.p2a1", "a1.p3.p3a1", "a2.p11.p12a1", "a2.p12.p12a1", "a12.p1.p1a1", "a12.p2.p2a1");
                }))
                .then(() -> this.selectVariant(tableId.get(), cell.get(), VARIANT_1))
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    cell.set(this.getVariationCell(table));
                    this.assertSelectedOption(cell.get(), VARIANT_1);
                    // THEN the common inherited attribute precedes the selected variant's attribute
                    assertThat(this.getRowLabels(table)).containsExactly(
                            "attr3_1", VARIATION_NAME, "variantPart.commonAttr", "variantPart.attrVar1",
                            "a1.p1.p1a1", "a1.p2.p2a1", "a1.p3.p3a1", "a2.p11.p12a1", "a2.p12.p12a1", "a12.p1.p1a1");
                }))
                .then(() -> this.selectVariant(tableId.get(), cell.get(), VARIANT_2))
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    cell.set(this.getVariationCell(table));
                    this.assertSelectedOption(cell.get(), VARIANT_2);
                    assertThat(this.getRowLabels(table)).containsExactly(
                            "attr3_1", VARIATION_NAME, "variantPart.commonAttr", "variantPart.attr1Var2", "variantPart.attr2Var2",
                            "a1.p1.p1a1", "a1.p2.p2a1", "a1.p3.p3a1", "a2.p11.p12a1", "a2.p12.p12a1");
                }))
                .then(() -> this.selectVariant(tableId.get(), cell.get(), VARIANT_1))
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    this.assertSelectedOption(this.getVariationCell(table), VARIANT_1);
                    assertThat(this.getRowLabels(table)).containsExactly(
                            "attr3_1", VARIATION_NAME, "variantPart.commonAttr", "variantPart.attrVar1",
                            "a1.p1.p1a1", "a1.p2.p2a1", "a1.p3.p3a1", "a2.p11.p12a1", "a2.p12.p12a1", "a12.p1.p1a1");
                }))
                .then(this.semanticChecker(partId).checkElement(PartUsage.class, () -> partId, part -> {
                    assertThat(part.getOwnedFeature()).singleElement().isSameAs(this.getLocalVariation(part));
                    this.assertSemanticSelection(part, VARIANT_1);
                    assertThat(this.getLocalVariation(part).getOwnedFeature()).isEmpty();
                }))
                .thenCancel()
                .verify(Duration.ofSeconds(20));
    }

    /**
     * Reads existing selections on nested PartUsage objects produced by {@code part :>>}, switches variants and
     * switches back. Only the active variant's parameters are displayed; saved local attributes and their values
     * must survive and reappear on return, without duplicate paths or selections.
     * Part1 owns attrVar1 = 10; part2 owns commonAttr = enum2, attr1Var2 = 20 and attr2Var2 = 30.
     */
    @ParameterizedTest
    @ValueSource(strings = { ModelConfigurationTestProjectData.PART_1_ID, ModelConfigurationTestProjectData.PART_2_ID })
    @GivenSysONServer({ ModelConfigurationTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN a locally selected variant, WHEN switching variants and back, THEN inactive parameters are hidden and saved values are preserved")
    public void replaceLocalVariantSelectionWithoutLosingConfiguredAttributes(String partId) {
        String initialVariant;
        String otherVariant;
        if (ModelConfigurationTestProjectData.PART_1_ID.equals(partId)) {
            initialVariant = VARIANT_1;
            otherVariant = VARIANT_2;
        } else {
            initialVariant = VARIANT_2;
            otherVariant = VARIANT_1;
        }
        Flux<Object> flux = this.createTableSubscription(partId);
        var tableId = new AtomicReference<String>();
        var targetObjectId = new AtomicReference<String>();
        var cell = new AtomicReference<SelectCell>();

        StepVerifier.create(flux)
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    // GIVEN the initial variant and its applicable parameters
                    tableId.set(table.getId());
                    cell.set(this.getVariationCell(table));
                    targetObjectId.set(cell.get().getTargetObjectId());
                    assertThat(cell.get().getOptions()).extracting(SelectCellOption::getLabel).containsExactly(VARIANT_1, VARIANT_2);
                    this.assertSelectedOption(cell.get(), initialVariant);
                    this.assertApplicableVariantRows(table, initialVariant);
                }))
                // WHEN selecting the other variant
                .then(() -> this.selectVariant(tableId.get(), cell.get(), otherVariant))
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    // THEN only its parameters are displayed and the local variation is reused
                    cell.set(this.getVariationCell(table));
                    this.assertSelectedOption(cell.get(), otherVariant);
                    assertThat(cell.get().getTargetObjectId()).isEqualTo(targetObjectId.get());
                    this.assertApplicableVariantRows(table, otherVariant);
                }))
                // WHEN switching back to the initial variant
                .then(() -> this.selectVariant(tableId.get(), cell.get(), initialVariant))
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    // THEN its applicable parameters are restored
                    var selectedCell = this.getVariationCell(table);
                    this.assertSelectedOption(selectedCell, initialVariant);
                    assertThat(selectedCell.getTargetObjectId()).isEqualTo(targetObjectId.get());
                    this.assertApplicableVariantRows(table, initialVariant);
                }))
                .then(this.semanticChecker(partId).checkElement(PartUsage.class, () -> partId, part -> {
                    // THEN the saved overrides and their values are preserved in the semantic model
                    this.assertSemanticSelection(part, initialVariant);
                    var localAttributes = this.getLocalVariation(part).getOwnedFeature();
                    MetamodelQueryElementService queryServices = new MetamodelQueryElementService();
                    if (VARIANT_1.equals(initialVariant)) {
                        assertThat(localAttributes).extracting(Feature::getName).containsExactly("attrVar1");
                        assertThat(queryServices.getValueExpression(localAttributes.getFirst())
                                .map(queryServices::getExpressionTextualRepresentation)).contains("10");
                    } else {
                        assertThat(localAttributes).extracting(Feature::getName).containsExactlyInAnyOrder("commonAttr", "attr1Var2", "attr2Var2");
                        assertThat(localAttributes).filteredOn(attribute -> !"commonAttr".equals(attribute.getName()))
                                .extracting(attribute -> queryServices.getExpressionTextualRepresentation(queryServices.getValueExpression(attribute).orElseThrow()))
                                .containsExactlyInAnyOrder("20", "30");
                        Feature commonAttribute = localAttributes.stream().filter(attribute -> "commonAttr".equals(attribute.getName())).findFirst().orElseThrow();
                        Expression value = new MetamodelQueryElementService().getValueExpression(commonAttribute).orElseThrow();
                        assertThat(value).isInstanceOf(FeatureReferenceExpression.class);
                        Feature literal = ((FeatureReferenceExpression) value).getReferent();
                        assertThat(literal).isInstanceOf(EnumerationUsage.class);
                        assertThat(literal.getName()).isEqualTo("enum2");
                        assertThat(literal.getOwningNamespace()).isIn(commonAttribute.getType());
                    }
                }))
                .thenCancel()
                .verify(Duration.ofSeconds(20));
    }

    /**
     * Rejects a resolved object outside the offered variants and an unresolved identifier, preserving the existing
     * var1 selection and its configured attribute. Validation must precede any semantic mutation.
     */
    @ParameterizedTest
    @ValueSource(strings = { ModelConfigurationTestProjectData.PACKAGE_ID, "unknown-variant-id" })
    @GivenSysONServer({ ModelConfigurationTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN a configured variation, WHEN selecting an unlisted candidate, THEN the configuration remains unchanged")
    public void rejectUnlistedVariantWithoutChangingTheConfiguration(String candidateId) {
        String partId = ModelConfigurationTestProjectData.PART_1_ID;
        Flux<Object> flux = this.createTableSubscription(partId);
        var tableId = new AtomicReference<String>();
        var cell = new AtomicReference<SelectCell>();

        StepVerifier.create(flux)
                .consumeNextWith(assertRefreshedTableThat(table -> {
                    tableId.set(table.getId());
                    cell.set(this.getVariationCell(table));
                    this.assertSelectedOption(cell.get(), VARIANT_1);
                }))
                .then(() -> {
                    var input = new EditSelectCellInput(UUID.randomUUID(), ModelConfigurationTestProjectData.EDITING_CONTEXT_ID,
                            tableId.get(), tableId.get(), cell.get().getId(), candidateId);
                    var result = this.editSelectCellMutationRunner.run(input);
                    assertThat(JsonPath.<String>read(result.data(), "$.data.editSelectCell.__typename")).isEqualTo("ErrorPayload");
                })
                .then(this.semanticChecker(partId).checkElement(PartUsage.class, () -> partId, part -> {
                    this.assertSemanticSelection(part, VARIANT_1);
                    var attributes = this.getLocalVariation(part).getOwnedFeature();
                    assertThat(attributes).extracting(Feature::getName).containsExactly("attrVar1");
                    MetamodelQueryElementService queryServices = new MetamodelQueryElementService();
                    assertThat(queryServices.getValueExpression(attributes.getFirst())
                            .map(queryServices::getExpressionTextualRepresentation)).contains("10");
                }))
                .thenCancel()
                .verify(Duration.ofSeconds(20));
    }

    private void assertApplicableVariantRows(Table table, String variant) {
        List<String> labels = this.getRowLabels(table);
        assertThat(labels).doesNotHaveDuplicates().contains("partPD3.variantPart.commonAttr");
        if (VARIANT_1.equals(variant)) {
            assertThat(labels).contains("partPD3.variantPart.attrVar1")
                    .doesNotContain("partPD3.variantPart.attr1Var2", "partPD3.variantPart.attr2Var2");
        } else {
            assertThat(labels).contains("partPD3.variantPart.attr1Var2", "partPD3.variantPart.attr2Var2")
                    .doesNotContain("partPD3.variantPart.attrVar1");
        }
    }

    private Flux<Object> createTableSubscription(String partId) {
        var descriptions = this.representationDescriptionsQueryRunner.run(Map.of(
                "editingContextId", ModelConfigurationTestProjectData.EDITING_CONTEXT_ID, "objectId", partId));
        List<String> descriptionIds = JsonPath.read(descriptions.data(),
                "$.data.viewer.editingContext.representationDescriptions.edges[?(@.node.label == 'Configurations Table View')].node.id");
        assertThat(descriptionIds).hasSize(1);
        var input = new CreateRepresentationInput(UUID.randomUUID(), ModelConfigurationTestProjectData.EDITING_CONTEXT_ID,
                descriptionIds.getFirst(), partId, "Variation configuration");
        // StepVerifier callbacks invoke blocking GraphQL mutations and semantic checks after receiving table events.
        return this.givenCreatedTableSubscription.createAndSubscribe(input).flux().publishOn(Schedulers.boundedElastic());
    }

    private SelectCell getVariationCell(Table table) {
        var lines = table.getLines().stream().filter(line -> line.getHeaderLabel().endsWith(VARIATION_NAME)).toList();
        assertThat(lines).hasSize(1);
        assertThat(lines.getFirst().getCells().getFirst()).isInstanceOf(SelectCell.class);
        assertThat(((IconLabelCell) lines.getFirst().getCells().get(1)).getValue()).isEmpty();
        return (SelectCell) lines.getFirst().getCells().getFirst();
    }

    private List<String> getRowLabels(Table table) {
        return table.getLines().stream().map(line -> line.getHeaderLabel().replace("^", "")).toList();
    }

    private void assertSelectedOption(SelectCell cell, String variantName) {
        var option = cell.getOptions().stream().filter(candidate -> variantName.equals(candidate.getLabel())).findFirst().orElseThrow();
        assertThat(cell.getValue()).isEqualTo(option.getId());
    }

    private void selectVariant(String tableId, SelectCell cell, String variantName) {
        var option = cell.getOptions().stream().filter(candidate -> variantName.equals(candidate.getLabel())).findFirst().orElseThrow();
        var input = new EditSelectCellInput(UUID.randomUUID(), ModelConfigurationTestProjectData.EDITING_CONTEXT_ID,
                tableId, tableId, cell.getId(), option.getId());
        var result = this.editSelectCellMutationRunner.run(input);
        assertThat(JsonPath.<String>read(result.data(), "$.data.editSelectCell.__typename")).isEqualTo("SuccessPayload");
    }

    private SemanticCheckerService semanticChecker(String partId) {
        return new SemanticCheckerService(this.semanticRunnableFactory, this.objectSearchService, ModelConfigurationTestProjectData.EDITING_CONTEXT_ID, partId);
    }

    private Feature getLocalVariation(PartUsage part) {
        List<ContextualFeatureChain> chains = new CTVQueryServices().getPaginatedConfigurableFeatureChains(part, "", null, "NEXT", 100).rows().stream()
                .map(ContextualFeatureChain.class::cast)
                .filter(chain -> VARIATION_NAME.equals(chain.features().getLast().getName())).toList();
        assertThat(chains).hasSize(1);
        return chains.getFirst().features().getLast();
    }

    private void assertSemanticSelection(PartUsage part, String variantName) {
        var variation = this.getLocalVariation(part);
        assertThat(variation.getOwnedRedefinition()).hasSize(1);
        var selections = variation.getOwnedSubsetting().stream()
                .filter(subsetting -> !(subsetting instanceof Redefinition) && !subsetting.isIsImplied()).toList();
        assertThat(selections).singleElement().satisfies(selection -> {
            assertThat(selection.getSubsettingFeature()).isSameAs(variation);
            assertThat(selection.getSubsettedFeature().getName()).isEqualTo(variantName);
            assertThat(selection.getSubsettedFeature().getOwningMembership()).isInstanceOf(VariantMembership.class);
        });
        assertThat(variation.getOwnedRelationship().stream().filter(FeatureValue.class::isInstance)).isEmpty();
        var source = variation.getOwnedRedefinition().getFirst().getRedefinedFeature();
        // Metamodel queries synthesize implicit subsettings; only explicit relationships can select a variant here.
        assertThat(source.getOwnedSubsetting().stream()
                .filter(subsetting -> !(subsetting instanceof Redefinition) && !subsetting.isIsImplied())).isEmpty();
        assertThat(source.getOwnedRelationship().stream()
                .filter(VariantMembership.class::isInstance)
                .map(VariantMembership.class::cast)
                .map(VariantMembership::getOwnedVariantUsage)
                .map(Feature::getName)).containsExactly(VARIANT_1, VARIANT_2);
    }
}
