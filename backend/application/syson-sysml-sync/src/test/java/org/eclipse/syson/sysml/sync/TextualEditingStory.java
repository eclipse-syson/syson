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
package org.eclipse.syson.sysml.sync;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.eclipse.emf.ecore.resource.Resource;

/**
 * Plays successive editing sessions on one document: Alice edits it as text and saves several times, while Bob keeps
 * changing the model in SysON.
 * <p>
 * Each save merges Alice's text into the live model, using as origin the text her editor was based on. After a save,
 * a client either shows the merged model again in the editor ({@link #aliceRefreshes()}) or lets Alice go on with the
 * text she typed ({@link #aliceKeepsHerText()}): both must give the same model.
 * </p>
 *
 * @author cbrun
 */
final class TextualEditingStory {

    private static final String DOCUMENT = "Model.sysml";

    private final SysMLTextualDocuments documents;

    private final Resource model;

    private final SysMLModelEdits bob;

    private String editorText;

    private String savedText;

    TextualEditingStory(SysMLTextualDocuments documents, String initialDocument) {
        this.documents = documents;
        this.model = documents.load(DOCUMENT, SysMLTextualDocuments.read(initialDocument));
        this.bob = new SysMLModelEdits(this.model);
        this.editorText = documents.serialize(this.model);
    }

    /**
     * The live model, which every save modifies in place.
     */
    Resource model() {
        return this.model;
    }

    /**
     * Bob's edits of the live model.
     */
    SysMLModelEdits bob() {
        return this.bob;
    }

    /**
     * The text Alice's next draft derives from.
     */
    String editorText() {
        return this.editorText;
    }

    /**
     * Opens the session merging the text Alice saves into the live model.
     *
     * @param draftDocument
     *            the fixture holding the text Alice saves.
     */
    SysMLMergeSession aliceSaves(String draftDocument) {
        this.savedText = SysMLTextualDocuments.read(draftDocument);
        return new SysMLThreeWayMerger().prepare(List.of(this.documents.load(DOCUMENT, this.editorText)), List.of(this.model),
                List.of(this.documents.load(DOCUMENT, this.savedText))).session().orElseThrow();
    }

    /**
     * Saves Alice's text, checking that it merges without decision.
     */
    SysMLMergeReport aliceSavesWithoutConflict(String draftDocument) {
        SysMLMergeSession session = this.aliceSaves(draftDocument);
        assertThat(session.pendingConflicts()).as("conflicts of " + draftDocument).isEmpty();
        SysMLMergeReport report = session.mergeNonConflictingChanges();
        assertThat(report.isComplete()).isTrue();
        return report;
    }

    /**
     * The editor shows the live model again, as SysON exports it.
     */
    void aliceRefreshes() {
        this.editorText = this.documents.serialize(this.model);
    }

    /**
     * The editor keeps the text Alice saved, which the next draft derives from.
     */
    void aliceKeepsHerText() {
        this.editorText = this.savedText;
    }

    /**
     * Checks that the live model is the model of a fixture, that it can be exported and imported again and that it
     * does not refer to another version.
     */
    void assertModel(String expectedDocument) {
        assertThat(this.documents.serializeModelOnly(this.model)).as(expectedDocument)
                .isEqualTo(this.documents.serializeModelOnly(this.documents.load(DOCUMENT, SysMLTextualDocuments.read(expectedDocument))));
        assertThat(SysMLTextualDocuments.foreignReferences(this.model)).isEmpty();
        this.documents.reimport(this.model);
    }
}
