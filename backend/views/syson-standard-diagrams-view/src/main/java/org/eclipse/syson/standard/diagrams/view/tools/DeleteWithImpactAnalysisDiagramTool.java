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
package org.eclipse.syson.standard.diagrams.view.tools;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.eclipse.sirius.components.collaborative.diagrams.DiagramContext;
import org.eclipse.sirius.components.collaborative.diagrams.api.IDiagramDescriptionService;
import org.eclipse.sirius.components.collaborative.diagrams.api.IDiagramQueryService;
import org.eclipse.sirius.components.collaborative.diagrams.dto.SingleClickOnDiagramElementTool;
import org.eclipse.sirius.components.collaborative.diagrams.dto.ToolVariable;
import org.eclipse.sirius.components.collaborative.diagrams.handlers.InvokeSingleClickOnDiagramElementToolEventHandler;
import org.eclipse.sirius.components.collaborative.diagrams.palette.api.IDiagramPaletteCustomizer;
import org.eclipse.sirius.components.collaborative.diagrams.services.IDeleteFromDiagramService;
import org.eclipse.sirius.components.collaborative.diagrams.services.ISingleClickOnOneDiagramElementHandler;
import org.eclipse.sirius.components.collaborative.dto.KeyBinding;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.core.api.IReadOnlyObjectPredicate;
import org.eclipse.sirius.components.core.api.IRepresentationDescriptionSearchService;
import org.eclipse.sirius.components.diagrams.Diagram;
import org.eclipse.sirius.components.diagrams.Edge;
import org.eclipse.sirius.components.diagrams.IDiagramElement;
import org.eclipse.sirius.components.diagrams.Node;
import org.eclipse.sirius.components.diagrams.description.DiagramDescription;
import org.eclipse.sirius.components.diagrams.description.EdgeDescription;
import org.eclipse.sirius.components.diagrams.description.NodeDescription;
import org.eclipse.sirius.components.palette.dto.IPaletteEntry;
import org.eclipse.sirius.components.palette.dto.ITool;
import org.eclipse.sirius.components.palette.dto.Palette;
import org.eclipse.sirius.components.palette.dto.ToolSection;
import org.eclipse.sirius.components.representations.Failure;
import org.eclipse.sirius.components.representations.IStatus;
import org.eclipse.sirius.components.representations.Success;
import org.eclipse.sirius.components.view.emf.diagram.tools.DeleteOneDiagramElementToolHandler;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.util.SysONRepresentationDescriptionIdentifiers;
import org.springframework.stereotype.Service;

/**
 * Provide semantic deletion with impact analysis on a single SysON diagram element.
 *
 * @author Jerome Gout
 */
@Service
public class DeleteWithImpactAnalysisDiagramTool implements IDiagramPaletteCustomizer, ISingleClickOnOneDiagramElementHandler {

    public static final String TOOL_ID = "deleteWithImpactAnalysis";

    private static final String EDIT_SECTION_ID = "edit-section";

    private final IDiagramQueryService diagramQueryService;

    private final IDiagramDescriptionService diagramDescriptionService;

    private final IRepresentationDescriptionSearchService representationDescriptionSearchService;

    private final IObjectSearchService objectSearchService;

    private final IReadOnlyObjectPredicate readOnlyObjectPredicate;

    private final IDeleteFromDiagramService deleteFromDiagramService;

    public DeleteWithImpactAnalysisDiagramTool(IDiagramQueryService diagramQueryService, IDiagramDescriptionService diagramDescriptionService,
            IRepresentationDescriptionSearchService representationDescriptionSearchService, IObjectSearchService objectSearchService,
            IReadOnlyObjectPredicate readOnlyObjectPredicate, IDeleteFromDiagramService deleteFromDiagramService) {
        this.diagramQueryService = Objects.requireNonNull(diagramQueryService);
        this.diagramDescriptionService = Objects.requireNonNull(diagramDescriptionService);
        this.representationDescriptionSearchService = Objects.requireNonNull(representationDescriptionSearchService);
        this.objectSearchService = Objects.requireNonNull(objectSearchService);
        this.readOnlyObjectPredicate = Objects.requireNonNull(readOnlyObjectPredicate);
        this.deleteFromDiagramService = Objects.requireNonNull(deleteFromDiagramService);
    }

    @Override
    public boolean canHandle(IEditingContext editingContext, Diagram diagram, List<Object> diagramElements) {
        return SysONRepresentationDescriptionIdentifiers.GENERAL_VIEW_DIAGRAM_DESCRIPTION_ID.equals(diagram.getDescriptionId())
                && diagramElements.size() == 1 && diagramElements.get(0) instanceof IDiagramElement;
    }

    @Override
    public Palette customize(IEditingContext editingContext, Diagram diagram, List<Object> diagramElements, Palette palette) {
        IDiagramElement diagramElement = (IDiagramElement) diagramElements.get(0);
        if (this.cannotEdit(editingContext, diagramElement)) {
            return palette;
        }

        return palette.quickAccessTools().stream()
                .filter(SingleClickOnDiagramElementTool.class::isInstance)
                .map(SingleClickOnDiagramElementTool.class::cast)
                .filter(tool -> DeleteOneDiagramElementToolHandler.DELETE_ELEMENT_TOOL_ID.equals(tool.id()))
                .findFirst()
                .map(deleteTool -> this.addImpactAnalysisTool(palette, deleteTool))
                .orElse(palette);
    }

    @Override
    public boolean canHandle(IEditingContext editingContext, DiagramContext diagramContext, String toolId, String diagramElementId) {
        return TOOL_ID.equals(toolId)
                && SysONRepresentationDescriptionIdentifiers.GENERAL_VIEW_DIAGRAM_DESCRIPTION_ID.equals(diagramContext.diagram().getDescriptionId());
    }

    @Override
    public IStatus execute(IEditingContext editingContext, DiagramContext diagramContext, String toolId, String diagramElementId, List<ToolVariable> variables) {
        Diagram diagram = diagramContext.diagram();
        Optional<IDiagramElement> diagramElement = this.diagramQueryService.findNodeById(diagram, diagramElementId)
                .map(IDiagramElement.class::cast)
                .or(() -> this.diagramQueryService.findEdgeById(diagram, diagramElementId).map(IDiagramElement.class::cast));
        if (diagramElement.isEmpty() || this.cannotEdit(editingContext, diagramElement.get()) || !this.hasDeleteHandler(editingContext, diagram, diagramElement.get())) {
            return new Failure("The selected element cannot be deleted.");
        }

        // The impact analysis restores the model. The mutation alone consumes these diagram updates.
        DiagramContext deletionContext = new DiagramContext(diagram);
        IStatus status = this.deleteFromDiagramService.deleteFromDiagram(editingContext, deletionContext, List.of(diagramElementId), variables);
        if (status instanceof Success success) {
            success.getParameters().put(InvokeSingleClickOnDiagramElementToolEventHandler.VIEW_CREATION_REQUESTS, deletionContext.viewCreationRequests());
            success.getParameters().put(InvokeSingleClickOnDiagramElementToolEventHandler.VIEW_DELETION_REQUESTS, deletionContext.viewDeletionRequests());
            success.getParameters().put(InvokeSingleClickOnDiagramElementToolEventHandler.DIAGRAM_EVENTS, deletionContext.diagramEvents());
        }
        return status;
    }

    private Palette addImpactAnalysisTool(Palette palette, SingleClickOnDiagramElementTool deleteTool) {
        KeyBinding shortcut = KeyBinding.newKeyBinding().isAlt(true).key("Delete").build();
        SingleClickOnDiagramElementTool quickAccessTool = this.createImpactAnalysisTool(deleteTool, List.of(shortcut));
        // The diagram resolves keyboard shortcuts across both palette locations.
        SingleClickOnDiagramElementTool editTool = this.createImpactAnalysisTool(deleteTool, List.of());

        List<ITool> quickAccessTools = new ArrayList<>(palette.quickAccessTools());
        quickAccessTools.add(quickAccessTools.indexOf(deleteTool) + 1, quickAccessTool);
        List<IPaletteEntry> entries = palette.paletteEntries().stream()
                .map(entry -> {
                    if (entry instanceof ToolSection section && EDIT_SECTION_ID.equals(section.id())) {
                        List<ITool> editTools = new ArrayList<>(section.tools());
                        editTools.add(editTool);
                        return new ToolSection(section.id(), section.label(), section.iconURL(), editTools);
                    }
                    return entry;
                })
                .toList();
        return new Palette(palette.id(), quickAccessTools, entries);
    }

    private SingleClickOnDiagramElementTool createImpactAnalysisTool(SingleClickOnDiagramElementTool deleteTool, List<KeyBinding> keyBindings) {
        return SingleClickOnDiagramElementTool.newSingleClickOnDiagramElementTool(TOOL_ID)
                .label("Delete with impact analysis")
                .iconURL(List.of("/images/deleteWithImpactAnalysis.svg"))
                .targetDescriptions(deleteTool.targetDescriptions())
                .withImpactAnalysis(true)
                .withDeletionConfirmationDialog(false)
                .keyBindings(keyBindings)
                .build();
    }

    private boolean cannotEdit(IEditingContext editingContext, IDiagramElement diagramElement) {
        String targetObjectId = switch (diagramElement) {
            case Node node -> node.getTargetObjectId();
            case Edge edge -> edge.getTargetObjectId();
            default -> null;
        };
        return targetObjectId == null || this.objectSearchService.getObject(editingContext, targetObjectId)
                .filter(Element.class::isInstance)
                .map(this.readOnlyObjectPredicate::test)
                .orElse(true);
    }

    private boolean hasDeleteHandler(IEditingContext editingContext, Diagram diagram, IDiagramElement diagramElement) {
        return this.representationDescriptionSearchService.findById(editingContext, diagram.getDescriptionId())
                .filter(DiagramDescription.class::isInstance)
                .map(DiagramDescription.class::cast)
                .flatMap(description -> this.diagramDescriptionService.findDiagramElementDescriptionById(description, diagramElement.getDescriptionId()))
                .filter(description -> switch (description) {
                    case NodeDescription nodeDescription -> nodeDescription.getDeleteHandler() != null;
                    case EdgeDescription edgeDescription -> edgeDescription.getDeleteHandler() != null;
                    default -> false;
                })
                .isPresent();
    }
}
