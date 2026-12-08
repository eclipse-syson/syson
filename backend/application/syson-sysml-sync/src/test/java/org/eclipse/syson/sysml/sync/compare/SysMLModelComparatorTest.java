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
package org.eclipse.syson.sysml.sync.compare;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import org.eclipse.emf.common.util.BasicMonitor;
import org.eclipse.emf.compare.AttributeChange;
import org.eclipse.emf.compare.Comparison;
import org.eclipse.emf.compare.DifferenceKind;
import org.eclipse.emf.compare.ReferenceChange;
import org.eclipse.emf.compare.merge.BatchMerger;
import org.eclipse.emf.compare.merge.IMerger;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Relationship;
import org.eclipse.syson.sysml.sync.SysMLTextualDocuments;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Checks that two versions of a textual SysML file, imported into the SysON runtime metamodel, can be compared and
 * synchronized although every import creates elements with new identifiers.
 *
 * @author cbrun
 */
public class SysMLModelComparatorTest {

    private static final String V1 = "twoway/v1/EBike.sysml";

    private static final String V2 = "twoway/v2/EBike.sysml";

    private final SysMLTextualDocuments documents = new SysMLTextualDocuments();

    private final SysMLModelComparator comparator = new SysMLModelComparator();

    @DisplayName("GIVEN two imports of the same text, WHEN comparing them, THEN every element is matched and there is no difference")
    @Test
    public void sameTextHasNoDifference() {
        Resource left = this.documents.loadResource(V1);
        Resource right = this.documents.loadResource(V1);
        Element leftBike = SysMLTextualDocuments.find(left, "EBike::Bike").orElseThrow();
        Element rightBike = SysMLTextualDocuments.find(right, "EBike::Bike").orElseThrow();
        assertThat(leftBike.getElementId()).isNotEqualTo(rightBike.getElementId());

        Comparison comparison = this.comparator.compare(List.of(left), List.of(right));

        assertThat(comparison.getDifferences()).isEmpty();
        assertThat(comparison.getMatch(leftBike).getRight()).isSameAs(rightBike);
    }

    @DisplayName("GIVEN two versions of a text, WHEN comparing them, THEN additions, deletions and edits are reported, a renamed member being a deletion and an addition")
    @Test
    public void detectsTheChangesBetweenTwoTexts() {
        // A two-way comparison speaks from the left side: ADD means "only on the left", hence the newer version on the left.
        Resource left = this.documents.loadResource(V2);
        Resource right = this.documents.loadResource(V1);

        Comparison comparison = this.comparator.compare(List.of(left), List.of(right));

        assertThat(this.declaredNames(comparison, DifferenceKind.ADD)).containsExactlyInAnyOrder("storedEnergy", "weight", "Motor", "battery", "motor");
        assertThat(this.declaredNames(comparison, DifferenceKind.DELETE)).containsExactlyInAnyOrder("capacity", "basket");
        assertThat(comparison.getDifferences()).filteredOn(AttributeChange.class::isInstance).map(AttributeChange.class::cast)
                .extracting(change -> change.getAttribute().getName(), AttributeChange::getValue)
                .containsExactly(tuple("body", "Electric bike product line, 2027 edition."));
        Element leftWeight = SysMLTextualDocuments.find(left, "EBike::Bike::weight").orElseThrow();
        Element rightWeight = SysMLTextualDocuments.find(right, "EBike::Bike::weight").orElseThrow();
        assertThat(comparison.getMatch(leftWeight).getRight()).isSameAs(rightWeight);
    }

    @DisplayName("GIVEN two versions of a text, WHEN merging all differences from right to left, THEN the left document serializes as the right text and keeps its unchanged elements")
    @Test
    public void synchronizesTwoTextualFiles() {
        Resource left = this.documents.loadResource(V1);
        Resource right = this.documents.loadResource(V2);
        Element bike = SysMLTextualDocuments.find(left, "EBike::Bike").orElseThrow();
        String bikeId = bike.getElementId();
        Element frontWheel = SysMLTextualDocuments.find(left, "EBike::Bike::frontWheel").orElseThrow();

        Comparison comparison = this.comparator.compare(List.of(left), List.of(right));
        new BatchMerger(IMerger.RegistryImpl.createStandaloneInstance()).copyAllRightToLeft(comparison.getDifferences(), new BasicMonitor());

        assertThat(this.documents.serialize(left)).isEqualTo(this.documents.serialize(right));
        assertThat(SysMLTextualDocuments.find(left, "EBike::Bike")).containsSame(bike);
        assertThat(bike.getElementId()).isEqualTo(bikeId);
        assertThat(SysMLTextualDocuments.find(left, "EBike::Bike::frontWheel")).containsSame(frontWheel);
        assertThat(this.comparator.compare(List.of(left), List.of(right)).getDifferences()).isEmpty();
    }

    /**
     * Collects the declared names of the members added or deleted, either with their owning membership or alone in a
     * membership that was matched. A member added with its membership is reported by both differences.
     */
    private List<String> declaredNames(Comparison comparison, DifferenceKind kind) {
        return comparison.getDifferences().stream()
                .filter(ReferenceChange.class::isInstance)
                .map(ReferenceChange.class::cast)
                .filter(change -> change.getKind() == kind && change.getReference().isContainment())
                .map(ReferenceChange::getValue)
                .flatMap(value -> {
                    Stream<Element> members = Stream.of((Element) value);
                    if (value instanceof Relationship membership) {
                        members = membership.getOwnedRelatedElement().stream();
                    }
                    return members;
                })
                .map(Element::getDeclaredName)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
    }
}
