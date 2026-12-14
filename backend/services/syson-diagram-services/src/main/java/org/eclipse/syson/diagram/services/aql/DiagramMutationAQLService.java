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
package org.eclipse.syson.diagram.services.aql;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.eclipse.sirius.components.collaborative.diagrams.DiagramContext;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.diagrams.Diagram;
import org.eclipse.sirius.components.diagrams.Node;
import org.eclipse.sirius.components.diagrams.description.NodeDescription;
import org.eclipse.syson.diagram.services.DiagramMutationCompartmentService;
import org.eclipse.syson.diagram.services.DiagramMutationDiagramService;
import org.eclipse.syson.diagram.services.DiagramMutationDndService;
import org.eclipse.syson.diagram.services.DiagramMutationElementService;
import org.eclipse.syson.diagram.services.DiagramMutationExposeService;
import org.eclipse.syson.diagram.services.DiagramMutationLabelService;
import org.eclipse.syson.diagram.services.DiagramMutationToolService;
import org.eclipse.syson.sysml.AcceptActionUsage;
import org.eclipse.syson.sysml.ActionUsage;
import org.eclipse.syson.sysml.AllocationUsage;
import org.eclipse.syson.sysml.BindingConnectorAsUsage;
import org.eclipse.syson.sysml.ConnectionDefinition;
import org.eclipse.syson.sysml.ConnectionUsage;
import org.eclipse.syson.sysml.Connector;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Feature;
import org.eclipse.syson.sysml.FlowUsage;
import org.eclipse.syson.sysml.IncludeUseCaseUsage;
import org.eclipse.syson.sysml.InterfaceDefinition;
import org.eclipse.syson.sysml.InterfaceUsage;
import org.eclipse.syson.sysml.Namespace;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.PortUsage;
import org.eclipse.syson.sysml.RequirementUsage;
import org.eclipse.syson.sysml.SatisfyRequirementUsage;
import org.eclipse.syson.sysml.StateUsage;
import org.eclipse.syson.sysml.SuccessionAsUsage;
import org.eclipse.syson.sysml.TransitionUsage;
import org.eclipse.syson.sysml.Type;
import org.eclipse.syson.sysml.Usage;
import org.eclipse.syson.sysml.UseCaseUsage;
import org.eclipse.syson.util.SysONRepresentationDescriptionIdentifiers;

/**
 * Entry point for all diagram-related services doing mutations in diagrams and called by AQL expressions in diagram
 * descriptions. This class is not a @Service class but act as it was, because it is called by IJavaServiceProvider.
 *
 * @author arichard
 */
public class DiagramMutationAQLService {

    private final DiagramMutationDndService diagramMutationDndService;

    private final DiagramMutationElementService diagramMutationElementService;

    private final DiagramMutationExposeService diagramMutationExposeService;

    private final DiagramMutationLabelService diagramMutationLabelService;

    private final DiagramMutationDiagramService diagramMutationDiagramService;

    private final DiagramMutationCompartmentService diagramMutationCompartmentService;

    private final DiagramMutationToolService diagramMutationToolService;

    /**
     * Creates a new diagram mutation AQL service.
     *
     * @param diagramMutationDndService
     *            the diagram drag and drop mutation service
     * @param diagramMutationElementService
     *            the diagram element mutation service
     * @param diagramMutationExposeService
     *            the diagram exposed element mutation service
     * @param diagramMutationLabelService
     *            the diagram label mutation service
     * @param diagramMutationDiagramService
     *            the diagram mutation service
     * @param diagramMutationCompartmentService
     *            the diagram compartment mutation service
     * @param diagramMutationToolService
     *            the diagram tool mutation service
     */
    public DiagramMutationAQLService(DiagramMutationDndService diagramMutationDndService, DiagramMutationElementService diagramMutationElementService,
            DiagramMutationExposeService diagramMutationExposeService, DiagramMutationLabelService diagramMutationLabelService, DiagramMutationDiagramService diagramMutationDiagramService,
            DiagramMutationCompartmentService diagramMutationCompartmentService, DiagramMutationToolService diagramMutationToolService) {
        this.diagramMutationDndService = Objects.requireNonNull(diagramMutationDndService);
        this.diagramMutationElementService = Objects.requireNonNull(diagramMutationElementService);
        this.diagramMutationExposeService = Objects.requireNonNull(diagramMutationExposeService);
        this.diagramMutationLabelService = Objects.requireNonNull(diagramMutationLabelService);
        this.diagramMutationDiagramService = Objects.requireNonNull(diagramMutationDiagramService);
        this.diagramMutationCompartmentService = Objects.requireNonNull(diagramMutationCompartmentService);
        this.diagramMutationToolService = Objects.requireNonNull(diagramMutationToolService);
    }

    /**
     * {@link DiagramMutationExposeService#addToExposedElements(Element, boolean, IEditingContext, DiagramContext, Node, Map)}.
     */
    public Element addToExposedElements(Element element, boolean recursive, IEditingContext editingContext, DiagramContext diagramContext, Node selectedNode,
            Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes) {
        return this.diagramMutationExposeService.addToExposedElements(element, recursive, editingContext, diagramContext, selectedNode, convertedNodes);
    }

    /**
     * {@link DiagramMutationExposeService#addExistingConnectedElements(List, IEditingContext, DiagramContext, List, Map)}.
     *
     * @param elements
     *            the selected semantic elements
     * @param editingContext
     *            the project editing context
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
        return this.diagramMutationExposeService.addExistingConnectedElements(elements, editingContext, diagramContext, selectedNodes, convertedNodes);
    }

    /**
     * {@link DiagramMutationExposeService#addToExposedElements(Element, boolean, IEditingContext, DiagramContext, List, Map)}.
     */
    public Element addToExposedElements(Element element, boolean recursive, IEditingContext editingContext, DiagramContext diagramContext, List<Node> selectedNodes,
            Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes) {
        return this.diagramMutationExposeService.addToExposedElements(element, recursive, editingContext, diagramContext, selectedNodes, convertedNodes);
    }

    /**
     * {@link DiagramMutationToolService#becomeNestedUsage(Usage, Element)}.
     */
    public Usage becomeNestedUsage(Usage usage, Element newContainer) {
        return this.diagramMutationToolService.becomeNestedUsage(usage, newContainer);
    }

    /**
     * {@link DiagramMutationToolService#becomeObjectiveRequirement(RequirementUsage, Element)}.
     */
    public RequirementUsage becomeObjectiveRequirement(RequirementUsage requirement, Element newContainer) {
        return this.diagramMutationToolService.becomeObjectiveRequirement(requirement, newContainer);
    }

    /**
     * {@link DiagramMutationToolService#createAcceptAction(Element)}.
     */
    public Element createAcceptAction(Element ownerElement) {
        return this.diagramMutationToolService.createAcceptAction(ownerElement);
    }

    /**
     * {@link DiagramMutationToolService#createAcceptActionPayload(AcceptActionUsage, String, Element)}.
     */
    public Element createAcceptActionPayload(AcceptActionUsage self, String payloadEClassName, Element selectedObject) {
        return this.diagramMutationToolService.createAcceptActionPayload(self, payloadEClassName, selectedObject);
    }

    /**
     * {@link DiagramMutationToolService#createAcceptActionReceiver(AcceptActionUsage, PortUsage)}.
     */
    public Element createAcceptActionReceiver(AcceptActionUsage self, PortUsage selectedObject) {
        return this.diagramMutationToolService.createAcceptActionReceiver(self, selectedObject);
    }

    /**
     * {@link DiagramMutationToolService#addDoneAction(Element)}.
     */
    public ActionUsage addDoneAction(Element ownerElement) {
        return this.diagramMutationToolService.addDoneAction(ownerElement);
    }

    /**
     * {@link DiagramMutationToolService#addDoneState(Element)}.
     */
    public ActionUsage addDoneState(Element ownerElement) {
        return this.diagramMutationToolService.addDoneState(ownerElement);
    }

    /**
     * {@link DiagramMutationToolService#addStartAction(Element)}.
     */
    public ActionUsage addStartAction(Element ownerElement) {
        return this.diagramMutationToolService.addStartAction(ownerElement);
    }

    /**
     * {@link DiagramMutationToolService#addStartState(Element)}.
     */
    public ActionUsage addStartState(Element ownerElement) {
        return this.diagramMutationToolService.addStartState(ownerElement);
    }

    /**
     * {@link DiagramMutationElementService#createBindingConnectorAsUsage(Feature, Feature, Node, Node, IEditingContext, DiagramContext)}.
     */
    public BindingConnectorAsUsage createBindingConnectorAsUsage(Feature source, Feature target, Node sourceNode, Node targetNode, IEditingContext editingContext,
            DiagramContext diagramContext) {
        return this.diagramMutationElementService.createBindingConnectorAsUsage(source, target, sourceNode, targetNode, editingContext, diagramContext);
    }

    /**
     * {@link DiagramMutationElementService#createChildState(Element, IEditingContext, DiagramContext, Node, Map, boolean, boolean)}.
     */
    public StateUsage createChildState(Element parentState, IEditingContext editingContext, DiagramContext diagramContext, Node selectedNode,
            Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes, boolean isParallel, boolean isExhibit) {
        return this.diagramMutationElementService.createChildState(parentState, editingContext, diagramContext, selectedNode, convertedNodes, isParallel, isExhibit);
    }

    /**
     * {@link DiagramMutationElementService#createConnectionUsage(Usage, Usage, Node, Node, IEditingContext, DiagramContext)}.
     */
    public ConnectionUsage createConnectionUsage(Usage connectionSource, Usage connectionTarget, Node sourceNode, Node targetNode, IEditingContext editingContext,
            DiagramContext diagramContext) {
        return this.diagramMutationElementService.createConnectionUsage(connectionSource, connectionTarget, sourceNode, targetNode, editingContext, diagramContext);
    }

    /**
     * {@link DiagramMutationDiagramService#createDiagram(Element, IEditingContext, String)}.
     */
    public Element createDiagram(Element element, IEditingContext editingContext) {
        return this.diagramMutationDiagramService.createDiagram(element, editingContext, SysONRepresentationDescriptionIdentifiers.GENERAL_VIEW_DIAGRAM_DESCRIPTION_ID);
    }

    /**
     * {@link DiagramMutationToolService#createActionParameter(Element, String)}.
     */
    public Element createActionParameter(Element self, String direction) {
        return this.diagramMutationToolService.createActionParameter(self, direction);
    }

    /**
     * {@link DiagramMutationElementService#createAllocateEdge(Element, Element, Node, IEditingContext, org.eclipse.sirius.components.collaborative.diagrams.api.IDiagramService)}.
     */
    public Element createAllocateEdge(Element source, Element target, Node sourceNode, IEditingContext editingContext,
            org.eclipse.sirius.components.collaborative.diagrams.api.IDiagramService diagramService) {
        return this.diagramMutationElementService.createAllocateEdge(source, target, sourceNode, editingContext, diagramService);
    }

    /**
     * {@link DiagramMutationToolService#createAssignmentAction(Element)}.
     */
    public Element createAssignmentAction(Element ownerElement) {
        return this.diagramMutationToolService.createAssignmentAction(ownerElement);
    }

    /**
     * {@link DiagramMutationToolService#createCompartmentItem(Element, String)}.
     */
    public Element createCompartmentItem(Element element, String eReferenceName) {
        return this.diagramMutationToolService.createCompartmentItem(element, eReferenceName);
    }

    /**
     * {@link DiagramMutationToolService#createCompartmentItemWithDirection(Element, String, String)}.
     */
    public Element createCompartmentItemWithDirection(Element element, String eReferenceName, String directionLiteral) {
        return this.diagramMutationToolService.createCompartmentItemWithDirection(element, eReferenceName, directionLiteral);
    }

    /**
     * {@link DiagramMutationToolService#createConnectionDefinitionEnd(ConnectionDefinition)}.
     */
    public Element createConnectionDefinitionEnd(ConnectionDefinition self) {
        return this.diagramMutationToolService.createConnectionDefinitionEnd(self);
    }

    /**
     * {@link DiagramMutationToolService#createDecisionAction(Element)}.
     */
    public Element createDecisionAction(Element ownerElement) {
        return this.diagramMutationToolService.createDecisionAction(ownerElement);
    }

    /**
     * {@link DiagramMutationElementService#createFlowUsage(Feature, Feature, Node, Node, IEditingContext, DiagramContext)}.
     */
    public FlowUsage createFlowUsage(Feature source, Feature target, Node sourceNode, Node targetNode, IEditingContext editingContext,
            DiagramContext diagramContext) {
        return this.diagramMutationElementService.createFlowUsage(source, target, sourceNode, targetNode, editingContext, diagramContext);
    }

    /**
     * {@link DiagramMutationToolService#createForkAction(Element)}.
     */
    public Element createForkAction(Element ownerElement) {
        return this.diagramMutationToolService.createForkAction(ownerElement);
    }

    /**
     * {@link DiagramMutationElementService#createFlowUsageWithPayload(ConnectionUsage, Type)}.
     */
    public FlowUsage createFlowUsageWithPayload(ConnectionUsage parent, Type payloadType) {
        return this.diagramMutationElementService.createFlowUsageWithPayload(parent, payloadType);
    }

    /**
     * {@link DiagramMutationElementService#createInterfaceUsage(PortUsage, PortUsage, Node, Node, IEditingContext, DiagramContext)}.
     */
    public InterfaceUsage createInterfaceUsage(PortUsage sourcePort, PortUsage targetPort, Node sourceNode, Node targetNode, IEditingContext editingContext,
            DiagramContext diagramContext) {
        return this.diagramMutationElementService.createInterfaceUsage(sourcePort, targetPort, sourceNode, targetNode, editingContext, diagramContext);
    }

    /**
     * {@link DiagramMutationToolService#createInterfaceDefinitionEnd(InterfaceDefinition)}.
     */
    public Element createInterfaceDefinitionEnd(InterfaceDefinition self) {
        return this.diagramMutationToolService.createInterfaceDefinitionEnd(self);
    }

    /**
     * {@link DiagramMutationElementService#createIncludeUseCaseUsage(UseCaseUsage, UseCaseUsage)}.
     */
    public IncludeUseCaseUsage createIncludeUseCaseUsage(UseCaseUsage source, UseCaseUsage target) {
        return this.diagramMutationElementService.createIncludeUseCaseUsage(source, target);
    }

    /**
     * {@link DiagramMutationToolService#createJoinAction(Element)}.
     */
    public Element createJoinAction(Element ownerElement) {
        return this.diagramMutationToolService.createJoinAction(ownerElement);
    }

    /**
     * {@link DiagramMutationToolService#createMergeAction(Element)}.
     */
    public Element createMergeAction(Element ownerElement) {
        return this.diagramMutationToolService.createMergeAction(ownerElement);
    }

    /**
     * {@link DiagramMutationToolService#createNamespaceImport(Element, Namespace)}.
     */
    public Element createNamespaceImport(Element self, Namespace importedNamespace) {
        return this.diagramMutationToolService.createNamespaceImport(self, importedNamespace);
    }

    /**
     * {@link DiagramMutationToolService#createPartDefinitionAndFeatureTyping(PartUsage)}.
     */
    public Element createPartDefinitionAndFeatureTyping(PartUsage self) {
        return this.diagramMutationToolService.createPartDefinitionAndFeatureTyping(self);
    }

    /**
     * {@link DiagramMutationToolService#createPartUsageAndSubsetting(PartUsage)}.
     */
    public PartUsage createPartUsageAndSubsetting(PartUsage self) {
        return this.diagramMutationToolService.createPartUsageAndSubsetting(self);
    }

    /**
     * {@link DiagramMutationToolService#createPartUsageAsActor(Element, Element)}.
     */
    public Element createPartUsageAsActor(Element self, Element selectedObject) {
        return this.diagramMutationToolService.createPartUsageAsActor(self, selectedObject);
    }

    /**
     * {@link DiagramMutationToolService#createPartUsageAsStakeholder(Element, Element)}.
     */
    public Element createPartUsageAsStakeholder(Element self, Element selectedObject) {
        return this.diagramMutationToolService.createPartUsageAsStakeholder(self, selectedObject);
    }

    /**
     * {@link DiagramMutationToolService#createPerformAction(Element)}.
     */
    public Element createPerformAction(Element ownerElement) {
        return this.diagramMutationToolService.createPerformAction(ownerElement);
    }

    /**
     * {@link DiagramMutationToolService#createReferenceUsageAsSubject(Element, Element)}.
     */
    public Element createReferenceUsageAsSubject(Element self, Element selectedObject) {
        return this.diagramMutationToolService.createReferenceUsageAsSubject(self, selectedObject);
    }

    /**
     * {@link DiagramMutationToolService#createRequirementUsageAsObjectiveRequirement(Element, Element)}.
     */
    public Element createRequirementUsageAsObjectiveRequirement(Element self, Element selectedObject) {
        return this.diagramMutationToolService.createRequirementUsageAsObjectiveRequirement(self, selectedObject);
    }

    /**
     * {@link DiagramMutationToolService#createStateSubaction(Element, ActionUsage, String)}.
     */
    public Element createStateSubaction(Element self, ActionUsage performedAction, String kindLiteral) {
        return this.diagramMutationToolService.createStateSubaction(self, performedAction, kindLiteral);
    }

    /**
     * {@link DiagramMutationToolService#createSubActionUsage(Element)}.
     */
    public ActionUsage createSubActionUsage(Element ownerElement) {
        return this.diagramMutationToolService.createSubActionUsage(ownerElement);
    }

    /**
     * {@link DiagramMutationElementService#createSuccessionEdge(Element, Element, Node, Node, IEditingContext, org.eclipse.sirius.components.collaborative.diagrams.api.IDiagramService)}.
     */
    public Element createSuccessionEdge(Element successionSource, Element successionTarget, Node sourceNode, Node targetNode, IEditingContext editingContext,
            org.eclipse.sirius.components.collaborative.diagrams.api.IDiagramService diagramService) {
        return this.diagramMutationElementService.createSuccessionEdge(successionSource, successionTarget, sourceNode, targetNode, editingContext, diagramService);
    }

    /**
     * {@link DiagramMutationElementService#createTransitionUsage(Feature, Feature, Node, Node, org.eclipse.sirius.components.collaborative.diagrams.api.IDiagramService, IEditingContext)}.
     */
    public Feature createTransitionUsage(Feature sourceUsage, Feature targetUsage, Node source, Node target,
            org.eclipse.sirius.components.collaborative.diagrams.api.IDiagramService diagramService, IEditingContext editingContext) {
        return this.diagramMutationElementService.createTransitionUsage(sourceUsage, targetUsage, source, target, diagramService, editingContext);
    }

    /**
     * {@link DiagramMutationLabelService#directEdit(Element, String)}.
     */
    public Element directEdit(Element element, String newLabel) {
        return this.diagramMutationLabelService.directEdit(element, newLabel);
    }

    /**
     * {@link DiagramMutationLabelService#directEditListItem(Element, String)}.
     */
    public Element directEditListItem(Element element, String newLabel) {
        return this.diagramMutationLabelService.directEditListItem(element, newLabel);
    }

    /**
     * {@link DiagramMutationLabelService#directEditNode(Element, String)}.
     */
    public Element directEditNode(Element element, String newLabel) {
        return this.diagramMutationLabelService.directEditNode(element, newLabel);
    }

    /**
     * {@link DiagramMutationDndService#dropElementFromDiagram(List, List, Element, Node, IEditingContext, DiagramContext, Map)}.
     */
    public Element dropElementFromDiagram(List<Element> droppedElements, List<Node> droppedNodes, Element targetElement, Node targetNode, IEditingContext editingContext, DiagramContext diagramContext,
            Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes) {
        return this.diagramMutationDndService.dropElementFromDiagram(droppedElements, droppedNodes, targetElement, targetNode, editingContext, diagramContext, convertedNodes);
    }

    /**
     * {@link DiagramMutationDndService#dropElementFromDiagramInConstraintCompartment(List, List, Element, Node, IEditingContext, DiagramContext, Map)}.
     */
    public Element dropElementFromDiagramInConstraintCompartment(List<Element> droppedElements, List<Node> droppedNodes, Element targetElement, Node targetNode, IEditingContext editingContext,
            DiagramContext diagramContext, Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes) {
        return this.diagramMutationDndService.dropElementFromDiagramInConstraintCompartment(droppedElements, droppedNodes, targetElement, targetNode, editingContext, diagramContext,
                convertedNodes);
    }

    /**
     * {@link DiagramMutationDndService#dropElementFromDiagramInRequirementAssumeConstraintCompartment(List, List, Element, Node, IEditingContext, DiagramContext, Map)}.
     */
    public Element dropElementFromDiagramInRequirementAssumeConstraintCompartment(List<Element> droppedElements, List<Node> droppedNodes, Element targetElement, Node targetNode, IEditingContext editingContext,
            DiagramContext diagramContext, Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes) {
        return this.diagramMutationDndService.dropElementFromDiagramInRequirementAssumeConstraintCompartment(droppedElements, droppedNodes, targetElement, targetNode, editingContext,
                diagramContext,
                convertedNodes);
    }

    /**
     * {@link DiagramMutationDndService#dropElementFromDiagramInRequirementRequireConstraintCompartment(List, List, Element, Node, IEditingContext, DiagramContext, Map)}.
     */
    public Element dropElementFromDiagramInRequirementRequireConstraintCompartment(List<Element> droppedElements, List<Node> droppedNodes, Element targetElement, Node targetNode,
            IEditingContext editingContext,
            DiagramContext diagramContext, Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes) {
        return this.diagramMutationDndService.dropElementFromDiagramInRequirementRequireConstraintCompartment(droppedElements, droppedNodes, targetElement, targetNode, editingContext,
                diagramContext,
                convertedNodes);
    }

    /**
     * {@link DiagramMutationDndService#dropElementFromExplorer(Element, IEditingContext, DiagramContext, Node, Map)}.
     */
    public Element dropElementFromExplorer(Element element, IEditingContext editingContext, DiagramContext diagramContext, Node selectedNode,
            Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes) {
        return this.diagramMutationDndService.dropElementFromExplorer(element, editingContext, diagramContext, selectedNode, convertedNodes);
    }

    /**
     * {@link DiagramMutationDndService#dropObjectiveRequirementFromDiagram(List, List, Element, Node, IEditingContext, DiagramContext, Map)}.
     */
    public Element dropObjectiveRequirementFromDiagram(List<Element> droppedElements, List<Node> droppedNodes, Element targetElement, Node targetNode, IEditingContext editingContext,
            DiagramContext diagramContext,
            Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes) {
        return this.diagramMutationDndService.dropObjectiveRequirementFromDiagram(droppedElements, droppedNodes, targetElement, targetNode, editingContext, diagramContext, convertedNodes);
    }

    /**
     * {@link DiagramMutationDndService#dropSubjectFromDiagram(List, List, Element, Node, IEditingContext, DiagramContext, Map)}.
     */
    public Element dropSubjectFromDiagram(List<Element> droppedElements, List<Node> droppedNodes, Element targetElement, Node targetNode, IEditingContext editingContext,
            DiagramContext diagramContext,
            Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes) {
        return this.diagramMutationDndService.dropSubjectFromDiagram(droppedElements, droppedNodes, targetElement, targetNode, editingContext, diagramContext, convertedNodes);
    }

    /**
     * {@link DiagramMutationDiagramService#duplicateElementAndExpose(Element, IEditingContext, DiagramContext, List, Map)}.
     */
    public Element duplicateElementAndExpose(Element element, IEditingContext editingContext, DiagramContext diagramContext, List<Node> nodes,
            Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes) {
        return this.diagramMutationDiagramService.duplicateElementAndExpose(element, editingContext, diagramContext, nodes, convertedNodes);
    }

    /**
     * {@link DiagramMutationLabelService#editEdgeCenterLabel(Element, String)}.
     */
    public Element editEdgeCenterLabel(Element element, String newLabel) {
        return this.diagramMutationLabelService.editEdgeCenterLabel(element, newLabel);
    }

    /**
     * {@link DiagramMutationLabelService#editMultiplicityRangeCenterLabel(Element, String)}.
     */
    public Element editMultiplicityRangeCenterLabel(Element element, String newLabel) {
        return this.diagramMutationLabelService.editMultiplicityRangeCenterLabel(element, newLabel);
    }

    /**
     * {@link DiagramMutationExposeService#expose(Element, IEditingContext, DiagramContext, Node, Map)}.
     */
    public Element expose(Element element, IEditingContext editingContext, DiagramContext diagramContext, Node selectedNode,
            Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes) {
        return this.diagramMutationExposeService.expose(element, editingContext, diagramContext, selectedNode, convertedNodes);
    }

    /**
     * {@link DiagramMutationExposeService#hideAncestorNodes(Element, Node, String, IEditingContext, DiagramContext)}.
     */
    public Element hideAncestorNodes(Element element, Node selectedNode, String compartmentLabel, IEditingContext editingContext, DiagramContext diagramContext) {
        return this.diagramMutationExposeService.hideAncestorNodes(element, selectedNode, compartmentLabel, editingContext, diagramContext);
    }

    /**
     * {@link DiagramMutationToolService#moveToClosestContainingPackage(Usage)}.
     */
    public Element moveToClosestContainingPackage(Usage usage) {
        return this.diagramMutationToolService.moveToClosestContainingPackage(usage);
    }

    /**
     * {@link DiagramMutationElementService#reconnectSatisfyRequirementSource(SatisfyRequirementUsage, Element)}.
     */
    public SatisfyRequirementUsage reconnectSatisfyRequirementSource(SatisfyRequirementUsage sru, Element newSource) {
        return this.diagramMutationElementService.reconnectSatisfyRequirementSource(sru, newSource);
    }

    /**
     * {@link DiagramMutationElementService#reconnectSatisfyRequirementTarget(SatisfyRequirementUsage, Element)}.
     */
    public SatisfyRequirementUsage reconnectSatisfyRequirementTarget(SatisfyRequirementUsage sru, Element newTarget) {
        return this.diagramMutationElementService.reconnectSatisfyRequirementTarget(sru, newTarget);
    }

    /**
     * {@link DiagramMutationElementService#reconnectSource(Connector, Feature, Node, Node, IEditingContext, Diagram)}.
     */
    public Connector reconnectSource(Connector connector, Feature newSource, Node newSourceNode, Node targetNode, IEditingContext editingContext,
            Diagram diagram) {
        return this.diagramMutationElementService.reconnectSource(connector, newSource, newSourceNode, targetNode, editingContext, diagram);
    }

    /**
     * {@link DiagramMutationElementService#reconnectSourceAllocateEdge(AllocationUsage, Element)}.
     */
    public Element reconnectSourceAllocateEdge(AllocationUsage allocationUsage, Element newSource) {
        return this.diagramMutationElementService.reconnectSourceAllocateEdge(allocationUsage, newSource);
    }

    /**
     * {@link DiagramMutationElementService#reconnectSourceIncludeUseCaseUsage(IncludeUseCaseUsage, UseCaseUsage)}.
     */
    public IncludeUseCaseUsage reconnectSourceIncludeUseCaseUsage(IncludeUseCaseUsage includeUseCaseUsage, UseCaseUsage newSource) {
        return this.diagramMutationElementService.reconnectSourceIncludeUseCaseUsage(includeUseCaseUsage, newSource);
    }

    /**
     * {@link DiagramMutationToolService#reconnectSourceNestedActorEdge(Element, Element, Element)}.
     */
    public Element reconnectSourceNestedActorEdge(Element self, Element newSource, Element otherEnd) {
        return this.diagramMutationToolService.reconnectSourceNestedActorEdge(self, newSource, otherEnd);
    }

    /**
     * {@link DiagramMutationToolService#reconnectSourceNestedStakeholderEdge(Element, Element, Element)}.
     */
    public Element reconnectSourceNestedStakeholderEdge(Element self, Element newSource, Element otherEnd) {
        return this.diagramMutationToolService.reconnectSourceNestedStakeholderEdge(self, newSource, otherEnd);
    }

    /**
     * {@link DiagramMutationToolService#reconnectSourceNestedSubjectEdge(Element, Element, Element)}.
     */
    public Element reconnectSourceNestedSubjectEdge(Element self, Element newSource, Element otherEnd) {
        return this.diagramMutationToolService.reconnectSourceNestedSubjectEdge(self, newSource, otherEnd);
    }

    /**
     * {@link DiagramMutationElementService#reconnectSourceSuccessionEdge(SuccessionAsUsage, Element, Element)}.
     */
    public Element reconnectSourceSuccessionEdge(SuccessionAsUsage succession, Element oldSource, Element newSource) {
        return this.diagramMutationElementService.reconnectSourceSuccessionEdge(succession, oldSource, newSource);
    }

    /**
     * {@link DiagramMutationElementService#reconnectSourceTransitionEdge(TransitionUsage, ActionUsage)}.
     */
    public TransitionUsage reconnectSourceTransitionEdge(TransitionUsage transition, ActionUsage newSource) {
        return this.diagramMutationElementService.reconnectSourceTransitionEdge(transition, newSource);
    }

    /**
     * {@link DiagramMutationElementService#reconnectTarget(Connector, Feature, Node, Node, IEditingContext, Diagram)}.
     */
    public Connector reconnectTarget(Connector connector, Feature newTarget, Node sourceNode, Node newTargetNode, IEditingContext editingContext,
            Diagram diagram) {
        return this.diagramMutationElementService.reconnectTarget(connector, newTarget, sourceNode, newTargetNode, editingContext, diagram);
    }

    /**
     * {@link DiagramMutationElementService#reconnectTargetAllocateEdge(AllocationUsage, Element)}.
     */
    public Element reconnectTargetAllocateEdge(AllocationUsage allocationUsage, Element newTarget) {
        return this.diagramMutationElementService.reconnectTargetAllocateEdge(allocationUsage, newTarget);
    }

    /**
     * {@link DiagramMutationElementService#reconnectTargetIncludeUseCaseUsage(IncludeUseCaseUsage, UseCaseUsage)}.
     */
    public IncludeUseCaseUsage reconnectTargetIncludeUseCaseUsage(IncludeUseCaseUsage includeUseCaseUsage, UseCaseUsage newTarget) {
        return this.diagramMutationElementService.reconnectTargetIncludeUseCaseUsage(includeUseCaseUsage, newTarget);
    }

    /**
     * {@link DiagramMutationToolService#reconnectTargetNestedActorEdge(Element)}.
     */
    public Element reconnectTargetNestedActorEdge(Element self) {
        return this.diagramMutationToolService.reconnectTargetNestedActorEdge(self);
    }

    /**
     * {@link DiagramMutationElementService#reconnectTargetSuccessionEdge(SuccessionAsUsage, Element, Element)}.
     */
    public Element reconnectTargetSuccessionEdge(SuccessionAsUsage succession, Element oldTarget, Element newTarget) {
        return this.diagramMutationElementService.reconnectTargetSuccessionEdge(succession, oldTarget, newTarget);
    }

    /**
     * {@link DiagramMutationElementService#reconnectTargetTransitionEdge(TransitionUsage, ActionUsage)}.
     */
    public TransitionUsage reconnectTargetTransitionEdge(TransitionUsage transition, ActionUsage newTarget) {
        return this.diagramMutationElementService.reconnectTargetTransitionEdge(transition, newTarget);
    }

    /**
     * {@link DiagramMutationToolService#reconnnectSourceCompositionEdge(Element, Element, Element)}.
     */
    public Element reconnnectSourceCompositionEdge(Element self, Element newSource, Element otherEnd) {
        return this.diagramMutationToolService.reconnnectSourceCompositionEdge(self, newSource, otherEnd);
    }

    /**
     * {@link DiagramMutationToolService#reconnnectTargetAnnotatedEdge(Element, Element)}.
     */
    public Element reconnnectTargetAnnotatedEdge(Element self, Element newTarget) {
        return this.diagramMutationToolService.reconnnectTargetAnnotatedEdge(self, newTarget);
    }

    /**
     * {@link DiagramMutationToolService#reconnnectTargetCompositionEdge(Element, Element, Element, Element)}.
     */
    public Element reconnnectTargetCompositionEdge(Element self, Element oldTarget, Element newTarget, Element otherEnd) {
        return this.diagramMutationToolService.reconnnectTargetCompositionEdge(self, oldTarget, newTarget, otherEnd);
    }

    /**
     * {@link DiagramMutationExposeService#removeFromExposedElements(Element, Node, IEditingContext, DiagramContext)}.
     */
    public boolean removeFromExposedElements(Element element, Node selectedNode, IEditingContext editingContext, DiagramContext diagramContext) {
        return this.diagramMutationExposeService.removeFromExposedElements(element, selectedNode, editingContext, diagramContext);
    }

    /**
     * {@link DiagramMutationExposeService#removeListFromExposedElements(List, List, IEditingContext, DiagramContext)}.
     */
    public boolean removeListFromExposedElements(List<Element> elements, List<Node> selectedNodes, IEditingContext editingContext, DiagramContext diagramContext) {
        return this.diagramMutationExposeService.removeListFromExposedElements(elements, selectedNodes, editingContext, diagramContext);
    }

    /**
     * {@link DiagramMutationCompartmentService#revealCompartment(Node, Element, DiagramContext, IEditingContext, Map)}.
     */
    public Node revealCompartment(Node node, Element targetElement, DiagramContext diagramContext, IEditingContext editingContext,
            Map<org.eclipse.sirius.components.view.diagram.NodeDescription, NodeDescription> convertedNodes) {
        return this.diagramMutationCompartmentService.revealCompartment(node, targetElement, diagramContext, editingContext, convertedNodes);
    }

    /**
     * {@link DiagramMutationElementService#showContentAsNested(Element, Node, IEditingContext, DiagramContext)}.
     */
    public Element showContentAsNested(Element element, Node selectedNode, IEditingContext editingContext, DiagramContext diagramContext) {
        return this.diagramMutationElementService.showContentAsNested(element, selectedNode, editingContext, diagramContext);
    }

    /**
     * {@link DiagramMutationElementService#showContentAsTree(Element, Node, IEditingContext, DiagramContext)}.
     */
    public Element showContentAsTree(Element element, Node selectedNode, IEditingContext editingContext, DiagramContext diagramContext) {
        return this.diagramMutationElementService.showContentAsTree(element, selectedNode, editingContext, diagramContext);
    }

    /**
     * {@link DiagramMutationElementService#viewNodeAs(List, String, IEditingContext, DiagramContext, List)}.
     */
    public Element viewNodeAs(List<Element> elements, String newViewDefinition, IEditingContext editingContext, DiagramContext diagramContext, List<Node> selectedNodes) {
        return this.diagramMutationElementService.viewNodeAs(elements, newViewDefinition, editingContext, diagramContext, selectedNodes);
    }

    /**
     * {@link DiagramMutationToolService#createReferenceUsage(Element, Element)}.
     */
    public Element createReferenceUsage(Element owner, Element usage) {
        return this.diagramMutationToolService.createReferenceUsage(owner, usage);
    }
}
