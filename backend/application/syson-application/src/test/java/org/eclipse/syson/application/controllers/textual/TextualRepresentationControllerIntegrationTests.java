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
import static org.eclipse.sirius.components.trees.tests.TreeEventPayloadConsumer.assertRefreshedTreeThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.jayway.jsonpath.JsonPath;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;

import org.eclipse.sirius.components.collaborative.api.ChangeDescription;
import org.eclipse.sirius.components.collaborative.api.ChangeKind;
import org.eclipse.sirius.components.collaborative.dto.CreateRepresentationInput;
import org.eclipse.sirius.components.collaborative.dto.CreateRepresentationSuccessPayload;
import org.eclipse.sirius.components.core.api.IEditService;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IEditingContextPersistenceService;
import org.eclipse.sirius.components.core.api.IInput;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.core.api.IPayload;
import org.eclipse.sirius.components.core.api.SuccessPayload;
import org.eclipse.sirius.components.diagrams.Diagram;
import org.eclipse.sirius.components.graphql.tests.CreateRepresentationMutationRunner;
import org.eclipse.sirius.components.graphql.tests.ExecuteEditingContextFunctionInput;
import org.eclipse.sirius.components.graphql.tests.ExecuteEditingContextFunctionRunner;
import org.eclipse.sirius.components.graphql.tests.api.IGraphQLRequestor;
import org.eclipse.sirius.components.trees.TreeItem;
import org.eclipse.sirius.web.application.views.viewsexplorer.ViewsExplorerEventInput;
import org.eclipse.sirius.web.domain.boundedcontexts.representationdata.services.api.IRepresentationMetadataSearchService;
import org.eclipse.sirius.web.domain.boundedcontexts.semanticdata.services.api.ISemanticDataSearchService;
import org.eclipse.sirius.web.tests.graphql.ViewsExplorerEventSubscriptionRunner;
import org.eclipse.sirius.web.tests.services.api.IGivenInitialServerState;
import org.eclipse.sirius.web.tests.services.representation.RepresentationIdBuilder;
import org.eclipse.syson.AbstractIntegrationTests;
import org.eclipse.syson.application.data.GeneralViewWithTopNodesTestProjectData;
import org.eclipse.syson.application.data.SimpleProjectElementsTestProjectData;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.tests.api.GivenSysONServer;
import org.eclipse.syson.textual.view.description.TextualViewDescription;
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
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = { "org.eclipse.syson.experimental.textual.representation.enabled=true" })
public class TextualRepresentationControllerIntegrationTests extends AbstractIntegrationTests {

    private static final String DOCUMENT_ID = "9aaf2742-017e-43ad-b5f1-210e2305c63a";

    @Autowired
    private IGivenInitialServerState givenInitialServerState;

    @Autowired
    private CreateRepresentationMutationRunner createRepresentationMutationRunner;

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
        assertThat(ranges).singleElement().satisfies(range -> assertThat(text.substring((int) range.get("start"), (int) range.get("end")).stripTrailing()).isEqualTo("ref part 'part';"));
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

    @Test
    @DisplayName("Removing an element preserves the document view, and reopening it reuses its identifier")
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
