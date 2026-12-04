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
import Button from '@mui/material/Button';
import { ForwardedRef, forwardRef, JSX, lazy, Suspense, useEffect, useImperativeHandle, useState } from 'react';

import { useTextualDraft } from './useTextualDraft';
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
          readOnly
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
        readOnly: boolean;
        text: string;
        elementRanges: TextualElementRange[];
      } | null;
    } | null;
  };
}

export const TextualViewRepresentation = forwardRef<WorkbenchMainRepresentationHandle, RepresentationComponentProps>(
  (
    { editingContextId, representationId, readOnly }: RepresentationComponentProps,
    ref: ForwardedRef<WorkbenchMainRepresentationHandle>
  ): JSX.Element => {
    const [discardCount, setDiscardCount] = useState(0);
    const { data, loading, error, refetch } = useQuery<TextualViewContentData>(getTextualViewContent, {
      variables: { editingContextId, representationId },
      fetchPolicy: 'network-only',
    });
    const content = data?.viewer.editingContext?.textualViewContent;
    const key =
      content && !content.readOnly && !readOnly ? `syson.textualDraft/${editingContextId}/${content.documentId}` : null;
    const { draft, writable, error: draftError, changeDraft } = useTextualDraft(key);
    const dirty = draft !== null;
    const { data: revisions, error: revisionError } = useQuery<{
      viewer: { editingContext: { textualDocumentRevision: string | null } | null };
    }>(getTextualDocumentRevision, {
      variables: { editingContextId, documentId: content?.documentId },
      skip: !content,
      pollInterval: 1000,
      fetchPolicy: 'no-cache',
    });
    const revision = revisions?.viewer.editingContext?.textualDocumentRevision;
    const pendingRefresh =
      !!content && revision !== undefined && (draft ? draft.revision : content.revision) !== revision;
    useEffect(() => {
      if (dirty || !pendingRefresh) {
        return;
      }

      void refetch().catch(() => {
        /* The query exposes the error to the editor. */
      });
    }, [dirty, pendingRefresh, revision, refetch]);
    const { selection, setSelection } = useSelection();
    const [reveal, setReveal] = useState<{ text: string; offset: number | null } | null>(null);
    const [revealMissing, setRevealMissing] = useState(false);
    useEffect(() => {
      if (content && selection.entries.length === 1 && selection.entries[0]?.id === representationId) {
        const entry = selection.entries[0];
        if ('revealElementId' in entry && typeof entry.revealElementId === 'string') {
          const range = content.elementRanges.find((range) => range.elementId === entry.revealElementId);
          setReveal({ text: content.text, offset: range?.start ?? null });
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
        {dirty && (
          <Alert
            severity="info"
            role="status"
            action={
              <Button
                color="inherit"
                onClick={() => {
                  if (changeDraft(null)) {
                    setDiscardCount((count) => count + 1);
                  }
                }}>
                Discard draft
              </Button>
            }>
            Local draft
          </Alert>
        )}
        {draftError && <Alert severity="warning">{draftError}</Alert>}
        {key && !writable && !draftError && (
          <Alert severity="info" role="status">
            Read-only. This document is open for editing in another browser tab. Close that editor to edit here.
          </Alert>
        )}
        {pendingRefresh && (
          <Alert severity="info" role="status">
            {dirty ? 'Model changed. Your local edits are preserved.' : 'Model changed. Refreshing the text.'}
          </Alert>
        )}
        {revisionError && <Alert severity="warning">Unable to check for model changes.</Alert>}
        {revealMissing && <Alert severity="warning">The declaration could not be located in the displayed text.</Alert>}
        <Box
          sx={{ flex: 1, minHeight: 0 }}
          onKeyDown={(event) => {
            // Monaco handles its own undo stack, including an exhausted one.
            if ((event.ctrlKey || event.metaKey) && ['z', 'y'].includes(event.key.toLowerCase())) {
              event.stopPropagation();
            }
          }}>
          <Suspense fallback={<RepresentationLoadingIndicator />}>
            <TextualViewEditor
              key={`${content.documentId}:${writable}:${discardCount}`}
              draft={draft}
              onDraftChange={changeDraft}
              readOnly={!writable}
              revision={content.revision}
              text={content.text}
              reveal={reveal}
              onRevealMissing={setRevealMissing}
              elementRanges={content.elementRanges}
              documentId={content.documentId}
            />
          </Suspense>
        </Box>
      </Box>
    );
  }
);
