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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Settles the typical conflicts between a textual draft and concurrent model changes, one way or the other.
 * <p>
 * Each case of {@code threeway/conflicts} holds the origin, Alice's draft, Bob's current model, and optional expected
 * models for each resolution. When the selected input is the expected result, the test reloads it. The
 * result must be a model SysON can export and import again.
 * </p>
 *
 * @author cbrun
 */
public class SysMLConflictScenariosTest {

    private static final String DOCUMENT = "Model.sysml";

    private final SysMLTextualDocuments documents = SysMLTextualDocuments.withStandardLibraries();

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = { "same-value", "multiplicity", "retyping", "delete-vs-edit", "delete-vs-new-reference", "same-name-additions", "concurrent-moves",
        "concurrent-renames", "edit-vs-delete", "new-reference-vs-delete", "rename-vs-delete", "visibility", "move-into-deleted-package", "delete-vs-move",
        "specialization-change", "value-vs-delete" })
    public void takesTheDraft(String scenario) {
        this.assertSettled(scenario, ConflictResolution.TAKE_DRAFT, "draft-wins");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = { "same-value", "multiplicity", "retyping", "delete-vs-edit", "delete-vs-new-reference", "same-name-additions", "concurrent-moves",
        "concurrent-renames", "edit-vs-delete", "new-reference-vs-delete", "rename-vs-delete", "visibility", "move-into-deleted-package", "delete-vs-move",
        "specialization-change", "value-vs-delete" })
    public void keepsTheCurrentModel(String scenario) {
        this.assertSettled(scenario, ConflictResolution.KEEP_CURRENT, "current-wins");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = { "split-bounds", "split-operands" })
    public void takesTheWholeDraftValue(String scenario) {
        this.assertSettled(scenario, ConflictResolution.TAKE_DRAFT, "draft");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = { "split-bounds", "split-operands" })
    public void keepsTheWholeCurrentValue(String scenario) {
        this.assertSettled(scenario, ConflictResolution.KEEP_CURRENT, "current");
    }

    /**
     * Merges the case, checks that a single conflict is reported, settles it and compares the result with the
     * expected model.
     */
    private void assertSettled(String scenario, ConflictResolution resolution, String expected) {
        String folder = "threeway/conflicts/" + scenario + "/";
        Resource current = this.load(folder, "current");
        SysMLMergeSession session = new SysMLThreeWayMerger().prepare(List.of(this.load(folder, "origin")), List.of(current), List.of(this.load(folder, "draft"))).session().orElseThrow();

        SysMLMergeReport merged = session.mergeNonConflictingChanges();

        assertThat(merged.pendingConflicts()).hasSize(1);
        SysMLConflict conflict = merged.pendingConflicts().get(0);
        assertThat(conflict.currentChanges()).isNotEmpty();
        assertThat(conflict.draftChanges()).isNotEmpty();

        SysMLMergeReport settled = session.resolve(List.of(new SysMLConflictDecision(conflict.id(), resolution)));

        assertThat(settled.isComplete()).isTrue();
        assertThat(this.documents.serializeModelOnly(current)).isEqualTo(this.documents.serializeModelOnly(this.load(folder, expected)));
        assertThat(SysMLTextualDocuments.foreignReferences(current)).isEmpty();
        this.documents.reimport(current);
    }

    private Resource load(String folder, String version) {
        return this.documents.load(DOCUMENT, SysMLTextualDocuments.read(folder + version + ".sysml"));
    }
}
