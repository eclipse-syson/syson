/*******************************************************************************
 * Copyright (c) 2025, 2026 Obeo.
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

package org.eclipse.syson.tree.explorer.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import org.eclipse.emf.common.command.BasicCommandStack;
import org.eclipse.emf.ecore.EAttribute;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.impl.EPackageRegistryImpl;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.util.ECrossReferenceAdapter;
import org.eclipse.emf.ecore.util.EcoreAdapterFactory;
import org.eclipse.emf.edit.domain.AdapterFactoryEditingDomain;
import org.eclipse.emf.edit.provider.ComposedAdapterFactory;
import org.eclipse.emf.edit.provider.ReflectiveItemProviderAdapterFactory;
import org.eclipse.sirius.components.core.api.IContentService;
import org.eclipse.sirius.components.core.api.IDefaultObjectSearchService;
import org.eclipse.sirius.components.core.api.IIdentityService;
import org.eclipse.sirius.components.core.api.ILabelService;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.core.api.IReadOnlyObjectPredicate;
import org.eclipse.sirius.web.application.editingcontext.EditingContext;
import org.eclipse.sirius.web.application.views.explorer.services.ExplorerServices;
import org.eclipse.sirius.web.application.views.explorer.services.api.IExplorerServices;
import org.eclipse.sirius.web.domain.boundedcontexts.representationdata.RepresentationMetadata;
import org.eclipse.sirius.web.domain.boundedcontexts.representationdata.services.api.IRepresentationMetadataSearchService;
import org.eclipse.syson.application.services.SysONResourceService;
import org.eclipse.syson.services.api.ISysONResourceService;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.SysmlPackage;
import org.eclipse.syson.tree.explorer.fragments.LibrariesDirectory;
import org.eclipse.syson.tree.explorer.services.api.ISysONExplorerFragment;
import org.eclipse.syson.tree.explorer.services.api.ISysONDefaultExplorerService;
import org.eclipse.syson.tree.explorer.services.api.ISysONExplorerFilterService;
import org.eclipse.syson.util.SysONRepresentationDescriptionIdentifiers;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests the {@link SysONExplorerFilterService} class.
 *
 * @author dvojtise
 * @author flatombe
 */
public class SysONDefaultExplorerServicesTest {

    private static EditingContext editingContext;

    private final ISysONResourceService resourceService;

    private final ISysONDefaultExplorerService defaultExplorerService;

    public SysONDefaultExplorerServicesTest() {
        this.resourceService = new SysONResourceService(new LibrarySearchServiceNoOp());
        this.defaultExplorerService = this.createMockDefaultExplorerService(this.resourceService);
    }

    @BeforeAll
    static void createEditingContext() {
        ComposedAdapterFactory composedAdapterFactory = new ComposedAdapterFactory();
        composedAdapterFactory.addAdapterFactory(new EcoreAdapterFactory());
        composedAdapterFactory.addAdapterFactory(new ReflectiveItemProviderAdapterFactory());

        EPackage.Registry ePackageRegistry = new EPackageRegistryImpl();
        ePackageRegistry.put(EcorePackage.eINSTANCE.getNsURI(), EcorePackage.eINSTANCE);

        AdapterFactoryEditingDomain editingDomain = new AdapterFactoryEditingDomain(composedAdapterFactory, new BasicCommandStack());
        ResourceSet resourceSet = editingDomain.getResourceSet();
        resourceSet.setPackageRegistry(ePackageRegistry);
        resourceSet.eAdapters().add(new ECrossReferenceAdapter());
        editingContext = new EditingContext(UUID.randomUUID().toString(), editingDomain, Map.of(), List.of());
    }

    @Test
    @DisplayName("When service 'hasChildren' is called on non-SysML model elements, the result is based on the Ecore containments")
    public void hasChildrenCanHandleNonSysmlContent() {
        EPackage ePackage = EcoreFactory.eINSTANCE.createEPackage();
        ePackage.setName("somePackage");
        EClass c1 = EcoreFactory.eINSTANCE.createEClass();
        ePackage.getEClassifiers().add(c1);
        EClass c2 = EcoreFactory.eINSTANCE.createEClass();
        ePackage.getEClassifiers().add(c2);
        EAttribute c1a1 = EcoreFactory.eINSTANCE.createEAttribute();
        c1.getEStructuralFeatures().add(c1a1);
        EAttribute c1a2 = EcoreFactory.eINSTANCE.createEAttribute();
        c1.getEStructuralFeatures().add(c1a2);

        assertThat(this.defaultExplorerService.hasChildren(ePackage, editingContext, List.of(), List.of(), List.of())).isTrue();
        assertThat(this.defaultExplorerService.hasChildren(c1, editingContext, List.of(), List.of(), List.of())).isTrue();
        assertThat(this.defaultExplorerService.hasChildren(c1a1, editingContext, List.of(), List.of(), List.of())).isFalse();
    }

    @Test
    @DisplayName("When service 'canCreateNewObjectsFromText' is called on null, the result is always negative")
    public void testNull() {
        assertThat(this.defaultExplorerService.canCreateNewObjectsFromText(null)).isFalse();
    }

    /**
     * Checks representation-only children using the supplied metadata snapshot, including empty and unrelated snapshots.
     */
    @Test
    @DisplayName("When service 'hasChildren' is called on a SysML element, representation children are determined from the supplied metadata")
    public void hasChildrenUsesExistingRepresentations() {
        var element = SysmlFactory.eINSTANCE.createPartUsage();
        var unrelated = mock(RepresentationMetadata.class);
        when(unrelated.getTargetObjectId()).thenReturn("another-element");
        var attached = mock(RepresentationMetadata.class);
        when(attached.getTargetObjectId()).thenReturn(new IIdentityService.NoOp().getId(element));

        assertThat(this.defaultExplorerService.hasChildren(element, editingContext, List.of(), List.of(), List.of())).isFalse();
        assertThat(this.defaultExplorerService.hasChildren(element, editingContext, List.of(unrelated), List.of(), List.of())).isFalse();
        assertThat(this.defaultExplorerService.hasChildren(element, editingContext, List.of(unrelated, attached), List.of(), List.of())).isTrue();
    }

    /** Checks that a textual representation supplies its suffix through the type label. */
    @Test
    @DisplayName("A textual representation has the [TextualView] type suffix in the Explorer")
    public void labelsTextualViewType() {
        var metadata = mock(RepresentationMetadata.class);
        when(metadata.getDescriptionId()).thenReturn(SysONRepresentationDescriptionIdentifiers.TEXTUAL_VIEW_DESCRIPTION_ID);

        assertThat(this.defaultExplorerService.getType(metadata)).isEqualTo(" [TextualView]");
    }

    /** Checks that an expanded model element reads only metadata that targets it. */
    @Test
    @DisplayName("An expanded model element uses its indexed representations")
    public void expandsElementWithoutScanningUnrelatedRepresentations() {
        var element = SysmlFactory.eINSTANCE.createPartUsage();
        String id = this.defaultExplorerService.getTreeItemId(element);
        var unrelated = mock(RepresentationMetadata.class);
        when(unrelated.getTargetObjectId()).thenReturn("another-element");
        var attached = mock(RepresentationMetadata.class);
        when(attached.getTargetObjectId()).thenReturn(id);
        var metadata = new ExplorerRepresentationMetadata(List.of(unrelated, attached));
        clearInvocations(unrelated);

        assertThat(this.defaultExplorerService.getChildren(element, editingContext, metadata, List.of(id), List.of())).containsExactly(attached);
        verify(unrelated, never()).getTargetObjectId();
    }

    /**
     * Checks that navigation can resolve the synthetic library directories and their parent links.
     */
    @Test
    @DisplayName("When service 'getTreeItemObject' is called on library directory IDs, the directories and their parent links are resolved")
    public void resolvesLibraryDirectories() {
        var libraries = (LibrariesDirectory) this.defaultExplorerService.getTreeItemObject(LibrariesDirectory.LIBRARIES_DIRECTORY_ID, editingContext);
        assertThat(libraries.getParent()).isSameAs(editingContext);
        for (var child : libraries.getChildren(editingContext, List.of(), List.of(), List.of())) {
            var directory = (ISysONExplorerFragment) child;
            var resolved = (ISysONExplorerFragment) this.defaultExplorerService.getTreeItemObject(directory.getId(), editingContext);
            assertThat(resolved.getKind()).isEqualTo(directory.getKind());
            assertThat(((ISysONExplorerFragment) resolved.getParent()).getId()).isEqualTo(libraries.getId());
        }
        assertThat(this.defaultExplorerService.getTreeItemObject("missing-object", editingContext)).isNull();
    }

    @Test
    @DisplayName("When service 'canCreateNewObjectsFromText' is called on non-SysML model elements, the result is always negative")
    public void testNonSysMLElements() {
        final EPackage ePackage = EcorePackage.eINSTANCE;
        assertThat(this.getAllConcreteEClasses(ePackage))
                .noneMatch(eClass -> this.defaultExplorerService.canCreateNewObjectsFromText(
                        ePackage.getEFactoryInstance().create(eClass)));
    }

    @Test
    @DisplayName("When service 'canCreateNewObjectsFromText' is called on SysML model elements, the result is always positive")
    public void testSysMLElements() {
        final EPackage ePackage = SysmlPackage.eINSTANCE;
        assertThat(this.getAllConcreteEClasses(ePackage))
                .allMatch(eClass -> this.defaultExplorerService.canCreateNewObjectsFromText(
                        ePackage.getEFactoryInstance().create(eClass)));
    }

    /**
     * Creates an {@link ISysONDefaultExplorerService} instance with mocks that is good enough for the unit tests of
     * this class.
     */
    private ISysONDefaultExplorerService createMockDefaultExplorerService(final ISysONResourceService sysONResourceService) {
        IIdentityService identityService = new IIdentityService.NoOp();
        IObjectSearchService objectSearchService = new IObjectSearchService.NoOp();
        IContentService contentService = new IContentService.NoOp();
        ILabelService labelService = new ILabelService.NoOp();
        IRepresentationMetadataSearchService representationMetadataSearchService = new IRepresentationMetadataSearchServiceNoOp();
        IReadOnlyObjectPredicate readOnlyObjectPredicate = new IReadOnlyObjectPredicate() {

            @Override
            public boolean test(Object arg0) {
                return false;
            }
        };
        IDefaultObjectSearchService defaultObjectSearchService = new IDefaultObjectSearchService.NoOp();

        IExplorerServices explorerServices = new ExplorerServices(identityService, objectSearchService, contentService, representationMetadataSearchService,
                readOnlyObjectPredicate, defaultObjectSearchService);

        ISysONExplorerFilterService filterService = new SysONExplorerFilterService(sysONResourceService);

        return new SysONDefaultExplorerServices(identityService, contentService, explorerServices, labelService, filterService, readOnlyObjectPredicate);
    }

    private List<EClass> getAllConcreteEClasses(final EPackage ePackage) {
        return ePackage.getEClassifiers().stream()
                .filter(EClass.class::isInstance)
                .map(EClass.class::cast)
                .filter(
                        Predicate.not(EClass::isInterface)
                                .and(Predicate.not(EClass::isAbstract)))
                .toList();
    }

}
