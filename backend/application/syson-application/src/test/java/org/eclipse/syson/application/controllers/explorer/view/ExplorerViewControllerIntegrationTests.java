/*******************************************************************************
 * Copyright (c) 2025, 2026 Obeo.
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
package org.eclipse.syson.application.controllers.explorer.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.sirius.components.trees.tests.TreeEventPayloadConsumer.assertRefreshedTreeThat;

import com.jayway.jsonpath.JsonPath;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.sirius.components.collaborative.dto.CreateChildInput;
import org.eclipse.sirius.components.collaborative.dto.CreateChildSuccessPayload;
import org.eclipse.sirius.components.core.api.ErrorPayload;
import org.eclipse.sirius.components.core.api.IIdentityService;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.core.api.SuccessPayload;
import org.eclipse.sirius.components.datatree.DataTree;
import org.eclipse.sirius.components.emf.ResourceMetadataAdapter;
import org.eclipse.sirius.components.emf.services.JSONResourceFactory;
import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.sirius.components.graphql.tests.ExecuteEditingContextFunctionInput;
import org.eclipse.sirius.components.graphql.tests.ExecuteEditingContextFunctionSuccessPayload;
import org.eclipse.sirius.components.graphql.tests.RepresentationDescriptionsQueryRunner;
import org.eclipse.sirius.components.graphql.tests.api.GraphQLResult;
import org.eclipse.sirius.components.graphql.tests.api.IExecuteEditingContextFunctionRunner;
import org.eclipse.sirius.components.graphql.tests.api.IGraphQLRequestor;
import org.eclipse.sirius.components.representations.Message;
import org.eclipse.sirius.components.representations.MessageLevel;
import org.eclipse.sirius.components.trees.Tree;
import org.eclipse.sirius.components.trees.TreeItem;
import org.eclipse.sirius.components.trees.tests.graphql.InitialDirectEditTreeItemLabelQueryRunner;
import org.eclipse.sirius.components.trees.tests.graphql.TreeFiltersQueryRunner;
import org.eclipse.sirius.components.trees.tests.graphql.TreeItemPaletteExecutor;
import org.eclipse.sirius.web.application.document.services.LoadingReport;
import org.eclipse.sirius.web.application.document.services.api.ExternalResourceLoadingResult;
import org.eclipse.sirius.web.application.views.explorer.ExplorerEventInput;
import org.eclipse.sirius.web.application.views.explorer.services.ExplorerTreeItemContextMenuEntryProvider;
import org.eclipse.sirius.web.tests.graphql.CreateChildMutationRunner;
import org.eclipse.sirius.web.tests.graphql.TreeImpactAnalysisReportQueryRunner;
import org.eclipse.sirius.web.tests.services.api.IGivenInitialServerState;
import org.eclipse.sirius.web.tests.services.explorer.ExplorerEventSubscriptionRunner;
import org.eclipse.sirius.web.tests.services.representation.RepresentationIdBuilder;
import org.eclipse.syson.AbstractIntegrationTests;
import org.eclipse.syson.application.data.ExplorerViewDirectEditTestProjectData;
import org.eclipse.syson.application.data.GeneralViewEmptyTestProjectData;
import org.eclipse.syson.application.data.GeneralViewItemAndAttributeProjectData;
import org.eclipse.syson.application.data.ProjectWithLibraryDependencyContainingLibraryPackageTestProjectData;
import org.eclipse.syson.application.data.WithUserLibrariesTestProjectData;
import org.eclipse.syson.services.SemanticRunnableFactory;
import org.eclipse.syson.sysml.ConcernUsage;
import org.eclipse.syson.sysml.ConstraintUsage;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FeatureValue;
import org.eclipse.syson.sysml.FramedConcernMembership;
import org.eclipse.syson.sysml.LibraryPackage;
import org.eclipse.syson.sysml.Namespace;
import org.eclipse.syson.sysml.Package;
import org.eclipse.syson.sysml.Redefinition;
import org.eclipse.syson.sysml.RequirementConstraintMembership;
import org.eclipse.syson.sysml.Subsetting;
import org.eclipse.syson.sysml.SysmlPackage;
import org.eclipse.syson.sysml.metamodel.helper.EMFUtils;
import org.eclipse.syson.sysml.upload.SysMLExternalResourceLoaderService;
import org.eclipse.syson.tests.api.GivenSysONServer;
import org.eclipse.syson.tree.explorer.filters.SysONTreeFilterConstants;
import org.eclipse.syson.tree.explorer.fragments.LibrariesDirectory;
import org.eclipse.syson.tree.explorer.fragments.UserLibrariesDirectory;
import org.eclipse.syson.tree.explorer.view.SysONTreeViewDescriptionProvider;
import org.eclipse.syson.tree.explorer.view.menu.context.SysONExplorerTreeItemContextMenuEntryProvider;
import org.junit.jupiter.api.BeforeEach;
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
 * Integration tests of the Explorer view.
 *
 * @author arichard
 */
@Transactional
@SuppressWarnings("checkstyle:MultipleStringLiterals")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class ExplorerViewControllerIntegrationTests extends AbstractIntegrationTests {

    /**
     * Record used to contain both a way to find a tree item and some predicate to validate on said tree item in order
     * to simplify the design of some advanced tests.
     *
     * @author arichard
     */
    private record TreeItemMatcher(Function<Tree, TreeItem> treeItemFinder, Predicate<TreeItem> treeItemPredicate) {
    }

    private final TreeItemMatcher view1GV = new TreeItemMatcher(
            tree -> tree.getChildren().get(0).getChildren().get(0).getChildren().get(2),
            treeItem -> treeItem.getLabel().toString().equals("view1 [GeneralView]"));

    private final TreeItemMatcher view2AFV = new TreeItemMatcher(
            tree -> tree.getChildren().get(0).getChildren().get(0).getChildren().get(3),
            treeItem -> treeItem.getLabel().toString().equals("view2 [ActionFlowView]"));

    private final TreeItemMatcher view3STV = new TreeItemMatcher(
            tree -> tree.getChildren().get(0).getChildren().get(0).getChildren().get(4),
            treeItem -> treeItem.getLabel().toString().equals("view3 [StateTransitionView]"));

    private final TreeItemMatcher view4IV = new TreeItemMatcher(
            tree -> tree.getChildren().get(0).getChildren().get(0).getChildren().get(1).getChildren().get(1),
            treeItem -> treeItem.getLabel().toString().equals("view4 [InterconnectionView]"));

    private final TreeItemMatcher req1RU = new TreeItemMatcher(
            tree -> tree.getChildren().get(0).getChildren().get(1).getChildren().get(1),
            treeItem -> treeItem.getLabel().toString().equals("<Req1> requirement1"));

    private final TreeItemMatcher req2RU = new TreeItemMatcher(
            tree -> tree.getChildren().get(0).getChildren().get(1).getChildren().get(2),
            treeItem -> treeItem.getLabel().toString().equals("<Req2> "));

    private final TreeItemMatcher req3RU = new TreeItemMatcher(
            tree -> tree.getChildren().get(0).getChildren().get(1).getChildren().get(3),
            treeItem -> treeItem.getLabel().toString().startsWith("<Req3>"));

    private final TreeItemMatcher userLibraryPackageRW = new TreeItemMatcher(
            tree -> this.findTreeItem(tree, WithUserLibrariesTestProjectData.SemanticIds.RW_USER_LIBRARY_PACKAGE_ID).orElseThrow(),
            treeItem -> treeItem.getLabel().toString().equals("Package2"));

    private final TreeItemMatcher userLibraryPackageRO = new TreeItemMatcher(
            tree -> this.findTreeItem(tree, WithUserLibrariesTestProjectData.SemanticIds.RO_USER_LIBRARY_PACKAGE_ID).orElseThrow(),
            treeItem -> treeItem.getLabel().toString().equals("Package3"));

    private final TreeItemMatcher view1GVRepresentation = new TreeItemMatcher(
            tree -> tree.getChildren().get(0).getChildren().get(0).getChildren().get(2).getChildren().get(0),
            treeItem -> treeItem.getLabel().toString().equals("view1"));

    @Autowired
    private IGivenInitialServerState givenInitialServerState;

    @Autowired
    private IIdentityService identityService;

    @Autowired
    private IObjectSearchService objectSearchService;

    @Autowired
    private ExplorerEventSubscriptionRunner treeEventSubscriptionRunner;

    @Autowired
    private InitialDirectEditTreeItemLabelQueryRunner initialDirectEditTreeItemLabelQueryRunner;

    @Autowired
    private RepresentationDescriptionsQueryRunner representationDescriptionsQueryRunner;

    @Autowired
    private RepresentationIdBuilder representationIdBuilder;

    @Autowired
    private SysONTreeViewDescriptionProvider sysONTreeViewDescriptionProvider;

    @Autowired
    private TreeFiltersQueryRunner treeFiltersQueryRunner;

    @Autowired
    private CreateChildMutationRunner createChildMutationRunner;

    @Autowired
    private TreeItemPaletteExecutor treeItemPaletteExecutor;

    @Autowired
    private TreeImpactAnalysisReportQueryRunner treeImpactAnalysisReportQueryRunner;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private IGraphQLRequestor graphQLRequestor;

    @Autowired
    private IExecuteEditingContextFunctionRunner executeEditingContextFunctionRunner;

    @Autowired
    private SemanticRunnableFactory semanticRunnableFactory;

    @Autowired
    private SysMLExternalResourceLoaderService externalResourceLoader;

    @BeforeEach
    public void beforeEach() {
        this.givenInitialServerState.initialize();
    }

    /**
     * Previews deletion of action a0, which is subsetted by action a1. The report lists both removals while the model
     * remains intact. Confirming the deletion removes a0 and the subsetting while preserving a1.
     */
    @DisplayName("GIVEN two actions linked by a subsetting, WHEN deletion is previewed and confirmed, THEN the report shows both removals and only confirmation applies them")
    @GivenSysONServer({ GeneralViewItemAndAttributeProjectData.SCRIPT_PATH })
    @Test
    public void testDeleteWithImpactAnalysis() {
        // GIVEN an Explorer showing action a1 and the action a0 that it subsets
        String editingContextId = GeneralViewItemAndAttributeProjectData.EDITING_CONTEXT_ID;
        String targetId = GeneralViewItemAndAttributeProjectData.SemanticIds.A0_ID;
        String sourceId = GeneralViewItemAndAttributeProjectData.SemanticIds.A1_ID;
        String subsettingId = GeneralViewItemAndAttributeProjectData.SemanticIds.A1_SUBSETS_A0_ID;
        List<String> expandedIds = this.getAllTreeItemIds(editingContextId);
        List<String> activeFilters = List.of(SysONTreeFilterConstants.HIDE_ROOT_NAMESPACES_ID, SysONTreeFilterConstants.HIDE_MEMBERSHIPS_TREE_ITEM_FILTER_ID);
        String treeId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONTreeViewDescriptionProvider.getDescriptionId(), expandedIds, activeFilters);
        ExplorerEventInput eventInput = new ExplorerEventInput(UUID.randomUUID(), editingContextId, treeId);
        Flux<?> treeFlux = this.treeEventSubscriptionRunner.run(eventInput).flux();

        Runnable previewDeletion = () -> {
            // WHEN the impact analysis of deleting the target is requested
            this.treeItemPaletteExecutor.execute(editingContextId, treeId, targetId)
                    .hasPaletteEntriesIds(entries -> assertThat(entries).contains(SysONExplorerTreeItemContextMenuEntryProvider.DELETE_WITH_IMPACT_ANALYSIS_MENU_ENTRY_ID));
            Map<String, Object> variables = Map.of(
                    "editingContextId", editingContextId,
                    "representationId", treeId,
                    "treeItemId", targetId,
                    "menuEntryId", SysONExplorerTreeItemContextMenuEntryProvider.DELETE_WITH_IMPACT_ANALYSIS_MENU_ENTRY_ID);
            GraphQLResult result = this.treeImpactAnalysisReportQueryRunner.run(variables);

            // THEN the report shows removal of a0 from its package and removal of the subsetting from a1
            String reportPath = "$.data.viewer.editingContext.representation.description.treeImpactAnalysisReport";
            List<String> additionalReports = JsonPath.read(result.data(), reportPath + ".additionalReports");
            assertThat(additionalReports).isEmpty();
            DataTree impactTree = this.objectMapper.convertValue(JsonPath.parse(result.data()).read(reportPath + ".impactTree"), DataTree.class);
            // The report describes the removal of the OwningMembership containing a0.
            assertThat(impactTree.nodes()).as("Removal of a0 from RootPackage").anySatisfy(node -> {
                assertThat(node.parentId()).isEqualTo(GeneralViewItemAndAttributeProjectData.SemanticIds.ROOTPACKAGE_ID);
                assertThat(node.label().toString()).isEqualTo("ownedRelationship: OwningMembership (a0)");
                assertThat(node.iconURLs()).anyMatch(icon -> icon.endsWith("/OwningMembership.svg"));
                assertThat(node.endIconsURLs().stream().flatMap(List::stream)).anyMatch(icon -> icon.endsWith("FeatureDeletion.svg"));
            });
            assertThat(impactTree.nodes()).as("Removal of the subsetting from a1").anySatisfy(node -> {
                assertThat(node.parentId()).isEqualTo(sourceId);
                assertThat(node.label().toString()).startsWith("ownedRelationship: Subsetting");
                assertThat(node.endIconsURLs().stream().flatMap(List::stream)).anyMatch(icon -> icon.endsWith("FeatureDeletion.svg"));
            });
        };

        Runnable checkPreviewPreservesModel = this.semanticRunnableFactory.createQueryRunnable(editingContextId, (editingContext, input) -> {
            // THEN the preview has restored both actions and their subsetting
            Object target = this.objectSearchService.getObject(editingContext, targetId).orElseThrow();
            Object source = this.objectSearchService.getObject(editingContext, sourceId).orElseThrow();
            Subsetting subsetting = (Subsetting) this.objectSearchService.getObject(editingContext, subsettingId).orElseThrow();
            assertThat(subsetting.getSubsettingFeature()).isSameAs(source);
            assertThat(subsetting.getSubsettedFeature()).isSameAs(target);
            return new ExecuteEditingContextFunctionSuccessPayload(input.id(), target);
        });

        Runnable checkConfirmedDeletion = this.semanticRunnableFactory.createQueryRunnable(editingContextId, (editingContext, input) -> {
            // THEN the target and the subsetting are gone while the source action remains
            assertThat(this.objectSearchService.getObject(editingContext, targetId)).isEmpty();
            assertThat(this.objectSearchService.getObject(editingContext, subsettingId)).isEmpty();
            Object source = this.objectSearchService.getObject(editingContext, sourceId).orElseThrow();
            return new ExecuteEditingContextFunctionSuccessPayload(input.id(), source);
        });

        // Commit the fixture's diagram migration before the isolated database cleanup runs after the test.
        TestTransaction.flagForCommit();
        TestTransaction.end();

        StepVerifier.create(treeFlux)
                // GIVEN both actions are visible in the initial Explorer tree
                .consumeNextWith(assertRefreshedTreeThat(tree -> {
                    assertThat(this.findTreeItem(tree, targetId)).isPresent();
                    assertThat(this.findTreeItem(tree, sourceId)).isPresent();
                }))
                // WHEN deletion is previewed, THEN the report shows both removals and the semantic model is preserved
                .then(previewDeletion)
                .then(checkPreviewPreservesModel)
                // WHEN deletion is confirmed, THEN the explorer and semantic model reflect the deletion
                .then(() -> this.confirmDeletionWithImpactAnalysis(editingContextId, treeId, targetId))
                .consumeNextWith(assertRefreshedTreeThat(tree -> {
                    assertThat(this.findTreeItem(tree, targetId)).isEmpty();
                    assertThat(this.findTreeItem(tree, sourceId)).isPresent();
                }))
                .then(checkConfirmedDeletion)
                .thenCancel()
                .verify(Duration.ofSeconds(30));
    }

    @Test
    @GivenSysONServer({ GeneralViewItemAndAttributeProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN a local parameter with a value, WHEN its deletion preview is dismissed and then confirmed, THEN the explorer only clears it on confirmation")
    public void previewAndConfirmParameterClearing() {
        // GIVEN this action signature, nested in the project's writable package for the Explorer operation.
        String model = """
                package DeleteScenario {
                    action def Parent {
                        in ref p1;
                        in ref p2;
                        in ref p3;
                    }
                    action def Child :> Parent {
                        in ref localFirst;
                        in ref <m> localMiddle = 42;
                        in ref localLast redefines Parent::p3;
                    }
                }
                """;
        String editingContextId = GeneralViewItemAndAttributeProjectData.EDITING_CONTEXT_ID;
        TestTransaction.flagForCommit();
        TestTransaction.end();
        AtomicReference<String> localMiddleId = new AtomicReference<>();
        AtomicReference<List<String>> originalSlots = new AtomicReference<>();
        AtomicReference<String> localLastRedefinitionId = new AtomicReference<>();
        AtomicReference<String> localMiddleValueId = new AtomicReference<>();
        this.semanticRunnableFactory.createMutationRunnable(editingContextId, (editingContext, input) -> {
            ResourceSet resources = ((IEMFEditingContext) editingContext).getDomain().getResourceSet();
            ExternalResourceLoadingResult imported = this.externalResourceLoader.getResource(
                    new ByteArrayInputStream(model.getBytes(StandardCharsets.UTF_8)), URI.createURI("upload:/deletion-preview.sysml"), resources, false).orElseThrow();
            assertThat(((LoadingReport) imported.loadingReport()).content()).isEmpty();
            Package parent = (Package) this.objectSearchService.getObject(editingContext, GeneralViewItemAndAttributeProjectData.SemanticIds.ROOTPACKAGE_ID).orElseThrow();
            Package deleteScenario = EMFUtils.allContainedObjectOfType(imported.resource(), Package.class).findFirst().orElseThrow();
            parent.getOwnedRelationship().add(deleteScenario.getOwningMembership());
            resources.getResources().remove(imported.resource());
            Feature localMiddle = EMFUtils.allContainedObjectOfType(deleteScenario, Feature.class)
                    .filter(feature -> "localMiddle".equals(feature.getDeclaredName())).findFirst().orElseThrow();
            List<Feature> slots = localMiddle.getOwningType().getOwnedFeature();
            localMiddleId.set(this.identityService.getId(localMiddle));
            originalSlots.set(slots.stream().map(this.identityService::getId).toList());
            localLastRedefinitionId.set(this.identityService.getId(slots.getLast().getOwnedRedefinition().getFirst()));
            FeatureValue localMiddleValue = localMiddle.getOwnedRelationship().stream().filter(FeatureValue.class::isInstance).map(FeatureValue.class::cast).findFirst().orElseThrow();
            localMiddleValueId.set(this.identityService.getId(localMiddleValue));
            return new ExecuteEditingContextFunctionSuccessPayload(input.id(), deleteScenario);
        }).run();

        List<String> filters = List.of(SysONTreeFilterConstants.HIDE_ROOT_NAMESPACES_ID, SysONTreeFilterConstants.HIDE_MEMBERSHIPS_TREE_ITEM_FILTER_ID);
        String treeId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONTreeViewDescriptionProvider.getDescriptionId(), this.getAllTreeItemIds(editingContextId), filters);
        ExplorerEventInput event = new ExplorerEventInput(UUID.randomUUID(), editingContextId, treeId);
        Map<String, Object> variables = Map.of("editingContextId", editingContextId, "representationId", treeId, "treeItemId", localMiddleId.get(),
                "menuEntryId", SysONExplorerTreeItemContextMenuEntryProvider.DELETE_WITH_IMPACT_ANALYSIS_MENU_ENTRY_ID);
        Runnable preview = () -> {
            GraphQLResult result = this.treeImpactAnalysisReportQueryRunner.run(variables);
            String report = "$.data.viewer.editingContext.representation.description.treeImpactAnalysisReport";
            int modified = JsonPath.read(result.data(), report + ".nbElementModified");
            int deleted = JsonPath.read(result.data(), report + ".nbElementDeleted");
            assertThat(modified).isPositive();
            assertThat(deleted).isPositive();
        };
        Consumer<Boolean> assertState = cleared -> this.semanticRunnableFactory.createQueryRunnable(editingContextId, (editingContext, input) -> {
            Feature localMiddle = (Feature) this.objectSearchService.getObject(editingContext, localMiddleId.get()).orElseThrow();
            List<Feature> slots = localMiddle.getOwningType().getOwnedFeature();
            assertThat(slots).extracting(this.identityService::getId).containsExactlyElementsOf(originalSlots.get());
            Redefinition localLastRedefinition = slots.getLast().getOwnedRedefinition().getFirst();
            assertThat(this.identityService.getId(localLastRedefinition)).isEqualTo(localLastRedefinitionId.get());
            assertThat(localLastRedefinition.getRedefinedFeature().getDeclaredName()).isEqualTo("p3");
            if (cleared) {
                assertThat(localMiddle.getDeclaredName()).isNull();
                assertThat(localMiddle.getDeclaredShortName()).isNull();
            } else {
                assertThat(localMiddle.getDeclaredName()).isEqualTo("localMiddle");
                assertThat(localMiddle.getDeclaredShortName()).isEqualTo("m");
            }
            assertThat(this.objectSearchService.getObject(editingContext, localMiddleValueId.get()).isEmpty()).isEqualTo(cleared);
            return new ExecuteEditingContextFunctionSuccessPayload(input.id(), localMiddle);
        }).run();

        StepVerifier.create(this.treeEventSubscriptionRunner.run(event).flux())
                .consumeNextWith(assertRefreshedTreeThat(tree -> assertThat(this.findTreeItem(tree, localMiddleId.get())).isPresent()))
                // WHEN the user previews and dismisses without executing, THEN names, value, links and slots are intact.
                .then(preview)
                .then(() -> assertState.accept(false))
                // WHEN the user previews again and confirms, THEN the original slot remains and only local data is cleared.
                .then(preview)
                .then(() -> assertState.accept(false))
                .then(() -> this.confirmDeletionWithImpactAnalysis(editingContextId, treeId, localMiddleId.get()))
                .consumeNextWith(assertRefreshedTreeThat(tree -> assertThat(this.findTreeItem(tree, localMiddleId.get())).isPresent()))
                .then(() -> assertState.accept(true))
                .thenCancel()
                .verify(Duration.ofSeconds(30));
    }

    @Test
    @GivenSysONServer({ GeneralViewEmptyTestProjectData.SCRIPT_PATH })
    @DisplayName("GIVEN a redefinition chain, WHEN intermediate deletion is previewed twice and confirmed, THEN previews restore the original relationship and confirmation retargets it")
    public void previewAndConfirmRedefinitionRedirection() {
        // GIVEN this SysML model, imported into the Explorer's editing context:
        String model = """
                package Model {
                    part def Base {
                        part a;
                    }
                    part def Middle :> Base {
                        part b redefines a;
                    }
                    part def Leaf :> Middle {
                        part c redefines b;
                    }
                }
                """;
        String editingContextId = GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID;
        // Commit the fixture's migration before importing through the editing-context event processor.
        TestTransaction.flagForCommit();
        TestTransaction.end();
        Map<String, Feature> features = this.importFeatures(editingContextId, model);
        Feature base = features.get("a");
        Feature intermediate = features.get("b");
        Feature leaf = features.get("c");
        Redefinition original = leaf.getOwnedRedefinition().getFirst();
        assertThat(original.getRedefinedFeature()).isSameAs(intermediate);
        String baseId = this.identityService.getId(base);
        String targetId = this.identityService.getId(intermediate);
        String leafId = this.identityService.getId(leaf);
        String relationshipId = this.identityService.getId(original);
        List<String> expandedIds = this.getAllTreeItemIds(editingContextId);
        List<String> activeFilters = List.of(SysONTreeFilterConstants.HIDE_ROOT_NAMESPACES_ID, SysONTreeFilterConstants.HIDE_MEMBERSHIPS_TREE_ITEM_FILTER_ID);
        String treeId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONTreeViewDescriptionProvider.getDescriptionId(), expandedIds, activeFilters);
        Flux<?> treeFlux = this.treeEventSubscriptionRunner.run(new ExplorerEventInput(UUID.randomUUID(), editingContextId, treeId)).flux();

        Runnable previewDeletion = () -> {
            // WHEN previewing deletion of b, THEN its incoming redefinition has exactly one change from b to a, without an additional deletion.
            GraphQLResult result = this.treeImpactAnalysisReportQueryRunner.run(Map.of(
                    "editingContextId", editingContextId,
                    "representationId", treeId,
                    "treeItemId", targetId,
                    "menuEntryId", SysONExplorerTreeItemContextMenuEntryProvider.DELETE_WITH_IMPACT_ANALYSIS_MENU_ENTRY_ID));
            String reportPath = "$.data.viewer.editingContext.representation.description.treeImpactAnalysisReport";
            List<String> additionalReports = JsonPath.read(result.data(), reportPath + ".additionalReports");
            assertThat(additionalReports).isEmpty();
            DataTree impactTree = this.objectMapper.convertValue(JsonPath.parse(result.data()).read(reportPath + ".impactTree"), DataTree.class);
            assertThat(impactTree.nodes()).as("Retargeting the existing redefinition from b to a")
                    .filteredOn(node -> relationshipId.equals(node.parentId()) && node.label().toString().startsWith("redefinedFeature:"))
                    .singleElement()
                    .satisfies(node -> {
                        assertThat(node.label().toString()).isEqualTo("redefinedFeature: b -> a");
                        assertThat(node.endIconsURLs().stream().flatMap(List::stream)).anyMatch(icon -> icon.endsWith("FeatureModification.svg"));
                    });
        };
        AtomicReference<Redefinition> restoredRelationship = new AtomicReference<>();
        Runnable checkPreviewPreservesModel = this.semanticRunnableFactory.createQueryRunnable(editingContextId, (editingContext, input) -> {
            // THEN snapshot restoration reloads Java objects while preserving the original element identities and c -> b.
            Feature restoredIntermediate = (Feature) this.objectSearchService.getObject(editingContext, targetId).orElseThrow();
            Feature restoredLeaf = (Feature) this.objectSearchService.getObject(editingContext, leafId).orElseThrow();
            Feature restoredBase = (Feature) this.objectSearchService.getObject(editingContext, baseId).orElseThrow();
            Redefinition restored = (Redefinition) this.objectSearchService.getObject(editingContext, relationshipId).orElseThrow();
            assertThat(restoredLeaf.getOwnedRedefinition()).containsExactly(restored);
            assertThat(restored.getRedefiningFeature()).isSameAs(restoredLeaf);
            assertThat(restored.getRedefinedFeature()).isSameAs(restoredIntermediate);
            assertThat(restoredIntermediate.getOwnedRedefinition()).extracting(Redefinition::getRedefinedFeature).containsExactly(restoredBase);
            // Keep the relationship from this restored model to check instance preservation during confirmation.
            restoredRelationship.set(restored);
            return new ExecuteEditingContextFunctionSuccessPayload(input.id(), true);
        });
        Runnable checkConfirmedDeletion = this.semanticRunnableFactory.createQueryRunnable(editingContextId, (editingContext, input) -> {
            // THEN confirmation removes b and retargets the same relationship to a, without replacing c.
            assertThat(this.objectSearchService.getObject(editingContext, targetId)).isEmpty();
            Feature survivingLeaf = (Feature) this.objectSearchService.getObject(editingContext, leafId).orElseThrow();
            Feature survivingBase = (Feature) this.objectSearchService.getObject(editingContext, baseId).orElseThrow();
            Redefinition survivingRelationship = (Redefinition) this.objectSearchService.getObject(editingContext, relationshipId).orElseThrow();
            assertThat(survivingRelationship).isSameAs(restoredRelationship.get());
            assertThat(survivingLeaf.getOwnedRedefinition()).containsExactly(survivingRelationship);
            assertThat(survivingRelationship.getRedefiningFeature()).isSameAs(survivingLeaf);
            assertThat(survivingRelationship.getRedefinedFeature()).isSameAs(survivingBase);
            return new ExecuteEditingContextFunctionSuccessPayload(input.id(), true);
        });

        StepVerifier.create(treeFlux)
                .consumeNextWith(assertRefreshedTreeThat(tree -> {
                    assertThat(this.findTreeItem(tree, targetId)).isPresent();
                    assertThat(this.findTreeItem(tree, leafId)).isPresent();
                }))
                // WHEN previewing and cancelling, THEN the model is restored; reopening has the same reported impact.
                .then(previewDeletion)
                .then(checkPreviewPreservesModel)
                .then(previewDeletion)
                .then(checkPreviewPreservesModel)
                .then(() -> this.confirmDeletionWithImpactAnalysis(editingContextId, treeId, targetId))
                .consumeNextWith(assertRefreshedTreeThat(tree -> {
                    assertThat(this.findTreeItem(tree, targetId)).isEmpty();
                    assertThat(this.findTreeItem(tree, leafId)).isPresent();
                }))
                .then(checkConfirmedDeletion)
                .thenCancel()
                .verify(Duration.ofSeconds(30));
    }

    @DisplayName("GIVEN a Package, WHEN the New Representation menu is invoked, THEN InterconnectionView is a possible candidate")
    @GivenSysONServer({ GeneralViewEmptyTestProjectData.SCRIPT_PATH })
    @Test
    public void canCreateInterconnectionViewOnPackage() {
        Map<String, Object> variables = Map.of(
                "editingContextId", GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID,
                "objectId", GeneralViewEmptyTestProjectData.SemanticIds.PACKAGE_1_ID);

        var result = this.representationDescriptionsQueryRunner.run(variables);

        // Needed because GeneralViewEmptyTestProject performs a migration of the diagram
        TestTransaction.flagForCommit();
        TestTransaction.end();

        boolean hasPreviousPage = JsonPath.read(result.data(), "$.data.viewer.editingContext.representationDescriptions.pageInfo.hasPreviousPage");
        assertThat(hasPreviousPage).isFalse();

        boolean hasNextPage = JsonPath.read(result.data(), "$.data.viewer.editingContext.representationDescriptions.pageInfo.hasNextPage");
        assertThat(hasNextPage).isFalse();

        String startCursor = JsonPath.read(result.data(), "$.data.viewer.editingContext.representationDescriptions.pageInfo.startCursor");
        assertThat(startCursor).isNotBlank();

        String endCursor = JsonPath.read(result.data(), "$.data.viewer.editingContext.representationDescriptions.pageInfo.endCursor");
        assertThat(endCursor).isNotBlank();

        int count = JsonPath.read(result.data(), "$.data.viewer.editingContext.representationDescriptions.pageInfo.count");
        assertThat(count).isEqualTo(5);

        List<String> representationLabels = JsonPath.read(result.data(), "$.data.viewer.editingContext.representationDescriptions.edges[*].node.label");
        assertThat(representationLabels).hasSize(5);
        assertThat(representationLabels).contains("General View", "Action Flow View", "Interconnection View", "Requirements Table View", "State Transition View");
    }

    @DisplayName("GIVEN the SysON Explorer View, WHEN we direct edit a ViewUsage typed with a standard diagram, THEN the type of ViewUsage is not part of the initial value of the direct edit")
    @GivenSysONServer({ ExplorerViewDirectEditTestProjectData.SCRIPT_PATH })
    @Test
    public void testDirectEditOnViewUsage() {
        var expandedIds = this.getAllTreeItemIds(ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID);
        var activatedFilters = List.of(SysONTreeFilterConstants.HIDE_ROOT_NAMESPACES_ID, SysONTreeFilterConstants.HIDE_MEMBERSHIPS_TREE_ITEM_FILTER_ID);
        var treeRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONTreeViewDescriptionProvider.getDescriptionId(), expandedIds, activatedFilters);

        var treeEventInput = new ExplorerEventInput(UUID.randomUUID(), ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID, treeRepresentationId);
        var treeFlux = this.treeEventSubscriptionRunner.run(treeEventInput).flux();

        var hasProjectContent = this.getTreeRefreshedEventPayloadMatcher(List.of(this.view1GV, this.view2AFV, this.view3STV, this.view4IV, this.view1GVRepresentation));

        StepVerifier.create(treeFlux)
                .consumeNextWith(hasProjectContent)
                .then(this.triggerDirectEditTreeItemLabel(ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID, treeRepresentationId, UUID.fromString(ExplorerViewDirectEditTestProjectData.SemanticIds.VIEW_1_GV_ID), "view1"))
                .then(this.triggerDirectEditTreeItemLabel(ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID, treeRepresentationId,
                        UUID.fromString(ExplorerViewDirectEditTestProjectData.SemanticIds.VIEW_2_AFV_ID), "view2"))
                .then(this.triggerDirectEditTreeItemLabel(ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID, treeRepresentationId,
                        UUID.fromString(ExplorerViewDirectEditTestProjectData.SemanticIds.VIEW_3_STV_ID), "view3"))
                .then(this.triggerDirectEditTreeItemLabel(ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID, treeRepresentationId,
                        UUID.fromString(ExplorerViewDirectEditTestProjectData.SemanticIds.VIEW_4_IV_ID), "view4"))
                .then(this.triggerDirectEditTreeItemLabel(ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID, treeRepresentationId,
                        UUID.fromString(ExplorerViewDirectEditTestProjectData.GraphicalIds.VIEW_1_DIAGRAM_ID), "view1"))
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    @DisplayName("GIVEN the SysON Explorer View, WHEN we direct edit an Element with a shortName, THEN the shortName is not part of the initial value of the direct edit")
    @GivenSysONServer({ ExplorerViewDirectEditTestProjectData.SCRIPT_PATH })
    @Test
    public void testDirectEditOnElementWithShortName() {
        var expandedIds = this.getAllTreeItemIds(ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID);
        var activatedFilters = List.of(SysONTreeFilterConstants.HIDE_ROOT_NAMESPACES_ID, SysONTreeFilterConstants.HIDE_MEMBERSHIPS_TREE_ITEM_FILTER_ID);
        var treeRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONTreeViewDescriptionProvider.getDescriptionId(), expandedIds, activatedFilters);

        var treeEventInput = new ExplorerEventInput(UUID.randomUUID(), ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID, treeRepresentationId);
        var treeFlux = this.treeEventSubscriptionRunner.run(treeEventInput).flux();

        var hasProjectContent = this.getTreeRefreshedEventPayloadMatcher(List.of(this.req1RU, this.req2RU));

        StepVerifier.create(treeFlux)
                .consumeNextWith(hasProjectContent)
                .then(this.triggerDirectEditTreeItemLabel(ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID, treeRepresentationId,
                        UUID.fromString(ExplorerViewDirectEditTestProjectData.SemanticIds.REQ1_RU_ID), "requirement1"))
                .then(this.triggerDirectEditTreeItemLabel(ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID, treeRepresentationId,
                        UUID.fromString(ExplorerViewDirectEditTestProjectData.SemanticIds.REQ2_RU_ID), ""))
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    @DisplayName("GIVEN the SysON Explorer View, WHEN we direct edit an Element with a null declared name, THEN the initial value of the direct edit is empty")
    @GivenSysONServer({ ExplorerViewDirectEditTestProjectData.SCRIPT_PATH })
    @Test
    public void testDirectEditOnElementWithNullDeclaredName() {
        var expandedIds = this.getAllTreeItemIds(ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID);
        var activatedFilters = List.of(SysONTreeFilterConstants.HIDE_ROOT_NAMESPACES_ID, SysONTreeFilterConstants.HIDE_MEMBERSHIPS_TREE_ITEM_FILTER_ID);
        var treeRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONTreeViewDescriptionProvider.getDescriptionId(), expandedIds, activatedFilters);

        var treeEventInput = new ExplorerEventInput(UUID.randomUUID(), ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID, treeRepresentationId);
        var treeFlux = this.treeEventSubscriptionRunner.run(treeEventInput).flux();

        var hasProjectContent = this.getTreeRefreshedEventPayloadMatcher(List.of(this.req3RU));

        StepVerifier.create(treeFlux)
                .consumeNextWith(hasProjectContent)
                .then(this.triggerDirectEditTreeItemLabel(ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID, treeRepresentationId,
                        UUID.fromString(ExplorerViewDirectEditTestProjectData.SemanticIds.REQ3_RU_ID), ""))
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    /**
     * Checks that navigation tools remain available while editing a read-write user library.
     */
    @DisplayName("GIVEN the SysON Explorer View, WHEN we try to create a new element in an imported read-write user library, THEN a new element is added to the user library")
    @GivenSysONServer({ WithUserLibrariesTestProjectData.SCRIPT_PATH })
    @Test
    public void testImportedReadWriteUserLibraryEdition() {
        var expandedIds = this.getAllTreeItemIds(WithUserLibrariesTestProjectData.EDITING_CONTEXT_ID);
        expandedIds.add(LibrariesDirectory.LIBRARIES_DIRECTORY_ID);
        expandedIds.add(UserLibrariesDirectory.USER_LIBRARIES_DIRECTORY_ID);
        var activatedFilters = List.of(SysONTreeFilterConstants.HIDE_ROOT_NAMESPACES_ID, SysONTreeFilterConstants.HIDE_MEMBERSHIPS_TREE_ITEM_FILTER_ID);
        var treeRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONTreeViewDescriptionProvider.getDescriptionId(), expandedIds, activatedFilters);

        var treeEventInput = new ExplorerEventInput(UUID.randomUUID(), WithUserLibrariesTestProjectData.EDITING_CONTEXT_ID, treeRepresentationId);
        var treeFlux = this.treeEventSubscriptionRunner.run(treeEventInput).flux();

        var hasProjectContent = this.getTreeRefreshedEventPayloadMatcher(List.of(this.userLibraryPackageRW));

        Runnable getContextualMenuRunnable = () -> this.treeItemPaletteExecutor.execute(
                WithUserLibrariesTestProjectData.EDITING_CONTEXT_ID,
                treeRepresentationId,
                WithUserLibrariesTestProjectData.SemanticIds.RW_USER_LIBRARY_PACKAGE_ID)
                .hasPaletteEntriesIds(entries -> assertThat(entries).hasSize(7)
                        .contains(ExplorerTreeItemContextMenuEntryProvider.EXPAND_ALL, ExplorerTreeItemContextMenuEntryProvider.COLLAPSE_ALL)
                        .contains(ExplorerTreeItemContextMenuEntryProvider.NEW_OBJECT)
                        .contains(ExplorerTreeItemContextMenuEntryProvider.NEW_REPRESENTATION)
                        .contains(ExplorerTreeItemContextMenuEntryProvider.DUPLICATE_OBJECT)
                        .contains(SysONExplorerTreeItemContextMenuEntryProvider.NEW_OBJECTS_FROM_TEXT_MENU_ENTRY_CONTRIBUTION_ID)
                        .contains(SysONExplorerTreeItemContextMenuEntryProvider.DELETE_WITH_IMPACT_ANALYSIS_MENU_ENTRY_ID))
                .hasPaletteEntriesLabels(entries -> assertThat(entries).hasSize(7)
                        .contains(SysONExplorerTreeItemContextMenuEntryProvider.NEW_OBJECTS_FROM_TEXT_MENU_ENTRY_LABEL));

        Runnable createChildRunnable = () -> {
            var input = new CreateChildInput(UUID.randomUUID(), WithUserLibrariesTestProjectData.EDITING_CONTEXT_ID, WithUserLibrariesTestProjectData.SemanticIds.RW_USER_LIBRARY_PACKAGE_ID, "SysMLv2EditService-AcceptActionUsage");

            var result = this.createChildMutationRunner.run(input);

            String typename = JsonPath.read(result.data(), "$.data.createChild.__typename");
            assertThat(typename).isEqualTo(CreateChildSuccessPayload.class.getSimpleName());
        };

        Consumer<Object> updatedExplorerView = assertRefreshedTreeThat(tree -> {
            var package2TreeItem = this.findTreeItem(tree, WithUserLibrariesTestProjectData.SemanticIds.RW_USER_LIBRARY_PACKAGE_ID).orElseThrow();
            assertThat(package2TreeItem.getChildren()).size().isEqualTo(2);
            assertThat(package2TreeItem.getChildren().get(1).getKind()).contains("AcceptActionUsage");
        });

        StepVerifier.create(treeFlux)
                .consumeNextWith(hasProjectContent)
                .then(getContextualMenuRunnable)
                .then(createChildRunnable)
                .consumeNextWith(updatedExplorerView)
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    /**
     * Checks navigation tools on a read-only library and its directory without mutation tools.
     */
    @DisplayName("GIVEN the SysON Explorer View, WHEN we request the contextual menu of a tree item in an imported read-only user library, THEN the contextual menu does not contain entry to mutate the library")
    @GivenSysONServer({ WithUserLibrariesTestProjectData.SCRIPT_PATH })
    @Test
    public void testImportedReadOnlyUserLibraryEdition() {
        var expandedIds = this.getAllTreeItemIds(WithUserLibrariesTestProjectData.EDITING_CONTEXT_ID);
        expandedIds.add(LibrariesDirectory.LIBRARIES_DIRECTORY_ID);
        expandedIds.add(UserLibrariesDirectory.USER_LIBRARIES_DIRECTORY_ID);
        var activatedFilters = List.of(SysONTreeFilterConstants.HIDE_ROOT_NAMESPACES_ID, SysONTreeFilterConstants.HIDE_MEMBERSHIPS_TREE_ITEM_FILTER_ID);
        var treeRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONTreeViewDescriptionProvider.getDescriptionId(), expandedIds, activatedFilters);

        var treeEventInput = new ExplorerEventInput(UUID.randomUUID(), WithUserLibrariesTestProjectData.EDITING_CONTEXT_ID, treeRepresentationId);
        var treeFlux = this.treeEventSubscriptionRunner.run(treeEventInput).flux();

        var hasProjectContent = this.getTreeRefreshedEventPayloadMatcher(List.of(this.userLibraryPackageRO));

        Runnable getContextualMenuRunnable = () -> this.treeItemPaletteExecutor.execute(
                WithUserLibrariesTestProjectData.EDITING_CONTEXT_ID,
                treeRepresentationId,
                WithUserLibrariesTestProjectData.SemanticIds.RO_USER_LIBRARY_PACKAGE_ID)
                .hasPaletteEntriesIds(entries -> assertThat(entries).hasSize(2)
                        .contains(ExplorerTreeItemContextMenuEntryProvider.EXPAND_ALL, ExplorerTreeItemContextMenuEntryProvider.COLLAPSE_ALL))
                .hasPaletteEntriesLabels(entries -> assertThat(entries).contains("Collapse all"));

        Runnable getUserLibrariesDirectoryMenu = () -> this.treeItemPaletteExecutor.execute(
                WithUserLibrariesTestProjectData.EDITING_CONTEXT_ID,
                treeRepresentationId,
                UserLibrariesDirectory.USER_LIBRARIES_DIRECTORY_ID)
                .hasPaletteEntriesIds(entries -> assertThat(entries).containsExactly(ExplorerTreeItemContextMenuEntryProvider.COLLAPSE_ALL))
                .hasPaletteEntriesLabels(entries -> assertThat(entries).containsExactly("Collapse all"));

        StepVerifier.create(treeFlux)
                .consumeNextWith(hasProjectContent)
                .then(getContextualMenuRunnable)
                .then(getUserLibrariesDirectoryMenu)
                // WHEN the deletion action is requested directly, THEN it is rejected and the library object remains.
                .then(() -> assertThat(this.invokeDeletionWithImpactAnalysis(WithUserLibrariesTestProjectData.EDITING_CONTEXT_ID, treeRepresentationId,
                        WithUserLibrariesTestProjectData.SemanticIds.RO_USER_LIBRARY_PACKAGE_ID)).isEqualTo(ErrorPayload.class.getSimpleName()))
                .then(this.semanticRunnableFactory.createQueryRunnable(WithUserLibrariesTestProjectData.EDITING_CONTEXT_ID, (editingContext, input) -> {
                    Object libraryPackage = this.objectSearchService.getObject(editingContext, WithUserLibrariesTestProjectData.SemanticIds.RO_USER_LIBRARY_PACKAGE_ID).orElseThrow();
                    return new ExecuteEditingContextFunctionSuccessPayload(input.id(), libraryPackage);
                }))
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    @DisplayName("GIVEN the SysON Explorer View, WHEN hide expose element filter is active, THEN the expose element are not return as tree item")
    @GivenSysONServer({ ExplorerViewDirectEditTestProjectData.SCRIPT_PATH })
    @Test
    public void testHideExposeElementFilter() {
        var expandedIds = this.getAllTreeItemIds(ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID);
        var activatedFilters = List.of(SysONTreeFilterConstants.HIDE_ROOT_NAMESPACES_ID, SysONTreeFilterConstants.HIDE_MEMBERSHIPS_TREE_ITEM_FILTER_ID, SysONTreeFilterConstants.HIDE_EXPOSE_ELEMENTS_TREE_ITEM_FILTER_ID);
        var treeRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONTreeViewDescriptionProvider.getDescriptionId(), expandedIds, activatedFilters);

        var treeEventInput = new ExplorerEventInput(UUID.randomUUID(), ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID, treeRepresentationId);
        var treeFlux = this.treeEventSubscriptionRunner.run(treeEventInput).flux();

        var hasNoExposeElement = assertRefreshedTreeThat(tree -> assertThat(tree.getChildren()).allSatisfy(this::assertNoExposeChildren));

        StepVerifier.create(treeFlux)
                .consumeNextWith(hasNoExposeElement)
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    @DisplayName("GIVEN the SysON Explorer View, WHEN hide user libraries filter is active, THEN no user libraries are return as tree item")
    @GivenSysONServer({ ProjectWithLibraryDependencyContainingLibraryPackageTestProjectData.SCRIPT_PATH })
    @Test
    public void testHideUserLibrariesFilter() {
        var expandedIds = List.of(UUID.nameUUIDFromBytes("SysON_Libraries_Directory".getBytes()).toString());
        var activatedFilters = List.of(SysONTreeFilterConstants.HIDE_USER_LIBRARIES_TREE_FILTER_ID);
        var treeRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONTreeViewDescriptionProvider.getDescriptionId(), expandedIds, activatedFilters);

        var treeEventInput = new ExplorerEventInput(UUID.randomUUID(), ProjectWithLibraryDependencyContainingLibraryPackageTestProjectData.EDITING_CONTEXT, treeRepresentationId);
        var treeFlux = this.treeEventSubscriptionRunner.run(treeEventInput).flux();

        var hasNoExposeElement = assertRefreshedTreeThat(tree -> assertThat(tree.getChildren()).allSatisfy(this::assertNoUserLibraryChildren));

        StepVerifier.create(treeFlux)
                .consumeNextWith(hasNoExposeElement)
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    @DisplayName("GIVEN the SysON Explorer View, WHEN querying the filters, THEN the syson filters are returned")
    @GivenSysONServer({ ExplorerViewDirectEditTestProjectData.SCRIPT_PATH })
    @Test
    public void testSysONFiltersOnSysONExplorer() {
        Map<String, Object> variables = Map.of(
                "editingContextId", ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID,
                "representationDescriptionId", this.sysONTreeViewDescriptionProvider.getDescriptionId()
        );
        var result = this.treeFiltersQueryRunner.run(variables);

        List<String> treeFilterIds = JsonPath.read(result.data(), "$.data.viewer.editingContext.representationDescription.filters[*].id");
        assertThat(treeFilterIds).containsExactlyInAnyOrder(SysONTreeFilterConstants.HIDE_MEMBERSHIPS_TREE_ITEM_FILTER_ID,
                SysONTreeFilterConstants.HIDE_KERML_STANDARD_LIBRARIES_TREE_FILTER_ID,
                SysONTreeFilterConstants.HIDE_SYSML_STANDARD_LIBRARIES_TREE_FILTER_ID,
                SysONTreeFilterConstants.HIDE_USER_LIBRARIES_TREE_FILTER_ID,
                SysONTreeFilterConstants.HIDE_ROOT_NAMESPACES_ID,
                SysONTreeFilterConstants.HIDE_EXPOSE_ELEMENTS_TREE_ITEM_FILTER_ID,
                SysONTreeFilterConstants.HIDE_EXPRESSION_INTERNALS_ID);
    }

    @DisplayName("GIVEN the Sirius Explorer View, WHEN querying the filters, THEN no syson filters are returned")
    @GivenSysONServer({ ExplorerViewDirectEditTestProjectData.SCRIPT_PATH })
    @Test
    public void testSysONFiltersOnSiriusExplorer() {
        Map<String, Object> variables = Map.of(
                "editingContextId", ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID,
                "representationDescriptionId", "explorer_tree_description"
        );
        var result = this.treeFiltersQueryRunner.run(variables);

        List<String> treeFilterIds = JsonPath.read(result.data(), "$.data.viewer.editingContext.representationDescription.filters[*].id");
        assertThat(treeFilterIds).isEmpty();
    }

    @DisplayName("GIVEN the Sirius Explorer View, WHEN creating a constraint inside a requirement, THEN the new constraint is owned through a RequirementConstraintMembership")
    @GivenSysONServer({ ExplorerViewDirectEditTestProjectData.SCRIPT_PATH })
    @Test
    public void testCreateConstraintInRequirement() {
        var expandedIds = this.getAllTreeItemIds(ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID);
        var activatedFilters = List.of(SysONTreeFilterConstants.HIDE_ROOT_NAMESPACES_ID);
        var treeRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONTreeViewDescriptionProvider.getDescriptionId(), expandedIds, activatedFilters);

        var treeEventInput = new ExplorerEventInput(UUID.randomUUID(), ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID, treeRepresentationId);
        var treeFlux = this.treeEventSubscriptionRunner.run(treeEventInput).flux();

        var newConstraintId = new AtomicReference<String>(null);

        Consumer<Object> ignorePayload = (o) -> {
            // Ignore the refresh event payload, we will check the actual semantic model content.
        };

        Runnable createChildConstraint = () -> {
            var input = new CreateChildInput(UUID.randomUUID(), ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID, ExplorerViewDirectEditTestProjectData.SemanticIds.REQ1_RU_ID,
                    "SysMLv2EditService-ConstraintUsage");
            var result = this.createChildMutationRunner.run(input);
            String typename = JsonPath.read(result.data(), "$.data.createChild.__typename");
            assertThat(typename).isEqualTo(CreateChildSuccessPayload.class.getSimpleName());
            String objectId = JsonPath.read(result.data(), "$.data.createChild.object.id");
            newConstraintId.set(objectId);
        };

        Runnable checkConstraintOwnership = this.semanticRunnableFactory.createQueryRunnable(ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID, (editingContext, input) -> {
            var optionalConstraint = this.objectSearchService.getObject(editingContext, newConstraintId.get());
            assertThat(optionalConstraint).containsInstanceOf(ConstraintUsage.class);
            var constraint = (ConstraintUsage) optionalConstraint.get();
            assertThat(constraint.getOwningRelationship()).isInstanceOf(RequirementConstraintMembership.class);
            return new ExecuteEditingContextFunctionSuccessPayload(input.id(), optionalConstraint.get());
        });

        StepVerifier.create(treeFlux)
                .consumeNextWith(ignorePayload)
                .then(createChildConstraint)
                .consumeNextWith(ignorePayload)
                .then(checkConstraintOwnership)
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    @DisplayName("GIVEN the Sirius Explorer View, WHEN creating a concern inside a requirement, THEN the new concern is owned through a FramedConcernMembership")
    @GivenSysONServer({ ExplorerViewDirectEditTestProjectData.SCRIPT_PATH })
    @Test
    public void testCreateConcernInRequirement() {
        var expandedIds = this.getAllTreeItemIds(ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID);
        var activatedFilters = List.of(SysONTreeFilterConstants.HIDE_ROOT_NAMESPACES_ID);
        var treeRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONTreeViewDescriptionProvider.getDescriptionId(), expandedIds, activatedFilters);

        var treeEventInput = new ExplorerEventInput(UUID.randomUUID(), ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID, treeRepresentationId);
        var treeFlux = this.treeEventSubscriptionRunner.run(treeEventInput).flux();

        var newConcernId = new AtomicReference<String>(null);

        Consumer<Object> ignorePayload = (o) -> {
            // Ignore the refresh event payload, we will check the actual semantic model content.
        };

        Runnable createChildConstraint = () -> {
            var input = new CreateChildInput(UUID.randomUUID(), ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID, ExplorerViewDirectEditTestProjectData.SemanticIds.REQ1_RU_ID,
                    "SysMLv2EditService-ConcernUsage");
            var result = this.createChildMutationRunner.run(input);
            String typename = JsonPath.read(result.data(), "$.data.createChild.__typename");
            assertThat(typename).isEqualTo(CreateChildSuccessPayload.class.getSimpleName());
            String objectId = JsonPath.read(result.data(), "$.data.createChild.object.id");
            newConcernId.set(objectId);
        };

        Runnable checkConcernOwnership = this.semanticRunnableFactory.createQueryRunnable(ExplorerViewDirectEditTestProjectData.EDITING_CONTEXT_ID, (editingContext, input) -> {
            var optionalConcern = this.objectSearchService.getObject(editingContext, newConcernId.get());
            assertThat(optionalConcern).containsInstanceOf(ConstraintUsage.class);
            var concern = (ConcernUsage) optionalConcern.get();
            assertThat(concern.getOwningRelationship()).isInstanceOf(FramedConcernMembership.class);
            return new ExecuteEditingContextFunctionSuccessPayload(input.id(), optionalConcern.get());
        });

        StepVerifier.create(treeFlux)
                .consumeNextWith(ignorePayload)
                .then(createChildConstraint)
                .consumeNextWith(ignorePayload)
                .then(checkConcernOwnership)
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    /**
     * Imports the test's complete SysML file through the editing-context event processor:
     * <pre>
     * $model
     * </pre>
     * Parsing and linking create the declarations and relationships. A stable document ID and display name keep the
     * Explorer expansion state valid when restoring a preview snapshot; no additional semantic elements are created.
     *
     * @param editingContextId
     *            the editing context that receives the imported document
     * @param model
     *            the complete SysML text represented by $model, with distinct declared feature names
     * @return the imported features indexed by declared name; snapshot restoration may replace their Java instances
     */
    private Map<String, Feature> importFeatures(String editingContextId, String model) {
        Map<String, Feature> features = new HashMap<>();
        this.semanticRunnableFactory.createMutationRunnable(editingContextId, (editingContext, input) -> {
            IEMFEditingContext emfEditingContext = (IEMFEditingContext) editingContext;
            ExternalResourceLoadingResult imported = this.externalResourceLoader.getResource(
                    new ByteArrayInputStream(model.getBytes(StandardCharsets.UTF_8)), URI.createURI("upload:/preview-redefinition.sysml"),
                    emfEditingContext.getDomain().getResourceSet(), false).orElseThrow();
            assertThat(((LoadingReport) imported.loadingReport()).content()).isEmpty();
            imported.resource().setURI(new JSONResourceFactory().createResourceURI(UUID.randomUUID().toString()));
            imported.resource().eAdapters().add(new ResourceMetadataAdapter("preview-redefinition", false));
            EMFUtils.allContainedObjectOfType(imported.resource(), Feature.class).forEach(feature -> features.put(feature.getDeclaredName(), feature));
            return new ExecuteEditingContextFunctionSuccessPayload(input.id(), true);
        }).run();
        return features;
    }

    private List<String> getAllTreeItemIds(String editingContextId) {
        ExecuteEditingContextFunctionInput executeEditingContextFunctionInput = new ExecuteEditingContextFunctionInput(UUID.randomUUID(), editingContextId, (editingContext, input) -> {
            if (editingContext instanceof IEMFEditingContext emfEditingContext) {
                List<String> expandedIds = new ArrayList<>();
                ResourceSet resourceSet = emfEditingContext.getDomain().getResourceSet();
                List<Resource> resources = resourceSet.getResources().stream().filter(r -> !this.isStandardLibrary(r)).toList();
                for (Resource resource : resources) {
                    expandedIds.add(this.identityService.getId(resource));
                    resource.getAllContents().forEachRemaining(notifier -> {
                        if (notifier instanceof EObject) {
                            expandedIds.add(this.identityService.getId(notifier));
                        }
                    });
                }
                return new ExecuteEditingContextFunctionSuccessPayload(input.id(), expandedIds);
            } else {
                return new ErrorPayload(input.id(), List.of(new Message("Invalid editing context", MessageLevel.ERROR)));
            }
        });

        var payload = this.executeEditingContextFunctionRunner.execute(executeEditingContextFunctionInput).block();
        assertThat(payload).isInstanceOf(ExecuteEditingContextFunctionSuccessPayload.class);
        return (List<String>) ((ExecuteEditingContextFunctionSuccessPayload) payload).result();
    }

    private void confirmDeletionWithImpactAnalysis(String editingContextId, String treeId, String treeItemId) {
        assertThat(this.invokeDeletionWithImpactAnalysis(editingContextId, treeId, treeItemId)).isEqualTo(SuccessPayload.class.getSimpleName());
    }

    private String invokeDeletionWithImpactAnalysis(String editingContextId, String treeId, String treeItemId) {
        String mutation = """
                mutation invokeSingleClickTreeItemContextMenuEntry($input: InvokeSingleClickTreeItemContextMenuEntryInput!) {
                  invokeSingleClickTreeItemContextMenuEntry(input: $input) {
                    __typename
                  }
                }
                """;
        Map<String, Object> input = Map.of(
                "id", UUID.randomUUID().toString(),
                "editingContextId", editingContextId,
                "representationId", treeId,
                "treeItemId", treeItemId,
                "menuEntryId", SysONExplorerTreeItemContextMenuEntryProvider.DELETE_WITH_IMPACT_ANALYSIS_MENU_ENTRY_ID);
        GraphQLResult result = this.graphQLRequestor.execute(mutation, Map.of("input", input));
        return JsonPath.read(result.data(), "$.data.invokeSingleClickTreeItemContextMenuEntry.__typename");
    }

    private boolean isStandardLibrary(Resource resource) {
        var standardLib = resource.getContents().stream()
                .filter(Namespace.class::isInstance)
                .map(Namespace.class::cast)
                .filter(this::isRootNamespace)
                .flatMap(namespace -> namespace.getOwnedElement().stream())
                .filter(LibraryPackage.class::isInstance)
                .map(LibraryPackage.class::cast)
                .filter(libraryPackage -> libraryPackage.isIsStandard())
                .findFirst();
        return standardLib.isPresent();
    }

    private boolean isRootNamespace(Element element) {
        return element.eClass() == SysmlPackage.eINSTANCE.getNamespace()
                && element.getOwner() == null
                && element.getName() == null;
    }

    private Consumer<Object> getTreeRefreshedEventPayloadMatcher(List<TreeItemMatcher> treeItemMatchers) {
        return assertRefreshedTreeThat(tree -> {
            assertThat(treeItemMatchers).allMatch(treeItemMatcher -> {
                var treeItem = treeItemMatcher.treeItemFinder.apply(tree);
                return treeItemMatcher.treeItemPredicate.test(treeItem);
            });
        });
    }

    private Optional<TreeItem> findTreeItem(Tree tree, String treeItemId) {
        return tree.getChildren().stream()
                .map(child -> this.findTreeItem(child, treeItemId))
                .flatMap(Optional::stream)
                .findFirst();
    }

    private Optional<TreeItem> findTreeItem(TreeItem treeItem, String treeItemId) {
        if (treeItemId.equals(treeItem.getId())) {
            return Optional.of(treeItem);
        }
        return treeItem.getChildren().stream()
                .map(child -> this.findTreeItem(child, treeItemId))
                .flatMap(Optional::stream)
                .findFirst();
    }

    private Runnable triggerDirectEditTreeItemLabel(String editingContextId, String treeId, UUID treeItemId, String expectedLabel) {
        return () -> {
            Map<String, Object> variables = Map.of(
                    "editingContextId", editingContextId,
                    "representationId", treeId,
                    "treeItemId", treeItemId);
            var result = this.initialDirectEditTreeItemLabelQueryRunner.run(variables);

            String initialDirectEditLabel = JsonPath.read(result.data(), "$.data.viewer.editingContext.representation.description.initialDirectEditTreeItemLabel");
            assertThat(initialDirectEditLabel).isEqualTo(expectedLabel);
        };
    }

    private void assertNoExposeChildren(TreeItem item) {
        if (item == null) {
            return;
        }
        assertThat(item.getKind()).doesNotEndWith("entity=MembershipExpose");
        List<TreeItem> children = item.getChildren();
        if (children != null) {
            for (TreeItem child : children) {
                this.assertNoExposeChildren(child);
            }
        }
    }

    private void assertNoUserLibraryChildren(TreeItem item) {
        if (item == null) {
            return;
        }
        assertThat(item.getLabel().toString()).isNotEqualTo("User libraries");
        List<TreeItem> children = item.getChildren();
        if (children != null) {
            for (TreeItem child : children) {
                this.assertNoUserLibraryChildren(child);
            }
        }
    }
}
