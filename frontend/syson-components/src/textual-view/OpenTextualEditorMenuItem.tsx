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

import { gql, useMutation } from '@apollo/client';
import { useMultiToast, useSelection } from '@eclipse-sirius/sirius-components-core';
import { fuzzyMatch, PaletteToolOverriddenContributionComponentProps } from '@eclipse-sirius/sirius-components-palette';
import { TreeItemContextMenuComponentProps, TreePaletteContext } from '@eclipse-sirius/sirius-components-trees';
import MenuItem from '@mui/material/MenuItem';
import { forwardRef, useContext } from 'react';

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

export const OpenTextualEditorMenuItem = forwardRef<
  HTMLLIElement,
  Pick<TreeItemContextMenuComponentProps, 'editingContextId' | 'item' | 'onClose'>
>(({ editingContextId, item, onClose }, ref) => {
  const { setSelection } = useSelection();
  const { addErrorMessage } = useMultiToast();
  const [open, { loading }] = useMutation<{ createRepresentation: OpenResult }>(openTextualEditor, {
    onCompleted: ({ createRepresentation }) => {
      if (createRepresentation.__typename === 'CreateRepresentationSuccessPayload') {
        setSelection({ entries: [{ id: createRepresentation.representation.id }] });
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
      Open in Textual Editor
    </MenuItem>
  );
});

export const OpenTextualEditorPaletteTool = forwardRef<HTMLLIElement, PaletteToolOverriddenContributionComponentProps>(
  ({ tool, searchedValue, onInvoked }, ref) => {
    const { editingContextId, item, onClose } = useContext(TreePaletteContext);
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
