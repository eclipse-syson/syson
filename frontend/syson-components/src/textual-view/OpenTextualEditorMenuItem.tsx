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

import { gql, useMutation, useQuery } from '@apollo/client';
import { IconOverlay, useMultiToast, useSelection } from '@eclipse-sirius/sirius-components-core';
import { DiagramContext, DiagramContextValue, EdgeData, NodeData } from '@eclipse-sirius/sirius-components-diagrams';
import { Edge, Node, useStoreApi } from '@xyflow/react';
import {
  usePalette,
  fuzzyMatch,
  PaletteToolContributionComponentProps,
  PaletteToolOverriddenContributionComponentProps,
} from '@eclipse-sirius/sirius-components-palette';
import {
  TreeItemContextMenuComponentProps,
  TreePaletteContext,
  TreePaletteContextValue,
} from '@eclipse-sirius/sirius-components-trees';
import ListItemIcon from '@mui/material/ListItemIcon';
import MenuItem from '@mui/material/MenuItem';
import { forwardRef, useCallback, useContext, useState } from 'react';
import { createPortal } from 'react-dom';

const openTextualEditor = gql`
  mutation openTextualEditor($input: CreateRepresentationInput!) {
    createRepresentation(input: $input) {
      __typename
      ... on CreateRepresentationSuccessPayload {
        representation {
          id
        }
      }
      ... on ErrorPayload {
        messages {
          body
        }
      }
    }
  }
`;

type OpenResult =
  | { __typename: 'CreateRepresentationSuccessPayload'; representation: { id: string } }
  | { __typename: 'ErrorPayload'; messages: { body: string }[] };

interface TextualEditorItem {
  id: string;
  label: { styledStringFragments: { text: string }[] };
}

export const OpenTextualEditorMenuItem = forwardRef<
  HTMLLIElement,
  Pick<TreeItemContextMenuComponentProps, 'editingContextId' | 'onClose'> & {
    item: TextualEditorItem;
    reveal?: boolean;
  }
>(({ editingContextId, item, onClose, reveal }, ref) => {
  const { setSelection } = useSelection();
  const { addErrorMessage } = useMultiToast();
  const [open, { loading }] = useMutation<{ createRepresentation: OpenResult }>(openTextualEditor, {
    onCompleted: ({ createRepresentation }) => {
      if (createRepresentation.__typename === 'CreateRepresentationSuccessPayload') {
        const entry = { id: createRepresentation.representation.id, revealElementId: reveal ? item.id : undefined };
        setSelection({ entries: [entry] });
      } else {
        createRepresentation.messages.forEach(({ body }) => addErrorMessage(body));
      }
      onClose();
    },
    onError: (error) => addErrorMessage(error.message),
  });
  const onClick = () =>
    open({
      variables: {
        input: {
          id: crypto.randomUUID(),
          editingContextId,
          objectId: item.id,
          representationDescriptionId: 'syson-textual-view',
          representationName: item.label.styledStringFragments.map(({ text }) => text).join(''),
        },
      },
    });
  return (
    <MenuItem ref={ref} onClick={onClick} disabled={loading}>
      <ListItemIcon>
        <IconOverlay iconURLs={['/api/images/icons/TextualEditor.svg']} alt="" />
      </ListItemIcon>
      {reveal ? 'Textual Editor' : 'Open in Textual Editor'}
    </MenuItem>
  );
});

export const OpenTextualEditorPaletteTool = forwardRef<HTMLLIElement, PaletteToolOverriddenContributionComponentProps>(
  ({ tool, searchedValue, onInvoked }, ref) => {
    const { editingContextId, item, onClose } = useContext<TreePaletteContextValue>(TreePaletteContext);
    if (!item || (searchedValue && !fuzzyMatch(tool.label, searchedValue).matches)) {
      return null;
    }
    return (
      <OpenTextualEditorMenuItem
        ref={ref}
        editingContextId={editingContextId}
        item={item}
        onClose={() => {
          onInvoked();
          onClose();
        }}
      />
    );
  }
);

const getTextualEditorAvailability = gql`
  query getTextualEditorAvailability($editingContextId: ID!) {
    viewer {
      editingContext(editingContextId: $editingContextId) {
        representationDescription(representationDescriptionId: "syson-textual-view") {
          id
        }
      }
    }
  }
`;

interface TextualEditorAvailabilityData {
  viewer: {
    editingContext: { representationDescription: { id: string } | null } | null;
  };
}

interface ShowInTextualEditorActionProps {
  editingContextId: string;
  item: TextualEditorItem | null;
  onClose: () => void;
  applicable: boolean;
  searchedValue: string | null;
}

const ShowInTextualEditorAction = ({
  editingContextId,
  item,
  onClose,
  applicable,
  searchedValue,
}: ShowInTextualEditorActionProps) => {
  const [section, setSection] = useState<HTMLElement | null>(null);
  const findShowInSection = useCallback((anchor: HTMLSpanElement | null) => {
    setSection(anchor?.parentElement?.querySelector('nav') ?? null);
  }, []);
  const { data } = useQuery<TextualEditorAvailabilityData>(getTextualEditorAvailability, {
    variables: { editingContextId },
    skip: !applicable,
  });
  if (
    !applicable ||
    !item ||
    !data?.viewer.editingContext?.representationDescription ||
    (searchedValue && !fuzzyMatch('Textual Editor', searchedValue).matches)
  ) {
    return null;
  }
  const action = <OpenTextualEditorMenuItem editingContextId={editingContextId} item={item} onClose={onClose} reveal />;
  if (searchedValue) {
    return action;
  }
  // Sirius renders contributed tools before the native Show in section, which owns its back button.
  return (
    <>
      <span hidden ref={findShowInSection} />
      {section && createPortal(action, section)}
    </>
  );
};

export const ShowInTextualEditor = ({ asLastToolUsed, searchedValue }: PaletteToolContributionComponentProps) => {
  const { editingContextId, item, onClose, treeId } = useContext<TreePaletteContextValue>(TreePaletteContext);
  return (
    <ShowInTextualEditorAction
      editingContextId={editingContextId}
      item={item}
      onClose={onClose}
      applicable={
        !!(
          !asLastToolUsed &&
          treeId.startsWith('explorer://') &&
          item?.kind.startsWith('siriusComponents://semantic?domain=sysml&')
        )
      }
      searchedValue={searchedValue}
    />
  );
};

export const ShowDiagramElementInTextualEditor = ({
  representationElementIds,
  asLastToolUsed,
  searchedValue,
  onInvoked,
}: PaletteToolContributionComponentProps) => {
  const { editingContextId } = useContext<DiagramContextValue>(DiagramContext);
  const store = useStoreApi<Node<NodeData>, Edge<EdgeData>>();
  const { hidePalette } = usePalette();
  const elementId = representationElementIds.length === 1 ? representationElementIds[0] : undefined;
  const state = store.getState();
  const target = elementId ? (state.nodeLookup.get(elementId) ?? state.edgeLookup.get(elementId))?.data : undefined;
  const item = target?.targetObjectId
    ? {
        id: target.targetObjectId,
        label: { styledStringFragments: [{ text: target.targetObjectLabel }] },
      }
    : null;
  return (
    <ShowInTextualEditorAction
      editingContextId={editingContextId}
      item={item}
      onClose={() => {
        onInvoked();
        hidePalette();
      }}
      applicable={
        !!(!asLastToolUsed && target?.targetObjectKind.startsWith('siriusComponents://semantic?domain=sysml&'))
      }
      searchedValue={searchedValue}
    />
  );
};
