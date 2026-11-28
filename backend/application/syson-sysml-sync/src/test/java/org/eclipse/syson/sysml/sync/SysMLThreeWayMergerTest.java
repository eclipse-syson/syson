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
import org.eclipse.syson.sysml.Element;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Checks the reconciliation of a textual draft with a model changed concurrently, using three versions of a
 * {@code .sysml} file: the origin, the draft edited as text by Alice and the current model edited by Bob.
 * <p>
 * Alice adds a motor, deletes the basket and rewrites the documentation. Bob adds a charger, a battery weight, types
 * the basket and rewrites the documentation too: the documentation and the basket are in conflict.
 * </p>
 *
 * @author cbrun
 */
public class SysMLThreeWayMergerTest {

    private static final String ORIGIN = "threeway/origin/EBike.sysml";

    private static final String ALICE = "threeway/alice/EBike.sysml";

    private static final String BOB = "threeway/bob/EBike.sysml";

    private static final String BASKET = "EBike::Bike::basket";

    private final SysMLTextualDocuments documents = new SysMLTextualDocuments();

    private Resource current;

    private SysMLMergeSession session;

    @BeforeEach
    public void prepare() {
        this.current = this.documents.loadResource(BOB);
        this.session = new SysMLThreeWayMerger().prepare(List.of(this.documents.loadResource(ORIGIN)), List.of(this.current),
                List.of(this.documents.loadResource(ALICE))).session().orElseThrow();
    }

    @DisplayName("GIVEN concurrent edits, WHEN preparing the merge, THEN the changes of both sides and their conflicts are reported and nothing is modified")
    @Test
    public void reportsChangesAndConflictsWithoutModifyingTheModel() {
        assertThat(this.documents.serialize(this.current)).isEqualTo(this.serialized(BOB));
        assertThat(this.session.changes()).filteredOn(change -> change.source() == ChangeSource.CURRENT).extracting(SysMLChange::description)
                .contains("OwningMembership of PartDefinition EBike::Charger: PartDefinition EBike::Charger added to ownedRelatedElement");
        assertThat(this.session.changes()).filteredOn(change -> change.source() == ChangeSource.DRAFT).extracting(SysMLChange::description)
                .contains("OwningMembership of PartDefinition EBike::Motor: PartDefinition EBike::Motor added to ownedRelatedElement");

        List<SysMLConflict> conflicts = this.session.pendingConflicts();

        assertThat(conflicts).hasSize(2);
        SysMLConflict documentation = this.documentationConflict();
        assertThat(documentation.currentChanges()).extracting(SysMLChange::description)
                .containsExactly("Documentation in Package EBike: body set to 'Electric bike catalogue.'");
        assertThat(documentation.draftChanges()).extracting(SysMLChange::description)
                .containsExactly("Documentation in Package EBike: body set to 'Electric bike product line, 2027 edition.'");
        assertThat(documentation.draftChanges()).allSatisfy(change -> assertThat(change.conflict()).contains(documentation.id()));
        assertThat(this.basketConflict().draftChanges()).extracting(SysMLChange::description)
                .containsExactly("FeatureMembership of PartUsage EBike::Bike::basket: PartUsage EBike::Bike::basket removed from ownedRelatedElement");
        assertThat(this.documents.serialize(this.current)).isEqualTo(this.serialized(BOB));
    }

    @DisplayName("GIVEN concurrent edits, WHEN merging the non conflicting changes, THEN both sides' changes are in the current model and the conflicts stay pending")
    @Test
    public void mergesNonConflictingChangesAndKeepsConflictsPending() {
        Element bike = SysMLTextualDocuments.find(this.current, "EBike::Bike").orElseThrow();
        String bikeId = bike.getElementId();
        Element basket = SysMLTextualDocuments.find(this.current, BASKET).orElseThrow();
        int basketRelationships = basket.getOwnedRelationship().size();

        SysMLMergeReport report = this.session.mergeNonConflictingChanges();

        assertThat(this.documents.serialize(this.current)).isEqualTo(this.serialized("threeway/expected/nonconflicting.sysml"));
        assertThat(report.merged()).isNotEmpty().allSatisfy(change -> assertThat(change.source()).isEqualTo(ChangeSource.DRAFT));
        assertThat(report.pendingConflicts()).hasSize(2);
        assertThat(report.isComplete()).isFalse();
        // The basket deletion is pending: the deletions of its contents wait for the decision.
        assertThat(report.blocked()).isNotEmpty().allSatisfy(change -> assertThat(change.description()).contains(BASKET));
        assertThat(basket.getOwnedRelationship()).hasSize(basketRelationships);
        assertThat(SysMLTextualDocuments.find(this.current, "EBike::Bike")).containsSame(bike);
        assertThat(bike.getElementId()).isEqualTo(bikeId);
    }

    @DisplayName("GIVEN pending conflicts, WHEN taking the draft for every conflict, THEN the draft changes override the concurrent ones")
    @Test
    public void takesTheDraftForEveryConflict() {
        this.session.mergeNonConflictingChanges();

        SysMLMergeReport report = this.session.resolve(List.of(new SysMLConflictDecision(this.documentationConflict().id(), ConflictResolution.TAKE_DRAFT),
                new SysMLConflictDecision(this.basketConflict().id(), ConflictResolution.TAKE_DRAFT)));

        assertThat(this.documents.serialize(this.current)).isEqualTo(this.serialized("threeway/expected/draft-wins.sysml"));
        assertThat(report.isComplete()).isTrue();
        assertThat(report.discarded()).isEmpty();
        assertThat(SysMLTextualDocuments.find(this.current, BASKET)).isEmpty();
    }

    @DisplayName("GIVEN pending conflicts, WHEN keeping the current model for every conflict, THEN the conflicting draft changes are discarded and the basket is intact")
    @Test
    public void keepsTheCurrentModelForEveryConflict() {
        Element basket = SysMLTextualDocuments.find(this.current, BASKET).orElseThrow();
        int basketRelationships = basket.getOwnedRelationship().size();
        this.session.mergeNonConflictingChanges();

        SysMLMergeReport report = this.session.resolve(List.of(new SysMLConflictDecision(this.documentationConflict().id(), ConflictResolution.KEEP_CURRENT),
                new SysMLConflictDecision(this.basketConflict().id(), ConflictResolution.KEEP_CURRENT)));

        assertThat(this.documents.serialize(this.current)).isEqualTo(this.serialized("threeway/expected/nonconflicting.sysml"));
        assertThat(report.isComplete()).isTrue();
        assertThat(report.merged()).isEmpty();
        assertThat(report.discarded()).isNotEmpty();
        assertThat(SysMLTextualDocuments.find(this.current, BASKET)).containsSame(basket);
        assertThat(basket.getOwnedRelationship()).hasSize(basketRelationships);
    }

    @DisplayName("GIVEN pending conflicts, WHEN deciding conflict by conflict over several calls, THEN each decision only settles its own conflict")
    @Test
    public void settlesConflictsOneByOne() {
        this.session.mergeNonConflictingChanges();
        String basketConflict = this.basketConflict().id();

        SysMLMergeReport first = this.session.resolve(List.of(new SysMLConflictDecision(this.documentationConflict().id(), ConflictResolution.TAKE_DRAFT)));

        assertThat(first.pendingConflicts()).extracting(SysMLConflict::id).containsExactly(basketConflict);
        assertThat(first.isComplete()).isFalse();

        SysMLMergeReport second = this.session.resolve(List.of(new SysMLConflictDecision(basketConflict, ConflictResolution.KEEP_CURRENT)));

        assertThat(second.isComplete()).isTrue();
        assertThat(this.documents.serialize(this.current)).isEqualTo(this.serialized("threeway/expected/mixed.sysml"));
    }

    @DisplayName("GIVEN pending conflicts, WHEN deciding without merging the non conflicting changes first, THEN the decisions also merge them")
    @Test
    public void resolvingAlsoMergesTheNonConflictingChanges() {
        SysMLMergeReport report = this.session.resolve(List.of(new SysMLConflictDecision(this.documentationConflict().id(), ConflictResolution.TAKE_DRAFT),
                new SysMLConflictDecision(this.basketConflict().id(), ConflictResolution.KEEP_CURRENT)));

        assertThat(report.isComplete()).isTrue();
        assertThat(this.documents.serialize(this.current)).isEqualTo(this.serialized("threeway/expected/mixed.sysml"));
    }

    @DisplayName("GIVEN a batch of decisions with an invalid one, WHEN resolving, THEN the batch is rejected and nothing is applied")
    @Test
    public void rejectsInvalidDecisionsWithoutApplyingAny() {
        String documentation = this.documentationConflict().id();
        var valid = new SysMLConflictDecision(documentation, ConflictResolution.TAKE_DRAFT);

        SysMLMergeReport unknown = this.session.resolve(List.of(valid, new SysMLConflictDecision("conflict-unknown", ConflictResolution.TAKE_DRAFT)));
        SysMLMergeReport twice = this.session.resolve(List.of(valid, new SysMLConflictDecision(documentation, ConflictResolution.KEEP_CURRENT)));

        assertThat(unknown.rejectedDecisions()).containsExactly("Unknown conflict: conflict-unknown");
        assertThat(twice.rejectedDecisions()).containsExactly("Several decisions for conflict: " + documentation);
        assertThat(List.of(unknown, twice)).allSatisfy(report -> {
            assertThat(report.merged()).isEmpty();
            assertThat(report.pendingConflicts()).hasSize(2);
        });
        assertThat(this.documents.serialize(this.current)).isEqualTo(this.serialized(BOB));
        assertThat(this.session.pendingConflicts()).hasSize(2);

        assertThat(this.session.resolve(List.of(valid)).rejectedDecisions()).isEmpty();

        assertThat(this.session.resolve(List.of(valid)).rejectedDecisions()).containsExactly("Conflict already settled: " + documentation);
    }

    @DisplayName("GIVEN the same edits on both sides, WHEN merging, THEN there is no conflict and the current model is unchanged")
    @Test
    public void identicalEditsAreNotConflicts() {
        Resource alreadyEdited = this.documents.loadResource(ALICE);
        SysMLMergeSession identical = new SysMLThreeWayMerger().prepare(List.of(this.documents.loadResource(ORIGIN)), List.of(alreadyEdited),
                List.of(this.documents.loadResource(ALICE))).session().orElseThrow();

        assertThat(identical.pendingConflicts()).isEmpty();

        SysMLMergeReport report = identical.mergeNonConflictingChanges();

        assertThat(report.isComplete()).isTrue();
        assertThat(this.documents.serialize(alreadyEdited)).isEqualTo(this.serialized(ALICE));
    }

    @DisplayName("GIVEN concurrent changes of several multiplicities, WHEN preparing the merge again and again, THEN the conflicts are numbered in the order of the document")
    @Test
    public void numbersConflictsInTheOrderOfTheDocument() {
        String origin = """
                package Shop {
                    part def Bike {
                        part front [2];
                        part middle [2];
                        part rear [2];
                    }
                }
                """;
        for (int preparation = 0; preparation < 5; preparation++) {
            SysMLMergeSession concurrent = new SysMLThreeWayMerger().prepare(List.of(this.documents.load("Shop.sysml", origin)),
                    List.of(this.documents.load("Shop.sysml", origin.replace("[2]", "[1..2]"))), List.of(this.documents.load("Shop.sysml", origin.replace("[2]", "[3]"))))
                    .session().orElseThrow();

            assertThat(concurrent.pendingConflicts()).extracting(SysMLConflict::description).satisfiesExactly(
                    description -> assertThat(description).contains("Shop::Bike::front"),
                    description -> assertThat(description).contains("Shop::Bike::middle"),
                    description -> assertThat(description).contains("Shop::Bike::rear"));
        }
    }

    @DisplayName("GIVEN a draft retyping a part to a definition added in a package deleted meanwhile, WHEN taking the draft of the retyping alone, THEN the decision is rejected until the package conflict takes the draft too")
    @Test
    public void takesTheDraftOfAConflictOnlyWithTheConflictsItRequires() {
        String origin = """
                package EBike {
                    part def Battery;
                    part def Cell;
                    package Accessories {
                        part def Bell;
                    }
                    part def Bike {
                        part battery : Battery;
                    }
                }
                """;
        String draft = origin.replace("part def Bell;", "part def Bell;\n        part def Charger;").replace("battery : Battery", "battery : Accessories::Charger");
        Resource concurrent = this.documents.load("EBike.sysml", origin.replaceAll("(?s)package Accessories \\{.*?\\}", "").replace("battery : Battery", "battery : Cell"));
        String concurrentText = this.documents.serialize(concurrent);
        SysMLMergeSession dependent = new SysMLThreeWayMerger().prepare(List.of(this.documents.load("EBike.sysml", origin)), List.of(concurrent),
                List.of(this.documents.load("EBike.sysml", draft))).session().orElseThrow();
        List<SysMLConflict> conflicts = dependent.mergeNonConflictingChanges().pendingConflicts();
        SysMLConflict retyping = conflicts.stream().filter(conflict -> conflict.description().contains("battery")).findFirst().orElseThrow();
        SysMLConflict accessories = conflicts.stream().filter(conflict -> conflict.description().contains("Accessories")).findFirst().orElseThrow();

        SysMLMergeReport alone = dependent.resolve(List.of(new SysMLConflictDecision(retyping.id(), ConflictResolution.TAKE_DRAFT)));
        SysMLMergeReport keepingThePackageDeleted = dependent.resolve(List.of(new SysMLConflictDecision(retyping.id(), ConflictResolution.TAKE_DRAFT),
                new SysMLConflictDecision(accessories.id(), ConflictResolution.KEEP_CURRENT)));

        assertThat(alone.rejectedDecisions()).singleElement().asString().contains(retyping.id()).contains("depends on another pending conflict");
        assertThat(keepingThePackageDeleted.rejectedDecisions()).singleElement().asString().contains(retyping.id());
        assertThat(dependent.pendingConflicts()).hasSize(2);
        assertThat(this.documents.serialize(concurrent)).isEqualTo(concurrentText);

        SysMLMergeReport both = dependent.resolve(List.of(new SysMLConflictDecision(retyping.id(), ConflictResolution.TAKE_DRAFT),
                new SysMLConflictDecision(accessories.id(), ConflictResolution.TAKE_DRAFT)));

        assertThat(both.isComplete()).isTrue();
        assertThat(this.documents.serialize(concurrent)).contains("part def Charger;").contains("battery : Accessories::Charger");
    }

    private SysMLConflict documentationConflict() {
        return this.conflictOn("Documentation in Package EBike");
    }

    private SysMLConflict basketConflict() {
        return this.conflictOn("PartUsage " + BASKET);
    }

    private SysMLConflict conflictOn(String element) {
        return this.session.pendingConflicts().stream().filter(conflict -> conflict.description().contains(element)).findFirst().orElseThrow();
    }

    /**
     * Serializes a fixture through an import, so that expected texts do not depend on the serializer's layout.
     */
    private String serialized(String path) {
        return this.documents.serialize(this.documents.loadResource(path));
    }
}
