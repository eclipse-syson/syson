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
package org.eclipse.syson.tree.explorer.view.menu.context;

import java.util.Objects;
import java.util.Optional;

import org.eclipse.sirius.components.collaborative.trees.api.ISingleClickTreeItemContextMenuEntryExecutor;
import org.eclipse.sirius.components.collaborative.trees.api.ITreeInput;
import org.eclipse.sirius.components.collaborative.trees.dto.InvokeSingleClickTreeItemContextMenuEntryInput;
import org.eclipse.sirius.components.collaborative.trees.dto.InvokeTreeImpactAnalysisInput;
import org.eclipse.sirius.components.core.api.IEditingContext;
import org.eclipse.sirius.components.core.api.IObjectSearchService;
import org.eclipse.sirius.components.core.api.IReadOnlyObjectPredicate;
import org.eclipse.sirius.components.core.api.variables.CoreVariables;
import org.eclipse.sirius.components.representations.Failure;
import org.eclipse.sirius.components.representations.IStatus;
import org.eclipse.sirius.components.representations.VariableManager;
import org.eclipse.sirius.components.trees.Tree;
import org.eclipse.sirius.components.trees.TreeItem;
import org.eclipse.sirius.components.trees.description.TreeDescription;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.tree.explorer.services.api.ISysONExplorerService;
import org.eclipse.syson.tree.explorer.view.SysONTreeViewDescriptionProvider;
import org.springframework.stereotype.Service;

/**
 * Executes the same semantic deletion for the impact analysis preview and its confirmation.
 *
 * @author Jerome Gout
 */
@Service
public class DeleteWithImpactAnalysisTreeItemContextMenuEntryExecutor implements ISingleClickTreeItemContextMenuEntryExecutor {

    private final SysONTreeViewDescriptionProvider treeViewDescriptionProvider;

    private final IObjectSearchService objectSearchService;

    private final ISysONExplorerService explorerService;

    private final IReadOnlyObjectPredicate readOnlyObjectPredicate;

    public DeleteWithImpactAnalysisTreeItemContextMenuEntryExecutor(SysONTreeViewDescriptionProvider treeViewDescriptionProvider, IObjectSearchService objectSearchService,
            ISysONExplorerService explorerService, IReadOnlyObjectPredicate readOnlyObjectPredicate) {
        this.treeViewDescriptionProvider = Objects.requireNonNull(treeViewDescriptionProvider);
        this.objectSearchService = Objects.requireNonNull(objectSearchService);
        this.explorerService = Objects.requireNonNull(explorerService);
        this.readOnlyObjectPredicate = Objects.requireNonNull(readOnlyObjectPredicate);
    }

    @Override
    public boolean canExecute(IEditingContext editingContext, TreeDescription treeDescription, String treeItemMenuContextEntryId, ITreeInput treeInput) {
        return Objects.equals(treeDescription.getId(), this.treeViewDescriptionProvider.getDescriptionId())
                && Objects.equals(treeItemMenuContextEntryId, SysONExplorerTreeItemContextMenuEntryProvider.DELETE_WITH_IMPACT_ANALYSIS_MENU_ENTRY_ID)
                && (treeInput instanceof InvokeTreeImpactAnalysisInput || treeInput instanceof InvokeSingleClickTreeItemContextMenuEntryInput);
    }

    @Override
    public IStatus execute(IEditingContext editingContext, TreeDescription treeDescription, Tree tree, TreeItem treeItem, String treeItemMenuContextEntryId, ITreeInput treeInput) {
        Optional<Element> element = this.objectSearchService.getObject(editingContext, treeItem.getId())
                .filter(Element.class::isInstance)
                .map(Element.class::cast);
        if (element.isEmpty() || this.readOnlyObjectPredicate.test(element.get()) || !this.explorerService.isDeletable(element.get())) {
            return new Failure("The selected element cannot be deleted.");
        }

        VariableManager variableManager = new VariableManager();
        variableManager.put(CoreVariables.EDITING_CONTEXT.name(), editingContext);
        variableManager.put(TreeDescription.TREE, tree);
        variableManager.put(TreeItem.SELECTED_TREE_ITEM, treeItem);
        return treeDescription.getDeleteHandler().apply(variableManager);
    }
}
