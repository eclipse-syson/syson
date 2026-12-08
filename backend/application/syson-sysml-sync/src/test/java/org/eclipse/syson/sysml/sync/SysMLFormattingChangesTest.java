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
import org.eclipse.syson.sysml.Documentation;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.sync.compare.SysMLModelComparator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Checks that changing only the layout of a document changes nothing in the model.
 * <p>
 * Each draft of {@code threeway/formatting/drafts} is the origin document written differently: other indentation,
 * blank lines, line breaks or spaces, CRLF line endings, notes ({@code //}), empty bodies, equivalent keywords, more
 * qualified or quoted names. Saving such a draft must neither report nor merge a change, whether or not Bob changed
 * the model meanwhile, and must leave the current model and its export as they were.
 * </p>
 *
 * @author cbrun
 */
public class SysMLFormattingChangesTest {

    private static final String FOLDER = "threeway/formatting/";

    private static final String DOCUMENT = "Model.sysml";

    private final SysMLTextualDocuments documents = SysMLTextualDocuments.withStandardLibraries();

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = { "reindented", "blank-lines", "crlf", "trailing-whitespace", "notes", "empty-bodies", "equivalent-keywords", "qualified-names",
        "quoted-names", "compact", "split-lines", "spacing" })
    public void comparesWithoutDifference(String draft) {
        var comparison = new SysMLModelComparator().compare(List.of(this.load("origin")), List.of(this.load("drafts/" + draft)));

        assertThat(comparison.getDifferences()).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = { "reindented", "blank-lines", "crlf", "trailing-whitespace", "notes", "empty-bodies", "equivalent-keywords", "qualified-names",
        "quoted-names", "compact", "split-lines", "spacing" })
    public void savesWithoutChange(String draft) {
        this.assertNothingMerged(this.load("origin"), draft);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = { "reindented", "blank-lines", "crlf", "trailing-whitespace", "notes", "empty-bodies", "equivalent-keywords", "qualified-names",
        "quoted-names", "compact", "split-lines", "spacing" })
    public void keepsConcurrentChangesAsTheyAre(String draft) {
        this.assertNothingMerged(this.load("current"), draft);
    }

    @DisplayName("GIVEN the CRLF fixtures, WHEN reading them, THEN they still have CRLF line endings that git did not normalize")
    @Test
    public void keepsTheLineEndingsOfTheCrlfFixtures() {
        assertThat(SysMLTextualDocuments.read(FOLDER + "drafts/crlf.sysml")).contains("\r\n");
        assertThat(SysMLTextualDocuments.read("threeway/stories/city-bike/alice-4.sysml")).contains("\r\n");
    }

    @DisplayName("GIVEN a reformatted draft with a few edits, WHEN saving it while Bob changed the model, THEN only the edits are merged")
    @Test
    public void mergesOnlyTheEditsOfAReformattedDraft() {
        Resource current = this.load("current");
        SysMLMergeSession session = new SysMLThreeWayMerger().prepare(List.of(this.load("origin")), List.of(current), List.of(this.load("edits/compact-draft"))).session().orElseThrow();

        assertThat(session.pendingConflicts()).isEmpty();
        assertThat(session.changes()).filteredOn(change -> change.source() == ChangeSource.DRAFT).extracting(SysMLChange::description)
                .anySatisfy(description -> assertThat(description).contains("6000.0"))
                .anySatisfy(description -> assertThat(description).contains("emergency"))
                .anySatisfy(description -> assertThat(description).contains("droneMass"))
                .anySatisfy(description -> assertThat(description).contains("Antenna"));
        assertThat(session.mergeNonConflictingChanges().isComplete()).isTrue();

        assertThat(this.documents.serializeModelOnly(current)).isEqualTo(this.documents.serializeModelOnly(this.load("edits/compact-merged")));
        this.documents.reimport(current);
    }

    @DisplayName("GIVEN a documentation whose text is spread over other lines, WHEN saving, THEN its body changed and is merged")
    @Test
    public void reflowedDocumentationIsAnEdit() {
        Resource current = this.load("current");
        Resource draft = this.load("edits/reflowed-doc");
        SysMLMergeSession session = new SysMLThreeWayMerger().prepare(List.of(this.load("origin")), List.of(current), List.of(draft)).session().orElseThrow();

        assertThat(session.changes()).filteredOn(change -> change.source() == ChangeSource.DRAFT).singleElement()
                .satisfies(change -> assertThat(change.description()).startsWith("Documentation in Package Drone: body set to"));
        assertThat(session.mergeNonConflictingChanges().isComplete()).isTrue();

        assertThat(this.packageDocumentation(current).getBody()).isEqualTo(this.packageDocumentation(draft).getBody()).contains("\n");
        this.documents.reimport(current);
    }

    /**
     * Saves a reformatted draft and checks that nothing changed in the current model.
     */
    private void assertNothingMerged(Resource current, String draft) {
        String exported = this.documents.serialize(current);
        Map<String, Element> elements = SysMLTextualDocuments.namedElements(List.of(current));
        SysMLMergeSession session = new SysMLThreeWayMerger().prepare(List.of(this.load("origin")), List.of(current), List.of(this.load("drafts/" + draft))).session().orElseThrow();

        assertThat(session.changes()).noneMatch(change -> change.source() == ChangeSource.DRAFT);
        assertThat(session.pendingConflicts()).isEmpty();
        SysMLMergeReport report = session.mergeNonConflictingChanges();

        assertThat(report.isComplete()).isTrue();
        assertThat(report.merged()).isEmpty();
        assertThat(this.documents.serialize(current)).isEqualTo(exported);
        assertThat(SysMLTextualDocuments.namedElements(List.of(current))).containsExactlyInAnyOrderEntriesOf(elements);
    }

    private Documentation packageDocumentation(Resource document) {
        return (Documentation) SysMLTextualDocuments.find(document, "Drone").orElseThrow().getOwnedElement().stream().filter(Documentation.class::isInstance)
                .findFirst().orElseThrow();
    }

    private Resource load(String version) {
        return this.documents.load(DOCUMENT, SysMLTextualDocuments.read(FOLDER + version + ".sysml"));
    }
}
