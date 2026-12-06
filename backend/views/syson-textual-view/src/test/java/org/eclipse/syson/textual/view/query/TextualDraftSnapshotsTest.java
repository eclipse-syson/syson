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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;
import org.eclipse.syson.sysml.SysmlFactory;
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

        String shown = this.snapshots.capture(CONTEXT, DOCUMENT, this.document, "package Package1;");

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
    @DisplayName("A saved snapshot keeps its receipt and releases the model and baseline")
    public void releasesTheSnapshotAfterSave() {
        String id = this.snapshots.capture(CONTEXT, DOCUMENT, this.document, "package Package1;");
        var input = new SaveTextualDraftInput(UUID.randomUUID(), CONTEXT, DOCUMENT, id, "package Renamed;");

        this.get(id).saved(input);

        var receipt = this.get(id);
        assertThat(receipt.confirms(input)).isTrue();
        assertThat(receipt.resources()).isNull();
        assertThat(receipt.baseline()).isNull();
    }

    private List<String> capture(int count) {
        List<String> ids = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            ids.add(this.snapshots.capture(CONTEXT, DOCUMENT, this.document, "package Package1;"));
        }
        return ids;
    }

    private TextualDraftSnapshots.Snapshot get(String id) {
        return this.snapshots.get(CONTEXT, DOCUMENT, id);
    }
}
