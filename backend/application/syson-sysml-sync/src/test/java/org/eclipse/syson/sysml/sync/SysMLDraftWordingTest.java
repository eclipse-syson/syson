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
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Checks that the text Alice wrote for her draft changes is the text SysON exports once they are merged.
 * <p>
 * The import of a document records how references are spelled and which of the equivalent keywords are used, such as
 * {@code specializes} or {@code :>}. The merge creates new elements in the current model, which would otherwise be
 * exported in SysON's own wording: Alice would find the lines she just wrote reworded when she opens the document
 * again. Each case of {@code threeway/wording} holds the origin, Alice's draft, Bob's current model and the merged text,
 * which is compared line for line.
 * </p>
 * <p>
 * A recorded spelling must give way once it no longer designates its target in the current model, for instance when
 * Bob renamed that target or removed the import the spelling relied on.
 * </p>
 *
 * @author cbrun
 */
public class SysMLDraftWordingTest {

    private static final String DOCUMENT = "Model.sysml";

    private static final String FOLDER = "threeway/wording/";

    private final SysMLTextualDocuments documents = SysMLTextualDocuments.withStandardLibraries();

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = { "new-elements", "retyping", "keyword-choices", "library-and-many-targets" })
    public void exportsMergedChangesAsAliceWroteThem(String scenario) {
        String folder = FOLDER + scenario + "/";
        Resource current = this.load(folder, "current");
        SysMLMergeSession session = new SysMLThreeWayMerger().prepare(List.of(this.load(folder, "origin")), List.of(current), List.of(this.load(folder, "draft"))).session().orElseThrow();

        assertThat(session.mergeNonConflictingChanges().isComplete()).isTrue();

        assertThat(this.documents.serialize(current)).isEqualTo(this.documents.serialize(this.load(folder, "merged")));
        this.documents.reimport(current);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({ "renamed-target, comment about kitchen::oven, Kitchen::galley::oven", "removed-import, part fridge : Fridge, part fridge : Appliances::Fridge" })
    public void dropsSpellingsThatNoLongerDesignateTheirTarget(String scenario, String staleText, String computedText) {
        String folder = FOLDER + scenario + "/";
        Resource current = this.load(folder, "current");
        SysMLMergeSession session = new SysMLThreeWayMerger().prepare(List.of(this.load(folder, "origin")), List.of(current), List.of(this.load(folder, "draft"))).session().orElseThrow();

        assertThat(session.mergeNonConflictingChanges().isComplete()).isTrue();

        String merged = this.documents.serialize(current);
        assertThat(merged).doesNotContain(staleText).contains(computedText);
        this.documents.reimport(current);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({ "TAKE_DRAFT, draft-wins", "KEEP_CURRENT, current-wins" })
    public void exportsTheWordingOfTheSideTakenByADecision(ConflictResolution resolution, String expected) {
        String folder = FOLDER + "retype-conflict/";
        Resource current = this.load(folder, "current");
        SysMLMergeSession session = new SysMLThreeWayMerger().prepare(List.of(this.load(folder, "origin")), List.of(current), List.of(this.load(folder, "draft"))).session().orElseThrow();
        SysMLConflict conflict = session.mergeNonConflictingChanges().pendingConflicts().get(0);

        assertThat(session.resolve(List.of(new SysMLConflictDecision(conflict.id(), resolution))).isComplete()).isTrue();

        assertThat(this.documents.serialize(current)).isEqualTo(this.documents.serialize(this.load(folder, expected)));
        this.documents.reimport(current);
    }

    private Resource load(String folder, String version) {
        return this.documents.load(DOCUMENT, SysMLTextualDocuments.read(folder + version + ".sysml"));
    }
}
