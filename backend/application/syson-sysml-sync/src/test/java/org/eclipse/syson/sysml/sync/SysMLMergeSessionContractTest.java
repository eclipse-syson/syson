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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Checks the contract of {@link SysMLThreeWayMerger} and {@link SysMLMergeSession} that a client relies on, beyond the
 * merged models: what each step reports, what it leaves pending and what it rejects.
 *
 * @author cbrun
 */
public class SysMLMergeSessionContractTest {

    private static final String DOCUMENT = "Model.sysml";

    private static final String BLOCKED = "threeway/blocked/";

    private static final String ORIGIN = """
            package Shop {
                part def Bike;
                part def Helmet;
            }
            """;

    private final SysMLTextualDocuments documents = SysMLTextualDocuments.withStandardLibraries();

    @Test
    public void resolvesRedefinedLibraryDimensionsIndependently() {
        String folder = "threeway/dimensions/";
        Resource current = this.loadFixture(folder + "current");
        SysMLMergeSession session = this.prepareFixture(folder, current);

        List<SysMLConflict> conflicts = session.mergeNonConflictingChanges().pendingConflicts();
        assertThat(conflicts).hasSize(2);
        SysMLConflict length = conflicts.stream().filter(conflict -> conflict.draftChanges().stream()
                .anyMatch(change -> change.description().contains("'32'"))).findFirst().orElseThrow();
        SysMLMergeReport report = session.resolve(List.of(new SysMLConflictDecision(length.id(), ConflictResolution.TAKE_DRAFT)));

        assertThat(report.pendingConflicts()).hasSize(1);
        SysMLConflict width = report.pendingConflicts().getFirst();
        assertThat(session.resolve(List.of(new SysMLConflictDecision(width.id(), ConflictResolution.KEEP_CURRENT))).isComplete()).isTrue();
        this.assertModel(current, folder + "merged");
    }

    @DisplayName("A single draft declaration cannot identify which of two deleted definitions was renamed")
    @Test
    public void blocksCompetingRenamesAfterConcurrentDeletion() {
        String folder = "threeway/competing-renames/";
        Resource current = this.loadFixture(folder + "current");

        SysMLMergePreparation preparation = new SysMLThreeWayMerger().prepareTextualDraft(List.of(this.loadFixture(folder + "origin")), List.of(current),
                List.of(this.loadFixture(folder + "draft")));

        assertThat(preparation.isBlocked()).isTrue();
        assertThat(preparation.blockingDiagnostics()).singleElement().asString().contains("Ambiguous rename", "Workshop::Saw", "Tool");
    }

    @DisplayName("GIVEN a draft change requiring a change in conflict, WHEN merging the non conflicting changes, THEN it is reported as blocked and not merged")
    @Test
    public void blocksChangesRequiringAConflictingChange() {
        Resource current = this.loadFixture(BLOCKED + "current");
        SysMLMergeSession session = this.prepareFixture(BLOCKED, current);

        SysMLMergeReport report = session.mergeNonConflictingChanges();

        assertThat(report.pendingConflicts()).singleElement().satisfies(conflict -> assertThat(conflict.description()).contains("EBike::Accessories"));
        assertThat(report.blocked()).extracting(SysMLChange::description).anySatisfy(description -> assertThat(description).contains("type set to"));
        assertThat(report.merged()).extracting(SysMLChange::description).anySatisfy(description -> assertThat(description).contains("EBike::Saddle"));
        assertThat(report.isComplete()).isFalse();
        assertThat(this.documents.serialize(current)).doesNotContain("Charger");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(ConflictResolution.class)
    public void settlesTheChangesBlockedByAConflict(ConflictResolution resolution) {
        Resource current = this.loadFixture(BLOCKED + "current");
        SysMLMergeSession session = this.prepareFixture(BLOCKED, current);
        List<SysMLChange> blocked = session.mergeNonConflictingChanges().blocked();

        SysMLMergeReport report = session.resolve(List.of(new SysMLConflictDecision(session.pendingConflicts().get(0).id(), resolution)));

        assertThat(report.isComplete()).isTrue();
        assertThat(report.blocked()).isEmpty();
        if (resolution == ConflictResolution.TAKE_DRAFT) {
            assertThat(report.merged()).containsAll(blocked);
            assertThat(report.overridden()).extracting(SysMLChange::description)
                    .anySatisfy(description -> assertThat(description).contains("Package EBike::Accessories removed"));
            this.assertModel(current, BLOCKED + "draft-wins");
        } else {
            assertThat(report.discarded()).containsAll(blocked);
            assertThat(report.overridden()).isEmpty();
            this.assertModel(current, BLOCKED + "current-wins");
        }
        assertThat(report.merged()).allSatisfy(change -> assertThat(change.source()).isEqualTo(ChangeSource.DRAFT));
        assertThat(report.discarded()).allSatisfy(change -> assertThat(change.source()).isEqualTo(ChangeSource.DRAFT));
        assertThat(report.overridden()).allSatisfy(change -> assertThat(change.source()).isEqualTo(ChangeSource.CURRENT));
    }

    @DisplayName("GIVEN three identical versions, WHEN preparing and merging, THEN there is nothing to report or merge")
    @Test
    public void reportsNothingForIdenticalVersions() {
        Resource current = this.documents.load(DOCUMENT, ORIGIN);
        SysMLMergeSession session = this.prepare(ORIGIN, current, ORIGIN);

        assertThat(session.changes()).isEmpty();
        assertThat(session.pendingConflicts()).isEmpty();
        SysMLMergeReport report = session.mergeNonConflictingChanges();

        assertThat(report.merged()).isEmpty();
        assertThat(report.discarded()).isEmpty();
        assertThat(report.blocked()).isEmpty();
        assertThat(report.isComplete()).isTrue();
    }

    @DisplayName("GIVEN changes made only in the current model, WHEN merging, THEN they are reported as current changes and the model is untouched")
    @Test
    public void onlyReportsTheChangesOfTheCurrentModel() {
        Resource current = this.documents.load(DOCUMENT, ORIGIN.replace("part def Helmet;", "part def Helmet;\n    part def Lock;"));
        String exported = this.documents.serialize(current);
        SysMLMergeSession session = this.prepare(ORIGIN, current, ORIGIN);

        assertThat(session.changes()).isNotEmpty().allSatisfy(change -> {
            assertThat(change.source()).isEqualTo(ChangeSource.CURRENT);
            assertThat(change.conflict()).isEmpty();
        });
        SysMLMergeReport report = session.mergeNonConflictingChanges();

        assertThat(report.merged()).isEmpty();
        assertThat(report.isComplete()).isTrue();
        assertThat(this.documents.serialize(current)).isEqualTo(exported);
    }

    @DisplayName("GIVEN merged changes, WHEN merging the non conflicting changes again, THEN nothing more is merged")
    @Test
    public void mergesEachChangeOnce() {
        Resource current = this.documents.load(DOCUMENT, ORIGIN);
        SysMLMergeSession session = this.prepare(ORIGIN, current, ORIGIN.replace("part def Helmet;", "part def Helmet;\n    part def Lock;"));

        assertThat(session.mergeNonConflictingChanges().merged()).isNotEmpty();
        String merged = this.documents.serialize(current);

        assertThat(session.mergeNonConflictingChanges().merged()).isEmpty();
        assertThat(this.documents.serialize(current)).isEqualTo(merged).containsOnlyOnce("Lock");
    }

    @DisplayName("GIVEN pending conflicts, WHEN resolving with no decision, THEN the non conflicting changes are merged and the conflicts stay pending")
    @Test
    public void resolvingWithoutDecisionOnlyMerges() {
        Resource current = this.loadFixture(BLOCKED + "current");
        SysMLMergeSession session = this.prepareFixture(BLOCKED, current);

        SysMLMergeReport report = session.resolve(List.of());

        assertThat(report.merged()).isNotEmpty();
        assertThat(report.discarded()).isEmpty();
        assertThat(report.pendingConflicts()).hasSize(1);
        assertThat(this.documents.serialize(current)).contains("Saddle");
    }

    @DisplayName("GIVEN several conflicts, WHEN listing them, THEN they are numbered in order and their changes refer to them")
    @Test
    public void numbersConflictsAndLinksTheirChanges() {
        String origin = """
                package Shop {
                    part def Bike;
                    part def Helmet {
                        attribute size;
                    }
                    part def Lock {
                        attribute code;
                    }
                }
                """;
        SysMLMergeSession session = this.prepare(origin, this.documents.load(DOCUMENT, origin.replace("Helmet", "Cap").replace("Lock", "Chain")),
                origin.replace("Helmet", "Hat").replace("Lock", "Padlock"));

        assertThat(session.pendingConflicts()).extracting(SysMLConflict::id).containsExactly("conflict-1", "conflict-2");
        assertThat(session.pendingConflicts()).allSatisfy(conflict -> {
            assertThat(conflict.currentChanges()).allSatisfy(change -> assertThat(change.conflict()).contains(conflict.id()));
            assertThat(conflict.draftChanges()).allSatisfy(change -> assertThat(change.conflict()).contains(conflict.id()));
        });
        assertThat(session.changes()).filteredOn(change -> change.conflict().isPresent()).hasSize(4);

        session.resolve(List.of(new SysMLConflictDecision("conflict-2", ConflictResolution.TAKE_DRAFT)));

        assertThat(session.pendingConflicts()).extracting(SysMLConflict::id).containsExactly("conflict-1");
        assertThat(session.resolve(List.of(new SysMLConflictDecision("conflict-2", ConflictResolution.KEEP_CURRENT))).rejectedDecisions())
                .containsExactly("Conflict already settled: conflict-2");
    }

    @DisplayName("GIVEN the same element added on both sides, WHEN merging, THEN it is neither a conflict nor added twice")
    @Test
    public void identicalAdditionsAreAddedOnce() {
        String edited = ORIGIN.replace("part def Helmet;", "part def Helmet;\n    part def Lock;");
        Resource current = this.documents.load(DOCUMENT, edited);
        SysMLMergeSession session = this.prepare(ORIGIN, current, edited);

        assertThat(session.pendingConflicts()).isEmpty();
        assertThat(session.mergeNonConflictingChanges().isComplete()).isTrue();

        assertThat(this.documents.serialize(current)).containsOnlyOnce("Lock");
    }

    @DisplayName("GIVEN versions holding different documents, WHEN preparing, THEN the merge is refused")
    @Test
    public void refusesVersionsWithDifferentDocuments() {
        Resource origin = this.documents.load(DOCUMENT, ORIGIN);
        Resource current = this.documents.load(DOCUMENT, ORIGIN);
        Resource draft = this.documents.load(DOCUMENT, ORIGIN);
        Resource other = this.documents.load("Other.sysml", ORIGIN);
        SysMLThreeWayMerger merger = new SysMLThreeWayMerger();

        assertThat(List.of(merger.prepare(List.of(origin), List.of(current), List.of()), merger.prepare(List.of(origin), List.of(current), List.of(draft, other)),
                merger.prepare(List.of(other), List.of(current), List.of(draft)))).allSatisfy(refused -> {
                    assertThat(refused.isBlocked()).isTrue();
                    assertThat(refused.blockingDiagnostics()).singleElement().asString().startsWith("The origin, current and draft versions must hold the same documents");
                });
        assertThat(merger.prepare(List.of(origin), List.of(current), List.of(draft)).session().orElseThrow().changes()).isEmpty();
    }

    private SysMLMergeSession prepare(String origin, Resource current, String draft) {
        return new SysMLThreeWayMerger().prepare(List.of(this.documents.load(DOCUMENT, origin)), List.of(current), List.of(this.documents.load(DOCUMENT, draft)))
                .session().orElseThrow();
    }

    private SysMLMergeSession prepareFixture(String folder, Resource current) {
        return new SysMLThreeWayMerger().prepare(List.of(this.loadFixture(folder + "origin")), List.of(current), List.of(this.loadFixture(folder + "draft")))
                .session().orElseThrow();
    }

    private Resource loadFixture(String path) {
        return this.documents.load(DOCUMENT, SysMLTextualDocuments.read(path + ".sysml"));
    }

    private void assertModel(Resource current, String expected) {
        assertThat(this.documents.serializeModelOnly(current)).isEqualTo(this.documents.serializeModelOnly(this.loadFixture(expected)));
        assertThat(SysMLTextualDocuments.foreignReferences(current)).isEmpty();
        this.documents.reimport(current);
    }
}
