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

import { ApolloLink } from '@apollo/client';
import {
  OpenTextualEditorMenuItem,
  OpenTextualEditorPaletteTool,
  ShowInTextualEditor,
  ShowDiagramElementInTextualEditor,
} from '../../textual-view/OpenTextualEditorMenuItem';
import { ExtensionRegistry, representationFactoryExtensionPoint } from '@eclipse-sirius/sirius-components-core';
import {
  DIAGRAM_REPRESENTATION_KIND,
  diagramToolbarActionExtensionPoint,
  EdgeAppearanceSection,
  EdgeData,
  ImageNodeAppearanceSection,
  NodeData,
  PaletteAppearanceSectionContributionProps,
  paletteAppearanceSectionExtensionPoint,
  RectangularNodeAppearanceSection,
} from '@eclipse-sirius/sirius-components-diagrams';
import {
  GQLWidget,
  PropertySectionComponent,
  widgetContributionExtensionPoint,
} from '@eclipse-sirius/sirius-components-forms';
import {
  OmniboxCommand,
  OmniboxCommandOverrideContribution,
  omniboxCommandOverrideContributionExtensionPoint,
} from '@eclipse-sirius/sirius-components-omnibox';
import {
  GQLTool,
  PaletteToolContributionProps,
  paletteToolExtensionPoint,
  PaletteToolOverriddenContributionProps,
  paletteToolOverrideExtensionPoint,
} from '@eclipse-sirius/sirius-components-palette';
import {
  GQLTreeItemContextMenuEntry,
  TREE_REPRESENTATION_KIND,
  treeItemContextMenuEntryOverrideExtensionPoint,
  TreeItemContextMenuOverrideContribution,
} from '@eclipse-sirius/sirius-components-trees';
import { TableCellContribution, tableCellExtensionPoint } from '@eclipse-sirius/sirius-components-tables';
import {
  ApolloClientOptionsConfigurer,
  apolloClientOptionsConfigurersExtensionPoint,
  ImportLibraryCommand,
  navigationBarMenuIconExtensionPoint,
} from '@eclipse-sirius/sirius-web-application';
import QuestionMarkOutlinedIcon from '@mui/icons-material/QuestionMarkOutlined';
import { Edge, Node, useStoreApi } from '@xyflow/react';
import { SysMLImportedPackageNodePaletteAppearanceSection } from '../../nodes/imported_package/SysMLImportedPackageNodePaletteAppearanceSection';
import { SysMLNoteNodePaletteAppearanceSection } from '../../nodes/note/SysMLNoteNodePaletteAppearanceSection';
import { SysMLPackageNodePaletteAppearanceSection } from '../../nodes/package/SysMLPackageNodePaletteAppearanceSection';
import { sysMLNodesStyleDocumentTransform } from '../../nodes/SysMLNodesDocumentTransform';
import { SysMLViewFrameNodePaletteAppearanceSection } from '../../nodes/view_frame/SysMLViewFrameNodePaletteAppearanceSection';
import {
  TEXTUAL_VIEW_REPRESENTATION_KIND,
  TextualViewRepresentation,
} from '../../textual-view/TextualViewRepresentation';
import { DeleteExpressionDiagramToolOverriddenContribution } from '../expressions/DeleteExpressionDiagramToolOverriddenContribution';
import { DeleteExpressionExplorerToolOverriddenContribution } from '../expressions/DeleteExpressionExplorerToolOverriddenContribution';
import { DeleteSysMLExpressionMenuContribution } from '../expressions/DeleteSysMLExpressionMenuContribution';
import { EditExpressionDiagramToolOverriddenContribution } from '../expressions/EditExpressionDiagramToolOverriddenContribution';
import { EditExpressionExplorerToolOverriddenContribution } from '../expressions/EditExpressionExplorerToolOverriddenContribution';
import { EditSysMLExpressionMenuContribution } from '../expressions/EditSysMLExpressionMenuContribution';
import { ExpressionPropertySection } from '../expressions/ExpressionPropertySection';
import { CTVExpressionCell } from '../expressions/CTVExpressionCell';
import { ctvExpressionCellsDocumentTransform } from '../expressions/CTVExpressionCellsDocumentTransform';
import { NewExpressionDiagramToolOverriddenContribution } from '../expressions/NewExpressionDiagramToolOverriddenContribution';
import { NewExpressionExplorerToolOverriddenContribution } from '../expressions/NewExpressionExplorerToolOverriddenContribution';
import { NewSysMLExpressionMenuContribution } from '../expressions/NewSysMLExpressionMenuContribution';
import { InsertTextualSysMLv2ExplorerToolOverriddenContribution } from '../InsertTextualSysMLv2ExplorerToolOverriddenContribution';
import {
  RedefineNestedFeatureSelection,
  redefineNestedFeatureSelectionLink,
} from '../redefineNestedFeature/RedefineNestedFeatureSelection';
import { InsertTextualSysMLMenuContribution } from '../InsertTextualSysMLv2MenuContribution';
import { SysONNavigationBarMenuIcon } from '../navigationBarMenu/SysONNavigationBarMenuIcon';
import { PublishProjectSysMLContentsAsLibraryCommand } from '../omnibox/PublishProjectSysMLContentsAsLibraryCommand';
import { RotateNodeToolOverriddenContribution } from '../rotateNodeTool/RotateNodeToolOverriddenContribution';
import { SysONDiagramPanelMenu } from '../SysONDiagramPanelMenu';

const sysONExtensionRegistry: ExtensionRegistry = new ExtensionRegistry();

sysONExtensionRegistry.putData(representationFactoryExtensionPoint, {
  identifier: 'syson_textualViewRepresentation',
  data: [
    (representationMetadata) =>
      representationMetadata.kind === TEXTUAL_VIEW_REPRESENTATION_KIND ? TextualViewRepresentation : null,
  ],
});

const tableCellContributions: TableCellContribution[] = [
  {
    canHandle: (cell) => cell.__typename === 'CTVExpressionCell',
    component: CTVExpressionCell,
  },
];

sysONExtensionRegistry.putData<TableCellContribution[]>(tableCellExtensionPoint, {
  identifier: `syson_${tableCellExtensionPoint.identifier}`,
  data: tableCellContributions,
});

const omniboxCommandOverrides: OmniboxCommandOverrideContribution[] = [
  {
    canHandle: (action: OmniboxCommand) => {
      return action.id === 'publishProjectSysMLContentsAsLibrary';
    },
    component: PublishProjectSysMLContentsAsLibraryCommand,
  },
  {
    canHandle: (action: OmniboxCommand) => {
      return action.id === 'importPublishedLibrary';
    },
    component: ImportLibraryCommand,
  },
];

sysONExtensionRegistry.putData<OmniboxCommandOverrideContribution[]>(omniboxCommandOverrideContributionExtensionPoint, {
  identifier: `syson_${omniboxCommandOverrideContributionExtensionPoint.identifier}`,
  data: omniboxCommandOverrides,
});

const apolloClientOptionsConfigurer: ApolloClientOptionsConfigurer = (currentOptions) => {
  const { documentTransform } = currentOptions;

  const newDocumentTransform = documentTransform
    ? documentTransform.concat(sysMLNodesStyleDocumentTransform)
    : sysMLNodesStyleDocumentTransform;
  return {
    ...currentOptions,
    link: currentOptions.link
      ? ApolloLink.from([redefineNestedFeatureSelectionLink, currentOptions.link])
      : redefineNestedFeatureSelectionLink,
    documentTransform: newDocumentTransform.concat(ctvExpressionCellsDocumentTransform),
  };
};
sysONExtensionRegistry.putData(apolloClientOptionsConfigurersExtensionPoint, {
  identifier: `syson_${apolloClientOptionsConfigurersExtensionPoint.identifier}`,
  data: [apolloClientOptionsConfigurer],
});

sysONExtensionRegistry.addComponent(diagramToolbarActionExtensionPoint, {
  identifier: `syson_${diagramToolbarActionExtensionPoint.identifier}_RedefineNestedFeatureSelection`,
  Component: RedefineNestedFeatureSelection,
});

sysONExtensionRegistry.addComponent(diagramToolbarActionExtensionPoint, {
  identifier: `syson_${diagramToolbarActionExtensionPoint.identifier}_CustomToolbarEntriesMenu`,
  Component: SysONDiagramPanelMenu,
});

sysONExtensionRegistry.addComponent(navigationBarMenuIconExtensionPoint, {
  identifier: `syson_${navigationBarMenuIconExtensionPoint.identifier}`,
  Component: SysONNavigationBarMenuIcon,
});

const treeItemContextMenuOverrideContributions: TreeItemContextMenuOverrideContribution[] = [
  {
    canHandle: (entry) => entry.id === 'openTextualEditor',
    component: OpenTextualEditorMenuItem,
  },
  {
    canHandle: (entry: GQLTreeItemContextMenuEntry) => {
      return entry.id === 'newObjectsFromText';
    },
    component: InsertTextualSysMLMenuContribution,
  },
  {
    canHandle: (entry: GQLTreeItemContextMenuEntry) => {
      return entry.id === 'createExpression';
    },
    component: NewSysMLExpressionMenuContribution,
  },
  {
    canHandle: (entry: GQLTreeItemContextMenuEntry) => {
      return entry.id === 'editExpression';
    },
    component: EditSysMLExpressionMenuContribution,
  },
  {
    canHandle: (entry: GQLTreeItemContextMenuEntry) => {
      return entry.id === 'deleteExpression';
    },
    component: DeleteSysMLExpressionMenuContribution,
  },
];

sysONExtensionRegistry.putData<TreeItemContextMenuOverrideContribution[]>(
  treeItemContextMenuEntryOverrideExtensionPoint,
  {
    identifier: `syson_${treeItemContextMenuEntryOverrideExtensionPoint.identifier}`,
    data: treeItemContextMenuOverrideContributions,
  }
);

/*******************************************************************************
 *
 * Custom nodes appearance contributions
 *
 *******************************************************************************/
const customNodePaletteAppearanceSectionContribution: PaletteAppearanceSectionContributionProps[] = [
  // standard nodes and edges from Sirius Web
  {
    canHandle: (diagramElementIds) => {
      const store = useStoreApi<Node<NodeData>, Edge<EdgeData>>();
      const canHandle = diagramElementIds.every(
        (elementId) =>
          store.getState().nodeLookup.get(elementId)?.data.nodeAppearanceData?.gqlStyle.__typename ===
          'RectangularNodeStyle'
      );

      return canHandle;
    },
    component: RectangularNodeAppearanceSection,
  },
  {
    canHandle: (diagramElementIds) => {
      const store = useStoreApi<Node<NodeData>, Edge<EdgeData>>();
      return diagramElementIds.every(
        (elementId) =>
          store.getState().nodeLookup.get(elementId)?.data.nodeAppearanceData?.gqlStyle.__typename === 'ImageNodeStyle'
      );
    },
    component: ImageNodeAppearanceSection,
  },
  {
    canHandle: (diagramElementIds) => {
      const store = useStoreApi<Node<NodeData>, Edge<EdgeData>>();
      return diagramElementIds.every((elementId) => !!store.getState().edgeLookup.get(elementId));
    },
    component: EdgeAppearanceSection,
  },
  // custom nodes from SysON
  {
    canHandle: (diagramElementIds) => {
      const store = useStoreApi<Node<NodeData>, Edge<EdgeData>>();
      return diagramElementIds.every(
        (elementId) => store.getState().nodeLookup.get(elementId)?.type === 'sysMLPackageNode'
      );
    },
    component: SysMLPackageNodePaletteAppearanceSection,
  },
  {
    canHandle: (diagramElementIds) => {
      const store = useStoreApi<Node<NodeData>, Edge<EdgeData>>();
      return diagramElementIds.every(
        (elementId) => store.getState().nodeLookup.get(elementId)?.type === 'sysMLImportedPackageNode'
      );
    },
    component: SysMLImportedPackageNodePaletteAppearanceSection,
  },
  {
    canHandle: (diagramElementIds) => {
      const store = useStoreApi<Node<NodeData>, Edge<EdgeData>>();
      return diagramElementIds.every(
        (elementId) => store.getState().nodeLookup.get(elementId)?.type === 'sysMLNoteNode'
      );
    },
    component: SysMLNoteNodePaletteAppearanceSection,
  },
  {
    canHandle: (diagramElementIds) => {
      const store = useStoreApi<Node<NodeData>, Edge<EdgeData>>();
      return diagramElementIds.every(
        (elementId) => store.getState().nodeLookup.get(elementId)?.type === 'sysMLNoteNode'
      );
    },
    component: SysMLViewFrameNodePaletteAppearanceSection,
  },
];

sysONExtensionRegistry.putData<PaletteAppearanceSectionContributionProps[]>(paletteAppearanceSectionExtensionPoint, {
  identifier: `syson_${paletteAppearanceSectionExtensionPoint.identifier}`,
  data: customNodePaletteAppearanceSectionContribution,
});

sysONExtensionRegistry.putData(widgetContributionExtensionPoint, {
  identifier: `syson_${widgetContributionExtensionPoint.identifier}`,
  data: [
    {
      name: 'ExpressionValuePropertySectionOverride',
      icon: <QuestionMarkOutlinedIcon />,
      previewComponent: () => null,
      component: (widget: GQLWidget): PropertySectionComponent<GQLWidget> | null => {
        let propertySectionComponent: PropertySectionComponent<GQLWidget> | null = null;
        if (
          widget.__typename == 'LabelWidget' &&
          (widget.label.startsWith('syson:expression-value-widget') ||
            widget.label.startsWith('syson:missing-expression-value-widget'))
        ) {
          propertySectionComponent = ExpressionPropertySection as PropertySectionComponent<GQLWidget>;
        }
        return propertySectionComponent;
      },
    },
  ],
});

const paletteToolOverriddenContributions: PaletteToolOverriddenContributionProps[] = [
  {
    canHandle: (kind, tool) => kind === TREE_REPRESENTATION_KIND && tool.id === 'openTextualEditor',
    component: OpenTextualEditorPaletteTool,
  },
  {
    canHandle: (representationDescriptionId: string, tool: GQLTool) => {
      return representationDescriptionId === TREE_REPRESENTATION_KIND && tool.id === 'newObjectsFromText';
    },
    component: InsertTextualSysMLv2ExplorerToolOverriddenContribution,
  },
  {
    canHandle: (representationDescriptionId: string, tool: GQLTool) => {
      return representationDescriptionId === TREE_REPRESENTATION_KIND && tool.id === 'createExpression';
    },
    component: NewExpressionExplorerToolOverriddenContribution,
  },
  {
    canHandle: (representationDescriptionId: string, tool: GQLTool) => {
      return representationDescriptionId === TREE_REPRESENTATION_KIND && tool.id === 'editExpression';
    },
    component: EditExpressionExplorerToolOverriddenContribution,
  },
  {
    canHandle: (representationDescriptionId: string, tool: GQLTool) => {
      return representationDescriptionId === TREE_REPRESENTATION_KIND && tool.id === 'deleteExpression';
    },
    component: DeleteExpressionExplorerToolOverriddenContribution,
  },
  {
    canHandle: (representationDescriptionId: string, tool: GQLTool) => {
      return representationDescriptionId === DIAGRAM_REPRESENTATION_KIND && tool.id === 'tool_new_expression';
    },
    component: NewExpressionDiagramToolOverriddenContribution,
  },
  {
    canHandle: (representationDescriptionId: string, tool: GQLTool) => {
      return representationDescriptionId === DIAGRAM_REPRESENTATION_KIND && tool.id === 'tool_edit_expression';
    },
    component: EditExpressionDiagramToolOverriddenContribution,
  },
  {
    canHandle: (representationDescriptionId: string, tool: GQLTool) => {
      return representationDescriptionId === DIAGRAM_REPRESENTATION_KIND && tool.id === 'tool_delete_expression';
    },
    component: DeleteExpressionDiagramToolOverriddenContribution,
  },
  {
    canHandle: (representationDescriptionId: string, tool: GQLTool) => {
      return representationDescriptionId === DIAGRAM_REPRESENTATION_KIND && tool.id === 'fork_join_node_rotate_tool';
    },
    component: RotateNodeToolOverriddenContribution,
  },
];

sysONExtensionRegistry.putData<PaletteToolOverriddenContributionProps[]>(paletteToolOverrideExtensionPoint, {
  identifier: `syson_${paletteToolOverrideExtensionPoint.identifier}`,
  data: paletteToolOverriddenContributions,
});

sysONExtensionRegistry.putData<PaletteToolContributionProps[]>(paletteToolExtensionPoint, {
  identifier: `syson_${paletteToolExtensionPoint.identifier}`,
  data: [
    {
      id: 'showInTextualEditor',
      sectionId: 'show_in',
      canHandle: (kind) => kind === TREE_REPRESENTATION_KIND,
      component: ShowInTextualEditor,
    },
    {
      id: 'showDiagramElementInTextualEditor',
      sectionId: 'show_in',
      canHandle: (kind) => kind === DIAGRAM_REPRESENTATION_KIND,
      component: ShowDiagramElementInTextualEditor,
    },
  ],
});

export { sysONExtensionRegistry };
