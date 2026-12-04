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

import { gql, useQuery } from '@apollo/client';
import {
  useSelection,
  RepresentationComponentProps,
  RepresentationLoadingIndicator,
  WorkbenchMainRepresentationHandle,
} from '@eclipse-sirius/sirius-components-core';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import { ForwardedRef, forwardRef, JSX, lazy, Suspense, useEffect, useImperativeHandle } from 'react';

const TextualViewEditor = lazy(() =>
  import('./TextualViewEditor').then(({ TextualViewEditor }) => ({ default: TextualViewEditor }))
);

export const TEXTUAL_VIEW_REPRESENTATION_KIND = 'siriusComponents://representation?type=TextualView';

const getTextualViewContent = gql`
  query getTextualViewContent($editingContextId: ID!, $representationId: ID!) {
    viewer {
      editingContext(editingContextId: $editingContextId) {
        textualViewContent(representationId: $representationId) { documentId text }
      }
    }
  }
`;

interface TextualViewContentData {
  viewer: { editingContext: { textualViewContent: { documentId: string; text: string } | null } | null };
}

export const TextualViewRepresentation = forwardRef<WorkbenchMainRepresentationHandle, RepresentationComponentProps>(
  (
    { editingContextId, representationId }: RepresentationComponentProps,
    ref: ForwardedRef<WorkbenchMainRepresentationHandle>
  ): JSX.Element => {
    const { data, loading, error } = useQuery<TextualViewContentData>(getTextualViewContent, {
      variables: { editingContextId, representationId },
      fetchPolicy: 'network-only',
    });
    const content = data?.viewer.editingContext?.textualViewContent;
    const { selection, setSelection } = useSelection();
    useEffect(() => {
      if (content && selection.entries.length === 1 && selection.entries[0]?.id === representationId) {
        setSelection({ entries: [{ id: content.documentId }] });
      }
    }, [content, representationId, selection, setSelection]);
    useImperativeHandle(
      ref,
      () => {
        return {
          id: representationId,
          applySelection: null,
        };
      },
      [representationId]
    );

    if (loading) {
      return <RepresentationLoadingIndicator />;
    }
    const text = content?.text;
    if (error || text == null) {
      return <Alert severity="warning">{error?.message ?? 'The textual editor is unavailable.'}</Alert>;
    }
    return (
      <Box sx={{ height: '100%', minHeight: 0 }}>
        <Suspense fallback={<RepresentationLoadingIndicator />}>
          <TextualViewEditor text={text} />
        </Suspense>
      </Box>
    );
  }
);
