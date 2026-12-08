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

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.InternalEObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.emf.ecore.util.ECrossReferenceAdapter;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.emf.ecore.util.InternalEList;
import org.eclipse.emf.ecore.xmi.impl.XMIResourceImpl;
import org.eclipse.sirius.components.core.api.IIdentityService;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.SysmlPackage;
import org.eclipse.syson.sysml.metamodel.services.textual.ImportedText;
import org.eclipse.syson.sysml.metamodel.util.ElementUtil;
import org.eclipse.syson.sysml.util.LibraryNamespaceProvider;

/**
 * Isolates a document and the namespaces it can reference from concurrent edits.
 *
 * @author cbrun
 */
public record TextualViewModelSnapshot(Resource document, Map<EObject, String> elementIds, boolean indexCrossReferences, boolean indexLibraries,
        List<String> dependencyIds, List<Resource> defaultLibraries, Map<EObject, URI> deferredTargets) {

    public static TextualViewModelSnapshot copy(Resource sourceDocument, IIdentityService identityService) {
        return copy(sourceDocument, identityService, List.of());
    }

    /**
     * Copies the reachable project resources on the editing-context thread. The application-wide standard libraries
     * are initialized once and never receive live edits, so copies of those can be made later by the renderer.
     */
    public static TextualViewModelSnapshot copy(Resource sourceDocument, IIdentityService identityService, List<Resource> defaultLibraries) {
        var sourceResources = sourceDocument.getResourceSet();
        var inverse = ECrossReferenceAdapter.getCrossReferenceAdapter(sourceResources);
        var selected = reachableDocuments(sourceDocument, inverse);
        List<Resource> deferredLibraries = List.of();
        if (!ElementUtil.isStandardLibraryResource(sourceDocument)) {
            deferredLibraries = defaultLibraries;
        }
        var libraryUris = new HashSet<URI>();
        deferredLibraries.forEach(resource -> libraryUris.add(resource.getURI()));
        var copies = new ResourceSetImpl();
        var copier = new ModelCopier(libraryUris);
        var resources = new IdentityHashMap<Resource, XMIResourceImpl>();
        for (Resource source : sourceResources.getResources()) {
            if (selected.contains(source) || (ElementUtil.isStandardLibraryResource(source) && !libraryUris.contains(source.getURI()))) {
                resources.put(source, copyResource(source, copies, copier));
            }
        }
        var elementIds = new IdentityHashMap<EObject, String>();
        copier.forEach((source, target) -> {
            if (source.eResource() == sourceDocument && source instanceof Element) {
                elementIds.put(target, identityService.getId(source));
            }
        });
        finishCopies(copier, resources);
        var dependencies = selected.stream().filter(resource -> resource != sourceDocument).map(resource -> resource.getURI().lastSegment()).toList();
        return new TextualViewModelSnapshot(resources.get(sourceDocument), elementIds, inverse != null,
                LibraryNamespaceProvider.get(sourceResources) != null, dependencies, deferredLibraries, new IdentityHashMap<>(copier.deferredTargets));
    }

    private static XMIResourceImpl copyResource(Resource source, ResourceSet copies, ModelCopier copier) {
        var target = new XMIResourceImpl(source.getURI());
        target.getContents().addAll(copier.copyAll(source.getContents()));
        copies.getResources().add(target);
        return target;
    }

    private static void finishCopies(ModelCopier copier, Map<Resource, XMIResourceImpl> resources) {
        var importedText = new ImportedText();
        copier.forEach((source, target) -> {
            var resource = source.eResource();
            resources.get(resource).setID(target, resource.getURIFragment(source));
            importedText.copyKeywords(source, target);
            importedText.copyReferenceSpellings(source, target);
        });
        copier.copyReferences();
    }

    /** Completes the isolated graph and builds its name lookup indexes away from the editing context. */
    public void initializeLookup() {
        var resources = this.document.getResourceSet();
        if (!this.defaultLibraries.isEmpty()) {
            var captured = List.copyOf(resources.getResources());
            var copier = new ModelCopier(Set.of());
            var libraries = new IdentityHashMap<Resource, XMIResourceImpl>();
            this.defaultLibraries.forEach(source -> libraries.put(source, copyResource(source, resources, copier)));
            finishCopies(copier, libraries);
            this.connectLibraries(resources, captured);
        }
        if (this.indexCrossReferences) {
            resources.eAdapters().add(new ECrossReferenceAdapter() {
                @Override
                protected boolean resolve() {
                    return false;
                }
            });
        }
        if (this.indexLibraries) {
            var libraryNamespaces = new LibraryNamespaceProvider(resources);
            resources.eAdapters().add(libraryNamespaces);
            resources.getResources().stream().filter(ElementUtil::isStandardLibraryResource).forEach(libraryNamespaces::addImmutableLibrariesNamespaces);
        }
    }

    private void connectLibraries(ResourceSet resources, List<Resource> captured) {
        if (!this.deferredTargets.isEmpty()) {
            captured.forEach(resource -> resource.getAllContents().forEachRemaining(source -> this.connectReferences(resources, source)));
        }
    }

    private void connectReferences(ResourceSet resources, EObject source) {
        for (EReference reference : source.eClass().getEAllReferences()) {
            if (isStoredCrossReference(reference) && source.eIsSet(reference)) {
                Object value = source.eGet(reference, false);
                if (value instanceof InternalEList<?> targets) {
                    this.connectList(resources, (InternalEObject) source, reference, targets);
                } else {
                    EObject target = this.libraryTarget(resources, value);
                    if (target != null) {
                        source.eSet(reference, target);
                    }
                }
            }
        }
    }

    private void connectList(ResourceSet resources, InternalEObject source, EReference reference, InternalEList<?> targets) {
        for (int index = 0; index < targets.size(); index++) {
            Object previous = targets.basicGet(index);
            EObject replacement = this.libraryTarget(resources, previous);
            if (replacement != null) {
                EcoreUtil.replace(source.eSetting(reference), previous, replacement);
            }
        }
    }

    private EObject libraryTarget(ResourceSet resources, Object value) {
        URI uri = this.deferredTargets.get(value);
        EObject result = null;
        if (uri != null) {
            result = resources.getEObject(uri, false);
        }
        return result;
    }

    /** Follows stored model references and incoming aliases without traversing or loading the standard libraries. */
    private static Set<Resource> reachableDocuments(Resource document, ECrossReferenceAdapter inverse) {
        var visited = new LinkedHashSet<Resource>();
        var pending = new ArrayDeque<Resource>();
        visited.add(document);
        pending.add(document);
        while (!pending.isEmpty()) {
            Resource resource = pending.removeFirst();
            resource.getAllContents().forEachRemaining(source -> {
                for (var reference : source.eClass().getEAllReferences()) {
                    if (isStoredCrossReference(reference) && source.eIsSet(reference)) {
                        Object value = source.eGet(reference, false);
                        if (value instanceof InternalEList<?> targets) {
                            targets.basicList().forEach(target -> addDependency(source, target, pending, visited));
                        } else {
                            addDependency(source, value, pending, visited);
                        }
                    }
                }
                if (inverse != null && source instanceof Element) {
                    inverse.getInverseReferences(source, SysmlPackage.eINSTANCE.getMembership_MemberElement(), false)
                            .forEach(setting -> addDependency(source, setting.getEObject(), pending, visited));
                }
            });
        }
        return visited;
    }

    private static boolean isStoredCrossReference(EReference reference) {
        return !reference.isDerived() && !reference.isTransient() && !reference.isContainment() && !reference.isContainer();
    }

    private static void addDependency(EObject source, Object value, ArrayDeque<Resource> pending, Set<Resource> visited) {
        if (value instanceof EObject target) {
            Resource resource = source.eResource();
            Resource dependency = target.eResource();
            if (target.eIsProxy()) {
                var uri = ((InternalEObject) target).eProxyURI().trimFragment();
                if (uri.isRelative()) {
                    uri = uri.resolve(resource.getURI());
                }
                dependency = resource.getResourceSet().getResource(uri, false);
            }
            if (dependency != null && !ElementUtil.isStandardLibraryResource(dependency) && visited.add(dependency)) {
                pending.add(dependency);
            }
        }
    }

    /** Copies unresolved proxies without ever retaining a reference to their live objects. */
    private static final class ModelCopier extends EcoreUtil.Copier {
        private static final long serialVersionUID = 1L;

        private final Map<EObject, EObject> proxies = new IdentityHashMap<>();

        private final Set<URI> deferredLibraries;

        private final Map<EObject, URI> deferredTargets = new IdentityHashMap<>();

        private ModelCopier(Set<URI> deferredLibraries) {
            super(false, false);
            this.deferredLibraries = deferredLibraries;
        }

        @Override
        public EObject get(Object source) {
            EObject copy = super.get(source);
            if (copy == null && source instanceof EObject object) {
                if (object.eIsProxy()) {
                    copy = this.proxies.computeIfAbsent(object, proxy -> this.proxy(proxy, ((InternalEObject) proxy).eProxyURI()));
                } else if (object.eResource() != null && this.deferredLibraries.contains(object.eResource().getURI())) {
                    copy = this.proxies.computeIfAbsent(object, original -> {
                        var uri = EcoreUtil.getURI(original);
                        EObject proxy = this.proxy(original, uri);
                        this.deferredTargets.put(proxy, uri);
                        return proxy;
                    });
                }
            }
            return copy;
        }

        private EObject proxy(EObject source, URI uri) {
            InternalEObject result = (InternalEObject) EcoreUtil.create(source.eClass());
            result.eSetProxyURI(uri);
            return result;
        }
    }
}
