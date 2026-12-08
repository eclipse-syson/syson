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
import java.util.function.Consumer;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.compare.Comparison;
import org.eclipse.emf.compare.ConflictKind;
import org.eclipse.emf.compare.Match;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.FeatureTyping;
import org.eclipse.syson.sysml.Namespace;
import org.eclipse.syson.sysml.OwningMembership;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.SysmlFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Checks the three-way structural matching on small hand-built documents, for situations a textual import does not
 * produce or that are easier to state on the model.
 *
 * @author cbrun
 */
public class SysMLStructuralMatchingTest {

    private static final String SHOP = "Shop";

    private final SysMLModelComparator comparator = new SysMLModelComparator();

    @DisplayName("GIVEN documents with several root packages, WHEN comparing identical versions, THEN every element is matched")
    @Test
    public void matchesDocumentsWithSeveralRoots() {
        Comparison comparison = this.compare(this.severalRoots(), this.severalRoots(), this.severalRoots());

        assertThat(comparison.getDifferences()).isEmpty();
    }

    @DisplayName("GIVEN identical siblings with the same name, WHEN comparing identical versions, THEN they are matched in order")
    @Test
    public void matchesSiblingsWithTheSameNameInOrder() {
        Consumer<Namespace> duplicates = shop -> {
            this.own(shop, this.definition("Bike"));
            this.own(shop, this.definition("Bike"));
        };

        Comparison comparison = this.compare(this.shop(duplicates), this.shop(duplicates), this.shop(duplicates));

        assertThat(comparison.getDifferences()).isEmpty();
    }

    @DisplayName("GIVEN a definition renamed next to a look-alike addition, WHEN comparing, THEN the renamed one is recognized by the references to it")
    @Test
    public void recognizesARenameByTheReferencesToIt() {
        Namespace origin = this.shop(shop -> this.typedPart(shop, this.own(shop, this.definition("Camera")), "camera"));
        Namespace current = this.shop(shop -> {
            this.typedPart(shop, this.own(shop, this.definition("Gimbal")), "camera");
            this.own(shop, this.definition("Propeller"));
        });
        Namespace draft = this.shop(shop -> this.typedPart(shop, this.own(shop, this.definition("Camera")), "camera"));

        Comparison comparison = this.compare(current, draft, origin);

        Match camera = comparison.getMatch(this.find(origin, "Camera"));
        assertThat(camera.getLeft()).isSameAs(this.find(current, "Gimbal"));
        assertThat(camera.getRight()).isSameAs(this.find(draft, "Camera"));
        assertThat(comparison.getMatch(this.find(current, "Propeller")).getOrigin()).isNull();
    }

    @DisplayName("GIVEN two look-alike definitions renamed on both sides, WHEN comparing, THEN no rename is guessed")
    @Test
    public void doesNotGuessBetweenLookAlikeRenames() {
        Namespace origin = this.shop(shop -> {
            this.own(shop, this.definition("Helmet"));
            this.own(shop, this.definition("Lock"));
        });
        Namespace current = this.shop(shop -> {
            this.own(shop, this.definition("Cap"));
            this.own(shop, this.definition("Chain"));
        });
        Namespace draft = this.shop(shop -> {
            this.own(shop, this.definition("Hat"));
            this.own(shop, this.definition("Padlock"));
        });

        Comparison comparison = this.compare(current, draft, origin);

        assertThat(comparison.getMatch(this.find(origin, "Helmet"))).satisfies(match -> {
            assertThat(match.getLeft()).isNull();
            assertThat(match.getRight()).isNull();
        });
        assertThat(comparison.getConflicts()).noneMatch(conflict -> conflict.getKind() == ConflictKind.REAL);
    }

    @ParameterizedTest
    @ValueSource(ints = { 250, 500 })
    public void reportsAmbiguityInWidePackages(int siblingCount) {
        Namespace origin = this.widePackage("Original", siblingCount);
        Namespace current = this.widePackage("Original", siblingCount);
        Namespace draft = this.widePackage("Renamed", siblingCount);
        List<String> diagnostics = new ArrayList<>();

        var comparison = this.comparator.compareTextualDraft(List.of(current.eResource()), List.of(draft.eResource()),
                List.of(origin.eResource()), diagnostics::add);

        assertThat(diagnostics).hasSize(siblingCount);
        assertThat(comparison.getMatch(this.find(origin, "Original0")).getRight()).isNull();
    }

    private Namespace widePackage(String prefix, int count) {
        return this.shop(shop -> {
            for (int index = 0; index < count; index++) {
                this.own(shop, this.definition(prefix + index));
            }
        });
    }

    private Comparison compare(Namespace current, Namespace draft, Namespace origin) {
        return this.comparator.compare(List.of(current.eResource()), List.of(draft.eResource()), List.of(origin.eResource()));
    }

    /**
     * Builds a document whose root namespace holds the package {@code Shop}, filled by the given content.
     */
    private Namespace shop(Consumer<Namespace> content) {
        Namespace root = SysmlFactory.eINSTANCE.createNamespace();
        Namespace shop = this.own(root, this.namedPackage(SHOP));
        content.accept(shop);
        this.document(root);
        return root;
    }

    /**
     * Builds a document holding two packages as roots, without a root namespace.
     */
    private Namespace severalRoots() {
        Namespace shop = this.namedPackage(SHOP);
        this.own(shop, this.definition("Bike"));
        Namespace warehouse = this.namedPackage("Warehouse");
        this.own(warehouse, this.definition("Shelf"));
        Resource resource = this.document(shop);
        resource.getContents().add(warehouse);
        return shop;
    }

    private Resource document(Element root) {
        Resource resource = new XMIResourceImpl(URI.createURI("memory:/Shop.sysml"));
        resource.getContents().add(root);
        new ResourceSetImpl().getResources().add(resource);
        return resource;
    }

    private Element find(Namespace root, String name) {
        List<Element> found = new java.util.ArrayList<>();
        root.eAllContents().forEachRemaining(object -> {
            if (object instanceof Element element && name.equals(element.getDeclaredName())) {
                found.add(element);
            }
        });
        return found.get(0);
    }

    private void typedPart(Namespace owner, PartDefinition type, String name) {
        PartUsage part = this.own(owner, SysmlFactory.eINSTANCE.createPartUsage());
        part.setDeclaredName(name);
        FeatureTyping typing = SysmlFactory.eINSTANCE.createFeatureTyping();
        typing.setTypedFeature(part);
        typing.setType(type);
        part.getOwnedRelationship().add(typing);
    }

    private Namespace namedPackage(String name) {
        Namespace namespace = SysmlFactory.eINSTANCE.createPackage();
        namespace.setDeclaredName(name);
        return namespace;
    }

    private PartDefinition definition(String name) {
        PartDefinition definition = SysmlFactory.eINSTANCE.createPartDefinition();
        definition.setDeclaredName(name);
        return definition;
    }

    private <T extends Element> T own(Namespace namespace, T element) {
        OwningMembership membership = SysmlFactory.eINSTANCE.createOwningMembership();
        namespace.getOwnedRelationship().add(membership);
        membership.getOwnedRelatedElement().add(element);
        return element;
    }
}
