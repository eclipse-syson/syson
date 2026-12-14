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
package org.eclipse.syson.diagram.services;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.sirius.components.collaborative.diagrams.DiagramContext;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IIdentityService;
import org.eclipse.sirius.components.diagrams.FreeFormLayoutStrategy;
import org.eclipse.sirius.components.diagrams.Node;
import org.eclipse.syson.diagram.services.utils.ViewFilterSwitch;
import org.eclipse.syson.model.services.ModelQueryElementService;
import org.eclipse.syson.services.UtilService;
import org.eclipse.syson.services.api.ViewDefinitionKind;
import org.eclipse.syson.sysml.ActionDefinition;
import org.eclipse.syson.sysml.ActionUsage;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Expose;
import org.eclipse.syson.sysml.LibraryPackage;
import org.eclipse.syson.sysml.MembershipExpose;
import org.eclipse.syson.sysml.Package;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.ReferenceUsage;
import org.eclipse.syson.sysml.StateDefinition;
import org.eclipse.syson.sysml.StateUsage;
import org.eclipse.syson.sysml.SysmlPackage;
import org.eclipse.syson.sysml.ViewUsage;
import org.eclipse.syson.sysml.metamodel.helper.EMFUtils;
import org.eclipse.syson.sysml.metamodel.services.MetamodelQueryElementService;
import org.eclipse.syson.util.NodeFinder;
import org.springframework.stereotype.Service;

/**
 * Query services related to exposed elements in diagrams.
 *
 * @author arichard
 */
@Service
public class DiagramQueryExposeService {

    private static final Map<EClass, String> SIBLING_COMPARTMENT_LABELS = Map.of(
            SysmlPackage.eINSTANCE.getActionUsage(), "action flow",
            SysmlPackage.eINSTANCE.getStateUsage(), "state transition");

    private final MetamodelQueryElementService metamodelQueryElementService;

    private final ModelQueryElementService modelQueryElementService;

    private final UtilService utilService;

    private final IIdentityService identityService;

    /**
     * Creates the service for semantic exposure and graphical placement queries.
     */
    public DiagramQueryExposeService(ModelQueryElementService modelQueryElementService, IIdentityService identityService) {
        this.metamodelQueryElementService = new MetamodelQueryElementService();
        this.modelQueryElementService = Objects.requireNonNull(modelQueryElementService);
        this.identityService = Objects.requireNonNull(identityService);
        this.utilService = new UtilService();
    }

    /**
     * Get the list of elements to expose for a given {@link Element}. Uses uncached resolution outside rendering.
     */
    public List<Element> getExposedElements(Element element, EClass domainType, List<Object> ancestors, IEditingContext editingContext, DiagramContext diagramContext) {
        return this.getExposedElements(element, domainType, ancestors, editingContext, diagramContext, null);
    }

    /**
     * Get the list of elements to expose for a given {@link Element}. Reuses view kinds from the given render cache when present.
     */
    public List<Element> getExposedElements(Element element, EClass domainType, List<Object> ancestors, IEditingContext editingContext, DiagramContext diagramContext, DiagramQueryCache cache) {
        return this.getExposedElements(element, null, domainType, ancestors, editingContext, diagramContext, cache);
    }

    /**
     * Get the list of elements to expose for a given {@link Element}. Uses uncached resolution outside rendering.
     */
    public List<Element> getExposedElements(Element element, Element parent, EClass domainType, List<Object> ancestors, IEditingContext editingContext, DiagramContext diagramContext) {
        return this.getExposedElements(element, parent, domainType, ancestors, editingContext, diagramContext, null);
    }

    /**
     * Get the list of elements to expose for a given {@link Element}. Reuses view kinds from the given render cache when present.
     * Exposed actions and states can also appear alongside their owners in General View free-form compartments.
     * Children of a nested action or state stay off the background when displayed in either compartment.
     */
    public List<Element> getExposedElements(Element element, Element parent, EClass domainType, List<Object> ancestors, IEditingContext editingContext, DiagramContext diagramContext, DiagramQueryCache cache) {
        List<Element> elementsToExpose = new ArrayList<>();
        if (element instanceof ViewUsage viewUsage) {
            var exposedElements = new ArrayList<Element>();
            if (parent == null) {
                exposedElements.addAll(this.getDirectExposedElements(viewUsage));
            } else {
                exposedElements.addAll(viewUsage.getExposedElement());
            }
            var filteredExposedElements = exposedElements.stream()
                    .filter(elt -> this.isTypeOf(elt, domainType) && (parent == null || (!Objects.equals(parent, elt) && EMFUtils.isAncestor(parent, elt))))
                    .toList();
            elementsToExpose.addAll(filteredExposedElements);
            final ViewDefinitionKind viewDefKind;
            if (cache == null) {
                viewDefKind = this.utilService.getViewDefinitionKind(viewUsage, ancestors, editingContext);
            } else {
                viewDefKind = cache.getViewDefinitionKind(viewUsage, editingContext);
            }
            // These compartments and their owning nodes have the same semantic element.
            boolean renderingCompartment = ancestors != null && ancestors.size() >= 2 && Objects.equals(parent, ancestors.get(0)) && Objects.equals(parent, ancestors.get(1));
            boolean allowSiblingPlacement = ViewDefinitionKind.isGeneralView(viewDefKind) && renderingCompartment && this.supportsSiblingPlacement(domainType, parent);
            Set<String> siblingTargets = Set.of();
            if (allowSiblingPlacement && diagramContext != null) {
                siblingTargets = this.getSiblingTargets(parent, domainType, diagramContext);
            }
            for (Element filteredExposedElement : filteredExposedElements) {
                boolean canBeDisplayed = new ViewFilterSwitch(viewDefKind, exposedElements, parent, this.metamodelQueryElementService).doSwitch(filteredExposedElement);
                if (!canBeDisplayed && !this.isPlacedSibling(filteredExposedElement, parent, exposedElements, siblingTargets)) {
                    elementsToExpose.remove(filteredExposedElement);
                }
            }
            if (parent == null && ViewDefinitionKind.isGeneralView(viewDefKind) && diagramContext != null && !elementsToExpose.isEmpty()) {
                this.removeBackgroundCopies(elementsToExpose, domainType, viewUsage, diagramContext);
            }
        } else if (ancestors != null) {
            var viewUsageContainingElement = ancestors.stream()
                    .filter(ViewUsage.class::isInstance)
                    .map(ViewUsage.class::cast)
                    .findFirst();
            if (viewUsageContainingElement.isPresent()) {
                elementsToExpose.addAll(this.getExposedElements(viewUsageContainingElement.get(), element, domainType, ancestors, editingContext, diagramContext, cache));
            }
        }
        return elementsToExpose;
    }

    /**
     * Excludes newly placed nodes and retains compartment-only placement from the previous render.
     */
    private void removeBackgroundCopies(List<Element> candidates, EClass domainType, ViewUsage viewUsage, DiagramContext diagramContext) {
        var diagram = diagramContext.diagram();
        var label = SIBLING_COMPARTMENT_LABELS.get(domainType);
        if (label == null || !Objects.equals(diagram.getTargetObjectId(), this.identityService.getId(viewUsage))) {
            return;
        }
        var backgroundTargets = diagram.getNodes().stream().map(Node::getTargetObjectId).collect(Collectors.toSet());
        var compartmentOwners = viewUsage.getExposedElement().stream()
                .filter(owner -> this.supportsSiblingPlacement(domainType, owner))
                .map(this.identityService::getId)
                .collect(Collectors.toSet());
        var compartments = new NodeFinder(diagram).getAllNodesMatching(node -> compartmentOwners.contains(node.getTargetObjectId()) && this.isSiblingCompartment(node, label));
        var nestedOwners = compartments.stream()
                .flatMap(compartment -> compartment.getChildNodes().stream())
                .map(Node::getTargetObjectId)
                .collect(Collectors.toSet());
        var ownersByTarget = new HashMap<String, String>();
        for (Element candidate : candidates) {
            if (candidate.getOwner() != null) {
                ownersByTarget.put(this.identityService.getId(candidate), this.identityService.getId(candidate.getOwner()));
            }
        }
        var compartmentOnlyTargets = compartments.stream().flatMap(compartment -> {
            var targets = compartment.getChildNodes().stream().map(Node::getTargetObjectId).collect(Collectors.toSet());
            return targets.stream().filter(target -> {
                var owner = ownersByTarget.get(target);
                boolean insideNestedOwner = Objects.equals(owner, compartment.getTargetObjectId()) && nestedOwners.contains(owner);
                return insideNestedOwner || targets.contains(owner);
            });
        })
                .filter(target -> !backgroundTargets.contains(target))
                .collect(Collectors.toSet());
        this.getCompartmentPlacements(diagramContext).map(CompartmentPlacementEvent::targetObjectId).forEach(compartmentOnlyTargets::add);
        candidates.removeIf(candidate -> compartmentOnlyTargets.contains(this.identityService.getId(candidate)));
    }

    /**
     * Finds the elements placed in this compartment by a creation tool or already present in the previous diagram.
     */
    private Set<String> getSiblingTargets(Element parent, EClass domainType, DiagramContext diagramContext) {
        var ownerId = this.identityService.getId(parent);
        var label = SIBLING_COMPARTMENT_LABELS.get(domainType);
        var diagram = diagramContext.diagram();
        var backgroundTargets = diagram.getNodes().stream().map(Node::getTargetObjectId).collect(Collectors.toSet());
        var targets = new NodeFinder(diagram).getAllNodesMatching(node -> Objects.equals(ownerId, node.getTargetObjectId()) && this.isSiblingCompartment(node, label)).stream()
                .flatMap(compartment -> compartment.getChildNodes().stream())
                .map(Node::getTargetObjectId)
                .filter(target -> !backgroundTargets.contains(target))
                .collect(Collectors.toSet());
        this.getCompartmentPlacements(diagramContext)
                .filter(placement -> Objects.equals(ownerId, placement.compartmentOwnerId()))
                .map(CompartmentPlacementEvent::targetObjectId)
                .forEach(targets::add);
        return targets;
    }

    /**
     * Reads the explicit placement requests made by creation tools during this operation.
     */
    private Stream<CompartmentPlacementEvent> getCompartmentPlacements(DiagramContext diagramContext) {
        return diagramContext.diagramEvents().stream().filter(CompartmentPlacementEvent.class::isInstance).map(CompartmentPlacementEvent.class::cast);
    }

    /**
     * Checks that an indirect child was placed here and remains connected through exposed owners.
     */
    private boolean isPlacedSibling(Element candidate, Element parent, List<Element> exposedElements, Set<String> siblingTargets) {
        return !siblingTargets.isEmpty() && siblingTargets.contains(this.identityService.getId(candidate)) && this.hasExposedOwners(candidate, parent, exposedElements);
    }

    /**
     * Checks whether the owner has a compartment with sibling placement for the given domain type.
     */
    private boolean supportsSiblingPlacement(EClass domainType, Element owner) {
        boolean actionFlow = SysmlPackage.eINSTANCE.getActionUsage().equals(domainType) && (owner instanceof ActionUsage || owner instanceof ActionDefinition);
        boolean stateTransition = SysmlPackage.eINSTANCE.getStateUsage().equals(domainType) && (owner instanceof StateUsage || owner instanceof StateDefinition);
        return actionFlow || stateTransition;
    }

    /**
     * Identifies a free-form compartment that accepts sibling placement regardless of its visibility.
     */
    private boolean isSiblingCompartment(Node node, String label) {
        return node.getStyle().getChildrenLayoutStrategy() instanceof FreeFormLayoutStrategy && node.getInsideLabel() != null && label.equals(node.getInsideLabel().getText());
    }

    /**
     * Checks that each action or state between the candidate and the compartment owner is exposed in the view.
     */
    private boolean hasExposedOwners(Element candidate, Element compartmentOwner, List<Element> exposedElements) {
        Class<? extends Element> ownerType = StateUsage.class;
        if (candidate instanceof ActionUsage) {
            ownerType = ActionUsage.class;
        }
        var owner = candidate.getOwner();
        while (ownerType.isInstance(owner) && !Objects.equals(owner, compartmentOwner) && exposedElements.contains(owner)) {
            owner = owner.getOwner();
        }
        return Objects.equals(owner, compartmentOwner);
    }

    /**
     * Check whether {@code element} can be added to the exposed elements of {@code viewUsage}.
     *
     * @param element
     *              The element we want to expose
     * @param parentElement
     *              The element parent of {@code element}
     * @param viewUsage
     *              The view usage in which the {@code element} could be exposed
     * @param editingContext
     *              The editing context
     * @return {@code true} whether the {@code element} can be exposed or not, {@code false} otherwise
     */
    public boolean canBeExposed(Element element, Element parentElement, ViewUsage viewUsage, IEditingContext editingContext) {
        boolean canBeExposed = this.modelQueryElementService.isExposable(parentElement) && !Objects.equals(viewUsage, element);
        if (canBeExposed) {
            canBeExposed = !(element instanceof ViewUsage) && !viewUsage.getExposedElement().contains(element);
        }
        if (canBeExposed) {
            var viewDefKind = this.utilService.getViewDefinitionKind(viewUsage, List.of(), editingContext);
            canBeExposed = new ViewFilterSwitch(viewDefKind, viewUsage.getExposedElement(), parentElement, this.metamodelQueryElementService).doSwitch(element);
        }
        return canBeExposed;
    }

    /**
     * Get all Actors ({@link PartUsage}) in {@link ViewUsage}'s exposed elements. Uses uncached resolution outside rendering.
     */
    public List<PartUsage> getExposedActors(Element element, EClass domainType, List<Object> ancestors, IEditingContext editingContext, DiagramContext diagramContext) {
        return this.getExposedActors(element, domainType, ancestors, editingContext, diagramContext, null);
    }

    /**
     * Get all Actors ({@link PartUsage}) in {@link ViewUsage}'s exposed elements. Reuses view kinds from the given render cache when present.
     */
    public List<PartUsage> getExposedActors(Element element, EClass domainType, List<Object> ancestors, IEditingContext editingContext, DiagramContext diagramContext, DiagramQueryCache cache) {
        return this.getExposedElements(element, domainType, ancestors, editingContext, diagramContext, cache).stream()
                .filter(PartUsage.class::isInstance)
                .map(PartUsage.class::cast)
                .filter(this.metamodelQueryElementService::isActor)
                .toList();
    }

    /**
     * Get all Stakeholders ({@link PartUsage}) in {@link ViewUsage}'s exposed elements. Uses uncached resolution outside rendering.
     */
    public List<PartUsage> getExposedStakeholders(Element element, EClass domainType, List<Object> ancestors, IEditingContext editingContext, DiagramContext diagramContext) {
        return this.getExposedStakeholders(element, domainType, ancestors, editingContext, diagramContext, null);
    }

    /**
     * Get all Stakeholders ({@link PartUsage}) in {@link ViewUsage}'s exposed elements. Reuses view kinds from the given render cache when present.
     */
    public List<PartUsage> getExposedStakeholders(Element element, EClass domainType, List<Object> ancestors, IEditingContext editingContext, DiagramContext diagramContext, DiagramQueryCache cache) {
        return this.getExposedElements(element, domainType, ancestors, editingContext, diagramContext, cache).stream()
                .filter(PartUsage.class::isInstance)
                .map(PartUsage.class::cast)
                .filter(this.metamodelQueryElementService::isStakeholder)
                .toList();
    }

    /**
     * Get all Subjects ({@link ReferenceUsage}) in {@link ViewUsage}'s exposed elements. Uses uncached resolution outside rendering.
     */
    public List<ReferenceUsage> getExposedSubjects(Element element, EClass domainType, List<Object> ancestors, IEditingContext editingContext, DiagramContext diagramContext) {
        return this.getExposedSubjects(element, domainType, ancestors, editingContext, diagramContext, null);
    }

    /**
     * Get all Subjects ({@link ReferenceUsage}) in {@link ViewUsage}'s exposed elements. Reuses view kinds from the given render cache when present.
     */
    public List<ReferenceUsage> getExposedSubjects(Element element, EClass domainType, List<Object> ancestors, IEditingContext editingContext, DiagramContext diagramContext, DiagramQueryCache cache) {
        return this.getExposedElements(element, domainType, ancestors, editingContext, diagramContext, cache).stream()
                .filter(ReferenceUsage.class::isInstance)
                .map(ReferenceUsage.class::cast)
                .filter(this.metamodelQueryElementService::isSubject)
                .toList();
    }

    private Set<Element> getDirectExposedElements(ViewUsage viewUsage) {
        var directExposedElements = new HashSet<Element>();
        List<Expose> exposedElements = viewUsage.getOwnedRelationship().stream()
                .filter(Expose.class::isInstance)
                .map(Expose.class::cast)
                .toList();
        for (Expose exposedElement : exposedElements) {
            Element importedElement = exposedElement.getImportedElement();
            if (importedElement instanceof Package) {
                directExposedElements.add(importedElement);
            } else if (exposedElement instanceof MembershipExpose membershipExpose) {
                var importedMembership = membershipExpose.getImportedMembership();
                if (importedMembership != null) {
                    var memberElement = importedMembership.getMemberElement();
                    if (memberElement != null && !this.isChildOfExposedPackage(memberElement, exposedElements)) {
                        directExposedElements.add(memberElement);
                        if (exposedElement.isIsRecursive()) {
                            directExposedElements.addAll(this.getRecursiveContents(memberElement));
                        }
                    }
                }
            }
        }
        return directExposedElements;
    }

    private boolean isChildOfExposedPackage(Element element, List<Expose> exposedElements) {
        boolean isChildOfExposedElement = false;
        for (Expose exposedElement : exposedElements) {
            Element importedElement = exposedElement.getImportedElement();
            if (importedElement instanceof Package && !Objects.equals(element, importedElement) && EMFUtils.isAncestor(importedElement, element)) {
                isChildOfExposedElement = true;
                break;
            }
        }
        return isChildOfExposedElement;
    }

    private List<Element> getRecursiveContents(Element element) {
        var contents = new ArrayList<Element>();
        var ownedElements = element.getOwnedElement().stream().filter(Objects::nonNull).toList();
        contents.addAll(ownedElements);
        ownedElements.forEach(oe -> contents.addAll(this.getRecursiveContents(oe)));
        return contents;
    }

    private boolean isTypeOf(Element element, EClass domainType) {
        if (element instanceof LibraryPackage) {
            return Objects.equals(SysmlPackage.eINSTANCE.getPackage(), domainType);
        }
        return element != null && Objects.equals(element.eClass(), domainType);
    }
}
