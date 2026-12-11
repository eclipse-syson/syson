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
package org.eclipse.syson.tree.explorer.view.menu.context;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.eclipse.emf.common.notify.Notifier;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.sirius.components.collaborative.trees.dto.palette.SingleClickTreeItemTool;
import org.eclipse.sirius.components.collaborative.trees.palette.api.ITreeItemPaletteCustomizer;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.core.api.IReadOnlyObjectPredicate;
import org.eclipse.sirius.components.emf.services.api.IEMFEditingContext;
import org.eclipse.sirius.components.palette.dto.IPaletteEntry;
import org.eclipse.sirius.components.palette.dto.Palette;
import org.eclipse.sirius.components.trees.Tree;
import org.eclipse.sirius.components.trees.TreeItem;
import org.eclipse.sirius.components.trees.description.TreeDescription;
import org.eclipse.sirius.web.application.UUIDParser;
import org.eclipse.sirius.web.application.library.services.LibraryMetadataAdapter;
import org.eclipse.sirius.web.application.messages.ISiriusWebApplicationMessageService;
import org.eclipse.sirius.web.application.views.explorer.services.ExplorerDescriptionProvider;
import org.eclipse.sirius.web.application.views.explorer.services.ExplorerTreeItemContextMenuEntryProvider;
import org.eclipse.sirius.web.domain.boundedcontexts.representationdata.RepresentationMetadata;
import org.eclipse.sirius.web.domain.boundedcontexts.representationdata.services.api.IRepresentationMetadataSearchService;
import org.eclipse.sirius.web.domain.boundedcontexts.semanticdata.services.api.ISemanticDataSearchService;
import org.eclipse.sirius.web.library.domain.Library;
import org.eclipse.sirius.web.library.domain.LibraryId;
import org.eclipse.sirius.web.library.domain.services.api.ILibrarySearchService;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.Relationship;
import org.eclipse.syson.sysml.ViewUsage;
import org.eclipse.syson.sysml.metamodel.services.MetamodelQueryElementService;
import org.eclipse.syson.tree.explorer.services.api.ISysONExplorerService;
import org.eclipse.syson.tree.explorer.view.SysONTreeViewDescriptionProvider;
import org.eclipse.syson.util.SysONRepresentationDescriptionIdentifiers;
import org.springframework.data.jdbc.core.mapping.AggregateReference;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Provides the palette for the SysON Explorer view.
 *
 * @author flatombe
 */
@Service
public class SysONExplorerTreeItemContextMenuEntryProvider implements ITreeItemPaletteCustomizer {

    public static final String NEW_OBJECTS_FROM_TEXT_MENU_ENTRY_CONTRIBUTION_ID = "newObjectsFromText";

    public static final String NEW_OBJECTS_FROM_TEXT_MENU_ENTRY_LABEL = "New objects from text";

    public static final String OPEN_TEXTUAL_EDITOR_MENU_ENTRY_CONTRIBUTION_ID = "openTextualEditor";

    public static final String CREATE_EXPRESSION_MENU_ENTRY_CONTRIBUTION_ID = "createExpression";

    public static final String CREATE_EXPRESSION_MENU_ENTRY_LABEL = "Create Expression";

    public static final String EDIT_EXPRESSION_MENU_ENTRY_CONTRIBUTION_ID = "editExpression";

    public static final String EDIT_EXPRESSION_MENU_ENTRY_LABEL = "Edit Expression";

    public static final String DELETE_EXPRESSION_MENU_ENTRY_CONTRIBUTION_ID = "deleteExpression";

    public static final String DELETE_EXPRESSION_MENU_ENTRY_LABEL = "Delete Expression";

    public static final String DELETE_WITH_IMPACT_ANALYSIS_MENU_ENTRY_ID = "deleteWithImpactAnalysis";

    public static final String DELETE_WITH_IMPACT_ANALYSIS_MENU_ENTRY_LABEL = "Delete with impact analysis";

    private final IObjectSearchService objectSearchService;

    private final ILibrarySearchService librarySearchService;

    private final ISemanticDataSearchService semanticDataSearchService;

    private final IRepresentationMetadataSearchService representationMetadataSearchService;

    private final SysONTreeViewDescriptionProvider sysONTreeViewDescriptionProvider;

    private final ISysONExplorerService sysonExplorerService;

    private final IReadOnlyObjectPredicate readOnlyObjectPredicate;

    private final MetamodelQueryElementService metamodelQueryElementService;

    private final ISiriusWebApplicationMessageService messageService;

    private final boolean textualEditorEnabled;

    public SysONExplorerTreeItemContextMenuEntryProvider(SysONExplorerSearchServiceParameters searchServices,
            SysONTreeViewDescriptionProvider sysONTreeViewDescriptionProvider, ISysONExplorerService sysonExplorerService, IReadOnlyObjectPredicate readOnlyObjectPredicate,
            ISiriusWebApplicationMessageService messageService, @Value("${org.eclipse.syson.textual.representation.enabled:true}") boolean textualEditorEnabled) {
        this.objectSearchService = Objects.requireNonNull(searchServices.objectSearchService());
        this.librarySearchService = Objects.requireNonNull(searchServices.librarySearchService());
        this.semanticDataSearchService = Objects.requireNonNull(searchServices.semanticDataSearchService());
        this.representationMetadataSearchService = Objects.requireNonNull(searchServices.representationMetadataSearchService());
        this.sysONTreeViewDescriptionProvider = Objects.requireNonNull(sysONTreeViewDescriptionProvider);
        this.sysonExplorerService = Objects.requireNonNull(sysonExplorerService);
        this.readOnlyObjectPredicate = Objects.requireNonNull(readOnlyObjectPredicate);
        this.metamodelQueryElementService = new MetamodelQueryElementService();
        this.messageService = Objects.requireNonNull(messageService);
        this.textualEditorEnabled = textualEditorEnabled;

    }

    @Override
    public boolean canHandle(IEditingContext editingContext, TreeDescription treeDescription, Tree tree, TreeItem treeItem) {
        return tree.getId().startsWith(ExplorerDescriptionProvider.PREFIX)
                && Objects.equals(tree.getDescriptionId(), this.sysONTreeViewDescriptionProvider.getDescriptionId());
    }

    @Override
    public Palette customize(IEditingContext editingContext, TreeDescription treeDescription, Tree tree, TreeItem treeItem, Palette palette) {
        return this.getPalette(editingContext, treeDescription, tree, treeItem);
    }

    /**
     * Returns the item's palette, including collapse all for every item with children, independently of expand-all eligibility.
     *
     * @param editingContext the editing context
     * @param treeDescription the tree description
     * @param tree the explorer tree
     * @param treeItem the item whose palette is requested
     * @return the item's palette
     */
    public Palette getPalette(IEditingContext editingContext, TreeDescription treeDescription, Tree tree, TreeItem treeItem) {
        List<IPaletteEntry> result = new ArrayList<>();
        if (editingContext instanceof IEMFEditingContext emfEditingContext) {
            result.addAll(this.getDocumentContextMenuEntries(emfEditingContext, treeItem));
            result.addAll(this.getObjectContextMenuEntries(emfEditingContext, treeItem));
            result.addAll(this.getRepresentationContextMenuEntries(emfEditingContext, treeItem));
            result.addAll(this.getLibraryRelatedEntries(emfEditingContext, treeItem));
        }
        if (this.sysonExplorerService.canExpandAll(treeItem, editingContext)) {
            result.add(new SingleClickTreeItemTool(ExplorerTreeItemContextMenuEntryProvider.EXPAND_ALL, this.messageService.treeToolExpandAll(), List.of(), false, List.of()));
        }
        if (treeItem.isHasChildren()) {
            result.add(new SingleClickTreeItemTool(ExplorerTreeItemContextMenuEntryProvider.COLLAPSE_ALL, this.messageService.treeToolCollapseAll(), List.of(), false, List.of()));
        }
        return new Palette("", List.of(), result);
    }

    /**
     * Returns the document actions, including the textual editor action when enabled for a SysML document.
     *
     * @param editingContext the editing context
     * @param treeItem the item whose document actions are requested
     * @return the available document actions
     */
    private List<IPaletteEntry> getDocumentContextMenuEntries(IEMFEditingContext editingContext, TreeItem treeItem) {
        var optionalResource = this.objectSearchService.getObject(editingContext, treeItem.getId())
                .filter(Resource.class::isInstance)
                .map(Resource.class::cast);
        if (optionalResource.isPresent()) {
            var resource = optionalResource.get();

            List<IPaletteEntry> entries = new ArrayList<>();
            if (this.sysonExplorerService.isEditable(resource)) {
                entries.add(new SingleClickTreeItemTool(ExplorerTreeItemContextMenuEntryProvider.NEW_ROOT_OBJECT, this.messageService.treeToolNewObject(), List.of(), false, List.of()));
            }
            if (this.textualEditorEnabled && resource.getContents().stream().anyMatch(Element.class::isInstance)) {
                entries.add(new SingleClickTreeItemTool(OPEN_TEXTUAL_EDITOR_MENU_ENTRY_CONTRIBUTION_ID, "Open in Textual Editor", List.of(), false, List.of()));
            }
            entries.add(new SingleClickTreeItemTool(ExplorerTreeItemContextMenuEntryProvider.DOWNLOAD_DOCUMENT, this.messageService.treeToolDownload(), List.of(), false, List.of()));
            return entries;
        }
        return List.of();
    }

    private List<IPaletteEntry> getObjectContextMenuEntries(IEMFEditingContext editingContext, TreeItem treeItem) {
        List<IPaletteEntry> entries = new ArrayList<>();
        var optionalEObject = this.objectSearchService.getObject(editingContext, treeItem.getId())
                .filter(EObject.class::isInstance)
                .map(EObject.class::cast);
        if (optionalEObject.isPresent()) {
            var object = optionalEObject.get();
            if (this.sysonExplorerService.isEditable(object)) {
                entries.add(new SingleClickTreeItemTool(ExplorerTreeItemContextMenuEntryProvider.NEW_OBJECT, this.messageService.treeToolNewObject(), List.of(), false, List.of()));
                if (this.canHaveNewRepresentation(editingContext, treeItem.getId(), object)) {
                    entries.add(new SingleClickTreeItemTool(ExplorerTreeItemContextMenuEntryProvider.NEW_REPRESENTATION, this.messageService.treeToolNewRepresentation(), List.of(), false,
                            List.of()));
                }
                entries.add(new SingleClickTreeItemTool(NEW_OBJECTS_FROM_TEXT_MENU_ENTRY_CONTRIBUTION_ID, NEW_OBJECTS_FROM_TEXT_MENU_ENTRY_LABEL, List.of(), false, List.of()));
                if (this.canHaveNewExpression(editingContext, object)) {
                    entries.add(new SingleClickTreeItemTool(CREATE_EXPRESSION_MENU_ENTRY_CONTRIBUTION_ID, CREATE_EXPRESSION_MENU_ENTRY_LABEL, List.of(), false, List.of()));
                }

                if (object instanceof Element && !(object instanceof Relationship)) {
                    entries.add(new SingleClickTreeItemTool(ExplorerTreeItemContextMenuEntryProvider.DUPLICATE_OBJECT, this.messageService.treeToolDuplicateObject(), List.of(), false,
                            List.of()));
                }
                if (this.sysonExplorerService.isDeletable(object)) {
                    entries.add(new SingleClickTreeItemTool(DELETE_WITH_IMPACT_ANALYSIS_MENU_ENTRY_ID, DELETE_WITH_IMPACT_ANALYSIS_MENU_ENTRY_LABEL,
                            List.of("/icons/deleteWithImpactAnalysis.svg"), true, List.of()));
                }
            }
            if (!this.readOnlyObjectPredicate.test(object) && object instanceof Element element) {
                this.addExpressionEditionEntries(entries, element);
            }
        }
        return entries;
    }

    private boolean canHaveNewRepresentation(IEMFEditingContext editingContext, String treeItemId, EObject object) {
        boolean result = true;
        if (object instanceof ViewUsage) {
            Optional<UUID> semanticDataId = new UUIDParser().parse(editingContext.getId());
            var sysonRepresentationAlreadyExists = this.representationMetadataSearchService
                    .findAllRepresentationMetadataBySemanticDataAndTargetObjectId(AggregateReference.to(semanticDataId.get()), treeItemId).stream()
                    .anyMatch(rm -> SysONRepresentationDescriptionIdentifiers.GENERAL_VIEW_DIAGRAM_DESCRIPTION_ID.equals(rm.getDescriptionId())
                            || SysONRepresentationDescriptionIdentifiers.REQUIREMENTS_TABLE_VIEW_DESCRIPTION_ID.equals(rm.getDescriptionId()));
            if (sysonRepresentationAlreadyExists) {
                result = false;
            }
        }
        return result;
    }

    private boolean canHaveNewExpression(IEMFEditingContext editingContext, EObject object) {
        return !this.readOnlyObjectPredicate.test(object) && object instanceof Element element && this.metamodelQueryElementService.canContainExpressionDefinition(element)
                && !this.metamodelQueryElementService.hasSingleExpressionDefinition(element);
    }

    private void addExpressionEditionEntries(List<IPaletteEntry> entries, Element element) {
        // "Edit expression" on the root Expression element itself; the normal "Delete" operation works on it so no need
        // to also add "Delete expression"
        if (this.metamodelQueryElementService.isTopLevelExpression(element)) {
            entries.add(new SingleClickTreeItemTool(EDIT_EXPRESSION_MENU_ENTRY_CONTRIBUTION_ID, EDIT_EXPRESSION_MENU_ENTRY_LABEL, List.of(), false, List.of()));
        } else if (this.metamodelQueryElementService.hasSingleExpressionDefinition(element)
                && !this.metamodelQueryElementService.hasSingleExpressionDefinition(element.getOwner())) {
            // "Edit expression" and "Delete expression" on the owner of a root Expression element
            entries.add(new SingleClickTreeItemTool(EDIT_EXPRESSION_MENU_ENTRY_CONTRIBUTION_ID, EDIT_EXPRESSION_MENU_ENTRY_LABEL, List.of(), false, List.of()));
            entries.add(new SingleClickTreeItemTool(DELETE_EXPRESSION_MENU_ENTRY_CONTRIBUTION_ID, DELETE_EXPRESSION_MENU_ENTRY_LABEL, List.of(), false, List.of()));
        }
    }


    /**
     * Returns the Duplicate action for representations that support it.
     */
    private List<IPaletteEntry> getRepresentationContextMenuEntries(IEMFEditingContext editingContext, TreeItem treeItem) {
        var optionalRepresentationMetadata = this.objectSearchService.getObject(editingContext, treeItem.getId())
                .filter(RepresentationMetadata.class::isInstance)
                .map(RepresentationMetadata.class::cast);
        if (optionalRepresentationMetadata.isPresent()) {
            String descriptionId = optionalRepresentationMetadata.get().getDescriptionId();
            if (!SysONRepresentationDescriptionIdentifiers.GENERAL_VIEW_DIAGRAM_DESCRIPTION_ID.equals(descriptionId)
                    && !SysONRepresentationDescriptionIdentifiers.REQUIREMENTS_TABLE_VIEW_DESCRIPTION_ID.equals(descriptionId)
                    && !SysONRepresentationDescriptionIdentifiers.TEXTUAL_VIEW_DESCRIPTION_ID.equals(descriptionId)) {
                return List.of(
                        new SingleClickTreeItemTool(ExplorerTreeItemContextMenuEntryProvider.DUPLICATE_REPRESENTATION, this.messageService.treeToolDuplicateRepresentation(), List.of(),
                                false, List.of()));
            }
        }
        return List.of();
    }

    private List<IPaletteEntry> getLibraryRelatedEntries(IEMFEditingContext editingContext, TreeItem treeItem) {
        List<IPaletteEntry> result = new ArrayList<>();
        var optionalNotifier = this.objectSearchService.getObject(editingContext, treeItem.getId())
                .filter(Notifier.class::isInstance)
                .map(Notifier.class::cast);

        if (optionalNotifier.isEmpty()) {
            optionalNotifier = editingContext.getDomain().getResourceSet().getResources().stream()
                    .filter(resource -> resource.getURI().toString().contains(treeItem.getId()))
                    .map(Notifier.class::cast)
                    .findFirst();
        }

        var optionalLibraryMetadataAdapter = optionalNotifier.stream()
                .map(Notifier::eAdapters)
                .flatMap(Collection::stream)
                .filter(LibraryMetadataAdapter.class::isInstance)
                .map(LibraryMetadataAdapter.class::cast)
                .findFirst();

        if (optionalLibraryMetadataAdapter.isPresent()) {
            var libraryMetadataAdapter = optionalLibraryMetadataAdapter.get();
            if (this.isDirectDependency(editingContext, libraryMetadataAdapter) && !this.sysonExplorerService.isEditable(optionalNotifier.get())) {
                // We do not support the update or removal of a transitive dependency for the moment.
                result.add(new SingleClickTreeItemTool(ExplorerTreeItemContextMenuEntryProvider.UPDATE_LIBRARY, this.messageService.treeToolUpdateLibrary(), List.of(), true, List.of()));
                result.add(new SingleClickTreeItemTool(ExplorerTreeItemContextMenuEntryProvider.REMOVE_LIBRARY, this.messageService.treeToolRemoveLibrary(),
                        List.of("/icons/remove_library.svg"), true, List.of()));
            }
        }
        return result;
    }

    private boolean isDirectDependency(IEMFEditingContext emfEditingContext, LibraryMetadataAdapter libraryMetadataAdapter) {
        var editingContextDependencies = new UUIDParser().parse(emfEditingContext.getId())
                .map(this.semanticDataSearchService::findAllDependenciesIdById)
                .stream()
                .flatMap(Collection::stream)
                .map(AggregateReference::getId)
                .toList();
        return this.librarySearchService.findById(new LibraryId(libraryMetadataAdapter.getNamespace(), libraryMetadataAdapter.getName(), libraryMetadataAdapter.getVersion()))
                .map(Library::getSemanticData)
                .map(AggregateReference::getId)
                .map(editingContextDependencies::contains)
                .orElse(false);
    }
}
