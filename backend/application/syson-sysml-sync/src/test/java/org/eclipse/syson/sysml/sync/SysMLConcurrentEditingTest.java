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
import java.util.Map;

import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.syson.sysml.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Reconciles typical editing sessions that do not conflict: Alice edits the text of a model while Bob changes the same
 * model in SysON.
 * <p>
 * Each scenario of {@code threeway/scenarios} holds the origin, Alice's draft, Bob's current model and the expected
 * merge. The merge must need no decision, give the expected model, keep Bob's elements that are still there and
 * produce a model SysON can export and import again.
 * </p>
 *
 * @author cbrun
 */
public class SysMLConcurrentEditingTest {

    private static final String DEFINITIONS = "Definitions.sysml";

    private static final String ARCHITECTURE = "Architecture.sysml";

    private final SysMLTextualDocuments documents = SysMLTextualDocuments.withStandardLibraries();

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = { "requirements-review", "powertrain-wiring", "lamp-states", "bike-values", "action-flow", "fuel-flows", "enum-literals",
        "concurrent-deletions", "move-and-edit", "vehicle-model" })
    public void mergesNonConflictingSessions(String scenario) {
        String folder = "threeway/scenarios/" + scenario + "/";
        this.assertMergedWithoutDecision(this.version(folder, "origin"), this.version(folder, "current"), this.version(folder, "draft"),
                this.version(folder, "merged"));
    }

    @DisplayName("GIVEN a project of two documents, WHEN Alice edits one document and Bob edits both, THEN each document gets the changes made to it")
    @Test
    public void mergesEachDocumentOfAProject() {
        String folder = "threeway/project/";
        this.assertMergedWithoutDecision(this.documents.loadProject(folder + "origin", DEFINITIONS, ARCHITECTURE),
                this.documents.loadProject(folder + "current", DEFINITIONS, ARCHITECTURE), this.documents.loadProject(folder + "draft", DEFINITIONS, ARCHITECTURE),
                this.documents.loadProject(folder + "merged", DEFINITIONS, ARCHITECTURE));
    }

    private List<Resource> version(String folder, String version) {
        return List.of(this.documents.load("Model.sysml", SysMLTextualDocuments.read(folder + version + ".sysml")));
    }

    /**
     * Checks that merging the draft into the current documents needs no decision and gives the expected documents.
     */
    private void assertMergedWithoutDecision(List<Resource> origin, List<Resource> current, List<Resource> draft, List<Resource> expected) {
        Map<String, Element> kept = SysMLTextualDocuments.namedElements(current);
        kept.keySet().retainAll(SysMLTextualDocuments.namedElements(expected).keySet());

        SysMLMergeSession session = new SysMLThreeWayMerger().prepare(origin, current, draft).session().orElseThrow();
        assertThat(session.pendingConflicts()).isEmpty();
        assertThat(session.changes()).anyMatch(change -> change.source() == ChangeSource.DRAFT);

        SysMLMergeReport report = session.mergeNonConflictingChanges();

        assertThat(report.isComplete()).isTrue();
        for (int index = 0; index < current.size(); index++) {
            Resource document = current.get(index);
            assertThat(this.documents.serializeModelOnly(document)).as(document.getURI().lastSegment())
                    .isEqualTo(this.documents.serializeModelOnly(expected.get(index)));
            assertThat(SysMLTextualDocuments.foreignReferences(document)).isEmpty();
        }
        if (current.size() == 1) {
            this.documents.reimport(current.get(0));
        }
        Map<String, Element> afterMerge = SysMLTextualDocuments.namedElements(current);
        assertThat(kept).allSatisfy((qualifiedName, element) -> assertThat(afterMerge.get(qualifiedName)).as(qualifiedName).isSameAs(element));
    }
}
