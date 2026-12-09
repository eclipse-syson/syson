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
package org.eclipse.syson.textual.view.query;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceImpl;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;
import org.eclipse.syson.application.configuration.SysONDefaultLibrariesConfiguration;
import org.eclipse.syson.application.configuration.SysONLoadDefaultLibrariesOnApplicationStartConfiguration;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.metamodel.services.textual.SysONTextSerializer;
import org.eclipse.syson.sysml.services.SysMLParsingService;
import org.eclipse.syson.sysml.sync.SysMLParsedDraft;
import org.eclipse.syson.sysml.sync.SysMLTextualDraftMerger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Keeps the snapshots of the documents shown in textual editors, dropping the least recently used ones.
 *
 * @author cbrun
 */
public class TextualDraftSnapshotsTest {

    private static final String CONTEXT = "project";

    private static final String DOCUMENT = "document";

    private final TextualDraftSnapshots snapshots = new TextualDraftSnapshots();

    private Resource document;

    private int revision;

    @BeforeEach
    public void openADocument() {
        this.document = new XMIResourceImpl(URI.createURI("memory:/Package1.sysml"));
        this.document.getContents().add(SysmlFactory.eINSTANCE.createNamespace());
        new ResourceSetImpl().getResources().add(this.document);
    }

    @DisplayName("GIVEN snapshots checked many times filling the store, WHEN a textual editor shows a document, THEN its new snapshot is kept")
    @Test
    public void keepsANewSnapshotAmongSnapshotsUsedOften() {
        List<String> used = this.capture(TextualDraftSnapshots.CAPACITY);
        for (int check = 0; check < 50; check++) {
            used.forEach(this::get);
        }

        String shown = this.capture(1).getFirst();

        assertThat(this.get(shown)).isNotNull();
        assertThat(this.get(shown).baseline()).isNotNull();
        assertThat(used.stream().filter(id -> this.get(id) == null)).hasSize(1);
    }

    @DisplayName("GIVEN a full store, WHEN a textual editor shows a document, THEN the snapshot used the longest time ago is dropped")
    @Test
    public void dropsTheLeastRecentlyUsedSnapshot() {
        List<String> taken = this.capture(TextualDraftSnapshots.CAPACITY);
        // The draft of the first snapshot is still being edited.
        this.get(taken.get(0));

        this.capture(1);

        assertThat(this.get(taken.get(0))).isNotNull();
        assertThat(this.get(taken.get(1))).isNull();
        assertThat(taken.subList(2, taken.size())).allSatisfy(id -> assertThat(this.get(id)).isNotNull());
    }

    @Test
    @DisplayName("An unchanged document reuses its snapshot through repeated opens")
    public void reusesTheSameDocumentBaseline() {
        String id = this.open(this.snapshots, "same", DOCUMENT);
        for (int index = 0; index <= TextualDraftSnapshots.CAPACITY; index++) {
            assertThat(this.open(this.snapshots, "same", DOCUMENT)).isEqualTo(id);
        }
        String other = this.open(this.snapshots, "same", "other");
        assertThat(this.get(other)).isNull();
        assertThat(this.snapshots.get(CONTEXT, "other", other).resources()).isSameAs(this.get(id).resources());
        assertThat(this.get(id).baseline()).isNotNull();
    }

    @Test
    @DisplayName("The save receipt outlives the model when the size budget evicts its revision")
    public void preservesAReceiptAfterEviction() {
        var limited = new TextualDraftSnapshots(1);
        String id = this.open(limited, "first", DOCUMENT);
        var input = new SaveTextualDraftInput(UUID.randomUUID(), CONTEXT, DOCUMENT, id, "package Renamed;");
        limited.recordSave(input);
        assertThat(limited.get(CONTEXT, DOCUMENT, id)).isNotNull();
        this.open(limited, "second", DOCUMENT);
        assertThat(limited.get(CONTEXT, DOCUMENT, id)).isNull();
        assertThat(limited.savedText(input)).isEqualTo(input.text());
        assertThat(this.open(new TextualDraftSnapshots(0), "first", DOCUMENT)).isNull();
    }

    @Test
    @DisplayName("GIVEN a save that only added ref, WHEN the editor shows the document again and the user removes ref and saves, THEN ref is removed")
    public void undoesARefOnlySaveAfterTheEditorShowsTheDocumentAgain() {
        ResourceSet project = new SysONDefaultLibrariesConfiguration(new SysONLoadDefaultLibrariesOnApplicationStartConfiguration()).getLibrariesResourceSet();
        var parsing = new SysMLParsingService();
        Resource shop = new ResourceImpl(URI.createURI("memory:/Shop.sysml"));
        project.getResources().add(shop);
        shop.getContents().add(parsing.parseAndLink(project, null, new ByteArrayInputStream("package Shop { part a; }".getBytes(StandardCharsets.UTF_8))).root());
        var merger = new SysMLTextualDraftMerger((context, text) -> new SysMLParsedDraft(
                parsing.parseDocumentDraft(context, new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8))).root(), List.of()));

        // A ref-only save keeps the persisted revision, so both texts are shown at revision "1".
        this.saveShownText(merger, shop, "part a;", "ref part a;");
        this.saveShownText(merger, shop, "ref part a;", "part a;");

        assertThat(this.render(shop)).contains("part a;").doesNotContain("ref part a;");
    }

    /** Shows the document at revision "1", replaces a declaration in the text and saves it as the editor does. */
    private void saveShownText(SysMLTextualDraftMerger merger, Resource shown, String written, String rewritten) {
        String text = this.render(shown);
        assertThat(text).contains(written);
        String snapshotId = this.snapshots.prepare(CONTEXT, "1", DOCUMENT, shown).apply(text);
        var snapshot = this.get(snapshotId);
        var input = new SaveTextualDraftInput(UUID.randomUUID(), CONTEXT, DOCUMENT, snapshotId, text.replace(written, rewritten));

        var session = merger.prepareWithBaseline(snapshot.resources(), shown.getResourceSet(), shown.getURI(), snapshot.baseline(), input.text()).session().orElseThrow();
        assertThat(session.mergeNonConflictingChanges().isComplete()).isTrue();
        this.snapshots.recordSave(input);
    }

    private String render(Resource shown) {
        return new SysONTextSerializer().serialize((Element) shown.getContents().get(0));
    }

    private List<String> capture(int count) {
        List<String> ids = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            ids.add(this.open(this.snapshots, Integer.toString(this.revision++), DOCUMENT));
        }
        return ids;
    }

    private String open(TextualDraftSnapshots store, String modelRevision, String documentId) {
        return store.prepare(CONTEXT, modelRevision, documentId, this.document).apply("package Package1;");
    }

    private TextualDraftSnapshots.Snapshot get(String id) {
        return this.snapshots.get(CONTEXT, DOCUMENT, id);
    }
}
