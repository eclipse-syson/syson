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
package org.eclipse.syson.diagram.services;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.sirius.components.collaborative.diagrams.DiagramContext;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.diagrams.FreeFormLayoutStrategy;
import org.eclipse.sirius.components.diagrams.ListLayoutStrategy;
import org.eclipse.sirius.components.diagrams.Node;
import org.eclipse.sirius.components.diagrams.ViewModifier;
import org.eclipse.sirius.components.diagrams.components.NodeContainmentKind;
import org.eclipse.sirius.components.diagrams.components.NodeIdProvider;
import org.eclipse.sirius.components.diagrams.description.NodeDescription;
import org.eclipse.sirius.components.diagrams.description.SynchronizationPolicy;
import org.eclipse.sirius.components.diagrams.events.HideDiagramElementEvent;
import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.syson.model.services.ModelQueryElementService;
import org.eclipse.syson.services.DeleteService;
import org.eclipse.syson.services.NodeDescriptionService;
import org.eclipse.syson.services.UtilService;
import org.eclipse.syson.services.api.SiriusWebCoreServices;
import org.eclipse.syson.services.api.ViewDefinitionKind;
import org.eclipse.syson.sysml.ActionDefinition;
import org.eclipse.syson.sysml.ActionUsage;
import org.eclipse.syson.sysml.AttributeUsage;
import org.eclipse.syson.sysml.Comment;
import org.eclipse.syson.sysml.ControlNode;
import org.eclipse.syson.sysml.Definition;
import org.eclipse.syson.sysml.Documentation;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Expose;
import org.eclipse.syson.sysml.Namespace;
import org.eclipse.syson.sysml.NamespaceImport;
import org.eclipse.syson.sysml.Package;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.PortUsage;
import org.eclipse.syson.sysml.RequirementConstraintMembership;
import org.eclipse.syson.sysml.StateDefinition;
import org.eclipse.syson.sysml.StateUsage;
import org.eclipse.syson.sysml.SysmlFactory;
import org.eclipse.syson.sysml.SysmlPackage;
import org.eclipse.syson.sysml.TextualRepresentation;
import org.eclipse.syson.sysml.Usage;
import org.eclipse.syson.sysml.ViewUsage;
import org.eclipse.syson.sysml.metamodel.services.ElementInitializerSwitch;
import org.eclipse.syson.sysml.metamodel.services.MetamodelQueryElementService;
import org.eclipse.syson.sysml.util.ElementUtil;
import org.eclipse.syson.util.NodeFinder;
import org.springframework.stereotype.Service;

/**
 * Expose-related services doing mutations in diagrams and models.
 *
 * @author arichard
 */
@Service
public class DiagramMutationExposeService {

    private final SiriusWebCoreServices siriusWebCoreServices;

    private final DiagramMutationElementService diagramMutationElementService;

    private final DiagramQueryElementService diagramQueryElementService;

    private final DiagramQueryExposeService diagramQueryExposeService;

    private final ModelQueryElementService modelQueryElementService = new ModelQueryElementService();

    private final MetamodelQueryElementService metamodelQueryElementService;

    private final DeleteService deleteService;

    private final UtilService utilService;

    private final NodeDescriptionService nodeDescriptionService;

    public DiagramMutationExposeService(SiriusWebCoreServices siriusWebCoreServices, DiagramMutationElementService diagramMutationElementService, DiagramQueryElementService diagramQueryElementService,
            DiagramQueryExposeService diagramQueryExposeService) {
        this.siriusWebCoreServices = Objects.requireNonNull(siriusWebCoreServices);
        this.diagramMutationElementService = Objects.requireNonNull(diagramMutationElementService);
        this.diagramQueryElementService = Objects.requireNonNull(diagramQueryElementService);
        this.diagramQueryExposeService = Objects.requireNonNull(diagramQueryExposeService);
        this.metamodelQueryElementService = new MetamodelQueryElementService();
        this.deleteService = new DeleteService(this.siriusWebCoreServices.feedbackMessageService());
        this.utilService = new UtilService();
        this.nodeDescriptionService = new NodeDescriptionService(siriusWebCoreServices.objectSearchService(), Collections.singletonMap(DiagramQueryCache.VARIABLE_NAME, null));
    }

    /**
     * For the given element, search its ViewUsage (if this service has been called from the diagram background it will
     * be the ViewUsage itself), and add the given element to the exposed elements of this ViewUsage.
     *
     * @param element
     *            the given {@link Element}.
     * @param editingContext
     *            the {@link IEditingContext} of the tool. It corresponds to a variable accessible from the variable
     *            manager.
     * @param diagramContext
     *            the {@link DiagramContext} of the tool. It corresponds to a variable accessible from the variable
     *            manager.
     * @param selectedNode
     *            the selected node on which the service has been called (may be null if the tool has been called from
     *            the diagram). It corresponds to a variable accessible from the variable manager.
     * @param convertedNodes
     *            the map of all existing node descriptions in the DiagramDescription of this Diagram. It corresponds to
     *            a variable accessible from the variable manager.
     * @return the given {@link Element}.
     */
    public Element expose(Element element, IEditingContext editingContext, DiagramContext diagramContext, Node selectedNode,
            Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes) {
        if (this.utilService.isUnsynchronized(element)) {
            final Element parentElement;
            if (selectedNode == null) {
                parentElement = this.siriusWebCoreServices.objectSearchService().getObject(editingContext, diagramContext.diagram().getTargetObjectId())
                        .filter(Element.class::isInstance)
                        .map(Element.class::cast)
                        .orElse(null);
            } else {
                parentElement = this.siriusWebCoreServices.objectSearchService().getObject(editingContext, selectedNode.getTargetObjectId())
                        .filter(Element.class::isInstance)
                        .map(Element.class::cast)
                        .orElse(null);
            }
            this.handleUnsynchronizedElement(element, parentElement, editingContext, diagramContext, selectedNode, convertedNodes);
        } else {
            var viewUsage = this.diagramQueryElementService.getViewUsage(editingContext, diagramContext, selectedNode);
            if (viewUsage != null && !viewUsage.getExposedElement().contains(element) && !this.exposeItself(viewUsage, element, new HashSet<>())) {
                var membershipExpose = SysmlFactory.eINSTANCE.createMembershipExpose();
                membershipExpose.setImportedMembership(element.getOwningMembership());
                viewUsage.getOwnedRelationship().add(membershipExpose);
                new ElementInitializerSwitch().doSwitch(membershipExpose);
                // if it is the General View, we want to hide tree elements if a compartment containing the same
                // element is displayed or it is displayed as border node, or if there is another exposed relation
                if (selectedNode != null && ViewDefinitionKind.isGeneralView(this.utilService.getViewDefinitionKind(element, List.of(), editingContext))) {
                    this.hideNodeIfVisibleCompartmentCouldHostTheFutureNode(element, editingContext, diagramContext, selectedNode, convertedNodes);
                    this.hideNodeIfBorderNodeCouldHostTheFutureNode(element, editingContext, diagramContext, selectedNode, convertedNodes);
                    this.hideNodeIfNestedIsDefault(element, editingContext, diagramContext, selectedNode, convertedNodes);
                    this.hideNodeIfHasReferenceSubset(element, editingContext, diagramContext, selectedNode, convertedNodes);
                }
            }
        }
        return element;
    }

    /**
     * Hides copies of a newly exposed element in containers above its visible destination compartment.
     * In a General View, an action or state created from a node with hidden compartments may use the enclosing
     * compartment as its destination. The intended placement is recorded for the next render.
     *
     * @param element the newly exposed element
     * @param selectedNode the element's owner node or the compartment selected when running the tool
     * @param compartmentLabel the label of the destination compartment
     * @param editingContext the editing context of the tool
     * @param diagramContext the diagram context of the tool
     * @return the newly exposed element
     */
    public Element hideAncestorNodes(Element element, Node selectedNode, String compartmentLabel, IEditingContext editingContext, DiagramContext diagramContext) {
        var diagram = diagramContext.diagram();
        var nodeFinder = new NodeFinder(diagram);
        var compartment = Optional.ofNullable(selectedNode).stream()
                .flatMap(node -> Stream.concat(Stream.of(node), node.getChildNodes().stream()))
                .filter(node -> Objects.equals(node.getTargetObjectId(), selectedNode.getTargetObjectId()))
                .filter(node -> node.getStyle().getChildrenLayoutStrategy() instanceof FreeFormLayoutStrategy)
                .filter(node -> node.getInsideLabel() != null && compartmentLabel.equals(node.getInsideLabel().getText()))
                .filter(node -> node.getState() == ViewModifier.Normal || diagramContext.diagramEvents().stream()
                        .anyMatch(event -> event instanceof HideDiagramElementEvent visibilityEvent
                                && visibilityEvent.getElementIds().contains(node.getId()) && !visibilityEvent.hideElement()))
                .findFirst();
        compartment = compartment.or(() -> this.getEnclosingCompartment(element, selectedNode, compartmentLabel, editingContext, diagramContext, nodeFinder));
        compartment.ifPresent(destination -> {
            this.recordCompartmentPlacement(element, destination, selectedNode, compartmentLabel, editingContext, diagramContext, nodeFinder);
            this.diagramQueryElementService.getNodeDescriptionId(element, diagram, editingContext).ifPresent(descriptionId -> {
                var nodeIdProvider = new NodeIdProvider();
                var targetObjectId = this.siriusWebCoreServices.identityService().getId(element);
                var nodeIds = new HashSet<String>();
                var parent = nodeFinder.getParent(destination);
                while (parent instanceof Node parentNode) {
                    nodeIds.add(nodeIdProvider.getNodeId(parentNode.getId(), descriptionId, NodeContainmentKind.CHILD_NODE, targetObjectId));
                    parent = nodeFinder.getParent(parentNode);
                }
                nodeIds.add(nodeIdProvider.getNodeId(diagram.getId(), descriptionId, NodeContainmentKind.CHILD_NODE, targetObjectId));
                diagramContext.diagramEvents().add(new HideDiagramElementEvent(nodeIds, true));
            });
        });
        return element;
    }

    /**
     * Records creation in or alongside a nested node so the renderer can distinguish it from recursive exposure.
     */
    private void recordCompartmentPlacement(Element element, Node destination, Node selectedNode, String label, IEditingContext editingContext, DiagramContext diagramContext,
            NodeFinder nodeFinder) {
        var view = this.diagramQueryElementService.getViewUsage(editingContext, diagramContext, selectedNode);
        if (!ViewDefinitionKind.isGeneralView(this.utilService.getViewDefinitionKind(view, List.of(), editingContext))) {
            return;
        }
        var identityService = this.siriusWebCoreServices.identityService();
        var semanticOwnerId = identityService.getId(element.getOwner());
        var enclosing = Optional.of(destination);
        if (Objects.equals(destination.getTargetObjectId(), semanticOwnerId)) {
            enclosing = this.findEnclosingCompartment(nodeFinder.getParent(destination), label, nodeFinder);
        }
        if (enclosing.filter(compartment -> this.siriusWebCoreServices.objectSearchService().getObject(editingContext, compartment.getTargetObjectId())
                .filter(owner -> this.supportsSiblingPlacement(element, owner)).isPresent()).isPresent()) {
            diagramContext.diagramEvents().add(new CompartmentPlacementEvent(identityService.getId(element), destination.getTargetObjectId()));
        }
    }

    /**
     * Finds the matching free-form compartment containing the given action or state node.
     */
    private Optional<Node> findEnclosingCompartment(Object owner, String label, NodeFinder nodeFinder) {
        return Optional.ofNullable(owner)
                .filter(Node.class::isInstance)
                .map(Node.class::cast)
                .map(nodeFinder::getParent)
                .filter(Node.class::isInstance)
                .map(Node.class::cast)
                .filter(parent -> parent.getInsideLabel() != null && label.equals(parent.getInsideLabel().getText()))
                .filter(parent -> parent.getStyle().getChildrenLayoutStrategy() instanceof FreeFormLayoutStrategy);
    }

    /**
     * Finds the visible enclosing compartment for the General View tree representation of the selected action or state's contents.
     */
    private Optional<Node> getEnclosingCompartment(Element element, Node selectedNode, String compartmentLabel, IEditingContext editingContext, DiagramContext diagramContext,
            NodeFinder nodeFinder) {
        var view = this.diagramQueryElementService.getViewUsage(editingContext, diagramContext, selectedNode);
        boolean generalView = ViewDefinitionKind.isGeneralView(this.utilService.getViewDefinitionKind(view, List.of(), editingContext));
        if (selectedNode == null || !generalView || selectedNode.getChildNodes().stream().anyMatch(node -> node.getState() != ViewModifier.Hidden)) {
            return Optional.empty();
        }
        return Optional.ofNullable(nodeFinder.getParent(selectedNode))
                .filter(Node.class::isInstance)
                .map(Node.class::cast)
                .filter(parent -> parent.getState() == ViewModifier.Normal)
                .filter(parent -> parent.getInsideLabel() != null && compartmentLabel.equals(parent.getInsideLabel().getText()))
                .filter(parent -> parent.getStyle().getChildrenLayoutStrategy() instanceof FreeFormLayoutStrategy)
                .filter(parent -> this.siriusWebCoreServices.objectSearchService().getObject(editingContext, parent.getTargetObjectId())
                        .filter(owner -> this.supportsSiblingPlacement(element, owner)).isPresent());
    }

    /**
     * Checks that the enclosing compartment can show actions or states alongside their owners.
     */
    private boolean supportsSiblingPlacement(Element element, Object owner) {
        boolean actionFlow = element instanceof ActionUsage && (owner instanceof ActionUsage || owner instanceof ActionDefinition);
        boolean stateTransition = element instanceof StateUsage && (owner instanceof StateUsage || owner instanceof StateDefinition);
        return actionFlow || stateTransition;
    }

    /**
     * For the given element, search its ViewUsage (if this service has been called from the diagram background it will
     * be the ViewUsage itself), then get its container and add all container's children to the exposed elements of the
     * ViewUsage.
     *
     * @param element
     *            the given {@link Element}.
     * @param recursive
     *            if the process should add elements recursively.
     * @param editingContext
     *            the {@link IEditingContext} of the tool. It corresponds to a variable accessible from the variable
     *            manager.
     * @param diagramContext
     *            the {@link DiagramContext} of the tool. It corresponds to a variable accessible from the variable
     *            manager.
     * @param selectedNode
     *            the selected node on which the service has been called (may be null if the tool has been called from
     *            the diagram). It corresponds to a variable accessible from the variable manager.
     * @param convertedNodes
     *            the map of all existing node descriptions in the DiagramDescription of this Diagram. It corresponds to
     *            a variable accessible from the variable manager.
     * @return the given {@link Element}.
     */
    public Element addToExposedElements(Element element, boolean recursive, IEditingContext editingContext, DiagramContext diagramContext, Node selectedNode,
            Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes) {
        var viewUsage = this.diagramQueryElementService.getViewUsage(editingContext, diagramContext, selectedNode);
        if (viewUsage != null) {
            var childElements = this.getChildElementsToRender(element, recursive);
            for (Element childElement : childElements) {
                if (this.utilService.isUnsynchronized(childElement)) {
                    this.handleUnsynchronizedElement(childElement, element, editingContext, diagramContext, selectedNode, convertedNodes);
                } else if (this.diagramQueryExposeService.canBeExposed(childElement, element, viewUsage, editingContext)) {
                    var membershipExpose = SysmlFactory.eINSTANCE.createMembershipExpose();
                    membershipExpose.setImportedMembership(childElement.getOwningMembership());
                    viewUsage.getOwnedRelationship().add(membershipExpose);
                    new ElementInitializerSwitch().doSwitch(membershipExpose);
                    if (recursive) {
                        membershipExpose.setIsRecursive(true);
                    }
                    // if it is the General View, ActionFlow View or StateTransition View, we want to hide tree
                    // elements if a compartment containing the same
                    // element is displayed or it is displayed as border node
                    if (selectedNode != null && !ViewDefinitionKind.isInterconnectionView(this.utilService.getViewDefinitionKind(childElement, List.of(), editingContext))) {
                        this.hideNodeIfVisibleCompartmentCouldHostTheFutureNode(childElement, editingContext, diagramContext, selectedNode, convertedNodes);
                        this.hideNodeIfBorderNodeCouldHostTheFutureNode(childElement, editingContext, diagramContext, selectedNode, convertedNodes);
                        this.hideNodeIfNestedIsDefault(childElement, editingContext, diagramContext, selectedNode, convertedNodes);
                    }
                }
            }
        }
        return element;
    }

    /**
     * Adds/displays existing elements from the given element on the matching selected graphical node.
     *
     * @param element
     *            the given {@link Element}.
     * @param recursive
     *            if the process should add elements recursively.
     * @param editingContext
     *            the {@link IEditingContext} of the tool.
     * @param diagramContext
     *            the {@link DiagramContext} of the tool.
     * @param selectedNodes
     *            the selected graphical nodes matching the selected semantic elements.
     * @param convertedNodes
     *            the map of all existing node descriptions in the DiagramDescription of this Diagram.
     * @return the given {@link Element}.
     */
    public Element addToExposedElements(Element element, boolean recursive, IEditingContext editingContext, DiagramContext diagramContext, List<Node> selectedNodes,
            Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes) {
        var selectedNode = this.findSelectedNode(element, selectedNodes);
        this.addToExposedElements(element, recursive, editingContext, diagramContext, selectedNode, convertedNodes);
        return element;
    }

    /**
     * Add connected project elements that cannot be rendered inside any selected node.
     *
     * @param elements
     *            the selected semantic elements
     * @param editingContext
     *            the editing context containing project resources
     * @param diagramContext
     *            the diagram to update
     * @param convertedNodes
     *            the converted node descriptions
     * @param selectedNodes
     *            the selected graphical nodes
     * @return the selected elements
     */
    public List<Element> addExistingConnectedElements(List<Element> elements, IEditingContext editingContext, DiagramContext diagramContext,
            List<Node> selectedNodes, Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes) {
        if (editingContext instanceof IEMFEditingContext emfEditingContext) {
            var resourceSet = emfEditingContext.getDomain().getResourceSet();
            var candidates = this.getConnectedElements(new LinkedHashSet<>(elements), resourceSet);
            var filter = new ConnectedElementRepresentationFilter(this.siriusWebCoreServices.objectSearchService(), editingContext, diagramContext, convertedNodes);
            var referenceNodes = selectedNodes.stream().map(filter::getReferenceNode).distinct().toList();
            candidates.removeIf(candidate -> referenceNodes.stream().anyMatch(node -> filter.canRenderInside(candidate, node)));
            for (Element connectedElement : candidates) {
                this.expose(connectedElement, editingContext, diagramContext, null, convertedNodes);
            }
        }
        return elements;
    }

    /**
     * Find exposable project elements connected in either direction, excluding the selected element.
     *
     * @param elements
     *            the selected elements
     * @param resourceSet
     *            the project resources
     * @return the distinct connected elements
     */
    private Set<Element> getConnectedElements(Set<Element> elements, ResourceSet resourceSet) {
        var connectedElements = new LinkedHashSet<Element>();
        var edgeEndpointsSwitch = new GeneralViewEdgeEndpointsSwitch();
        // ponytail: scan the project for each invocation; add an endpoint index only if profiling requires it.
        for (Element candidate : this.getProjectElements(resourceSet)) {
            var endpoints = edgeEndpointsSwitch.doSwitch(candidate);
            if (endpoints.sources().stream().anyMatch(elements::contains)) {
                connectedElements.addAll(endpoints.targets());
            }
            if (endpoints.targets().stream().anyMatch(elements::contains)) {
                connectedElements.addAll(endpoints.sources());
            }
            if (candidate instanceof Usage usage && (usage.getOwningUsage() != null || usage.getOwner() instanceof Definition)) {
                if (elements.contains(usage.getOwner())) {
                    connectedElements.add(usage);
                }
                if (elements.contains(usage)) {
                    connectedElements.add(usage.getOwner());
                }
            }
        }
        connectedElements.removeAll(elements);
        connectedElements.removeIf(candidate -> !this.isProjectElement(candidate, resourceSet));
        return connectedElements;
    }

    /**
     * Collect semantic elements from project resources, excluding standard libraries.
     *
     * @param resourceSet
     *            the resources to inspect
     * @return the distinct project elements
     */
    private Set<Element> getProjectElements(ResourceSet resourceSet) {
        var elements = new LinkedHashSet<Element>();
        for (Resource resource : resourceSet.getResources()) {
            if (this.isProjectResource(resource, resourceSet)) {
                var contents = resource.getAllContents();
                while (contents.hasNext()) {
                    EObject content = contents.next();
                    if (content instanceof Element projectElement) {
                        elements.add(projectElement);
                    }
                }
                resource.getContents().stream().filter(Element.class::isInstance).map(Element.class::cast).forEach(elements::add);
            }
        }
        return elements;
    }

    /**
     * Check whether an element is resolved, exposable and contained in a project resource.
     *
     * @param element
     *            the candidate element
     * @param resourceSet
     *            the project resources
     * @return whether the element can be exposed
     */
    private boolean isProjectElement(Element element, ResourceSet resourceSet) {
        return !element.eIsProxy() && this.isProjectResource(element.eResource(), resourceSet) && this.modelQueryElementService.isExposable(element);
    }

    /**
     * Check whether a resource belongs to the project and is not a standard library.
     *
     * @param resource
     *            the candidate resource, possibly null
     * @param resourceSet
     *            the project resources
     * @return whether the resource is a project resource
     */
    private boolean isProjectResource(Resource resource, ResourceSet resourceSet) {
        return resource != null && resourceSet.getResources().contains(resource) && !ElementUtil.isStandardLibraryResource(resource);
    }


    private Node findSelectedNode(Element element, List<Node> selectedNodes) {
        if (selectedNodes == null) {
            return null;
        }
        var elementId = this.siriusWebCoreServices.identityService().getId(element);
        return selectedNodes.stream()
                .filter(selectedNode -> Objects.equals(selectedNode.getTargetObjectId(), elementId))
                .findFirst()
                .orElse(null);
    }

    /**
     * Remove the given Element from the exposedElements reference of the {@link ViewUsage} that is the target of the
     * given {@link DiagramContext}. Also removes potential children that are sub-nodes of the given selectedNode
     * corresponding to the given Element.
     *
     * @param element
     *            the current context of the service.
     * @param selectedNode
     *            the selectedNode corresponding to the given Element
     * @param editingContext
     *            the given {@link IEditingContext} in which this service has been called.
     * @param diagramContext
     *            the given {@link DiagramContext}.
     * @return always <code>true</code>.
     */
    public boolean removeFromExposedElements(Element element, Node selectedNode, IEditingContext editingContext, DiagramContext diagramContext) {
        var optDiagramTargetObject = this.siriusWebCoreServices.objectSearchService().getObject(editingContext, diagramContext.diagram().getTargetObjectId());
        if (optDiagramTargetObject.isPresent()) {
            var diagramTargetObject = optDiagramTargetObject.get();
            if (diagramTargetObject instanceof ViewUsage viewUsage) {
                var exposed = viewUsage.getOwnedImport().stream()
                        .filter(Expose.class::isInstance)
                        .map(Expose.class::cast)
                        .toList();
                this.deleteExpose(exposed, element);
                // remove potential children that are sub-nodes of the given selectedNode
                this.removeFromExposedElements(selectedNode, editingContext, exposed);
            }
        }
        return true;
    }


    /**
     * Remove the given Elements from the exposedElements reference of the {@link ViewUsage} that is the target of the
     * given {@link DiagramContext}. Also removes potential children that are sub-nodes of the given selectedNodes
     * corresponding to the given Elements.
     *
     * @param elements
     *            the current context of the service.
     * @param selectedNodes
     *            the selectedNodes corresponding to the given Elements
     * @param editingContext
     *            the given {@link IEditingContext} in which this service has been called.
     * @param diagramContext
     *            the given {@link DiagramContext}.
     * @return always <code>true</code>.
     */
    public boolean removeListFromExposedElements(List<Element> elements, List<Node> selectedNodes, IEditingContext editingContext, DiagramContext diagramContext) {
        for (Element element : elements) {
            this.removeFromExposedElements(element, this.findSelectedNode(element, selectedNodes), editingContext, diagramContext);
        }
        return true;
    }

    /**
     * Returns the elements contained by {@code parentElement} that should be rendered.
     * <p>
     * This method is typically used by
     * {@link #addToExposedElements(Element, boolean, IEditingContext, DiagramContext, Node, Map)} to navigate the model
     * and find the elements to display.
     * </p>
     *
     * @param parentElement
     *            the parent element
     * @param recursive
     *            the method should search for unsynchronized elements recursively
     * @return the list of contained elements that should be rendered
     */
    private Set<Element> getChildElementsToRender(Element parentElement, boolean recursive) {
        var contents = new LinkedHashSet<Element>();
        Set<Element> childElements = new LinkedHashSet<>();
        if (parentElement instanceof ActionUsage || parentElement instanceof PartUsage) {
            // ActionUsage and PartUsage can contain Membership referencing actions from the standard library (start and
            // done). We want to retrieve these membership as part of the child elements to render (e.g. to display them
            // as part of an addExistingElement service).
            Usage usage = (Usage) parentElement;
            childElements.addAll(usage.getNestedUsage());
            childElements.addAll(this.utilService.collectSuccessionSourceAndTarget(usage));
        } else if (parentElement instanceof ActionDefinition || parentElement instanceof PartDefinition) {
            Definition definition = (Definition) parentElement;
            childElements.addAll(definition.getOwnedUsage());
            childElements.addAll(this.utilService.collectSuccessionSourceAndTarget(definition));
        } else if (parentElement instanceof Usage usage) {
            childElements.addAll(usage.getNestedUsage());
        } else if (parentElement instanceof Definition definition) {
            childElements.addAll(definition.getOwnedUsage());
        } else if (parentElement instanceof Namespace np) {
            childElements.addAll(np.getOwnedMember());
            childElements.addAll(np.getOwnedImport());
        }
        contents.addAll(childElements);
        if (recursive) {
            childElements.forEach(child -> {
                Set<Element> childElementsToRender = this.getChildElementsToRender(child, true);
                childElementsToRender.removeIf(elt -> !this.utilService.isUnsynchronized(elt));
                contents.addAll(childElementsToRender);
            });
        }
        return contents;
    }

    /**
     * Handle unsynchronized nodes.
     *
     * @param element
     *            the given {@link Element}.
     * @param parentElement
     *            the parent element of the given {@link Element}.
     * @param editingContext
     *            the {@link IEditingContext} of the tool. It corresponds to a variable accessible from the variable
     *            manager.
     * @param diagramContext
     *            the {@link DiagramContext} of the tool. It corresponds to a variable accessible from the variable
     *            manager.
     * @param selectedNode
     *            the selected node on which the service has been called (may be null if the tool has been called from
     *            the diagram). It corresponds to a variable accessible from the variable manager.
     * @param convertedNodes
     *            the map of all existing node descriptions in the DiagramDescription of this Diagram. It corresponds to
     *            a variable accessible from the variable manager.
     */
    private void handleUnsynchronizedElement(Element element, Element parentElement, IEditingContext editingContext, DiagramContext diagramContext, Node selectedNode,
            Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes) {
        if (selectedNode == null) {
            this.diagramMutationElementService.createView(element, editingContext, diagramContext, selectedNode, convertedNodes);
        } else if (element instanceof Documentation && (parentElement instanceof Package || parentElement instanceof NamespaceImport || parentElement instanceof ViewUsage)) {
            var parentNode = new NodeFinder(diagramContext.diagram()).getParent(selectedNode);
            this.diagramMutationElementService.createView(element, editingContext, diagramContext, parentNode, convertedNodes);
        } else if (element instanceof Comment && !(element instanceof Documentation)) {
            var parentNode = new NodeFinder(diagramContext.diagram()).getParent(selectedNode);
            this.diagramMutationElementService.createView(element, editingContext, diagramContext, parentNode, convertedNodes);
        } else if (element instanceof TextualRepresentation) {
            var parentNode = new NodeFinder(diagramContext.diagram()).getParent(selectedNode);
            this.diagramMutationElementService.createView(element, editingContext, diagramContext, parentNode, convertedNodes);
        } else {
            if (selectedNode.getStyle().getChildrenLayoutStrategy() instanceof ListLayoutStrategy) {
                for (Node compartmentNode : selectedNode.getChildNodes()) {
                    var compartmentNodeDescription = convertedNodes.values().stream()
                            .filter(nd -> Objects.equals(nd.getId(), compartmentNode.getDescriptionId()))
                            .findFirst()
                            .orElse(null);
                    var candidates = this.nodeDescriptionService.getChildNodeDescriptionsForRendering(element, parentElement, List.of(compartmentNodeDescription), convertedNodes, editingContext,
                            diagramContext);
                    for (NodeDescription candidate : candidates) {
                        if (candidate.getSynchronizationPolicy().equals(SynchronizationPolicy.UNSYNCHRONIZED)) {
                            this.diagramMutationElementService.createView(element, compartmentNode.getId(), candidate.getId(), editingContext, diagramContext, NodeContainmentKind.CHILD_NODE);
                        }
                    }
                }
            } else {
                // The parent doesn't have compartments, we want to add elements directly inside it if possible.
                // This is for example the case with Package elements.
                this.diagramMutationElementService.getChildNodeDescriptionIdForRendering(element, editingContext, diagramContext, selectedNode, convertedNodes)
                        .ifPresent(descriptionId -> {
                            this.diagramMutationElementService.createView(element, editingContext, diagramContext, selectedNode, convertedNodes);
                        });
            }
        }
    }

    private void removeFromExposedElements(Node currentNode, IEditingContext editingContext, List<Expose> exposed) {
        List<Node> childNodes = currentNode.getChildNodes();
        for (Node childNode : childNodes) {
            this.siriusWebCoreServices.objectSearchService().getObject(editingContext, childNode.getTargetObjectId()).ifPresent(childElt -> {
                this.deleteExpose(exposed, childElt);
            });
            this.removeFromExposedElements(childNode, editingContext, exposed);
        }
    }

    private void deleteExpose(List<Expose> exposed, Object exposedElement) {
        for (Expose expose : exposed) {
            if (Objects.equals(exposedElement, expose.getImportedElement())) {
                this.deleteService.deleteFromModel(expose);
            }
        }
    }

    private void hideNodeIfVisibleCompartmentCouldHostTheFutureNode(Element element, IEditingContext editingContext, DiagramContext diagramContext, Node selectedNode,
            Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes) {
        // If the creation tool was executed from a compartment, we're looking for sibling from the parent node of the compartment
        // We're comparing the targetObjectId of the selected node and its parent in order to know if we're on the same semantic element
        var referenceParent = selectedNode;
        var selectedNodeTargetObjectId = selectedNode.getTargetObjectId();
        var nullableParentNode = new NodeFinder(diagramContext.diagram()).getParent(selectedNode);
        if (nullableParentNode instanceof Node parentNode) {
            var parentTargetObjectId = parentNode.getTargetObjectId();
            if (parentTargetObjectId.equals(selectedNodeTargetObjectId)) {
                referenceParent = parentNode;
            }
        }
        // 1- get visible compartments of selected node
        // 2- get visible compartments that could host the future node
        // 3- if a visible compartment could host the future node, or it is a control node, then hide the tree node
        List<Node> visibleCompartments = referenceParent.getChildNodes().stream().filter(n -> n.getState().equals(ViewModifier.Normal)).toList();
        boolean shouldHide = element instanceof ControlNode;
        if (!shouldHide) {
            for (Node visibleCompartment : visibleCompartments) {
                Optional<String> childNodeDescriptionIdForRendering = this.diagramMutationElementService.getChildNodeDescriptionIdForRendering(element, editingContext, diagramContext, visibleCompartment,
                        convertedNodes);
                if (childNodeDescriptionIdForRendering.isPresent()) {
                    shouldHide = true;
                    break;
                }
            }
        }
        if (shouldHide) {
            var parentId = this.diagramQueryElementService.getGraphicalParentId(diagramContext, referenceParent);
            var descriptionId = this.diagramQueryElementService.getNodeDescriptionId(element, diagramContext.diagram(), editingContext);
            if (parentId != null && descriptionId.isPresent()) {
                var nodeId = new NodeIdProvider().getNodeId(parentId,
                        descriptionId.get(),
                        NodeContainmentKind.CHILD_NODE,
                        this.siriusWebCoreServices.identityService().getId(element));
                diagramContext.diagramEvents().add(new HideDiagramElementEvent(Set.of(nodeId), true));
            }
        }
    }

    private void hideNodeIfBorderNodeCouldHostTheFutureNode(Element element, IEditingContext editingContext, DiagramContext diagramContext, Node selectedNode,
            Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes) {
        // 1- get border nodes descriptions that could host the future node
        // 2- if a border nodes description could host the future node, then hide the tree node
        boolean borderNodeDecriptionCouldHostTheFutureNode = false;
        var borderNodeDescriptionIdForRendering = this.diagramMutationElementService.getBorderNodeDescriptionIdForRendering(element, editingContext, diagramContext, selectedNode,
                convertedNodes);
        // Child nodes are composed of compartment nodes and border nodes but compartment nodes are not appropriate
        // candidates, so only border nodes are remaining.
        if (borderNodeDescriptionIdForRendering.isPresent()) {
            borderNodeDecriptionCouldHostTheFutureNode = true;
        }
        if (borderNodeDecriptionCouldHostTheFutureNode) {
            var parentId = this.diagramQueryElementService.getGraphicalParentId(diagramContext, selectedNode);
            var descriptionId = this.diagramQueryElementService.getNodeDescriptionId(element, diagramContext.diagram(), editingContext);
            if (parentId != null && descriptionId.isPresent()) {
                var nodeId = new NodeIdProvider().getNodeId(parentId,
                        descriptionId.get(),
                        NodeContainmentKind.CHILD_NODE,
                        this.siriusWebCoreServices.identityService().getId(element));
                diagramContext.diagramEvents().add(new HideDiagramElementEvent(Set.of(nodeId), true));
            }
        }
    }

    private void hideNodeIfNestedIsDefault(Element element, IEditingContext editingContext, DiagramContext diagramContext, Node selectedNode,
            Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes) {
        if (element instanceof AttributeUsage || element instanceof PortUsage || this.isItemNotContainedByAction(element) || this.metamodelQueryElementService.isSubject(element)) {
            boolean compartmentOrBorderThatCouldHostTheFutureNode = false;
            for (Node childNode : selectedNode.getChildNodes()) {
                Optional<String> childNodeDescriptionIdForRendering = this.diagramMutationElementService.getChildNodeDescriptionIdForRendering(element, editingContext, diagramContext, childNode,
                        convertedNodes);
                if (childNodeDescriptionIdForRendering.isPresent()) {
                    compartmentOrBorderThatCouldHostTheFutureNode = true;
                    break;
                }
            }
            if (compartmentOrBorderThatCouldHostTheFutureNode) {
                var parentId = this.diagramQueryElementService.getGraphicalParentId(diagramContext, selectedNode);
                var descriptionId = this.diagramQueryElementService.getNodeDescriptionId(element, diagramContext.diagram(), editingContext);
                if (parentId != null && descriptionId.isPresent()) {
                    var nodeId = new NodeIdProvider().getNodeId(parentId,
                            descriptionId.get(),
                            NodeContainmentKind.CHILD_NODE,
                            this.siriusWebCoreServices.identityService().getId(element));
                    diagramContext.diagramEvents().add(new HideDiagramElementEvent(Set.of(nodeId), true));
                }
            }
        }
    }

    private void hideNodeIfHasReferenceSubset(Element element, IEditingContext editingContext, DiagramContext diagramContext, Node selectedNode, Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes) {
        var owningMembership = element.getOwningMembership();
        if (owningMembership.eClass().equals(SysmlPackage.eINSTANCE.getRequirementConstraintMembership())) {
            var requirementConstraintMembership = (RequirementConstraintMembership) owningMembership;
            if (requirementConstraintMembership.getReferencedConstraint() != requirementConstraintMembership.getOwnedConstraint() && requirementConstraintMembership.getOwnedConstraint() == element) {
                var parentId = this.diagramQueryElementService.getGraphicalParentId(diagramContext, selectedNode);
                var descriptionId = this.diagramQueryElementService.getNodeDescriptionId(element, diagramContext.diagram(), editingContext);
                if (parentId != null && descriptionId.isPresent()) {
                    var nodeId = new NodeIdProvider().getNodeId(parentId,
                            descriptionId.get(),
                            NodeContainmentKind.CHILD_NODE,
                            this.siriusWebCoreServices.identityService().getId(element));
                    diagramContext.diagramEvents().add(new HideDiagramElementEvent(Set.of(nodeId), true));
                }
            }
        }
    }

    private boolean isItemNotContainedByAction(Element element) {
        boolean isItemNotContainedByAction = false;
        if (Objects.equals(SysmlPackage.eINSTANCE.getItemUsage(), element.eClass())) {
            var owner = element.getOwner();
            if (owner instanceof ActionUsage || owner instanceof ActionDefinition) {
                isItemNotContainedByAction = false;
            } else {
                isItemNotContainedByAction = true;
            }
        }
        return isItemNotContainedByAction;
    }

    /**
     * Check if the given {@link Element} is a {@link ViewUsage} and is exposed in the given {@link ViewUsage}, directly
     * or indirectly (in other words expose in a ViewUsage exposed by this ViewUsage, recursively).
     *
     * @param viewUsage
     *            the given {@link ViewUsage}
     * @param element
     *            the given {@link Element}
     * @param alreadyVisited
     *            a list of already visited {@link ViewUsage} to avoid infinite loops.
     * @return <code>true</code> if the given {@link Element} is a {@link ViewUsage} and is exposed in the given
     *         {@link ViewUsage} directly or indirectly.
     */
    private boolean exposeItself(ViewUsage viewUsage, Element element, Set<ViewUsage> alreadyVisited) {
        boolean exposeItself = false;
        if (element instanceof ViewUsage viewUsageToExpose && !alreadyVisited.contains(viewUsage)) {
            var exposedElements = viewUsageToExpose.getExposedElement();
            if (exposedElements.contains(viewUsage)) {
                exposeItself = true;
            } else {
                for (Element exposedElement : exposedElements) {
                    if (exposedElement instanceof ViewUsage exposedViewUsage) {
                        alreadyVisited.add(viewUsage);
                        boolean exposedElementExposeItself = this.exposeItself(exposedViewUsage, element, alreadyVisited);
                        if (exposedElementExposeItself) {
                            exposeItself = true;
                            break;
                        }
                    }
                }
            }
        }
        return exposeItself;
    }
}
