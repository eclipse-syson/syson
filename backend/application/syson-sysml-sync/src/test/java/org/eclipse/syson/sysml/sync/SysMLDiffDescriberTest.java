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

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.compare.Comparison;
import org.eclipse.emf.compare.ResourceAttachmentChange;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;
import org.eclipse.syson.sysml.Comment;
import org.eclipse.syson.sysml.Namespace;
import org.eclipse.syson.sysml.OwningMembership;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.sync.compare.SysMLModelComparator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Checks how changes and elements are presented to the user, on small hand-built models.
 *
 * @author cbrun
 */
public class SysMLDiffDescriberTest {

    private final SysMLDiffDescriber describer = new SysMLDiffDescriber();

    private final SysMLModelComparator comparator = new SysMLModelComparator();

    @DisplayName("GIVEN elements of every kind, WHEN labelling them, THEN they are named as a reader of the text locates them")
    @Test
    public void labelsElementsAsTheTextShowsThem() {
        Namespace root = SysmlFactory.eINSTANCE.createNamespace();
        Namespace shop = this.own(root, this.namedPackage("Shop"));
        PartDefinition bike = this.own(shop, SysmlFactory.eINSTANCE.createPartDefinition());
        bike.setDeclaredName("Bike");
        Comment note = this.own(bike, SysmlFactory.eINSTANCE.createComment());

        assertThat(this.describer.label(bike)).isEqualTo("PartDefinition Shop::Bike");
        assertThat(this.describer.label(bike.getOwningRelationship())).isEqualTo("OwningMembership of PartDefinition Shop::Bike");
        assertThat(this.describer.label(note)).isEqualTo("Comment in PartDefinition Shop::Bike");
        assertThat(this.describer.label(root)).isEqualTo("Namespace");
        assertThat(this.describer.label(EcoreFactory.eINSTANCE.createEClass())).isEqualTo("EClass");
        assertThat(this.describer.label((org.eclipse.emf.ecore.EObject) null)).isEqualTo("nothing");
    }

    @DisplayName("GIVEN changes of attributes and references, WHEN describing them, THEN each tells the element and what changed")
    @Test
    public void describesAttributeAndReferenceChanges() {
        Namespace left = this.document(this.namedPackage("Shop"));
        Namespace right = this.document(this.namedPackage("Shop"));
        this.own(this.child(right), this.namedPart("Bike"));
        Comment note = this.own(this.child(right), SysmlFactory.eINSTANCE.createComment());
        note.setBody("Seasonal offer");
        Comment leftNote = this.own(this.child(left), SysmlFactory.eINSTANCE.createComment());
        leftNote.setBody("Old offer");

        // Two-way differences are seen from the left version: what it has more is added.
        List<String> descriptions = this.describe(this.comparator.compare(List.of(right.eResource()), List.of(left.eResource())));

        assertThat(descriptions).contains("Package Shop: OwningMembership of PartDefinition Shop::Bike added to ownedRelationship")
                .contains("Comment in Package Shop: body set to 'Seasonal offer'");
    }

    @DisplayName("GIVEN a document gaining a root element, WHEN describing the change, THEN its kind is given")
    @Test
    public void describesTheAdditionOfARootElement() {
        Namespace shop = this.document(this.namedPackage("Shop"));
        Namespace right = this.document(this.namedPackage("Shop"));
        right.eResource().getContents().add(this.namedPackage("Warehouse"));

        Comparison comparison = this.comparator.compare(List.of(right.eResource()), List.of(shop.eResource()));

        assertThat(comparison.getDifferences()).filteredOn(ResourceAttachmentChange.class::isInstance).singleElement()
                .satisfies(diff -> assertThat(this.describer.describe(diff)).isEqualTo("Package Warehouse: add"));
    }

    private List<String> describe(Comparison comparison) {
        return comparison.getDifferences().stream().map(this.describer::describe).toList();
    }

    /**
     * Puts a root namespace holding the given package in its own document.
     */
    private Namespace document(Namespace content) {
        Namespace root = SysmlFactory.eINSTANCE.createNamespace();
        this.own(root, content);
        Resource resource = new XMIResourceImpl(URI.createURI("memory:/Shop.sysml"));
        resource.getContents().add(root);
        new ResourceSetImpl().getResources().add(resource);
        return root;
    }

    private Namespace child(Namespace root) {
        return (Namespace) root.getOwnedRelationship().get(0).getOwnedRelatedElement().get(0);
    }

    private Namespace namedPackage(String name) {
        Namespace namespace = SysmlFactory.eINSTANCE.createPackage();
        namespace.setDeclaredName(name);
        return namespace;
    }

    private PartDefinition namedPart(String name) {
        PartDefinition definition = SysmlFactory.eINSTANCE.createPartDefinition();
        definition.setDeclaredName(name);
        return definition;
    }

    private <T extends org.eclipse.syson.sysml.Element> T own(Namespace namespace, T element) {
        OwningMembership membership = SysmlFactory.eINSTANCE.createOwningMembership();
        namespace.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(element);
        return element;
    }
}
