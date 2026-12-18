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

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.util.InternalEList;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.util.ElementUtil;

/**
 * Leads the references brought by the draft to the current versions of the elements outside the compared documents.
 * <p>
 * The draft is linked against a snapshot of the model taken when its text was written: its references to other
 * documents and to libraries lead to the snapshot's copies of these elements, which the current model must not refer
 * to. The current version of such an element is the element with the same identifier in the resource of the current
 * resource set having the same URI. Elements of resources the current resource set does not hold, such as libraries
 * shared by all versions, are already the current ones.
 * </p>
 *
 * @author cbrun
 */
public final class SysMLExternalReferences {

    private final ResourceSet current;

    private final ResourceSet origin;

    private final Map<Resource, Map<String, EObject>> elementsById = new IdentityHashMap<>();

    /**
     * Creates the redirection towards a current resource set.
     *
     * @param current
     *            the resource set of the current documents, or {@code null} when they are in none.
     */
    public SysMLExternalReferences(ResourceSet current, ResourceSet origin) {
        this.origin = origin;
        this.current = current;
    }

    /**
     * Gives the element the current model must refer to in place of a target: the target itself when it is not a copy
     * of an element of the current resource set, else its current version.
     *
     * @param target
     *            the target of a reference brought by the draft.
     * @return the element to refer to, or nothing when the current resource set no longer holds that element.
     */
    Optional<EObject> counterpart(EObject target) {
        Optional<EObject> counterpart = Optional.of(target);
        Resource resource = target.eResource();
        if (this.current != null && resource != null && resource.getResourceSet() != this.current) {
            Resource currentResource = this.current.getResource(resource.getURI(), false);
            if (currentResource != null && currentResource != resource) {
                counterpart = Optional.ofNullable(this.find(currentResource, target));
            } else if (currentResource == null && this.origin != null && resource.getResourceSet() == this.origin) {
                counterpart = Optional.empty();
            }
        }
        return counterpart;
    }

    /**
     * Replaces the targets of a reference of a current element by their current versions, leaving the targets that
     * no longer exist.
     *
     * @param owner
     *            an element of the current model.
     * @param reference
     *            one of its non-containment references.
     */
    void redirect(EObject owner, EReference reference) {
        Object value = owner.eGet(reference, false);
        if (value instanceof List<?> targets) {
            List<EObject> redirected = new ArrayList<>();
            boolean changed = false;
            for (Object target : targets) {
                EObject counterpart = this.counterpart((EObject) target).orElse((EObject) target);
                changed = changed || counterpart != target;
                redirected.add(counterpart);
            }
            if (changed) {
                owner.eSet(reference, redirected);
            }
        } else if (value instanceof EObject target) {
            EObject counterpart = this.counterpart(target).orElse(target);
            if (counterpart != target) {
                owner.eSet(reference, counterpart);
            }
        }
    }

    /**
     * Finds the uses of elements of the compared documents by the other documents of the current model, which merging
     * cannot update: deleting a used element would leave these documents referring to an element outside the model.
     * The standard libraries never refer to the documents of a project and are not searched.
     *
     * @param elements
     *            elements of the compared documents of the current model.
     * @param compared
     *            the compared documents of the current model.
     * @return the elements referring to each used element, in the order of the documents.
     */
    Map<EObject, List<EObject>> usesOutside(Set<EObject> elements, Collection<Resource> compared) {
        Map<EObject, List<EObject>> uses = new LinkedHashMap<>();
        if (this.current != null && !elements.isEmpty()) {
            for (Resource resource : List.copyOf(this.current.getResources())) {
                if (!compared.contains(resource) && !ElementUtil.isStandardLibraryResource(resource)) {
                    resource.getAllContents().forEachRemaining(user -> this.collectUses(user, elements, uses));
                }
            }
        }
        return uses;
    }

    /**
     * Records the stored references of an element to some of the given elements, without resolving proxies.
     */
    private void collectUses(EObject user, Set<EObject> elements, Map<EObject, List<EObject>> uses) {
        for (EReference reference : user.eClass().getEAllReferences()) {
            if (this.isStored(reference) && user.eIsSet(reference)) {
                Object value = user.eGet(reference, false);
                Collection<?> targets = List.of(value);
                if (value instanceof InternalEList<?> list) {
                    targets = list.basicList();
                }
                targets.stream().filter(elements::contains).forEach(used -> uses.computeIfAbsent((EObject) used, key -> new ArrayList<>()).add(user));
            }
        }
    }

    /**
     * Tells whether a reference is a cross reference whose targets are stored, rather than computed or owned.
     */
    private boolean isStored(EReference reference) {
        return !reference.isContainment() && !reference.isContainer() && !reference.isDerived() && !reference.isTransient();
    }

    /**
     * Finds the version of an element in a resource: by identifier for a SysML element, by URI fragment otherwise.
     */
    private EObject find(Resource resource, EObject target) {
        EObject found;
        if (target instanceof Element element && element.getElementId() != null) {
            found = this.elementsById.computeIfAbsent(resource, this::index).get(element.getElementId());
            if (found != null && found.eClass() != target.eClass()) {
                found = null;
            }
        } else {
            found = resource.getEObject(target.eResource().getURIFragment(target));
        }
        return found;
    }

    private Map<String, EObject> index(Resource resource) {
        Map<String, EObject> index = new HashMap<>();
        resource.getAllContents().forEachRemaining(object -> {
            if (object instanceof Element element && element.getElementId() != null) {
                index.put(element.getElementId(), element);
            }
        });
        return index;
    }
}
