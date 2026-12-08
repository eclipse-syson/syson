/*******************************************************************************
 * Copyright (c) 2024, 2026 Obeo.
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
package org.eclipse.syson.application.controller.explorer.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.eclipse.sirius.components.trees.tests.TreeEventPayloadConsumer.assertRefreshedTreeThat;

import com.jayway.jsonpath.JsonPath;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.sirius.components.core.api.IIdentityService;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.graphql.tests.ExecuteEditingContextFunctionSuccessPayload;
import org.eclipse.sirius.components.trees.TreeItem;
import org.eclipse.sirius.components.trees.tests.graphql.TreeItemPaletteExecutor;
import org.eclipse.sirius.web.application.views.explorer.ExplorerEventInput;
import org.eclipse.sirius.web.application.views.explorer.services.ExplorerDescriptionProvider;
import org.eclipse.sirius.web.application.views.explorer.services.ExplorerTreeItemContextMenuEntryProvider;
import org.eclipse.sirius.web.tests.graphql.ExplorerDescriptionsQueryRunner;
import org.eclipse.sirius.web.tests.services.api.IGivenInitialServerState;
import org.eclipse.sirius.web.tests.services.explorer.ExplorerEventSubscriptionRunner;
import org.eclipse.sirius.web.tests.services.representation.RepresentationIdBuilder;
import org.eclipse.syson.AbstractIntegrationTests;
import org.eclipse.syson.application.controller.explorer.testers.ExpandAllTreeItemTester;
import org.eclipse.syson.application.controller.explorer.testers.TreePathTester;
import org.eclipse.syson.application.data.ActionTransitionUsagesProjectData;
import org.eclipse.syson.application.data.ExpressionSamplesProjectData;
import org.eclipse.syson.application.data.GeneralViewEmptyTestProjectData;
import org.eclipse.syson.application.data.ProjectWithLibraryDependencyContainingCommentAndLibraryPackageTestProjectData;
import org.eclipse.syson.application.data.ProjectWithLibraryDependencyContainingLibraryPackageTestProjectData;
import org.eclipse.syson.application.data.ProjectWithLibraryDependencyContainingPackageAndLibraryPackageTestProjectData;
import org.eclipse.syson.application.data.ProjectWithUsedBatmobileLibraryDependencyTestProjectData;
import org.eclipse.syson.application.data.SysonStudioTestProjectData;
import org.eclipse.syson.services.SemanticRunnableFactory;
import org.eclipse.syson.services.explorer.api.IExplorerDefaultFiltersSearchService;
import org.eclipse.syson.sysml.Namespace;
import org.eclipse.syson.sysml.OwningMembership;
import org.eclipse.syson.sysml.Package;
import org.eclipse.syson.tests.api.GivenSysONServer;
import org.eclipse.syson.tree.explorer.filters.SysONTreeFilterConstants;
import org.eclipse.syson.tree.explorer.view.SysONTreeViewDescriptionProvider;
import org.eclipse.syson.tree.explorer.view.menu.context.SysONExplorerTreeItemContextMenuEntryProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.annotation.Transactional;

import reactor.test.StepVerifier;

/**
 * Tests the SysON Explorer View.
 *
 * @author gdaniel
 */
@Transactional
@SuppressWarnings("checkstyle:MultipleStringLiterals")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class SysONExplorerTests extends AbstractIntegrationTests {

    @Autowired
    private IGivenInitialServerState givenInitialServerState;

    @Autowired
    private ExplorerEventSubscriptionRunner explorerEventSubscriptionRunner;

    @Autowired
    private ExplorerDescriptionsQueryRunner explorerDescriptionsQueryRunner;

    @Autowired
    private SemanticRunnableFactory semanticRunnableFactory;

    @Autowired
    private RepresentationIdBuilder representationIdBuilder;

    @Autowired
    private SysONTreeViewDescriptionProvider sysonTreeViewDescriptionProvider;

    @Autowired
    private IObjectSearchService objectSearchService;

    @Autowired
    private IIdentityService identityService;

    @Autowired
    private ExpandAllTreeItemTester expandAllTreeItemTester;

    @Autowired
    private TreeItemPaletteExecutor treeItemPaletteExecutor;

    @Autowired
    private TreePathTester treePathTester;

    @Autowired
    private IExplorerDefaultFiltersSearchService explorerDefaultFiltersSearchService;

    private String sysONExplorerTreeDescriptionId;

    @BeforeEach
    public void beforeEach() {
        this.sysONExplorerTreeDescriptionId = this.sysonTreeViewDescriptionProvider.getDescriptionId();
        this.givenInitialServerState.initialize();
    }

    @DisplayName("GIVEN an empty SysML Project, WHEN the available explorers are requested, THEN the SysON explorer is returned")
    @GivenSysONServer({ GeneralViewEmptyTestProjectData.SCRIPT_PATH })
    @Test
    public void getAvailableExplorersForSysMLv2Project() {
        Map<String, Object> explorerVariables = Map.of(
                "editingContextId", GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID);
        var explorerResult = this.explorerDescriptionsQueryRunner.run(explorerVariables);
        TestTransaction.flagForCommit();
        TestTransaction.end();
        List<String> explorerIds = JsonPath.read(explorerResult.data(), "$.data.viewer.editingContext.explorerDescriptions[*].id");
        assertThat(explorerIds).hasSize(1);
        assertThat(explorerIds).contains(this.sysONExplorerTreeDescriptionId);
    }

    @DisplayName("GIVEN a SysON Studio Project, WHEN the available explorers are requested, THEN the Sirius Web explorer is returned")
    @GivenSysONServer({ SysonStudioTestProjectData.SCRIPT_PATH })
    @Test
    public void getAvailableExplorersForStudioProject() {
        TestTransaction.flagForCommit();
        TestTransaction.end();

        Map<String, Object> explorerVariables = Map.of(
                "editingContextId", SysonStudioTestProjectData.EDITING_CONTEXT_ID);
        var explorerResult = this.explorerDescriptionsQueryRunner.run(explorerVariables);
        List<String> explorerIds = JsonPath.read(explorerResult.data(), "$.data.viewer.editingContext.explorerDescriptions[*].id");
        assertThat(explorerIds).hasSize(1);
        assertThat(explorerIds).contains(ExplorerDescriptionProvider.DESCRIPTION_ID);
    }

    @DisplayName("GIVEN an empty SysML Project, WHEN the explorer is displayed, THEN the libraries are visible and the root namespace and memberships are not visible")
    @GivenSysONServer({ GeneralViewEmptyTestProjectData.SCRIPT_PATH })
    @Test
    public void getExplorerContentWithDefaultFilters() {

        List<String> defaultFilters = this.explorerDefaultFiltersSearchService.findTreeDefaultFilterIds(GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID, this.sysONExplorerTreeDescriptionId);
        var explorerRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONExplorerTreeDescriptionId, List.of(), defaultFilters);
        var input = new ExplorerEventInput(UUID.randomUUID(), GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID, explorerRepresentationId);
        var flux = this.explorerEventSubscriptionRunner.run(input).flux();
        TestTransaction.flagForCommit();
        TestTransaction.end();

        AtomicReference<String> sysmlModelTreeItemId = new AtomicReference<>();
        AtomicReference<String> librariesDirectoryTreeItemId = new AtomicReference<>();
        AtomicReference<String> treeId = new AtomicReference<>();
        List<String> expandedTreeItemIds = new ArrayList<>();

        var initialExplorerContentConsumer = assertRefreshedTreeThat(tree -> {
            assertThat(tree).isNotNull();
            treeId.set(tree.getId());
            assertThat(tree.getChildren()).hasSize(2);
            TreeItem sysmlv2Model = tree.getChildren().get(0);
            assertThat(sysmlv2Model.getLabel().toString()).isEqualTo("SysMLv2");
            sysmlModelTreeItemId.set(sysmlv2Model.getId());
            assertThat(sysmlv2Model.isDeletable()).isTrue();
            assertThat(sysmlv2Model.isEditable()).isTrue();
            assertThat(sysmlv2Model.isSelectable()).isTrue();
            assertThat(sysmlv2Model.isHasChildren()).isTrue();
            TreeItem librariesDirectory = tree.getChildren().get(1);
            assertThat(librariesDirectory.getLabel().toString()).isEqualTo("Libraries");
            librariesDirectoryTreeItemId.set(librariesDirectory.getId());
            assertThat(librariesDirectory.isDeletable()).isFalse();
            assertThat(librariesDirectory.isEditable()).isFalse();
            assertThat(librariesDirectory.isSelectable()).isTrue();
            assertThat(librariesDirectory.isHasChildren()).isTrue();
        });

        StepVerifier.create(flux)
                .consumeNextWith(initialExplorerContentConsumer)
                .then(() -> expandedTreeItemIds.addAll(this.expandAllTreeItemTester.expandTreeItem(GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID, treeId.get(), sysmlModelTreeItemId.get())))
                .then(() -> expandedTreeItemIds
                        .addAll(this.expandAllTreeItemTester.expandTreeItem(GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID, treeId.get(), librariesDirectoryTreeItemId.get())))
                .thenCancel()
                .verify(Duration.ofSeconds(10));

        var updatedExplorerRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONExplorerTreeDescriptionId, expandedTreeItemIds, defaultFilters);
        var updatedInput = new ExplorerEventInput(UUID.randomUUID(), GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID, updatedExplorerRepresentationId);
        var updatedFlux = this.explorerEventSubscriptionRunner.run(updatedInput).flux();

        var updatedExplorerContentConsumer = assertRefreshedTreeThat(tree -> {
            assertThat(tree).isNotNull();
            assertThat(tree.getChildren()).hasSize(2);
            TreeItem sysmlv2Model = tree.getChildren().get(0);
            assertThat(sysmlv2Model.getLabel().toString()).isEqualTo("SysMLv2");
            assertThat(sysmlv2Model.isHasChildren()).isTrue();
            assertThat(sysmlv2Model.getChildren()).hasSize(1);
            assertThat(sysmlv2Model.getChildren().get(0).getLabel().toString()).isEqualTo("Package 1");
            TreeItem librariesDirectory = tree.getChildren().get(1);
            assertThat(librariesDirectory.getLabel().toString()).isEqualTo("Libraries");
            assertThat(librariesDirectory.isHasChildren()).isTrue();
            assertThat(librariesDirectory.getChildren()).hasSize(2);
            TreeItem kermlDirectory = librariesDirectory.getChildren().get(0);
            assertThat(kermlDirectory.getLabel().toString()).isEqualTo("KerML [read-only]");
            assertThat(kermlDirectory.isDeletable()).isFalse();
            assertThat(kermlDirectory.isEditable()).isFalse();
            assertThat(kermlDirectory.isSelectable()).isTrue();
            assertThat(kermlDirectory.isHasChildren()).isTrue();
            TreeItem sysmlDirectory = librariesDirectory.getChildren().get(1);
            assertThat(sysmlDirectory.getLabel().toString()).isEqualTo("SysML [read-only]");
            assertThat(sysmlDirectory.isDeletable()).isFalse();
            assertThat(sysmlDirectory.isEditable()).isFalse();
            assertThat(sysmlDirectory.isSelectable()).isTrue();
            assertThat(sysmlDirectory.isHasChildren()).isTrue();
        });

        StepVerifier.create(updatedFlux)
                .consumeNextWith(updatedExplorerContentConsumer)
                .thenCancel()
                .verify(Duration.ofSeconds(10));

    }

    @DisplayName("GIVEN an empty SysML Project, WHEN the explorer is displayed with KerML and SysML libraries expanded, THEN the library models are visible")
    @GivenSysONServer({ GeneralViewEmptyTestProjectData.SCRIPT_PATH })
    @Test
    public void getExplorerContentWithKerMLAndSysMLExpanded() {

        List<String> defaultFilters = this.explorerDefaultFiltersSearchService.findTreeDefaultFilterIds(GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID, this.sysONExplorerTreeDescriptionId);
        String librariesTreeItemId = UUID.nameUUIDFromBytes("SysON_Libraries_Directory".getBytes()).toString();
        String sysmlLibrariesTreeItemId = UUID.nameUUIDFromBytes("SysON_SysML_Directory".getBytes()).toString();
        String kermlLibrariesTreeItemId = UUID.nameUUIDFromBytes("SysON_KerML_Directory".getBytes()).toString();
        var explorerRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONExplorerTreeDescriptionId,
                List.of(librariesTreeItemId, sysmlLibrariesTreeItemId, kermlLibrariesTreeItemId), defaultFilters);
        var input = new ExplorerEventInput(UUID.randomUUID(), GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID, explorerRepresentationId);
        var flux = this.explorerEventSubscriptionRunner.run(input).flux();
        TestTransaction.flagForCommit();
        TestTransaction.end();

        var initialExplorerContentConsumer = assertRefreshedTreeThat(tree -> {
            assertThat(tree).isNotNull();
            assertThat(tree.getChildren()).hasSize(2);
            TreeItem librariesDirectory = tree.getChildren().get(1);
            assertThat(librariesDirectory.getLabel().toString()).isEqualTo("Libraries");
            assertThat(librariesDirectory.isDeletable()).isFalse();
            assertThat(librariesDirectory.isEditable()).isFalse();
            assertThat(librariesDirectory.isSelectable()).isTrue();
            assertThat(librariesDirectory.isHasChildren()).isTrue();
            assertThat(librariesDirectory.getChildren()).hasSize(2);
            TreeItem kermlDirectory = librariesDirectory.getChildren().get(0);
            assertThat(kermlDirectory.getLabel().toString()).isEqualTo("KerML [read-only]");
            assertThat(kermlDirectory.isDeletable()).isFalse();
            assertThat(kermlDirectory.isEditable()).isFalse();
            assertThat(kermlDirectory.isSelectable()).isTrue();
            assertThat(kermlDirectory.isHasChildren()).isTrue();
            assertThat(kermlDirectory.getChildren()).allMatch(children -> !children.isDeletable()
                    && !children.isEditable()
            // Standard library resources do not have the read only tag, it is set on their containing directory
                    && !children.getLabel().toString().endsWith(" [read-only]"));
            TreeItem sysmlDirectory = librariesDirectory.getChildren().get(1);
            assertThat(sysmlDirectory.getLabel().toString()).isEqualTo("SysML [read-only]");
            assertThat(sysmlDirectory.isDeletable()).isFalse();
            assertThat(sysmlDirectory.isEditable()).isFalse();
            assertThat(sysmlDirectory.isSelectable()).isTrue();
            assertThat(sysmlDirectory.isHasChildren()).isTrue();
            assertThat(sysmlDirectory.getChildren()).allMatch(children -> !children.isDeletable()
                    && !children.isEditable()
                    && !children.getLabel().toString().endsWith(" [read-only]"));
        });

        StepVerifier.create(flux)
                .consumeNextWith(initialExplorerContentConsumer)
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    @DisplayName("GIVEN an empty SysML Project, WHEN the explorer is displayed with its root model expanded and the hide memberships and hide KerML libraries filters, THEN the root model is visible and is expanded")
    @GivenSysONServer({ GeneralViewEmptyTestProjectData.SCRIPT_PATH })
    @Test
    public void getRootContentWithHideMembershipsAndHideKerMLStandardLibraries() {
        List<String> filters = List.of(SysONTreeFilterConstants.HIDE_MEMBERSHIPS_TREE_ITEM_FILTER_ID, SysONTreeFilterConstants.HIDE_KERML_STANDARD_LIBRARIES_TREE_FILTER_ID);
        var explorerRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONExplorerTreeDescriptionId, List.of(GeneralViewEmptyTestProjectData.SemanticIds.MODEL_ID), filters);
        var input = new ExplorerEventInput(UUID.randomUUID(), GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID, explorerRepresentationId);
        var flux = this.explorerEventSubscriptionRunner.run(input).flux();
        TestTransaction.flagForCommit();
        TestTransaction.end();

        var initialExplorerContentConsumer = assertRefreshedTreeThat(tree -> {
            assertThat(tree).isNotNull();
            assertThat(tree.getChildren()).hasSize(2);
            TreeItem sysmlv2Model = tree.getChildren().get(0);
            assertThat(sysmlv2Model.getLabel().toString()).isEqualTo("SysMLv2");
            assertThat(sysmlv2Model.isDeletable()).isTrue();
            assertThat(sysmlv2Model.isEditable()).isTrue();
            assertThat(sysmlv2Model.isSelectable()).isTrue();
            assertThat(sysmlv2Model.isHasChildren()).isTrue();
            assertThat(sysmlv2Model.isExpanded());
            assertThat(sysmlv2Model.getChildren()).hasSize(1);
            TreeItem namespaceItem = sysmlv2Model.getChildren().get(0);
            assertThat(namespaceItem.getLabel().toString()).isEqualTo("Namespace");
        });

        StepVerifier.create(flux)
                .consumeNextWith(initialExplorerContentConsumer)
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    /**
     * Checks collapse-all availability on the model and standard-library directories.
     */
    @DisplayName("GIVEN an empty SysML Project, WHEN context menu is queried, THEN the menu is returned")
    @GivenSysONServer({ GeneralViewEmptyTestProjectData.SCRIPT_PATH })
    @Test
    public void getContextMenuOfModelAndLibraryDirectories() {

        List<String> defaultFilters = this.explorerDefaultFiltersSearchService.findTreeDefaultFilterIds(GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID, this.sysONExplorerTreeDescriptionId);
        // Expand the Libraries directory when building the explorer, we want to check the context menu of elements
        // under it.
        var explorerRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONExplorerTreeDescriptionId,
                List.of(UUID.nameUUIDFromBytes("SysON_Libraries_Directory".getBytes()).toString()), defaultFilters);
        var input = new ExplorerEventInput(UUID.randomUUID(), GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID, explorerRepresentationId);
        var flux = this.explorerEventSubscriptionRunner.run(input).flux();
        TestTransaction.flagForCommit();
        TestTransaction.end();

        AtomicReference<String> sysmlModelTreeItemId = new AtomicReference<>();
        AtomicReference<String> librariesDirectoryTreeItemId = new AtomicReference<>();
        AtomicReference<String> kermlDirectoryTreeItemId = new AtomicReference<>();
        AtomicReference<String> sysmlDirectoryTreeItemId = new AtomicReference<>();

        var initialExplorerContentConsumer = assertRefreshedTreeThat(tree -> {
            assertThat(tree).isNotNull();
            assertThat(tree.getChildren()).hasSize(2);
            TreeItem sysmlv2Model = tree.getChildren().get(0);
            assertThat(sysmlv2Model.getLabel().toString()).isEqualTo("SysMLv2");
            sysmlModelTreeItemId.set(sysmlv2Model.getId());
            assertThat(sysmlv2Model.isHasChildren()).isTrue();
            TreeItem librariesDirectory = tree.getChildren().get(1);
            assertThat(librariesDirectory.getLabel().toString()).isEqualTo("Libraries");
            librariesDirectoryTreeItemId.set(librariesDirectory.getId());
            assertThat(librariesDirectory.isHasChildren()).isTrue();
            assertThat(librariesDirectory.getChildren()).hasSize(2);
            TreeItem kermlDirectory = librariesDirectory.getChildren().get(0);
            assertThat(kermlDirectory.getLabel().toString()).isEqualTo("KerML [read-only]");
            kermlDirectoryTreeItemId.set(kermlDirectory.getId());
            assertThat(kermlDirectory.isHasChildren()).isTrue();
            TreeItem sysmlDirectory = librariesDirectory.getChildren().get(1);
            assertThat(sysmlDirectory.getLabel().toString()).isEqualTo("SysML [read-only]");
            sysmlDirectoryTreeItemId.set(sysmlDirectory.getId());
            assertThat(sysmlDirectory.isHasChildren()).isTrue();
        });

        Runnable sysmlModelContextMenu = () -> this.treeItemPaletteExecutor.execute(
                GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID,
                explorerRepresentationId,
                sysmlModelTreeItemId.get())
                .hasPaletteEntriesIds(entries -> assertThat(entries).containsExactlyInAnyOrder(
                        ExplorerTreeItemContextMenuEntryProvider.NEW_ROOT_OBJECT,
                        SysONExplorerTreeItemContextMenuEntryProvider.OPEN_TEXTUAL_EDITOR_MENU_ENTRY_CONTRIBUTION_ID,
                        ExplorerTreeItemContextMenuEntryProvider.DOWNLOAD_DOCUMENT,
                        ExplorerTreeItemContextMenuEntryProvider.EXPAND_ALL,
                        ExplorerTreeItemContextMenuEntryProvider.COLLAPSE_ALL));

        Runnable librariesDirectoryContextMenu = () -> this.treeItemPaletteExecutor.execute(
                GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID,
                explorerRepresentationId,
                librariesDirectoryTreeItemId.get())
                .hasPaletteEntriesIds(entries -> assertThat(entries).containsExactly(ExplorerTreeItemContextMenuEntryProvider.COLLAPSE_ALL))
                .hasPaletteEntriesLabels(entries -> assertThat(entries).containsExactly("Collapse all"));

        Runnable kermlDirectoryContextMenu = () -> this.treeItemPaletteExecutor.execute(
                GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID,
                explorerRepresentationId,
                kermlDirectoryTreeItemId.get())
                .hasPaletteEntriesIds(entries -> assertThat(entries).containsExactly(ExplorerTreeItemContextMenuEntryProvider.COLLAPSE_ALL))
                .hasPaletteEntriesLabels(entries -> assertThat(entries).containsExactly("Collapse all"));

        Runnable sysmlDirectoryContextMenu = () -> this.treeItemPaletteExecutor.execute(
                GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID,
                explorerRepresentationId,
                sysmlDirectoryTreeItemId.get())
                .hasPaletteEntriesIds(entries -> assertThat(entries).containsExactly(ExplorerTreeItemContextMenuEntryProvider.COLLAPSE_ALL))
                .hasPaletteEntriesLabels(entries -> assertThat(entries).containsExactly("Collapse all"));

        StepVerifier.create(flux)
                .consumeNextWith(initialExplorerContentConsumer)
                .then(sysmlModelContextMenu)
                .then(librariesDirectoryContextMenu)
                .then(kermlDirectoryContextMenu)
                .then(sysmlDirectoryContextMenu)
                .thenCancel()
                .verify(Duration.ofSeconds(10));

    }

    @DisplayName("GIVEN an empty SysML Project, WHEN the tree path is queried, THEN the returned tree path should take into accounts the Explorer filters.")
    @GivenSysONServer({ GeneralViewEmptyTestProjectData.SCRIPT_PATH })
    @Test
    public void treePathQueryApplyExplorerFilters() {
        List<String> filters = List.of(SysONTreeFilterConstants.HIDE_MEMBERSHIPS_TREE_ITEM_FILTER_ID, SysONTreeFilterConstants.HIDE_ROOT_NAMESPACES_ID);
        var explorerRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONExplorerTreeDescriptionId,
                List.of(GeneralViewEmptyTestProjectData.SemanticIds.MODEL_ID, GeneralViewEmptyTestProjectData.SemanticIds.PACKAGE_1_ID), filters);
        var input = new ExplorerEventInput(UUID.randomUUID(), GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID, explorerRepresentationId);
        var flux = this.explorerEventSubscriptionRunner.run(input).flux();
        TestTransaction.flagForCommit();
        TestTransaction.end();

        AtomicReference<String> treeId = new AtomicReference<>();
        AtomicReference<String> sysmlv2DocumentTreeItemId = new AtomicReference<>();
        AtomicReference<String> package1TreeItemId = new AtomicReference<>();

        var initialExplorerContentConsumer = assertRefreshedTreeThat(tree -> {
            assertThat(tree).isNotNull();
            treeId.set(tree.getId());
            assertThat(tree.getChildren()).hasSize(2);
            TreeItem sysmlv2DocumentTreeItem = tree.getChildren().get(0);
            assertThat(sysmlv2DocumentTreeItem.getLabel().toString()).isEqualTo("SysMLv2");
            sysmlv2DocumentTreeItemId.set(sysmlv2DocumentTreeItem.getId());
            assertThat(sysmlv2DocumentTreeItem.isHasChildren()).isTrue();
            TreeItem package1TreeItem = sysmlv2DocumentTreeItem.getChildren().get(0);
            assertThat(package1TreeItem.getLabel().toString()).isEqualTo("Package 1");
            package1TreeItemId.set(package1TreeItem.getId());
        });

        StepVerifier.create(flux)
                .consumeNextWith(initialExplorerContentConsumer)
                .thenCancel()
                .verify(Duration.ofSeconds(10));

        // the list of tree item Ids to expand when a GetTreePath query is called on Package 1 with "Hide Memberships"
        // and "Hide Root Namespaces" filters active.
        List<String> treeItemIdsToExpand = this.treePathTester.getTreeItemIdsToExpand(GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID, treeId.get(), List.of(package1TreeItemId.get()));
        assertThat(treeItemIdsToExpand).hasSize(1);
        assertThat(treeItemIdsToExpand).contains(sysmlv2DocumentTreeItemId.get());
    }

    /**
     * Tests that the {@code treePath} query behaves as expected in Sirius Web's default explorer.
     * <p>
     * Downstream applications integrating Sirius Web's default explorer should work as expected. The default behavior
     * of Sirius Web is to <b>not</b> filter tree path entries based on filters. We should ensure SysON does not
     * interfere with this behavior.
     * </p>
     */
    @DisplayName("GIVEN an empty SysML Project, WHEN the tree path is queried in the Sirius Web default Explorer, THEN the returned tree path should not take into accounts the Explorer filters.")
    @GivenSysONServer({ GeneralViewEmptyTestProjectData.SCRIPT_PATH })
    @Test
    public void treePathQueryInSiriusWebDefaultExplorerDoesNotApplyExplorerFilters() {
        List<String> filters = List.of(SysONTreeFilterConstants.HIDE_MEMBERSHIPS_TREE_ITEM_FILTER_ID, SysONTreeFilterConstants.HIDE_ROOT_NAMESPACES_ID);
        var explorerRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(ExplorerDescriptionProvider.DESCRIPTION_ID, List.of(GeneralViewEmptyTestProjectData.SemanticIds.MODEL_ID, GeneralViewEmptyTestProjectData.SemanticIds.PACKAGE_1_ID), filters);

        var input = new ExplorerEventInput(UUID.randomUUID(), GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID, explorerRepresentationId);
        var flux = this.explorerEventSubscriptionRunner.run(input).flux();
        TestTransaction.flagForCommit();
        TestTransaction.end();

        AtomicReference<String> treeId = new AtomicReference<>();
        AtomicReference<String> sysmlv2DocumentTreeItemId = new AtomicReference<>();
        AtomicReference<String> package1TreeItemId = new AtomicReference<>();

        var initialExplorerContentConsumer = assertRefreshedTreeThat(tree -> {
            assertThat(tree).isNotNull();
            treeId.set(tree.getId());
            // SysML and KerML libraries are at the root of the tree in the Sirius Web explorer.
            assertThat(tree.getChildren()).hasSize(95);
            Optional<TreeItem> optionalSysmlv2DocumentTreeItem = tree.getChildren().stream()
                    .filter(treeItem -> Objects.equals(treeItem.getLabel().toString(), "SysMLv2"))
                    .findFirst();
            assertThat(optionalSysmlv2DocumentTreeItem).isPresent();
            TreeItem sysmlv2DocumentTreeItem = optionalSysmlv2DocumentTreeItem.get();
            sysmlv2DocumentTreeItemId.set(sysmlv2DocumentTreeItem.getId());
            assertThat(sysmlv2DocumentTreeItem.isHasChildren()).isTrue();
            TreeItem package1TreeItem = sysmlv2DocumentTreeItem.getChildren().get(0);
            assertThat(package1TreeItem.getLabel().toString()).isEqualTo("Package 1");
            package1TreeItemId.set(package1TreeItem.getId());
        });

        // Retrieve the Ids of the root Namespace and the OwningMembership containing the package, they should be part
        // of the tree path.
        AtomicReference<String> rootNamespaceId = new AtomicReference<>();
        AtomicReference<String> owningMembershipId = new AtomicReference<>();

        Runnable getNamespaceAndMembershipIds = this.semanticRunnableFactory.createQueryRunnable(GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID,
                (editingContext, executeEditingContextFunctionInput) -> {
                    Optional<Object> optionalPackage1 = this.objectSearchService.getObject(editingContext, package1TreeItemId.get());
                    assertThat(optionalPackage1).isPresent().get().isInstanceOf(Package.class);
                    Package package1 = (Package) optionalPackage1.get();
                    EObject owningMembership = package1.eContainer();
                    assertThat(owningMembership).isInstanceOf(OwningMembership.class);
                    owningMembershipId.set(this.identityService.getId(owningMembership));
                    EObject rootNamespace = owningMembership.eContainer();
                    assertThat(rootNamespace).isInstanceOf(Namespace.class);
                    rootNamespaceId.set(this.identityService.getId(rootNamespace));
                    return new ExecuteEditingContextFunctionSuccessPayload(executeEditingContextFunctionInput.id(), true);
                });

        StepVerifier.create(flux)
                .consumeNextWith(initialExplorerContentConsumer)
                .then(getNamespaceAndMembershipIds)
                .thenCancel()
                .verify(Duration.ofSeconds(10));

        // The list of tree item Ids to expand when a GetTreePath query is called on Package 1 (since filters are
        // ignored by Sirius Web this list contains all the ancestors of Package 1, including the ones filtered out by
        // the explorer).
        List<String> treeItemIdsToExpand = this.treePathTester.getTreeItemIdsToExpand(GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID, treeId.get(), List.of(package1TreeItemId.get()));
        assertThat(treeItemIdsToExpand).hasSize(3);
        assertThat(treeItemIdsToExpand).containsExactly(owningMembershipId.get(), rootNamespaceId.get(), sysmlv2DocumentTreeItemId.get());
    }

    @DisplayName("GIVEN a SysML Project with a dependency to a library containing one Package, WHEN the explorer is displayed, THEN the library model is visible at the root of the explorer")
    @GivenSysONServer({ ProjectWithUsedBatmobileLibraryDependencyTestProjectData.SCRIPT_PATH })
    @Test
    public void getExplorerContentWithImportedLibraryContainingOnePackage() {
        List<String> filters = List.of(SysONTreeFilterConstants.HIDE_MEMBERSHIPS_TREE_ITEM_FILTER_ID);
        var explorerRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONExplorerTreeDescriptionId, List.of(), filters);
        var input = new ExplorerEventInput(UUID.randomUUID(), ProjectWithUsedBatmobileLibraryDependencyTestProjectData.EDITING_CONTEXT, explorerRepresentationId);
        var flux = this.explorerEventSubscriptionRunner.run(input).flux();
        TestTransaction.flagForCommit();
        TestTransaction.end();

        var initialExplorerContentConsumer = assertRefreshedTreeThat(tree -> {
            assertThat(tree).isNotNull();
            assertThat(tree.getChildren()).hasSize(3);
            TreeItem batmobileModel = tree.getChildren().get(0);
            assertThat(batmobileModel.getLabel().toString()).isEqualTo("Batmobile.sysml - Batmobile@1.0.0 [read-only]");
            TreeItem sysmlModel = tree.getChildren().get(1);
            assertThat(sysmlModel.getLabel().toString()).isEqualTo("SysMLv2.sysml");
            TreeItem librariesDirectory = tree.getChildren().get(2);
            assertThat(librariesDirectory.getLabel().toString()).isEqualTo("Libraries");
        });

        StepVerifier.create(flux)
                .consumeNextWith(initialExplorerContentConsumer)
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    @DisplayName("GIVEN a SysML Project with a dependency to a library containing one Package and one LibraryPackage, WHEN the explorer is displayed, THEN the library model is visible at the root of the explorer")
    @GivenSysONServer({ ProjectWithLibraryDependencyContainingPackageAndLibraryPackageTestProjectData.SCRIPT_PATH })
    @Test
    public void getExplorerContentWithImportedLibraryContainingPackageAndLibraryPackage() {
        List<String> filters = List.of(SysONTreeFilterConstants.HIDE_MEMBERSHIPS_TREE_ITEM_FILTER_ID);
        var explorerRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONExplorerTreeDescriptionId, List.of(), filters);
        var input = new ExplorerEventInput(UUID.randomUUID(), ProjectWithLibraryDependencyContainingPackageAndLibraryPackageTestProjectData.EDITING_CONTEXT, explorerRepresentationId);
        var flux = this.explorerEventSubscriptionRunner.run(input).flux();
        TestTransaction.flagForCommit();
        TestTransaction.end();

        var initialExplorerContentConsumer = assertRefreshedTreeThat(tree -> {
            assertThat(tree).isNotNull();
            assertThat(tree.getChildren()).hasSize(3);
            TreeItem batmobileModel = tree.getChildren().get(0);
            assertThat(batmobileModel.getLabel().toString()).isEqualTo("Library.sysml - LibraryWithOnePackageAndOneLibraryPackage@1.0.0 [read-only]");
            TreeItem sysmlModel = tree.getChildren().get(1);
            assertThat(sysmlModel.getLabel().toString()).isEqualTo("SysMLv2.sysml");
            TreeItem librariesDirectory = tree.getChildren().get(2);
            assertThat(librariesDirectory.getLabel().toString()).isEqualTo("Libraries");
        });

        StepVerifier.create(flux)
                .consumeNextWith(initialExplorerContentConsumer)
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    /**
     * Checks the palette of an imported library containing a library package.
     */
    @DisplayName("GIVEN a SysML Project with a dependency to a library containing one LibraryPackage, WHEN the explorer is displayed, THEN the library model is visible under the user libraries directory of the explorer")
    @GivenSysONServer({ ProjectWithLibraryDependencyContainingLibraryPackageTestProjectData.SCRIPT_PATH })
    @Test
    public void getExplorerContentWithImportedLibraryContainingLibraryPackage() {
        List<String> filters = List.of(SysONTreeFilterConstants.HIDE_MEMBERSHIPS_TREE_ITEM_FILTER_ID);
        var explorerRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONExplorerTreeDescriptionId,
                List.of(UUID.nameUUIDFromBytes("SysON_Libraries_Directory".getBytes()).toString(), UUID.nameUUIDFromBytes("SysON_User_Libraries_Directory".getBytes()).toString()), filters);
        var input = new ExplorerEventInput(UUID.randomUUID(), ProjectWithLibraryDependencyContainingLibraryPackageTestProjectData.EDITING_CONTEXT, explorerRepresentationId);
        var flux = this.explorerEventSubscriptionRunner.run(input).flux();
        TestTransaction.flagForCommit();
        TestTransaction.end();

        var treeId = new AtomicReference<String>();
        var userLibId = new AtomicReference<String>();

        var initialExplorerContentConsumer = assertRefreshedTreeThat(tree -> {
            treeId.set(tree.getId());
            assertThat(tree).isNotNull();
            assertThat(tree.getChildren()).hasSize(2);
            TreeItem sysmlModel = tree.getChildren().get(0);
            assertThat(sysmlModel.getLabel().toString()).isEqualTo("SysMLv2.sysml");
            TreeItem librariesDirectory = tree.getChildren().get(1);
            assertThat(librariesDirectory.getLabel().toString()).isEqualTo("Libraries");
            assertThat(librariesDirectory.isHasChildren()).isTrue();
            List<TreeItem> librariesDirectoryChildren = librariesDirectory.getChildren();
            assertThat(librariesDirectoryChildren).hasSize(3);
            assertThat(librariesDirectoryChildren.get(2).getLabel().toString()).isEqualTo("User libraries");
            TreeItem userLibrariesDirectory = librariesDirectoryChildren.get(2);
            assertThat(userLibrariesDirectory.isHasChildren()).isTrue();
            List<TreeItem> userLibrariesChildren = userLibrariesDirectory.getChildren();
            assertThat(userLibrariesChildren).hasSize(1);
            TreeItem userLibTreeItem = userLibrariesChildren.get(0);
            assertThat(userLibTreeItem.getLabel().toString()).isEqualTo("Library.sysml - LibraryWithOneLibraryPackage@1.0.0 [read-only]");
            userLibId.set(userLibTreeItem.getId());
        });

        Runnable getUserLibContextMenuActions = () -> this.treeItemPaletteExecutor.execute(
                ProjectWithLibraryDependencyContainingLibraryPackageTestProjectData.EDITING_CONTEXT,
                treeId.get(),
                userLibId.get())
                .hasPaletteEntriesIds(entries -> assertThat(entries).containsExactlyInAnyOrder(
                        SysONExplorerTreeItemContextMenuEntryProvider.OPEN_TEXTUAL_EDITOR_MENU_ENTRY_CONTRIBUTION_ID,
                        ExplorerTreeItemContextMenuEntryProvider.DOWNLOAD_DOCUMENT,
                        ExplorerTreeItemContextMenuEntryProvider.UPDATE_LIBRARY,
                        ExplorerTreeItemContextMenuEntryProvider.REMOVE_LIBRARY,
                        ExplorerTreeItemContextMenuEntryProvider.EXPAND_ALL,
                        ExplorerTreeItemContextMenuEntryProvider.COLLAPSE_ALL));


        StepVerifier.create(flux)
                .consumeNextWith(initialExplorerContentConsumer)
                .then(getUserLibContextMenuActions)
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    /**
     * Checks the palette of an imported library containing a comment and library package.
     */
    @DisplayName("GIVEN a SysML Project with a dependency to a library containing a Comment and a LibraryPackage, WHEN the explorer is displayed, THEN the library model is visible under the user libraries directory of the explorer")
    @GivenSysONServer({ ProjectWithLibraryDependencyContainingCommentAndLibraryPackageTestProjectData.SCRIPT_PATH })
    @Test
    public void getExplorerContentWithImportedLibraryContainingCommentAndLibraryPackage() {
        List<String> filters = List.of(SysONTreeFilterConstants.HIDE_MEMBERSHIPS_TREE_ITEM_FILTER_ID);
        var explorerRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONExplorerTreeDescriptionId,
                List.of(UUID.nameUUIDFromBytes("SysON_Libraries_Directory".getBytes()).toString(), UUID.nameUUIDFromBytes("SysON_User_Libraries_Directory".getBytes()).toString()), filters);
        var input = new ExplorerEventInput(UUID.randomUUID(), ProjectWithLibraryDependencyContainingCommentAndLibraryPackageTestProjectData.EDITING_CONTEXT, explorerRepresentationId);
        var flux = this.explorerEventSubscriptionRunner.run(input).flux();
        TestTransaction.flagForCommit();
        TestTransaction.end();

        var treeId = new AtomicReference<String>();
        var userLibId = new AtomicReference<String>();

        var initialExplorerContentConsumer = assertRefreshedTreeThat(tree -> {
            treeId.set(tree.getId());
            assertThat(tree).isNotNull();
            assertThat(tree.getChildren()).hasSize(2);
            TreeItem sysmlModel = tree.getChildren().get(0);
            assertThat(sysmlModel.getLabel().toString()).isEqualTo("SysMLv2.sysml");
            TreeItem librariesDirectory = tree.getChildren().get(1);
            assertThat(librariesDirectory.getLabel().toString()).isEqualTo("Libraries");
            assertThat(librariesDirectory.isHasChildren()).isTrue();
            List<TreeItem> librariesDirectoryChildren = librariesDirectory.getChildren();
            assertThat(librariesDirectoryChildren).hasSize(3);
            assertThat(librariesDirectoryChildren.get(2).getLabel().toString()).isEqualTo("User libraries");
            TreeItem userLibrariesDirectory = librariesDirectoryChildren.get(2);
            assertThat(userLibrariesDirectory.isHasChildren()).isTrue();
            List<TreeItem> userLibrariesChildren = userLibrariesDirectory.getChildren();
            assertThat(userLibrariesChildren).hasSize(1);
            TreeItem userLibTreeItem = userLibrariesChildren.get(0);
            assertThat(userLibTreeItem.getLabel().toString()).isEqualTo("LibraryWithOneCommentAndOneLibraryPackage.sysml - LibraryWithOneCommentAndOneLibraryPackage@1.0.0 [read-only]");
            userLibId.set(userLibTreeItem.getId());
        });

        Runnable getUserLibContextMenuActions = () -> this.treeItemPaletteExecutor.execute(
                ProjectWithLibraryDependencyContainingCommentAndLibraryPackageTestProjectData.EDITING_CONTEXT,
                treeId.get(),
                userLibId.get())
                .hasPaletteEntriesIds(entries -> assertThat(entries).containsExactlyInAnyOrder(
                        SysONExplorerTreeItemContextMenuEntryProvider.OPEN_TEXTUAL_EDITOR_MENU_ENTRY_CONTRIBUTION_ID,
                        ExplorerTreeItemContextMenuEntryProvider.DOWNLOAD_DOCUMENT,
                        ExplorerTreeItemContextMenuEntryProvider.UPDATE_LIBRARY,
                        ExplorerTreeItemContextMenuEntryProvider.REMOVE_LIBRARY,
                        ExplorerTreeItemContextMenuEntryProvider.EXPAND_ALL,
                        ExplorerTreeItemContextMenuEntryProvider.COLLAPSE_ALL));

        StepVerifier.create(flux)
                .consumeNextWith(initialExplorerContentConsumer)
                .then(getUserLibContextMenuActions)
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    @DisplayName("GIVEN a SysML library containing a LibraryPackage, WHEN the explorer is displayed on the library's semantic data, THEN the library model is visible at the root of the explorer")
    @GivenSysONServer({ ProjectWithLibraryDependencyContainingLibraryPackageTestProjectData.SCRIPT_PATH })
    @Test
    public void getExplorerContentOnLibrarySemanticDataWithLibraryPackage() {
        List<String> filters = List.of(SysONTreeFilterConstants.HIDE_MEMBERSHIPS_TREE_ITEM_FILTER_ID);
        var explorerRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONExplorerTreeDescriptionId,
                List.of(), filters);
        var input = new ExplorerEventInput(UUID.randomUUID(), ProjectWithLibraryDependencyContainingLibraryPackageTestProjectData.LIBRARY_EDITING_CONTEXT, explorerRepresentationId);
        var flux = this.explorerEventSubscriptionRunner.run(input).flux();
        TestTransaction.flagForCommit();
        TestTransaction.end();

        var initialExplorerContentConsumer = assertRefreshedTreeThat(tree -> {
            assertThat(tree).isNotNull();
            assertThat(tree.getChildren()).hasSize(2);
            TreeItem sysmlModel = tree.getChildren().get(0);
            assertThat(sysmlModel.getLabel().toString()).isEqualTo("Library.sysml - LibraryWithOneLibraryPackage@1.0.0");
            TreeItem librariesDirectory = tree.getChildren().get(1);
            assertThat(librariesDirectory.getLabel().toString()).isEqualTo("Libraries");
        });

        StepVerifier.create(flux)
                .consumeNextWith(initialExplorerContentConsumer)
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    @DisplayName("GIVEN a SysML library containing a Package and a LibraryPackage, WHEN the explorer is displayed on the library's semantic data, THEN the library model is visible at the root of the explorer")
    @GivenSysONServer({ ProjectWithLibraryDependencyContainingPackageAndLibraryPackageTestProjectData.SCRIPT_PATH })
    @Test
    public void getExplorerContentOnLibrarySemanticDataWithPackage() {
        List<String> filters = List.of(SysONTreeFilterConstants.HIDE_MEMBERSHIPS_TREE_ITEM_FILTER_ID);
        var explorerRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONExplorerTreeDescriptionId,
                List.of(), filters);
        var input = new ExplorerEventInput(UUID.randomUUID(), ProjectWithLibraryDependencyContainingPackageAndLibraryPackageTestProjectData.LIBRARY_EDITING_CONTEXT, explorerRepresentationId);
        var flux = this.explorerEventSubscriptionRunner.run(input).flux();
        TestTransaction.flagForCommit();
        TestTransaction.end();

        var initialExplorerContentConsumer = assertRefreshedTreeThat(tree -> {
            assertThat(tree).isNotNull();
            assertThat(tree.getChildren()).hasSize(2);
            TreeItem sysmlModel = tree.getChildren().get(0);
            assertThat(sysmlModel.getLabel().toString()).isEqualTo("Library.sysml - LibraryWithOnePackageAndOneLibraryPackage@1.0.0");
            TreeItem librariesDirectory = tree.getChildren().get(1);
            assertThat(librariesDirectory.getLabel().toString()).isEqualTo("Libraries");
        });

        StepVerifier.create(flux)
                .consumeNextWith(initialExplorerContentConsumer)
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    /**
     * Requests palettes for a document, namespace, package, view usage and diagram, then checks the tools available
     * for each item, including semantic deletion with impact analysis.
     */
    @DisplayName("GIVEN the SysON Explorer, WHEN tree item context menu is requested, THEN the returned tree items are the appropriate one.")
    @GivenSysONServer({ GeneralViewEmptyTestProjectData.SCRIPT_PATH })
    @Test
    public void sysONExplorerTreeItemContextMenuEntriesTest() {
        // GIVEN an explorer with a package and a view usage owning a diagram
        var expandedItemIds = List.of(
                GeneralViewEmptyTestProjectData.SemanticIds.MODEL_ID,
                GeneralViewEmptyTestProjectData.SemanticIds.ROOT_NS_ID,
                GeneralViewEmptyTestProjectData.SemanticIds.PACKAGE_1_ID,
                GeneralViewEmptyTestProjectData.SemanticIds.VIEW_USAGE_ID);

        List<String> filters = List.of(SysONTreeFilterConstants.HIDE_MEMBERSHIPS_TREE_ITEM_FILTER_ID);
        var explorerRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONExplorerTreeDescriptionId, expandedItemIds, filters);
        var input = new ExplorerEventInput(UUID.randomUUID(), GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID, explorerRepresentationId);
        var flux = this.explorerEventSubscriptionRunner.run(input).flux();
        TestTransaction.flagForCommit();
        TestTransaction.end();

        var treeId = new AtomicReference<String>();
        Consumer<Object> initialTreeContentConsumer = assertRefreshedTreeThat(tree -> {
            assertThat(tree).isNotNull();
            treeId.set(tree.getId());
            assertThat(tree.getChildren()).hasSize(2);
            TreeItem sysmlModel = tree.getChildren().get(0);
            assertThat(sysmlModel).isNotNull();
            assertThat(sysmlModel.getChildren()).hasSize(1);
            TreeItem rootNS = sysmlModel.getChildren().get(0);
            assertThat(rootNS).isNotNull();
            assertThat(rootNS.getChildren()).hasSize(1);
            TreeItem pkg1 = rootNS.getChildren().get(0);
            assertThat(pkg1).isNotNull();
            assertThat(pkg1.getChildren()).hasSize(1);
            TreeItem view1 = pkg1.getChildren().get(0);
            assertThat(view1).isNotNull();
            assertThat(view1.getChildren()).hasSize(2);
            TreeItem diagram = view1.getChildren().get(0);
            assertThat(diagram).isNotNull();
            assertThat(diagram.isDeletable()).isFalse();
        });

        Runnable getDocumentContextMenuActions = () -> this.treeItemPaletteExecutor.execute(GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID, treeId.get(), GeneralViewEmptyTestProjectData.SemanticIds.MODEL_ID)
                .hasPaletteEntriesIds(entries -> assertThat(entries).containsExactlyInAnyOrder(
                        ExplorerTreeItemContextMenuEntryProvider.NEW_ROOT_OBJECT,
                        SysONExplorerTreeItemContextMenuEntryProvider.OPEN_TEXTUAL_EDITOR_MENU_ENTRY_CONTRIBUTION_ID,
                        ExplorerTreeItemContextMenuEntryProvider.DOWNLOAD_DOCUMENT,
                        ExplorerTreeItemContextMenuEntryProvider.EXPAND_ALL,
                        ExplorerTreeItemContextMenuEntryProvider.COLLAPSE_ALL));

        Runnable getRootNSContextMenuActions = () -> this.treeItemPaletteExecutor.execute(GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID, treeId.get(), GeneralViewEmptyTestProjectData.SemanticIds.ROOT_NS_ID)
                .hasPaletteEntriesIds(entries -> assertThat(entries).hasSize(7)
                        .contains(ExplorerTreeItemContextMenuEntryProvider.NEW_OBJECT)
                        .contains(ExplorerTreeItemContextMenuEntryProvider.NEW_REPRESENTATION)
                        .contains(SysONExplorerTreeItemContextMenuEntryProvider.NEW_OBJECTS_FROM_TEXT_MENU_ENTRY_CONTRIBUTION_ID)
                        .contains(ExplorerTreeItemContextMenuEntryProvider.EXPAND_ALL, ExplorerTreeItemContextMenuEntryProvider.COLLAPSE_ALL)
                        .contains(ExplorerTreeItemContextMenuEntryProvider.DUPLICATE_OBJECT))
                .hasPaletteEntriesLabels(entries -> assertThat(entries).hasSize(7)
                        .contains(SysONExplorerTreeItemContextMenuEntryProvider.NEW_OBJECTS_FROM_TEXT_MENU_ENTRY_LABEL));

        Runnable getPackageElementContextMenuActions = () -> this.treeItemPaletteExecutor.execute(GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID, treeId.get(), GeneralViewEmptyTestProjectData.SemanticIds.PACKAGE_1_ID)
                .hasPaletteEntriesIds(entries -> assertThat(entries).hasSize(7)
                        .contains(ExplorerTreeItemContextMenuEntryProvider.NEW_OBJECT)
                        .contains(ExplorerTreeItemContextMenuEntryProvider.NEW_REPRESENTATION)
                        .contains(SysONExplorerTreeItemContextMenuEntryProvider.NEW_OBJECTS_FROM_TEXT_MENU_ENTRY_CONTRIBUTION_ID)
                        .contains(ExplorerTreeItemContextMenuEntryProvider.EXPAND_ALL, ExplorerTreeItemContextMenuEntryProvider.COLLAPSE_ALL)
                        .contains(ExplorerTreeItemContextMenuEntryProvider.DUPLICATE_OBJECT))
                .hasPaletteEntriesLabels(entries -> assertThat(entries).hasSize(7)
                        .contains(SysONExplorerTreeItemContextMenuEntryProvider.NEW_OBJECTS_FROM_TEXT_MENU_ENTRY_LABEL));

        Runnable getViewUsageElementContextMenuActions = () -> this.treeItemPaletteExecutor.execute(GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID, treeId.get(), GeneralViewEmptyTestProjectData.SemanticIds.VIEW_USAGE_ID)
                // no NewRepresentation on a ViewUsage which already contains a standard diagram or requirements-table
                // but New Expression is available
                .hasPaletteEntriesIds(entries -> assertThat(entries).hasSize(7)
                        .contains(ExplorerTreeItemContextMenuEntryProvider.NEW_OBJECT)
                        .contains(SysONExplorerTreeItemContextMenuEntryProvider.NEW_OBJECTS_FROM_TEXT_MENU_ENTRY_CONTRIBUTION_ID)
                        .contains(ExplorerTreeItemContextMenuEntryProvider.EXPAND_ALL, ExplorerTreeItemContextMenuEntryProvider.COLLAPSE_ALL)
                        .contains(ExplorerTreeItemContextMenuEntryProvider.DUPLICATE_OBJECT)
                        .contains(SysONExplorerTreeItemContextMenuEntryProvider.CREATE_EXPRESSION_MENU_ENTRY_CONTRIBUTION_ID))
                .hasPaletteEntriesLabels(entries -> assertThat(entries).hasSize(7)
                        .contains(SysONExplorerTreeItemContextMenuEntryProvider.NEW_OBJECTS_FROM_TEXT_MENU_ENTRY_LABEL)
                        .contains(SysONExplorerTreeItemContextMenuEntryProvider.CREATE_EXPRESSION_MENU_ENTRY_LABEL));

        Runnable getDiagramContextMenuActions = () -> this.treeItemPaletteExecutor.execute(GeneralViewEmptyTestProjectData.EDITING_CONTEXT_ID, treeId.get(), GeneralViewEmptyTestProjectData.GraphicalIds.DIAGRAM_ID)
                // no duplicate representation on standard diagram or requirements-table
                .hasPaletteEntriesIds(entries -> assertThat(entries).hasSize(0));

        StepVerifier.create(flux)
                .consumeNextWith(initialTreeContentConsumer)
                // WHEN each palette is requested, THEN its tools match the kind of tree item
                .then(getDocumentContextMenuActions)
                .then(getRootNSContextMenuActions)
                .then(getPackageElementContextMenuActions)
                .then(getViewUsageElementContextMenuActions)
                .then(getDiagramContextMenuActions)
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    /**
     * Displays states containing expressions and requests an owning state's palette, then checks the textual
     * expression labels and the available tools.
     */
    @DisplayName("GIVEN the SysON Explorer, WHEN displaying an Expression item, THEN the item's label shows the textual representation of the expression")
    @GivenSysONServer({ ActionTransitionUsagesProjectData.SCRIPT_PATH })
    @Test
    public void sysONExplorerTreeExpressionLabelTest() {
        // GIVEN an explorer displaying states containing expressions
        List<String> defaultFilters = this.explorerDefaultFiltersSearchService.findTreeDefaultFilterIds(ActionTransitionUsagesProjectData.EDITING_CONTEXT_ID, this.sysONExplorerTreeDescriptionId);

        var expandedItemIds = List.of(
                ActionTransitionUsagesProjectData.SemanticIds.DOCUMENT_ID,
                ActionTransitionUsagesProjectData.SemanticIds.PACKAGE_1_ID,
                ActionTransitionUsagesProjectData.SemanticIds.A0_ID,
                ActionTransitionUsagesProjectData.SemanticIds.S1_ID,
                ActionTransitionUsagesProjectData.SemanticIds.S2_ID);

        var explorerRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONExplorerTreeDescriptionId, expandedItemIds, defaultFilters);
        var input = new ExplorerEventInput(UUID.randomUUID(), ActionTransitionUsagesProjectData.EDITING_CONTEXT_ID, explorerRepresentationId);
        var flux = this.explorerEventSubscriptionRunner.run(input).flux();
        TestTransaction.flagForCommit();
        TestTransaction.end();

        var treeId = new AtomicReference<String>();
        Consumer<Object> initialTreeContentConsumer = assertRefreshedTreeThat(tree -> {
            assertThat(tree).isNotNull();
            treeId.set(tree.getId());
            assertThat(tree.getChildren()).hasSize(2);
            var documentItem = tree.getChildren().get(0);
            assertThat(documentItem.getChildren()).hasSize(1);
            assertThat(documentItem.getLabel().toString()).isEqualTo("ActionTransitionUsage.sysml");
            var packageItem = documentItem.getChildren().get(0);
            assertThat(packageItem.getLabel().toString()).isEqualTo("Package 1");
            assertThat(packageItem.getChildren()).hasSize(3);
            var a0Item = packageItem.getChildren().get(0);
            assertThat(a0Item.getLabel().toString()).isEqualTo("a0");
            assertThat(a0Item.getChildren()).hasSize(7);
            var s1Item = a0Item.getChildren().get(5);
            assertThat(s1Item.getLabel().toString()).isEqualTo("S1");
            assertThat(s1Item.getChildren()).hasSize(3);
            var expr1Item = s1Item.getChildren().get(0);
            assertThat(expr1Item.getKind()).isEqualTo("siriusComponents://semantic?domain=sysml&entity=OperatorExpression");
            assertThat(expr1Item.getLabel().toString()).isEqualTo("attr1 < 1");

            var s2Item = a0Item.getChildren().get(6);
            assertThat(s2Item.getLabel().toString()).isEqualTo("S2");
            assertThat(s2Item.getChildren()).hasSize(3);
            var expr2Item = s2Item.getChildren().get(0);
            assertThat(expr2Item.getKind()).isEqualTo("siriusComponents://semantic?domain=sysml&entity=OperatorExpression");
            assertThat(expr2Item.getLabel().toString()).isEqualTo("attr1 < 0");
        });

        Runnable getDocumentContextMenuActions = () -> this.treeItemPaletteExecutor.execute(ActionTransitionUsagesProjectData.EDITING_CONTEXT_ID, treeId.get(), ActionTransitionUsagesProjectData.SemanticIds.S1_ID)
                .hasPaletteEntriesIds(entries -> assertThat(entries).hasSize(9)
                        .contains(ExplorerTreeItemContextMenuEntryProvider.COLLAPSE_ALL)
                        .contains(SysONExplorerTreeItemContextMenuEntryProvider.EDIT_EXPRESSION_MENU_ENTRY_CONTRIBUTION_ID)
                        .contains(SysONExplorerTreeItemContextMenuEntryProvider.DELETE_EXPRESSION_MENU_ENTRY_CONTRIBUTION_ID))
                .hasPaletteEntriesLabels(entries -> assertThat(entries)
                        .contains(SysONExplorerTreeItemContextMenuEntryProvider.EDIT_EXPRESSION_MENU_ENTRY_LABEL)
                        .contains(SysONExplorerTreeItemContextMenuEntryProvider.DELETE_EXPRESSION_MENU_ENTRY_LABEL));

        StepVerifier.create(flux)
                // WHEN the explorer is rendered, THEN its expressions have textual labels
                .consumeNextWith(initialTreeContentConsumer)
                // WHEN the state's palette is requested, THEN expression and deletion tools are available
                .then(getDocumentContextMenuActions)
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    @DisplayName("GIVEN the SysON Explorer, WHEN displaying an Expression item, THEN its internal details are hidden by default")
    @GivenSysONServer({ ExpressionSamplesProjectData.SCRIPT_PATH })
    @Test
    public void sysONExplorerHidesExpressionInternalsByDefault() {
        List<String> defaultFilters = this.explorerDefaultFiltersSearchService.findTreeDefaultFilterIds(ExpressionSamplesProjectData.EDITING_CONTEXT_ID, this.sysONExplorerTreeDescriptionId);

        var expandedItemIds = ExpressionSamplesProjectData.SemanticIds.ALL_IDS;

        var explorerRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONExplorerTreeDescriptionId, expandedItemIds, defaultFilters);
        var input = new ExplorerEventInput(UUID.randomUUID(), ExpressionSamplesProjectData.EDITING_CONTEXT_ID, explorerRepresentationId);
        var flux = this.explorerEventSubscriptionRunner.run(input).flux();
        TestTransaction.flagForCommit();
        TestTransaction.end();

        var treeId = new AtomicReference<String>();
        Consumer<Object> initialTreeContentConsumer = assertRefreshedTreeThat(tree -> {
            assertThat(tree).isNotNull();
            treeId.set(tree.getId());
            assertThat(tree.getChildren()).hasSize(2);
            var documentItem = tree.getChildren().get(0);
            assertThat(documentItem.getChildren()).hasSize(1);
            assertThat(documentItem.getLabel().toString()).isEqualTo("expressions.sysml");
            var packageItem = documentItem.getChildren().get(0);
            assertThat(packageItem.getLabel().toString()).isEqualTo("Expressions");

            assertThat(packageItem.getChildren()).hasSize(7);

            var tankItem = this.getChildByLabel(packageItem, "Tank");
            assertThat(tankItem).isPresent();

            var maxVolumeAttribute = this.getChildByLabel(tankItem.get(), "maxVolume");
            assertThat(maxVolumeAttribute).isPresent();
            assertThat(maxVolumeAttribute.get().getChildren()).hasSize(2);
            var maxVolumeAttributeValueItem = maxVolumeAttribute.get().getChildren().get(0);
            assertThat(maxVolumeAttributeValueItem.getLabel().toString()).isEqualTo("100.0 * minVolume");
            assertThat(maxVolumeAttributeValueItem.getChildren()).isEmpty(); // Details filtered out by default

            var pressureLimitAttribute = this.getChildByLabel(tankItem.get(), "pressureLimit");
            assertThat(pressureLimitAttribute).isPresent();
            assertThat(pressureLimitAttribute.get().getChildren()).hasSize(1);
            var pressureLimitAttributeValueItem = pressureLimitAttribute.get().getChildren().get(0);
            assertThat(pressureLimitAttributeValueItem.getLabel().toString()).isEqualTo("pressure <= maxPressure");
            assertThat(pressureLimitAttributeValueItem.getChildren()).isEmpty(); // Details filtered out by default

        });

        StepVerifier.create(flux)
                .consumeNextWith(initialTreeContentConsumer)
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    @DisplayName("GIVEN the SysON Explorer, WHEN displaying an Expression item, THEN its internal details can be revealed by disabling the corresponding filter")
    @GivenSysONServer({ ExpressionSamplesProjectData.SCRIPT_PATH })
    @Test
    public void sysONExplorerExpressionInternalsCanBeRevealed() {
        List<String> defaultFilters = this.explorerDefaultFiltersSearchService.findTreeDefaultFilterIds(ExpressionSamplesProjectData.EDITING_CONTEXT_ID, this.sysONExplorerTreeDescriptionId);
        // Keep all defaults but HIDE_EXPRESSION_INTERNALS_ID
        List<String> activeFilters = defaultFilters.stream().filter(filterId -> !SysONTreeFilterConstants.HIDE_EXPRESSION_INTERNALS_ID.equals(filterId)).toList();

        var expandedItemIds = ExpressionSamplesProjectData.SemanticIds.ALL_IDS;

        var explorerRepresentationId = this.representationIdBuilder.buildExplorerRepresentationId(this.sysONExplorerTreeDescriptionId, expandedItemIds, activeFilters);
        var input = new ExplorerEventInput(UUID.randomUUID(), ExpressionSamplesProjectData.EDITING_CONTEXT_ID, explorerRepresentationId);
        var flux = this.explorerEventSubscriptionRunner.run(input).flux();
        TestTransaction.flagForCommit();
        TestTransaction.end();

        var treeId = new AtomicReference<String>();
        Consumer<Object> initialTreeContentConsumer = assertRefreshedTreeThat(tree -> {
            assertThat(tree).isNotNull();
            treeId.set(tree.getId());
            assertThat(tree.getChildren()).hasSize(2);
            var documentItem = tree.getChildren().get(0);
            assertThat(documentItem.getChildren()).hasSize(1);
            assertThat(documentItem.getLabel().toString()).isEqualTo("expressions.sysml");
            var packageItem = documentItem.getChildren().get(0);
            assertThat(packageItem.getLabel().toString()).isEqualTo("Expressions");

            assertThat(packageItem.getChildren()).hasSize(7);

            var tankItem = this.getChildByLabel(packageItem, "Tank");
            assertThat(tankItem).isPresent();

            var maxVolumeAttribute = this.getChildByLabel(tankItem.get(), "maxVolume");
            assertThat(maxVolumeAttribute).isPresent();
            assertThat(maxVolumeAttribute.get().getChildren()).hasSize(2);
            var maxVolumeAttributeValueItem = maxVolumeAttribute.get().getChildren().get(0);
            assertThat(maxVolumeAttributeValueItem.getLabel().toString()).isEqualTo("100.0 * minVolume");
            assertThat(maxVolumeAttributeValueItem.getChildren()).hasSize(2); // Details visible

            var pressureLimitAttribute = this.getChildByLabel(tankItem.get(), "pressureLimit");
            assertThat(pressureLimitAttribute).isPresent();
            assertThat(pressureLimitAttribute.get().getChildren()).hasSize(1);
            var pressureLimitAttributeValueItem = pressureLimitAttribute.get().getChildren().get(0);
            assertThat(pressureLimitAttributeValueItem.getLabel().toString()).isEqualTo("pressure <= maxPressure");
            assertThat(pressureLimitAttributeValueItem.getChildren()).hasSize(2); // Details visible

        });

        StepVerifier.create(flux)
                .consumeNextWith(initialTreeContentConsumer)
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    private Optional<TreeItem> getChildByLabel(TreeItem parent, String label) {
        return parent.getChildren().stream().filter(child -> child.getLabel().toString().equals(label)).findFirst();
    }
}
