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

import org.eclipse.syson.sysml.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Follows a document through several saves: Alice edits it as text and saves again and again while Bob keeps changing
 * the model in SysON.
 * <p>
 * Each story of {@code threeway/stories} holds the initial document, the text Alice saves at each step and the model
 * expected after it. Bob's changes are made through the model API, without recorded wording, as SysON makes them.
 * Elements must keep their identity across all the saves, through renames and moves on either side.
 * </p>
 *
 * @author cbrun
 */
public class SysMLSuccessiveSessionsTest {

    private static final String STORIES = "threeway/stories/";

    private final SysMLTextualDocuments documents = SysMLTextualDocuments.withStandardLibraries();

    @DisplayName("GIVEN an editor refreshed after each save, WHEN Alice saves four times while Bob edits, THEN every save merges both sides and the elements keep their identity")
    @Test
    public void refreshedEditorOverFourSaves() {
        String story = STORIES + "city-bike/";
        TextualEditingStory session = new TextualEditingStory(this.documents, story + "initial.sysml");
        Element frame = session.bob().element("Bike::Frame");
        Element bike = session.bob().element("Bike::Bike");
        Element frontWheel = session.bob().element("Bike::Bike::frontWheel");

        session.bob().rename("Bike::Frame", "Chassis").addPartDefinition("Bike", "Light");
        Element light = session.bob().element("Bike::Light");
        session.aliceSavesWithoutConflict(story + "alice-1.sysml");
        session.assertModel(story + "expected-1.sysml");
        session.aliceRefreshes();

        session.bob().delete("Bike::Bike::rearWheel").document("Bike::Wheel", "Spoked wheel.");
        Element saddle = session.bob().element("Bike::Saddle");
        session.aliceSavesWithoutConflict(story + "alice-2.sysml");
        session.assertModel(story + "expected-2.sysml");
        assertThat(session.bob().element("Bike::Seat")).as("renamed by Alice next to an addition").isSameAs(saddle);
        session.aliceRefreshes();

        session.bob().rename("Bike::Bike::frontWheel", "wheel").document("Bike::Bike", "A city bike with a basket.");
        SysMLMergeSession third = session.aliceSaves(story + "alice-3.sysml");
        assertThat(third.pendingConflicts()).singleElement().satisfies(conflict -> assertThat(conflict.description()).contains("Documentation"));
        third.resolve(List.of(new SysMLConflictDecision(third.pendingConflicts().get(0).id(), ConflictResolution.TAKE_DRAFT)));
        session.assertModel(story + "expected-3.sysml");
        session.aliceRefreshes();

        String exported = this.documents.serialize(session.model());
        SysMLMergeSession reformatted = session.aliceSaves(story + "alice-4.sysml");
        assertThat(reformatted.changes()).as("a reformatted text with CRLF line endings changes nothing").isEmpty();
        assertThat(reformatted.mergeNonConflictingChanges().isComplete()).isTrue();
        assertThat(this.documents.serialize(session.model())).isEqualTo(exported);

        assertThat(session.bob().element("Bike::Chassis")).isSameAs(frame);
        assertThat(session.bob().element("Bike::Bike")).isSameAs(bike);
        assertThat(session.bob().element("Bike::Bike::wheel")).isSameAs(frontWheel);
        assertThat(session.bob().element("Bike::Accessories::Light")).as("created by Bob, moved by Alice").isSameAs(light);
    }

    @DisplayName("GIVEN an editor keeping Alice's text, WHEN she saves several times without seeing Bob's changes, THEN her next drafts still merge with them")
    @Test
    public void staleEditorOverThreeSaves() {
        String story = STORIES + "stale-editor/";
        TextualEditingStory session = new TextualEditingStory(this.documents, story + "initial.sysml");
        Element frame = session.bob().element("Bike::Frame");

        session.bob().rename("Bike::Frame", "Chassis");
        session.aliceSavesWithoutConflict(story + "alice-1.sysml");
        session.aliceKeepsHerText();

        session.bob().delete("Bike::Bike::rearWheel");
        session.aliceSavesWithoutConflict(story + "alice-2.sysml");
        session.assertModel(story + "expected-2.sysml");
        session.aliceKeepsHerText();

        session.bob().addPartDefinition("Bike", "Light");
        session.aliceSavesWithoutConflict(story + "alice-3.sysml");
        session.assertModel(story + "expected-3.sysml");
        assertThat(session.bob().element("Bike::Chassis")).as("still named Frame in Alice's text").isSameAs(frame);
    }

    @DisplayName("GIVEN a conflict settled by keeping the current model, WHEN Alice makes her change again after refreshing, THEN it merges without conflict")
    @Test
    public void changeMadeAgainAfterKeepingTheCurrentModel() {
        String story = STORIES + "insist/";
        TextualEditingStory session = new TextualEditingStory(this.documents, story + "initial.sysml");

        session.bob().retype("Bike::Bike::frontWheel", "Bike::CityWheel");
        SysMLMergeSession first = session.aliceSaves(story + "alice-1.sysml");
        first.resolve(List.of(new SysMLConflictDecision(first.pendingConflicts().get(0).id(), ConflictResolution.KEEP_CURRENT)));
        session.assertModel(story + "expected-1.sysml");
        session.aliceRefreshes();

        session.aliceSavesWithoutConflict(story + "alice-2.sysml");
        session.assertModel(story + "expected-2.sysml");
    }

    @DisplayName("GIVEN an addition saved by Alice, WHEN she removes it again while Bob edits it, THEN only the edited part stays, until Alice removes it once more")
    @Test
    public void additionUndoneWhileBobEditsIt() {
        String story = STORIES + "undo/";
        TextualEditingStory session = new TextualEditingStory(this.documents, story + "initial.sysml");

        session.aliceSavesWithoutConflict(story + "alice-1.sysml");
        session.assertModel(story + "expected-1.sysml");
        session.aliceRefreshes();

        session.bob().addPart("Bike::Bell", "clapper", null);
        SysMLMergeSession undo = session.aliceSaves(story + "alice-2.sysml");
        assertThat(undo.pendingConflicts()).singleElement().satisfies(conflict -> assertThat(conflict.description()).contains("Bike::Bell"));
        SysMLMergeReport kept = undo.resolve(List.of(new SysMLConflictDecision(undo.pendingConflicts().get(0).id(), ConflictResolution.KEEP_CURRENT)));
        assertThat(kept.isComplete()).isTrue();
        session.assertModel(story + "expected-2.sysml");
        session.aliceRefreshes();

        session.aliceSavesWithoutConflict(story + "alice-3.sysml");
        session.assertModel(story + "expected-3.sysml");
    }

    @DisplayName("GIVEN renames of the same element on alternate sides, WHEN Alice saves after each, THEN the element and its references follow every name")
    @Test
    public void renamesOnAlternateSides() {
        String story = STORIES + "ping-pong/";
        TextualEditingStory session = new TextualEditingStory(this.documents, story + "initial.sysml");
        Element wheel = session.bob().element("Bike::Wheel");
        Element frontWheel = session.bob().element("Bike::Bike::frontWheel");

        session.aliceSavesWithoutConflict(story + "alice-1.sysml");
        session.assertModel(story + "expected-1.sysml");
        session.aliceRefreshes();

        session.bob().rename("Bike::Rim", "Hoop");
        session.aliceSavesWithoutConflict(story + "alice-2.sysml");
        session.assertModel(story + "expected-2.sysml");
        session.aliceRefreshes();

        session.bob().rename("Bike::Bike::frontWheel", "front");
        session.aliceSavesWithoutConflict(story + "alice-3.sysml");
        session.assertModel(story + "expected-3.sysml");

        assertThat(session.bob().element("Bike::Wheel")).isSameAs(wheel);
        assertThat(session.bob().element("Bike::Bike::front")).isSameAs(frontWheel);
    }
}
