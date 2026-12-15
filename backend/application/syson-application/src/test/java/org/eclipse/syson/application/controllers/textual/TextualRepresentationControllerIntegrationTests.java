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
package org.eclipse.syson.application.controllers.textual;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.eclipse.sirius.components.trees.tests.TreeEventPayloadConsumer.assertRefreshedTreeThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.jayway.jsonpath.JsonPath;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.sirius.components.collaborative.api.ChangeDescription;
import org.eclipse.sirius.components.collaborative.api.ChangeKind;
import org.eclipse.sirius.components.collaborative.api.IDanglingRepresentationDeletionService;
import org.eclipse.sirius.components.collaborative.api.IRepresentationMetadataPersistenceService;
import org.eclipse.sirius.components.collaborative.dto.CreateRepresentationInput;
import org.eclipse.sirius.components.collaborative.dto.CreateRepresentationSuccessPayload;
import org.eclipse.sirius.components.collaborative.trees.dto.DeleteTreeItemInput;
import org.eclipse.sirius.components.collaborative.trees.dto.RenameTreeItemInput;
import org.eclipse.sirius.components.core.api.ErrorPayload;
import org.eclipse.sirius.components.core.api.IEditService;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IEditingContextPersistenceService;
import org.eclipse.sirius.components.core.api.IEditingContextSearchService;
import org.eclipse.sirius.components.core.api.IInput;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.core.api.IPayload;
import org.eclipse.sirius.components.core.api.SuccessPayload;
import org.eclipse.sirius.components.diagrams.Diagram;
import org.eclipse.sirius.components.emf.ResourceMetadataAdapter;
import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.sirius.components.graphql.api.UploadFile;
import org.eclipse.sirius.components.graphql.tests.CreateRepresentationMutationRunner;
import org.eclipse.sirius.components.graphql.tests.ExecuteEditingContextFunctionInput;
import org.eclipse.sirius.components.graphql.tests.ExecuteEditingContextFunctionRunner;
import org.eclipse.sirius.components.graphql.tests.api.IGraphQLRequestor;
import org.eclipse.sirius.components.trees.TreeItem;
import org.eclipse.sirius.components.trees.tests.graphql.DeleteTreeItemMutationRunner;
import org.eclipse.sirius.components.trees.tests.graphql.InitialDirectEditTreeItemLabelQueryRunner;
import org.eclipse.sirius.components.trees.tests.graphql.RenameTreeItemMutationRunner;
import org.eclipse.sirius.components.trees.tests.graphql.TreeItemPaletteExecutor;
import org.eclipse.sirius.web.application.document.dto.CreateDocumentInput;
import org.eclipse.sirius.web.application.document.dto.UploadDocumentInput;
import org.eclipse.sirius.web.application.document.dto.UploadDocumentSuccessPayload;
import org.eclipse.sirius.web.application.project.dto.UploadProjectInput;
import org.eclipse.sirius.web.application.project.services.UploadProjectSuccessPayload;
import org.eclipse.sirius.web.application.project.services.api.IProjectUploadApplicationService;
import org.eclipse.sirius.web.application.undo.dto.RedoInput;
import org.eclipse.sirius.web.application.undo.dto.UndoInput;
import org.eclipse.sirius.web.application.views.explorer.ExplorerEventInput;
import org.eclipse.sirius.web.application.views.explorer.services.ExplorerTreeItemContextMenuEntryProvider;
import org.eclipse.sirius.web.application.views.viewsexplorer.ViewsExplorerEventInput;
import org.eclipse.sirius.web.core.domain.results.Failure;
import org.eclipse.sirius.web.domain.boundedcontexts.representationdata.RepresentationMetadata;
import org.eclipse.sirius.web.domain.boundedcontexts.representationdata.services.api.IRepresentationMetadataDeletionService;
import org.eclipse.sirius.web.domain.boundedcontexts.representationdata.services.api.IRepresentationMetadataSearchService;
import org.eclipse.sirius.web.domain.boundedcontexts.representationdata.services.api.IRepresentationMetadataUpdateService;
import org.eclipse.sirius.web.domain.boundedcontexts.semanticdata.Document;
import org.eclipse.sirius.web.domain.boundedcontexts.semanticdata.SemanticData;
import org.eclipse.sirius.web.domain.boundedcontexts.semanticdata.services.api.ISemanticDataSearchService;
import org.eclipse.sirius.web.projects.semanticdata.domain.services.api.IProjectSemanticDataSearchService;
import org.eclipse.sirius.web.tests.graphql.CreateDocumentMutationRunner;
import org.eclipse.sirius.web.tests.graphql.UploadDocumentMutationRunner;
import org.eclipse.sirius.web.tests.graphql.ViewsExplorerEventSubscriptionRunner;
import org.eclipse.sirius.web.tests.services.api.IGivenInitialServerState;
import org.eclipse.sirius.web.tests.services.explorer.ExplorerEventSubscriptionRunner;
import org.eclipse.sirius.web.tests.services.representation.RepresentationIdBuilder;
import org.eclipse.sirius.web.tests.undoredo.RedoMutationRunner;
import org.eclipse.sirius.web.tests.undoredo.UndoMutationRunner;
import org.eclipse.syson.AbstractIntegrationTests;
import org.eclipse.syson.application.data.GeneralViewWithTopNodesTestProjectData;
import org.eclipse.syson.application.data.SimpleProjectElementsTestProjectData;
import org.eclipse.syson.application.sysmlv2.SysMLv2StereotypeProvider;
import org.eclipse.syson.application.sysmlv2.api.IDefaultSysMLv2ResourceProvider;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.tests.api.GivenSysONServer;
import org.eclipse.syson.textual.view.description.TextualViewDescription;
import org.eclipse.syson.textual.view.handlers.TextualViewCreationService;
import org.eclipse.syson.textual.view.query.TextualDocumentPersistenceService;
import org.eclipse.syson.textual.view.query.TextualSavePersistenceService;
import org.eclipse.syson.tree.explorer.view.SysONTreeViewDescriptionProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.jdbc.core.mapping.AggregateReference;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.annotation.Transactional;

import reactor.test.StepVerifier;

/**
 * Exercises document-scoped textual views through GraphQL.
 *
 * @author gcoutable
 */
@Transactional
@SuppressWarnings("checkstyle:MultipleStringLiterals")
@GivenSysONServer({ GeneralViewWithTopNodesTestProjectData.SCRIPT_PATH })
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public class TextualRepresentationControllerIntegrationTests extends AbstractIntegrationTests {

    private static final String DOCUMENT_ID = "9aaf2742-017e-43ad-b5f1-210e2305c63a";

    @Autowired
    private IGivenInitialServerState givenInitialServerState;

    @Autowired
    private CreateRepresentationMutationRunner createRepresentationMutationRunner;

    @Autowired
    private CreateDocumentMutationRunner createDocumentMutationRunner;

    @Autowired
    private UploadDocumentMutationRunner uploadDocumentMutationRunner;

    @Autowired
    private ExplorerEventSubscriptionRunner explorerEventSubscriptionRunner;

    @Autowired
    private TreeItemPaletteExecutor treeItemPaletteExecutor;

    @Autowired
    private DeleteTreeItemMutationRunner deleteTreeItemMutationRunner;

    @Autowired
    private RenameTreeItemMutationRunner renameTreeItemMutationRunner;

    @Autowired
    private InitialDirectEditTreeItemLabelQueryRunner initialDirectEditTreeItemLabelQueryRunner;

    @Autowired
    private UndoMutationRunner undoMutationRunner;

    @Autowired
    private RedoMutationRunner redoMutationRunner;

    @Autowired
    private IEditingContextSearchService editingContextSearchService;

    @Autowired
    private IDefaultSysMLv2ResourceProvider resourceProvider;

    @Autowired
    private TextualSavePersistenceService documentPersistenceService;

    @MockitoSpyBean
    private TextualDocumentPersistenceService documentLifecyclePersistence;

    @Autowired
    private TextualViewCreationService textualViewCreationService;

    @Autowired
    private IProjectUploadApplicationService projectUploadService;

    @Autowired
    private IProjectSemanticDataSearchService projectSemanticDataSearchService;

    @MockitoSpyBean
    private IRepresentationMetadataPersistenceService metadataPersistenceService;

    @MockitoSpyBean
    private IRepresentationMetadataDeletionService metadataDeletionService;

    @MockitoSpyBean
    private IRepresentationMetadataUpdateService metadataUpdateService;

    @MockitoSpyBean
    private IDanglingRepresentationDeletionService danglingRepresentationDeletionService;

    @Autowired
    private SysONTreeViewDescriptionProvider explorerDescriptionProvider;

    @Autowired
    private IRepresentationMetadataSearchService representationMetadataSearchService;

    @Autowired
    private ExecuteEditingContextFunctionRunner executeEditingContextFunctionRunner;

    @Autowired
    private IObjectSearchService objectSearchService;

    @Autowired
    private IEditService editService;

    @Autowired
    private IGraphQLRequestor graphQLRequestor;

    @Autowired
    private ISemanticDataSearchService semanticDataSearchService;

    @MockitoSpyBean(name = "editingContextPersistenceService")
    private IEditingContextPersistenceService editingContextPersistenceService;

    @Autowired
    private ViewsExplorerEventSubscriptionRunner viewsExplorerEventSubscriptionRunner;

    @BeforeEach
    public void setUp() {
        this.givenInitialServerState.initialize();
    }

    /** Verifies that the Explorer displays, renames, and opens a new document's textual view. */
    @Test
    @DisplayName("A new SysML document shows its textual view in the Explorer before it is opened")
    public void showsDefaultTextualViewForNewDocument() {
        String context = GeneralViewWithTopNodesTestProjectData.EDITING_CONTEXT_ID;
        String documentName = "Garage.sysml";
        String viewName = "Garage Text";
        String documentId = this.createSysMLDocument(context, documentName);

        var semanticData = this.semanticData(context);
        UUID textualViewId = this.onlyTextualView(semanticData, documentId).getRepresentationMetadataId();

        var explorerInput = this.explorerInput(context, documentId);
        StepVerifier.create(this.explorerEventSubscriptionRunner.run(explorerInput).flux())
                .consumeNextWith(this.assertDocumentAndViewLabel(documentId, textualViewId, documentName, documentName))
                .then(() -> this.treeItemPaletteExecutor.execute(context, explorerInput.representationId(), textualViewId.toString())
                        .hasPaletteEntriesIds(entries -> assertThat(entries).doesNotContain(ExplorerTreeItemContextMenuEntryProvider.DUPLICATE_REPRESENTATION)))
                .then(() -> {
                    var result = this.initialDirectEditTreeItemLabelQueryRunner.run(Map.of(
                            "editingContextId", context, "representationId", explorerInput.representationId(), "treeItemId", textualViewId));
                    assertThat(JsonPath.<String>read(result.data(), "$.data.viewer.editingContext.representation.description.initialDirectEditTreeItemLabel"))
                            .isEqualTo(documentName);
                    this.renameTreeItem(explorerInput, UUID.randomUUID(), textualViewId.toString(), viewName, SuccessPayload.class);
                })
                .consumeNextWith(this.assertDocumentAndViewLabel(documentId, textualViewId, documentName, viewName))
                .thenCancel()
                .verify(Duration.ofSeconds(10));

        var opened = this.createRepresentationMutationRunner.run(new CreateRepresentationInput(UUID.randomUUID(), context, TextualViewDescription.ID, documentId, "textual representation"));
        String openedId = JsonPath.read(opened.data(), "$.data.createRepresentation.representation.id");
        assertThat(openedId).isEqualTo(textualViewId.toString());
        assertThat(this.documentViews(semanticData, documentId)).hasSize(1);
        assertThat(this.onlyTextualView(semanticData, documentId).getLabel()).isEqualTo(viewName);
    }

    /** Verifies that uploading SysML text creates a view for the imported document. */
    @Test
    @DisplayName("An uploaded SysML document has a textual view before it is opened")
    public void createsDefaultTextualViewForUploadedDocument() {
        String context = GeneralViewWithTopNodesTestProjectData.EDITING_CONTEXT_ID;
        String name = "Imported.sysml";
        var content = new ByteArrayInputStream("package Imported { part def ImportedPart; }".getBytes(StandardCharsets.UTF_8));
        var upload = this.uploadDocumentMutationRunner.run(new UploadDocumentInput(UUID.randomUUID(), context, new UploadFile(name, content), false));
        String typename = JsonPath.read(upload.data(), "$.data.uploadDocument.__typename");
        assertThat(typename).isEqualTo(UploadDocumentSuccessPayload.class.getSimpleName());
        this.commitFixtures();

        var semanticData = this.semanticDataSearchService.findById(UUID.fromString(context)).orElseThrow();
        String documentId = semanticData.getDocuments().stream().filter(document -> name.equals(document.getName()))
                .findFirst().map(Document::getId).orElseThrow().toString();
        var views = this.representationMetadataSearchService.findAllRepresentationMetadataBySemanticDataAndTargetObjectId(AggregateReference.to(semanticData.getId()), documentId);
        assertThat(views).extracting(RepresentationMetadata::getDescriptionId).containsExactly(TextualViewDescription.ID);
    }

    /** Verifies that project archive import persists one view per copied SysML document. */
    @Test
    @DisplayName("A project archive initializes the copied documents' textual views")
    public void initializesTextualViewsFromProjectArchive() throws IOException {
        this.commitFixtures();
        UUID garage = UUID.randomUUID();
        UUID road = UUID.randomUUID();
        var archive = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(archive)) {
            zip.putNextEntry(new ZipEntry("Archive/manifest.json"));
            var manifest = """
                    {"natures":[],"documentIdsToName":{"%s":"Garage.sysml","%s":"Road.sysml"}}
                    """.formatted(garage, road);
            zip.write(manifest.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("Archive/documents/" + garage + ".sysml"));
            zip.write("package Garage { part def Car; }".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("Archive/documents/" + road + ".sysml"));
            zip.write("package Road { part def Lane; }".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }

        var upload = this.projectUploadService.uploadProject(new UploadProjectInput(UUID.randomUUID(), new UploadFile("Archive.zip", new ByteArrayInputStream(archive.toByteArray()))));
        assertThat(upload).isInstanceOfSatisfying(UploadProjectSuccessPayload.class, success -> {
            var semanticData = this.projectSemanticDataSearchService.findByProjectId(AggregateReference.to(success.project().id())).orElseThrow().getSemanticData();
            var views = this.representationMetadataSearchService.findAllRepresentationMetadataBySemanticData(semanticData);
            assertThat(views).filteredOn(view -> TextualViewDescription.ID.equals(view.getDescriptionId())).extracting(RepresentationMetadata::getLabel)
                    .containsExactlyInAnyOrder("Garage.sysml", "Road.sysml");
        });
    }

    /** Checks deletion rollback, commit before cleanup, and restoration of the same view by undo. */
    @Test
    @DisplayName("Deleting a document rolls back on failure and restores its textual view on undo")
    public void deletesDefaultTextualViewWithDocument() {
        String context = GeneralViewWithTopNodesTestProjectData.EDITING_CONTEXT_ID;
        String documentId = this.createSysMLDocument(context, "DeleteMe.sysml");
        var semanticData = this.semanticData(context);
        UUID viewId = this.onlyTextualView(semanticData, documentId).getRepresentationMetadataId();
        var explorer = this.explorerInput(context, documentId);
        UUID failedId = UUID.randomUUID();
        UUID deletionId = UUID.randomUUID();

        doThrow(new IllegalStateException("Simulated textual view deletion failure")).when(this.metadataDeletionService)
                .delete(argThat(cause -> failedId.equals(cause.id())), any(), any());
        doAnswer(invocation -> {
            assertThat(this.documentViews(semanticData, documentId)).isEmpty();
            assertThat(this.persistedDocuments(semanticData)).extracting(Document::getId).doesNotContain(UUID.fromString(documentId));
            return invocation.callRealMethod();
        }).when(this.danglingRepresentationDeletionService).deleteDanglingRepresentations(argThat(cause -> deletionId.equals(cause.id())), any());

        var documentPresent = assertRefreshedTreeThat(tree -> assertThat(tree.getChildren()).filteredOn(item -> documentId.equals(item.getId()))
                .singleElement().satisfies(document -> assertThat(document.getChildren()).extracting(TreeItem::getId).contains(viewId.toString())));
        StepVerifier.create(this.explorerEventSubscriptionRunner.run(explorer).flux())
                .consumeNextWith(documentPresent)
                .then(() -> this.deleteDocument(explorer, failedId, documentId, ErrorPayload.class))
                .consumeNextWith(documentPresent)
                .then(() -> {
                    assertThat(this.persistedDocuments(semanticData)).extracting(Document::getId).contains(UUID.fromString(documentId));
                    assertThat(this.onlyTextualView(semanticData, documentId).getRepresentationMetadataId()).isEqualTo(viewId);
                    this.deleteDocument(explorer, deletionId, documentId, SuccessPayload.class);
                })
                .consumeNextWith(assertRefreshedTreeThat(tree -> assertThat(tree.getChildren()).extracting(TreeItem::getId).doesNotContain(documentId)))
                .then(() -> {
                    assertThat(this.documentViews(semanticData, documentId)).isEmpty();
                    this.undoDocumentChange(context, deletionId);
                })
                .consumeNextWith(documentPresent)
                .thenCancel()
                .verify(Duration.ofSeconds(10));

        verify(this.editingContextPersistenceService).persist(argThat(cause -> failedId.equals(cause.id())), any());
        verify(this.editingContextPersistenceService).persist(argThat(cause -> deletionId.equals(cause.id())), any());
        verify(this.danglingRepresentationDeletionService).deleteDanglingRepresentations(argThat(cause -> deletionId.equals(cause.id())), any());
        assertThat(this.onlyTextualView(semanticData, documentId).getRepresentationMetadataId()).isEqualTo(viewId);
    }

    /** Checks that removing the last SysML root is detected even with a generic semantic change cause. */
    @Test
    @DisplayName("Removing the last SysML root commits the document and removes its view before cleanup and refresh")
    public void removesViewWhenDocumentLosesItsSysMLRoot() {
        String context = GeneralViewWithTopNodesTestProjectData.EDITING_CONTEXT_ID;
        String documentId = this.createSysMLDocument(context, "LastRoot.sysml");

        var semanticData = this.semanticData(context);
        UUID viewId = this.onlyTextualView(semanticData, documentId).getRepresentationMetadataId();
        String contentBefore = this.persistedContent(context, documentId);
        UUID changeId = UUID.randomUUID();
        doAnswer(invocation -> {
            assertThat(this.persistedContent(context, documentId)).isNotEqualTo(contentBefore);
            assertThat(this.representationMetadataSearchService.findMetadataById(semanticData, viewId)).isEmpty();
            return invocation.callRealMethod();
        }).when(this.danglingRepresentationDeletionService).deleteDanglingRepresentations(argThat(cause -> changeId.equals(cause.id())), any());

        var explorerInput = this.explorerInput(context, documentId);
        var changeDescription = new ChangeDescription(ChangeKind.SEMANTIC_CHANGE, context, () -> changeId);
        var change = new ExecuteEditingContextFunctionInput(changeId, context, (editingContext, input) -> {
            var resource = (Resource) this.objectSearchService.getObject(editingContext, documentId).orElseThrow();
            resource.getContents().clear();
            return new SuccessPayload(input.id());
        }, changeDescription);
        StepVerifier.create(this.explorerEventSubscriptionRunner.run(explorerInput).flux())
                .consumeNextWith(assertRefreshedTreeThat(tree -> assertThat(tree.getChildren()).filteredOn(item -> documentId.equals(item.getId()))
                        .singleElement().satisfies(document -> assertThat(document.getChildren()).extracting(TreeItem::getId).contains(viewId.toString()))))
                .then(() -> assertThat(this.executeEditingContextFunctionRunner.execute(change).block()).isInstanceOf(SuccessPayload.class))
                .consumeNextWith(assertRefreshedTreeThat(tree -> assertThat(tree.getChildren()).filteredOn(item -> documentId.equals(item.getId()))
                        .singleElement().satisfies(document -> assertThat(document.getChildren()).extracting(TreeItem::getId).doesNotContain(viewId.toString()))))
                .thenCancel()
                .verify(Duration.ofSeconds(10));

        verify(this.danglingRepresentationDeletionService).deleteDanglingRepresentations(argThat(cause -> changeId.equals(cause.id())), any());
        verify(this.documentLifecyclePersistence).persistChangedDocuments(argThat(cause -> changeId.equals(cause.id())), any());
        verify(this.editingContextPersistenceService).persist(argThat(cause -> changeId.equals(cause.id())), any());
    }

    /** Verifies that undoing and redoing a create mutation removes and recreates the same textual view. */
    @Test
    @DisplayName("Undo and redo of a document creation preserve its textual view identity")
    public void redoesTextualViewWithDocument() {
        String context = GeneralViewWithTopNodesTestProjectData.EDITING_CONTEXT_ID;
        UUID creationId = UUID.randomUUID();
        var creation = this.createDocumentMutationRunner.run(new CreateDocumentInput(creationId, context, SysMLv2StereotypeProvider.EMPTY_SYSML_ID, "Redo.sysml"));
        String documentId = JsonPath.read(creation.data(), "$.data.createDocument.document.id");
        this.commitFixtures();

        var semanticData = this.semanticData(context);
        UUID viewId = this.onlyTextualView(semanticData, documentId).getRepresentationMetadataId();

        this.undoDocumentChange(context, creationId);
        assertThat(this.representationMetadataSearchService.findMetadataById(semanticData, viewId)).isEmpty();

        var redo = this.redoMutationRunner.run(new RedoInput(UUID.randomUUID(), context, creationId));
        String redoType = JsonPath.read(redo.data(), "$.data.redo.__typename");
        assertThat(redoType).isEqualTo(SuccessPayload.class.getSimpleName());
        assertThat(this.documentViews(semanticData, documentId))
                .extracting(RepresentationMetadata::getRepresentationMetadataId).containsExactly(viewId);
    }

    /** Injects a metadata failure after document persistence and checks that the transaction rolls both writes back. */
    @Test
    @DisplayName("A failed textual metadata write rolls back document creation")
    public void rollsBackDocumentWhenTextualMetadataFails() {
        this.commitFixtures();
        UUID contextId = UUID.fromString(GeneralViewWithTopNodesTestProjectData.EDITING_CONTEXT_ID);
        var context = (IEMFEditingContext) this.editingContextSearchService.findById(contextId.toString()).orElseThrow();
        UUID documentId = UUID.randomUUID();
        context.getDomain().getResourceSet().getResources().add(this.resourceProvider.getDefaultSysMLv2Resource(documentId, "Rollback.sysml"));

        UUID mutationId = UUID.randomUUID();
        doThrow(new IllegalStateException("Simulated metadata failure")).doCallRealMethod()
                .when(this.metadataPersistenceService).save(argThat(cause -> mutationId.equals(cause.id())), any(), any(), any());
        assertThatThrownBy(() -> this.documentPersistenceService.persist(() -> mutationId, context))
                .isInstanceOf(IllegalStateException.class).hasMessage("Simulated metadata failure");
        assertThat(this.semanticDataSearchService.findById(contextId).orElseThrow().getDocuments())
                .extracting(Document::getId).doesNotContain(documentId);
        assertThat(this.representationMetadataSearchService.findAllRepresentationMetadataBySemanticDataAndTargetObjectId(AggregateReference.to(contextId), documentId.toString())).isEmpty();

        this.documentPersistenceService.persist(() -> mutationId, context);
        assertThat(this.semanticDataSearchService.findById(contextId).orElseThrow().getDocuments()).extracting(Document::getId).contains(documentId);
        assertThat(this.representationMetadataSearchService.findAllRepresentationMetadataBySemanticDataAndTargetObjectId(AggregateReference.to(contextId), documentId.toString()))
                .extracting(RepresentationMetadata::getDescriptionId).containsExactly(TextualViewDescription.ID);
    }

    /** Calls the metadata service concurrently outside the serialized editing-context event processor. */
    @Test
    @DisplayName("Concurrent opens reuse one textual view for the same document")
    public void concurrentOpensReuseOneTextualView() throws Exception {
        this.commitFixtures();
        String contextId = GeneralViewWithTopNodesTestProjectData.EDITING_CONTEXT_ID;
        var context = this.editingContextSearchService.findById(contextId).orElseThrow();
        var document = (Resource) this.objectSearchService.getObject(context, DOCUMENT_ID).orElseThrow();
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<String> open = () -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) {
                    return null;
                }
                UUID inputId = UUID.randomUUID();
                return this.textualViewCreationService.getOrCreate(() -> inputId, context, document).orElseThrow().metadata().id();
            };
            var first = executor.submit(open);
            var second = executor.submit(open);
            boolean bothReady = ready.await(10, TimeUnit.SECONDS);
            start.countDown();
            assertThat(bothReady).isTrue();
            assertThat(first.get(15, TimeUnit.SECONDS)).isEqualTo(second.get(15, TimeUnit.SECONDS));
        }
        assertThat(this.representationMetadataSearchService.findAllRepresentationMetadataBySemanticDataAndTargetObjectId(
                AggregateReference.to(UUID.fromString(contextId)), DOCUMENT_ID)).extracting(RepresentationMetadata::getDescriptionId).containsExactly(TextualViewDescription.ID);
    }

    /** Checks rename rollback, retry, and undo for both the document and its textual view. */
    @Test
    @DisplayName("A document rename and its textual view label are saved and undone together")
    public void renamesTextualViewWithDocument() {
        String context = GeneralViewWithTopNodesTestProjectData.EDITING_CONTEXT_ID;
        String originalName = "Garage.sysml";
        String newName = "Workshop.sysml";
        String documentId = this.createSysMLDocument(context, originalName);
        var semanticData = this.semanticData(context);
        UUID viewId = this.onlyTextualView(semanticData, documentId).getRepresentationMetadataId();
        var explorer = this.explorerInput(context, documentId);
        UUID renameId = UUID.randomUUID();
        UUID failedId = UUID.randomUUID();
        doReturn(new Failure<Void>("Simulated rejected label update")).when(this.metadataUpdateService)
                .updateLabel(argThat(cause -> failedId.equals(cause.id())), any(), any(), any());

        var originalDocument = this.assertDocumentAndViewLabel(documentId, viewId, originalName, originalName);
        StepVerifier.create(this.explorerEventSubscriptionRunner.run(explorer).flux())
                .consumeNextWith(originalDocument)
                .then(() -> this.renameTreeItem(explorer, failedId, documentId, newName, ErrorPayload.class))
                .consumeNextWith(originalDocument)
                .then(() -> {
                    assertThat(this.persistedDocuments(semanticData)).filteredOn(document -> UUID.fromString(documentId).equals(document.getId()))
                            .extracting(Document::getName).containsExactly(originalName);
                    assertThat(this.onlyTextualView(semanticData, documentId).getLabel()).isEqualTo(originalName);
                    this.renameTreeItem(explorer, renameId, documentId, newName, SuccessPayload.class);
                })
                .consumeNextWith(this.assertDocumentAndViewLabel(documentId, viewId, newName, newName))
                .then(() -> {
                    assertThat(this.onlyTextualView(semanticData, documentId).getLabel()).isEqualTo(newName);
                    this.undoDocumentChange(context, renameId);
                })
                .consumeNextWith(originalDocument)
                .thenCancel()
                .verify(Duration.ofSeconds(10));

        verify(this.editingContextPersistenceService).persist(argThat(cause -> failedId.equals(cause.id())), any());
        verify(this.editingContextPersistenceService).persist(argThat(cause -> renameId.equals(cause.id())), any());
        assertThat(this.onlyTextualView(semanticData, documentId).getLabel()).isEqualTo(originalName);
    }

    /** Covers extensions that rename the resource adapter and emit a generic semantic change. */
    @Test
    @DisplayName("An extension's document rename also updates its textual view label")
    public void renamesTextualViewFromGenericChange() {
        String context = GeneralViewWithTopNodesTestProjectData.EDITING_CONTEXT_ID;
        String documentId = this.createSysMLDocument(context, "Original.sysml");
        String newName = "RenamedByExtension.sysml";
        UUID id = UUID.randomUUID();
        var input = new ExecuteEditingContextFunctionInput(id, context, (editingContext, mutation) -> {
            var resource = (Resource) this.objectSearchService.getObject(editingContext, documentId).orElseThrow();
            resource.eAdapters().stream().filter(ResourceMetadataAdapter.class::isInstance).map(ResourceMetadataAdapter.class::cast)
                    .findFirst().orElseThrow().setName(newName);
            return new SuccessPayload(mutation.id());
        }, new ChangeDescription(ChangeKind.SEMANTIC_CHANGE, context, () -> id));
        assertThat(this.executeEditingContextFunctionRunner.execute(input).block()).isInstanceOf(SuccessPayload.class);
        assertThat(this.onlyTextualView(this.semanticData(context), documentId).getLabel()).isEqualTo(newName);
    }

    /** Asserts the document and textual view names and the styling of the view's type suffix. */
    private Consumer<Object> assertDocumentAndViewLabel(String documentId, UUID viewId, String documentName, String viewName) {
        return assertRefreshedTreeThat(tree -> assertThat(tree.getChildren()).filteredOn(item -> documentId.equals(item.getId()))
                .singleElement().satisfies(document -> {
                    assertThat(document.getLabel().toString()).isEqualTo(documentName);
                    assertThat(document.getChildren()).filteredOn(view -> viewId.toString().equals(view.getId()))
                            .singleElement().satisfies(view -> {
                                assertThat(view.getLabel().toString()).isEqualTo(viewName + " [TextualView]");
                                assertThat(view.getLabel().styledStringFragments()).filteredOn(fragment -> " [TextualView]".equals(fragment.text()))
                                        .singleElement().satisfies(fragment -> assertThat(fragment.styledStringFragmentStyle().getForegroundColor()).isEqualTo("#ab8b01"));
                            });
                }));
    }

    /** Runs a document deletion and checks the mutation result. */
    private void deleteDocument(ExplorerEventInput explorer, UUID id, String documentId, Class<? extends IPayload> expected) {
        var result = this.deleteTreeItemMutationRunner.run(new DeleteTreeItemInput(id, explorer.editingContextId(), explorer.representationId(), UUID.fromString(documentId)));
        assertThat(JsonPath.<String>read(result.data(), "$.data.deleteTreeItem.__typename")).isEqualTo(expected.getSimpleName());
    }

    /** Runs an Explorer rename and checks the mutation result. */
    private void renameTreeItem(ExplorerEventInput explorer, UUID id, String treeItemId, String name, Class<? extends IPayload> expected) {
        var result = this.renameTreeItemMutationRunner.run(new RenameTreeItemInput(id, explorer.editingContextId(), explorer.representationId(), UUID.fromString(treeItemId), name));
        assertThat(JsonPath.<String>read(result.data(), "$.data.renameTreeItem.__typename")).isEqualTo(expected.getSimpleName());
    }

    /** Runs an undo and requires that it succeeds. */
    private void undoDocumentChange(String context, UUID id) {
        var undo = this.undoMutationRunner.run(new UndoInput(UUID.randomUUID(), context, id));
        assertThat(JsonPath.<String>read(undo.data(), "$.data.undo.__typename")).isEqualTo(SuccessPayload.class.getSimpleName());
    }

    /** Reads the committed documents for rollback assertions. */
    private Set<Document> persistedDocuments(AggregateReference<SemanticData, UUID> semanticData) {
        return this.semanticDataSearchService.findById(semanticData.getId()).orElseThrow().getDocuments();
    }

    /** Creates a SysML document and commits the test fixture before the next request. */
    private String createSysMLDocument(String context, String name) {
        var creation = this.createDocumentMutationRunner.run(new CreateDocumentInput(UUID.randomUUID(), context, SysMLv2StereotypeProvider.EMPTY_SYSML_ID, name));
        this.commitFixtures();
        return JsonPath.read(creation.data(), "$.data.createDocument.document.id");
    }

    /** Commits the test fixture. */
    private void commitFixtures() {
        TestTransaction.flagForCommit();
        TestTransaction.end();
    }

    /** Creates a subscription input for an Explorer with the given document expanded. */
    private ExplorerEventInput explorerInput(String context, String documentId) {
        String id = new RepresentationIdBuilder().buildExplorerRepresentationId(this.explorerDescriptionProvider.getDescriptionId(), List.of(documentId), List.of());
        return new ExplorerEventInput(UUID.randomUUID(), context, id);
    }

    /** References the persisted semantic data attached to the editing context. */
    private AggregateReference<SemanticData, UUID> semanticData(String context) {
        return AggregateReference.to(UUID.fromString(context));
    }

    /** Reads the representations attached to the given document. */
    private List<RepresentationMetadata> documentViews(AggregateReference<SemanticData, UUID> semanticData, String documentId) {
        return this.representationMetadataSearchService.findAllRepresentationMetadataBySemanticDataAndTargetObjectId(semanticData, documentId);
    }

    /** Verifies that the document has exactly one representation and returns its textual metadata. */
    private RepresentationMetadata onlyTextualView(AggregateReference<SemanticData, UUID> semanticData, String documentId) {
        var views = this.documentViews(semanticData, documentId);
        assertThat(views).extracting(RepresentationMetadata::getDescriptionId).containsExactly(TextualViewDescription.ID);
        return views.getFirst();
    }

    @Test
    @DisplayName("The Views explorer lists a textual view attached to a document alongside diagrams")
    public void listsTheDocumentViewInViewsExplorer() {
        String context = GeneralViewWithTopNodesTestProjectData.EDITING_CONTEXT_ID;
        var creation = this.createRepresentationMutationRunner.run(new CreateRepresentationInput(UUID.randomUUID(), context, TextualViewDescription.ID,
                DOCUMENT_ID, "textual representation"));
        String textualView = JsonPath.read(creation.data(), "$.data.createRepresentation.representation.id");
        var expanded = List.of(TextualViewDescription.KIND, TextualViewDescription.ID);
        var explorerId = new RepresentationIdBuilder().buildViewsExplorerViewRepresentationId(expanded);
        var input = new ViewsExplorerEventInput(UUID.randomUUID(), context, explorerId);

        StepVerifier.create(this.viewsExplorerEventSubscriptionRunner.run(input).flux())
                .consumeNextWith(assertRefreshedTreeThat(tree -> {
                    assertThat(tree.getChildren()).extracting(TreeItem::getId).contains(Diagram.KIND, TextualViewDescription.KIND);
                    assertThat(tree.getChildren()).filteredOn(item -> TextualViewDescription.KIND.equals(item.getId()))
                            .singleElement().satisfies(kind -> {
                                assertThat(kind.getChildren()).singleElement().satisfies(description -> {
                                    assertThat(description.getChildren()).extracting(TreeItem::getId).containsExactly(textualView);
                                });
                            });
                }))
                .thenCancel()
                .verify(Duration.ofSeconds(10));
    }

    @Test
    @DisplayName("Report malformed syntax and unresolved draft references")
    public void validateDraft() {
        assertThat(this.diagnostics("package P { part def T; part x : T; }")).isEmpty();
        assertThat(this.diagnostics("package P {")).isNotEmpty();
        assertThat(this.diagnostics("package P { part x : MissingType; }")).anyMatch(message -> message.contains("MissingType"));
    }

    private List<String> diagnostics(String text) {
        var result = this.graphQLRequestor.execute("""
                query validate($context: ID!, $document: ID!, $text: String!) {
                  viewer { editingContext(editingContextId: $context) { textualDraftDiagnostics(documentId: $document, text: $text) } }
                }
                """, Map.of("context", GeneralViewWithTopNodesTestProjectData.EDITING_CONTEXT_ID, "document", DOCUMENT_ID, "text", text));
        return JsonPath.read(result.data(), "$.data.viewer.editingContext.textualDraftDiagnostics");
    }

    @Test
    @DisplayName("A textual view opened on a document includes its declarations")
    public void readDocument() {
        String editingContextId = GeneralViewWithTopNodesTestProjectData.EDITING_CONTEXT_ID;
        var creation = this.createRepresentationMutationRunner.run(new CreateRepresentationInput(UUID.randomUUID(), editingContextId,
                TextualViewDescription.ID, DOCUMENT_ID, "textual representation"));
        String representationId = JsonPath.read(creation.data(), "$.data.createRepresentation.representation.id");
        var result = this.graphQLRequestor.execute("""
                query readDocument($context: ID!, $view: ID!, $document: ID!) {
                  viewer { editingContext(editingContextId: $context) {
                    textualDocumentRevision(documentId: $document)
                    textualViewContent(representationId: $view) { text revision readOnly documentId elementRanges { elementId start end } }
                  } }
                }
                """, Map.of("context", editingContextId, "view", representationId, "document", DOCUMENT_ID));
        String revision = JsonPath.read(result.data(), "$.data.viewer.editingContext.textualDocumentRevision");
        assertThat((boolean) JsonPath.read(result.data(), "$.data.viewer.editingContext.textualViewContent.readOnly")).isFalse();
        assertThat(revision).isNotBlank().isEqualTo((String) JsonPath.read(result.data(), "$.data.viewer.editingContext.textualViewContent.revision"));
        String text = JsonPath.read(result.data(), "$.data.viewer.editingContext.textualViewContent.text");
        assertThat(text).contains("PartDefinition", "AllocationDefinition");
        List<Map<String, Object>> ranges = JsonPath.read(result.data(), "$.data.viewer.editingContext.textualViewContent.elementRanges[?(@.elementId == '"
                + GeneralViewWithTopNodesTestProjectData.SemanticIds.PART_USAGE_ID + "')]");
        assertThat(ranges).singleElement().satisfies(range -> assertThat(text.substring((int) range.get("start"), (int) range.get("end")).stripTrailing()).isEqualTo("part 'part';"));
    }

    @Test
    @DisplayName("A text SysON cannot read back reports its syntax errors and gets no snapshot to edit it from")
    public void reportUnreadableText() {
        String context = GeneralViewWithTopNodesTestProjectData.EDITING_CONTEXT_ID;
        // An import without target, which no editor creates, is serialized without the name the syntax requires.
        BiFunction<IEditingContext, IInput, IPayload> function = (editingContext, input) -> {
            this.objectSearchService.getObject(editingContext, GeneralViewWithTopNodesTestProjectData.SemanticIds.PART_USAGE_ID)
                    .filter(Element.class::isInstance)
                    .map(Element.class::cast)
                    .map(Element::getOwningNamespace)
                    .ifPresent(namespace -> namespace.getOwnedRelationship().add(SysmlFactory.eINSTANCE.createMembershipImport()));
            return new SuccessPayload(input.id());
        };
        var inputId = UUID.randomUUID();
        var changeDescription = new ChangeDescription(ChangeKind.SEMANTIC_CHANGE, context, () -> inputId);
        assertThat(this.executeEditingContextFunctionRunner.execute(new ExecuteEditingContextFunctionInput(inputId, context, function, changeDescription)).block())
                .isInstanceOf(SuccessPayload.class);
        var creation = this.createRepresentationMutationRunner.run(new CreateRepresentationInput(UUID.randomUUID(), context, TextualViewDescription.ID, DOCUMENT_ID, "textual representation"));
        String view = JsonPath.read(creation.data(), "$.data.createRepresentation.representation.id");

        var result = this.graphQLRequestor.execute("""
                query content($context: ID!, $view: ID!) {
                  viewer { editingContext(editingContextId: $context) { textualViewContent(representationId: $view) { snapshotId text syntaxErrors } } }
                }
                """, Map.of("context", context, "view", view));

        String path = "$.data.viewer.editingContext.textualViewContent.";
        assertThat((String) JsonPath.read(result.data(), path + "text")).contains("import ;");
        assertThat((List<String>) JsonPath.read(result.data(), path + "syntaxErrors")).anyMatch(error -> error.startsWith("line "));
        assertThat((String) JsonPath.read(result.data(), path + "snapshotId")).isNull();
    }

    @Test
    @DisplayName("The reason a textual view cannot be read is returned as a GraphQL error")
    public void reportUnavailableView() {
        var result = this.graphQLRequestor.execute("""
                query content($context: ID!, $view: ID!) {
                  viewer { editingContext(editingContextId: $context) { textualViewContent(representationId: $view) { text } } }
                }
                """, Map.of("context", GeneralViewWithTopNodesTestProjectData.EDITING_CONTEXT_ID, "view", UUID.randomUUID().toString()));

        assertThat(result.errors()).singleElement().satisfies(error -> assertThat(error.getMessage()).contains("unavailable"));
        assertThat((Object) JsonPath.read(result.data(), "$.data.viewer.editingContext.textualViewContent")).isNull();
    }

    @Test
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @DisplayName("Save rejects invalid syntax, unresolved references and an unavailable ancestor")
    public void rejectInvalidSave() {
        String context = SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID;
        var creation = this.createRepresentationMutationRunner.run(new CreateRepresentationInput(UUID.randomUUID(), context, TextualViewDescription.ID,
                SimpleProjectElementsTestProjectData.DOCUMENT_ID, "textual representation"));
        String view = JsonPath.read(creation.data(), "$.data.createRepresentation.representation.id");
        String query = """
                query content($context: ID!, $view: ID!) {
                  viewer { editingContext(editingContextId: $context) { textualViewContent(representationId: $view) { snapshotId revision text } } }
                }
                """;
        var variables = Map.<String, Object>of("context", context, "view", view);
        var original = this.graphQLRequestor.execute(query, variables);
        String path = "$.data.viewer.editingContext.textualViewContent.";
        String snapshot = JsonPath.read(original.data(), path + "snapshotId");
        assertThat(this.save(snapshot, "package P {")).contains("line ");
        assertThat(this.save(snapshot, "package P { part x : MissingType; }")).contains("MissingType");
        assertThat(this.save(UUID.randomUUID().toString(), "package P;")).contains("snapshot is unavailable");
        var current = this.graphQLRequestor.execute(query, variables);
        assertThat((String) JsonPath.read(current.data(), path + "text")).isEqualTo((String) JsonPath.read(original.data(), path + "text"));
        assertThat((String) JsonPath.read(current.data(), path + "revision")).isEqualTo((String) JsonPath.read(original.data(), path + "revision"));
    }

    @Test
    @GivenSysONServer({ SimpleProjectElementsTestProjectData.SCRIPT_PATH })
    @DisplayName("A failed write leaves a draft retryable and only a committed save can be confirmed")
    public void saveDraft() {
        String context = SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID;
        String document = SimpleProjectElementsTestProjectData.DOCUMENT_ID;
        var creation = this.createRepresentationMutationRunner.run(new CreateRepresentationInput(UUID.randomUUID(), context, TextualViewDescription.ID, document, "textual representation"));
        String view = JsonPath.read(creation.data(), "$.data.createRepresentation.representation.id");
        String query = """
                query content($context: ID!, $view: ID!) {
                  viewer { editingContext(editingContextId: $context) { textualViewContent(representationId: $view) { snapshotId text syntaxErrors } } }
                }
                """;
        var variables = Map.<String, Object>of("context", context, "view", view);
        var original = this.graphQLRequestor.execute(query, variables);
        assertThat((List<String>) JsonPath.read(original.data(), "$.data.viewer.editingContext.textualViewContent.syntaxErrors")).isEmpty();
        String snapshot = JsonPath.read(original.data(), "$.data.viewer.editingContext.textualViewContent.snapshotId");
        String text = JsonPath.read(original.data(), "$.data.viewer.editingContext.textualViewContent.text");
        int end = text.lastIndexOf('}');
        UUID formattingSaveId = UUID.randomUUID();
        var formatting = Map.of("id", formattingSaveId.toString(), "editingContextId", context, "documentId", document,
                "snapshotId", snapshot, "text", "\n" + text);
        assertThat(this.saveAs(formatting)).isEqualTo("SuccessPayload");
        verify(this.editingContextPersistenceService, never()).persist(argThat(cause -> formattingSaveId.equals(cause.id())), any());

        UUID saveId = UUID.randomUUID();
        var input = Map.of("id", saveId.toString(), "editingContextId", context, "documentId", document, "snapshotId", snapshot,
                "text", text.substring(0, end) + "    part def AddedFromText;\n" + text.substring(end));
        doThrow(new IllegalStateException("Simulated persistence failure")).doCallRealMethod()
                .when(this.editingContextPersistenceService).persist(argThat(cause -> saveId.equals(cause.id())), any());

        assertThat(this.saveAs(input)).isEqualTo("ErrorPayload");
        var failed = this.graphQLRequestor.execute(query, variables);
        assertThat((String) JsonPath.read(failed.data(), "$.data.viewer.editingContext.textualViewContent.text")).isEqualTo(text);
        assertThat(this.persistedContent(context, document)).doesNotContain("AddedFromText");

        assertThat(this.saveAs(input)).isEqualTo("SuccessPayload");
        assertThat(this.persistedContent(context, document)).contains("AddedFromText");
        assertThat(this.saveAs(input)).as("the confirmation of the same save").isEqualTo("SuccessPayload");
        verify(this.editingContextPersistenceService, times(2)).persist(argThat(cause -> saveId.equals(cause.id())), any());
        var another = new HashMap<>(input);
        another.put("text", text.substring(0, end) + "    part def AlsoAddedFromText;\n" + text.substring(end));
        assertThat(this.saveAs(another)).as("changed text under the same request ID").isEqualTo("ErrorPayload");
        another.put("id", UUID.randomUUID().toString());
        assertThat(this.saveAs(another)).as("a different draft from the same base").isEqualTo("SuccessPayload");
        var saved = this.graphQLRequestor.execute(query, variables);
        assertThat((String) JsonPath.read(saved.data(), "$.data.viewer.editingContext.textualViewContent.text"))
                .contains("part def AddedFromText;", "part def AlsoAddedFromText;");
    }

    private String persistedContent(String context, String document) {
        return this.semanticDataSearchService.findById(UUID.fromString(context)).orElseThrow().getDocuments().stream()
                .filter(candidate -> candidate.getId().toString().equals(document))
                .findFirst().orElseThrow().getContent();
    }

    private String saveAs(Map<String, String> input) {
        var result = this.graphQLRequestor.execute("""
                mutation save($input: SaveTextualDraftInput!) {
                  saveTextualDraft(input: $input) { __typename }
                }
                """, Map.of("input", input));
        return JsonPath.read(result.data(), "$.data.saveTextualDraft.__typename");
    }

    private String save(String snapshot, String text) {
        var result = this.graphQLRequestor.execute("""
                mutation save($input: SaveTextualDraftInput!) {
                  saveTextualDraft(input: $input) { __typename ... on ErrorPayload { messages { body } } }
                }
                """, Map.of("input", Map.of("id", UUID.randomUUID().toString(), "editingContextId", SimpleProjectElementsTestProjectData.EDITING_CONTEXT_ID,
                        "documentId", SimpleProjectElementsTestProjectData.DOCUMENT_ID, "snapshotId", snapshot, "text", text)));
        assertThat((String) JsonPath.read(result.data(), "$.data.saveTextualDraft.__typename")).isEqualTo("ErrorPayload");
        return JsonPath.read(result.data(), "$.data.saveTextualDraft.messages[0].body");
    }

    /**
     * Checks that an ordinary element edit uses stock persistence without scanning document headers.
     */
    @Test
    @DisplayName("Removing an element skips the document scan and preserves the textual view")
    public void reopenDocumentAfterDeletingPart() {
        var result = this.createRepresentationMutationRunner.run(
                new CreateRepresentationInput(UUID.randomUUID(), GeneralViewWithTopNodesTestProjectData.EDITING_CONTEXT_ID, TextualViewDescription.ID,
                        DOCUMENT_ID, "textual representation"));

        TestTransaction.flagForCommit();
        TestTransaction.end();
        TestTransaction.start();

        String typename = JsonPath.read(result.data(), "$.data.createRepresentation.__typename");
        assertThat(typename).isEqualTo(CreateRepresentationSuccessPayload.class.getSimpleName());

        String representationId = JsonPath.read(result.data(), "$.data.createRepresentation.representation.id");
        assertThat(representationId).isNotNull();

        var checkRepresentationMetadataCreation = this.representationMetadataSearchService.findMetadataById(AggregateReference.to(UUID.fromString(GeneralViewWithTopNodesTestProjectData.EDITING_CONTEXT_ID)), UUID.fromString(representationId));
        assertThat(checkRepresentationMetadataCreation).isPresent();

        BiFunction<IEditingContext, IInput, IPayload> function = (editingContext, input) -> {
            this.objectSearchService.getObject(editingContext, GeneralViewWithTopNodesTestProjectData.SemanticIds.PART_USAGE_ID)
                    .ifPresent(this.editService::delete);
            return new SuccessPayload(input.id());
        };

        var inputId = UUID.randomUUID();
        var changeDescription = new ChangeDescription(ChangeKind.SEMANTIC_CHANGE, GeneralViewWithTopNodesTestProjectData.EDITING_CONTEXT_ID, () -> inputId);
        var input = new ExecuteEditingContextFunctionInput(inputId, GeneralViewWithTopNodesTestProjectData.EDITING_CONTEXT_ID, function, changeDescription);
        var payload = this.executeEditingContextFunctionRunner.execute(input).block();
        assertThat(payload).isInstanceOf(SuccessPayload.class);
        verify(this.editingContextPersistenceService, timeout(5000)).persist(argThat(cause -> inputId.equals(cause.id())), any());
        verify(this.documentLifecyclePersistence, never()).persistChangedDocuments(argThat(cause -> inputId.equals(cause.id())), any());

        TestTransaction.flagForCommit();
        TestTransaction.end();
        TestTransaction.start();

        var metadataAfterDeletingPart = this.representationMetadataSearchService.findMetadataById(AggregateReference.to(UUID.fromString(GeneralViewWithTopNodesTestProjectData.EDITING_CONTEXT_ID)), UUID.fromString(representationId));
        assertThat(metadataAfterDeletingPart).isPresent();
        var reopened = this.createRepresentationMutationRunner.run(new CreateRepresentationInput(UUID.randomUUID(), GeneralViewWithTopNodesTestProjectData.EDITING_CONTEXT_ID,
                TextualViewDescription.ID, DOCUMENT_ID, "textual representation"));
        String reopenedId = JsonPath.read(reopened.data(), "$.data.createRepresentation.representation.id");
        assertThat(reopenedId).isEqualTo(representationId);
    }
}
