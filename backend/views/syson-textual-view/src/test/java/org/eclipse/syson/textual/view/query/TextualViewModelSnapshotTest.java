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
package org.eclipse.syson.textual.view.query;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.InternalEList;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;
import org.eclipse.sirius.components.core.api.IIdentityService;
import org.eclipse.syson.sysml.Dependency;
import org.eclipse.syson.sysml.FeatureTyping;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.SysmlFactory;
import org.junit.jupiter.api.Test;

/**
 * Verifies that concurrent edits cannot affect a pending textual editor render.
 *
 * @author cbrun
 */
public class TextualViewModelSnapshotTest {

    @Test
    public void preservesTheOriginalCrossDocumentReferenceAndElementId() {
        var resources = new ResourceSetImpl();
        var document = new XMIResourceImpl(URI.createURI("memory:/model"));
        var library = new XMIResourceImpl(URI.createURI("memory:/library"));
        resources.getResources().add(document);
        resources.getResources().add(library);
        var unrelated = new XMIResourceImpl(URI.createURI("memory:/unrelated"));
        unrelated.getContents().add(SysmlFactory.eINSTANCE.createPackage());
        resources.getResources().add(unrelated);

        var usage = SysmlFactory.eINSTANCE.createPartUsage();
        var definition = SysmlFactory.eINSTANCE.createPartDefinition();
        definition.setDeclaredName("Original");
        var typing = SysmlFactory.eINSTANCE.createFeatureTyping();
        typing.setType(definition);
        usage.getOwnedRelationship().add(typing);
        document.getContents().add(usage);
        library.getContents().add(definition);
        library.setID(definition, "definition");

        var identityService = mock(IIdentityService.class);
        when(identityService.getId(usage)).thenReturn("usage");
        var snapshot = TextualViewModelSnapshot.copy(document, identityService);
        definition.setDeclaredName("Modified");

        var copiedUsage = (PartUsage) snapshot.document().getContents().getFirst();
        var copiedType = ((FeatureTyping) copiedUsage.getOwnedRelationship().getFirst()).getType();
        var copiedLibrary = snapshot.document().getResourceSet().getResource(library.getURI(), false);
        assertThat(copiedType).isNotSameAs(definition).isSameAs(copiedLibrary.getEObject("definition"));
        assertThat(copiedType.getDeclaredName()).isEqualTo("Original");
        assertThat(snapshot.elementIds().get(copiedUsage)).isEqualTo("usage");
        assertThat(snapshot.dependencyIds()).containsExactly("library");
        assertThat(snapshot.document().getResourceSet().getResources()).hasSize(2);
    }

    @Test
    public void copiesStandardLibrariesAfterCapturingTheDocument() {
        var resources = new ResourceSetImpl();
        var document = new XMIResourceImpl(URI.createURI("memory:/model"));
        var uri = URI.createURI("sysmllibrary:/Parts");
        var liveLibrary = new XMIResourceImpl(uri);
        resources.getResources().addAll(List.of(document, liveLibrary));

        var definition = SysmlFactory.eINSTANCE.createPartDefinition();
        definition.setDeclaredName("LibraryPart");
        liveLibrary.getContents().add(definition);
        liveLibrary.setID(definition, "definition");

        var canonical = new XMIResourceImpl(uri);
        var canonicalDefinition = SysmlFactory.eINSTANCE.createPartDefinition();
        canonicalDefinition.setDeclaredName(definition.getDeclaredName());
        canonical.getContents().add(canonicalDefinition);
        canonical.setID(canonicalDefinition, "definition");

        var usage = SysmlFactory.eINSTANCE.createPartUsage();
        var typing = SysmlFactory.eINSTANCE.createFeatureTyping();
        typing.setType(definition);
        usage.getOwnedRelationship().add(typing);
        var dependency = SysmlFactory.eINSTANCE.createDependency();
        dependency.getSupplier().addAll(List.of(usage, definition));
        document.getContents().addAll(List.of(usage, dependency));

        var identity = mock(IIdentityService.class);
        var snapshot = TextualViewModelSnapshot.copy(document, identity, List.of(canonical));
        assertThat(snapshot.document().getResourceSet().getResources()).containsExactly(snapshot.document());
        assertThat(snapshot.dependencyIds()).isEmpty();
        definition.setDeclaredName("ConcurrentChange");

        snapshot.initializeLookup();

        var copiedUsage = (PartUsage) snapshot.document().getContents().getFirst();
        var copiedTyping = (FeatureTyping) copiedUsage.getOwnedRelationship().getFirst();
        var copiedType = (PartDefinition) copiedTyping.eGet(copiedTyping.eClass().getEStructuralFeature("type"), false);
        assertThat(copiedType).isNotSameAs(definition).isNotSameAs(canonicalDefinition);
        assertThat(copiedType.getDeclaredName()).isEqualTo("LibraryPart");
        var copiedDependency = (Dependency) snapshot.document().getContents().get(1);
        assertThat(((InternalEList<?>) copiedDependency.getSupplier()).basicList()).isEqualTo(List.of(copiedUsage, copiedType));
    }
}
