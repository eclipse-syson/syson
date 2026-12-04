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
import { ForwardedRef, forwardRef, JSX, lazy, Suspense, useEffect, useImperativeHandle, useState } from 'react';

import { TextualElementRange } from './TextualViewEditor.types';

const TextualViewEditor = lazy(() =>
  import('./TextualViewEditor').then(({ TextualViewEditor }) => ({ default: TextualViewEditor }))
);

export const TEXTUAL_VIEW_REPRESENTATION_KIND = 'siriusComponents://representation?type=TextualView';

const getTextualViewContent = gql`
  query getTextualViewContent($editingContextId: ID!, $representationId: ID!) {
    viewer {
      editingContext(editingContextId: $editingContextId) {
        textualViewContent(representationId: $representationId) {
          documentId
          revision
          text
          elementRanges {
            elementId
            start
            end
          }
        }
      }
    }
  }
`;

const getTextualDocumentRevision = gql`
  query getTextualDocumentRevision($editingContextId: ID!, $documentId: ID!) {
    viewer {
      editingContext(editingContextId: $editingContextId) {
        textualDocumentRevision(documentId: $documentId)
      }
    }
  }
`;

interface TextualViewContentData {
  viewer: {
    editingContext: {
      textualViewContent: {
        documentId: string;
        revision: string | null;
        text: string;
        elementRanges: TextualElementRange[];
      } | null;
    } | null;
  };
}

export const TextualViewRepresentation = forwardRef<WorkbenchMainRepresentationHandle, RepresentationComponentProps>(
  (
    { editingContextId, representationId }: RepresentationComponentProps,
    ref: ForwardedRef<WorkbenchMainRepresentationHandle>
  ): JSX.Element => {
    const [dirty, setDirty] = useState(false);
    const { data, loading, error, refetch } = useQuery<TextualViewContentData>(getTextualViewContent, {
      variables: { editingContextId, representationId },
      fetchPolicy: 'network-only',
    });
    const content = data?.viewer.editingContext?.textualViewContent;
    const { data: revisions, error: revisionError } = useQuery<{
      viewer: { editingContext: { textualDocumentRevision: string | null } | null };
    }>(getTextualDocumentRevision, {
      variables: { editingContextId, documentId: content?.documentId },
      skip: !content,
      pollInterval: 1000,
      fetchPolicy: 'no-cache',
    });
    const revision = revisions?.viewer.editingContext?.textualDocumentRevision;
    const pendingRefresh = !!content && revision !== undefined && content.revision !== revision;
    useEffect(() => {
      if (dirty || !pendingRefresh) {
        return;
      }

      void refetch().catch(() => {
        /* The query exposes the error to the editor. */
      });
    }, [dirty, pendingRefresh, revision, refetch]);
    const { selection, setSelection } = useSelection();
    const [reveal, setReveal] = useState<{ offset: number; missing: boolean } | null>(null);
    useEffect(() => {
      if (content && selection.entries.length === 1 && selection.entries[0]?.id === representationId) {
        const entry = selection.entries[0];
        if ('revealElementId' in entry && typeof entry.revealElementId === 'string') {
          const range = content.elementRanges.find((range) => range.elementId === entry.revealElementId);
          setReveal({ offset: range?.start ?? 0, missing: !range });
          setSelection({ entries: [{ id: range?.elementId ?? content.documentId }] });
          return;
        }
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

    if (loading && !content) {
      return <RepresentationLoadingIndicator />;
    }
    if (error || !content) {
      return <Alert severity="warning">{error?.message ?? 'The textual editor is unavailable.'}</Alert>;
    }
    return (
      <Box sx={{ height: '100%', minHeight: 0, display: 'flex', flexDirection: 'column' }}>
        {pendingRefresh && (
          <Alert severity="info" role="status">
            {dirty
              ? 'Model changed. Your local edits are preserved.'
              : 'Model changed. Refreshing the text.'}
          </Alert>
        )}
        {revisionError && <Alert severity="warning">Unable to check for model changes.</Alert>}
        {reveal?.missing && (
          <Alert severity="warning">The declaration could not be located in the generated text.</Alert>
        )}
        <Box sx={{ flex: 1, minHeight: 0 }}>
          <Suspense fallback={<RepresentationLoadingIndicator />}>
            <TextualViewEditor
              dirty={dirty}
              onDirtyChange={setDirty}
              text={content.text}
              reveal={reveal}
              elementRanges={content.elementRanges}
              documentId={content.documentId}
            />
          </Suspense>
        </Box>
      </Box>
    );
  }
);
