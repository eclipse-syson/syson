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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.compare.CompareFactory;
import org.eclipse.emf.compare.Comparison;
import org.eclipse.emf.compare.Match;
import org.eclipse.emf.compare.match.DefaultComparisonFactory;
import org.eclipse.emf.compare.match.DefaultEqualityHelperFactory;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;
import org.eclipse.syson.sysml.Comment;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Namespace;
import org.eclipse.syson.sysml.OwningMembership;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.SysmlPackage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Checks the SysML-specific matching rules on small hand-built models, without the cost of the textual import.
 *
 * @author cbrun
 */
public class SysMLContentMatchingTest {

    private static final String SAME = "same";

    private final SysMLModelComparator comparator = new SysMLModelComparator();

    @DisplayName("GIVEN two elements differing only by elementId, WHEN fingerprinting them, THEN they have the same content until a stored flag changes")
    @Test
    public void fingerprintsIgnoreIdentifiersButNotStoredFlags() {
        PartUsage left = SysmlFactory.eINSTANCE.createPartUsage();
        PartUsage right = SysmlFactory.eINSTANCE.createPartUsage();
        left.setDeclaredName(SAME);
        right.setDeclaredName(SAME);
        left.setElementId(UUID.randomUUID().toString());
        right.setElementId(UUID.randomUUID().toString());
        var hasher = new SysMLContentHasher(new SysMLWeightProvider().registry());
        hasher.initialize(this.emptyComparison());
        assertThat(hasher.fingerprint(left).content()).isEqualTo(hasher.fingerprint(right).content());

        right.setIsIndividual(true);
        hasher.initialize(this.emptyComparison());
        assertThat(hasher.fingerprint(left).content()).isNotEqualTo(hasher.fingerprint(right).content());
    }

    @DisplayName("GIVEN reordered anonymous comments, WHEN comparing, THEN each comment is matched with the one having the same body")
    @Test
    public void matchesReorderedAnonymousComments() {
        Namespace left = this.namespace("Mission");
        Comment leftA = this.own(left, this.comment("Launch window"));
        Comment leftB = this.own(left, this.comment("Recovery plan"));
        Namespace right = this.namespace("Mission");
        this.own(right, this.comment("Brand new note"));
        Comment rightB = this.own(right, this.comment("Recovery plan"));
        Comment rightA = this.own(right, this.comment("Launch window"));

        Comparison comparison = this.comparator.compare(List.of(this.document(left)), List.of(this.document(right)));

        assertThat(comparison.getMatch(leftA).getRight()).isSameAs(rightA);
        assertThat(comparison.getMatch(leftB).getRight()).isSameAs(rightB);
    }

    @DisplayName("GIVEN identical members in two reordered owners, WHEN comparing, THEN each member stays matched within its own owner")
    @Test
    public void keepsIdenticalMembersWithinTheirMatchedOwners() {
        Namespace left = this.namespace("Mission");
        Namespace leftA = this.own(left, this.namespace("A"));
        Namespace leftB = this.own(left, this.namespace("B"));
        Comment leftCommentA = this.own(leftA, this.comment(SAME));
        Comment leftCommentB = this.own(leftB, this.comment(SAME));
        Namespace right = this.namespace("Mission");
        Namespace rightB = this.own(right, this.namespace("B"));
        Namespace rightA = this.own(right, this.namespace("A"));
        Comment rightCommentB = this.own(rightB, this.comment(SAME));
        Comment rightCommentA = this.own(rightA, this.comment(SAME));

        Comparison comparison = this.comparator.compare(List.of(this.document(left)), List.of(this.document(right)));

        assertThat(comparison.getMatch(leftCommentA).getRight()).isSameAs(rightCommentA);
        assertThat(comparison.getMatch(leftCommentB).getRight()).isSameAs(rightCommentB);
    }

    @DisplayName("GIVEN a feature computed by a derived redefinition, WHEN listing the attributes to compare, THEN it is left out while stored names and flags are kept")
    @Test
    public void ignoresFeaturesComputedByDerivedRedefinitions() {
        var filter = new SysMLFeatureFilter();
        var metamodel = SysmlPackage.eINSTANCE;

        assertThat(this.attributesToCheck(filter, SysmlFactory.eINSTANCE.createMembership())).contains(metamodel.getMembership_MemberName());
        assertThat(this.attributesToCheck(filter, SysmlFactory.eINSTANCE.createOwningMembership()))
                .doesNotContain(metamodel.getMembership_MemberName(), metamodel.getElement_ElementId());
        assertThat(this.attributesToCheck(filter, SysmlFactory.eINSTANCE.createPartUsage()))
                .contains(metamodel.getElement_DeclaredName(), metamodel.getFeature_IsComposite(), metamodel.getOccurrenceUsage_IsIndividual());
    }

    private List<EStructuralFeature> attributesToCheck(SysMLFeatureFilter filter, Element element) {
        Match match = CompareFactory.eINSTANCE.createMatch();
        match.setLeft(element);
        List<EStructuralFeature> attributes = new ArrayList<>();
        filter.getAttributesToCheck(match).forEachRemaining(attributes::add);
        return attributes;
    }

    private Comparison emptyComparison() {
        return new DefaultComparisonFactory(new DefaultEqualityHelperFactory()).createComparison();
    }

    private Resource document(Element root) {
        Resource resource = new XMIResourceImpl(URI.createURI("memory:/Mission.sysml"));
        resource.getContents().add(root);
        new ResourceSetImpl().getResources().add(resource);
        return resource;
    }

    private Comment comment(String body) {
        Comment comment = SysmlFactory.eINSTANCE.createComment();
        comment.setBody(body);
        comment.setElementId(UUID.randomUUID().toString());
        return comment;
    }

    private Namespace namespace(String name) {
        Namespace namespace = SysmlFactory.eINSTANCE.createPackage();
        namespace.setDeclaredName(name);
        namespace.setElementId(UUID.randomUUID().toString());
        return namespace;
    }

    private <T extends Element> T own(Namespace namespace, T element) {
        OwningMembership membership = SysmlFactory.eINSTANCE.createOwningMembership();
        membership.setElementId(UUID.randomUUID().toString());
        namespace.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(element);
        return element;
    }
}
