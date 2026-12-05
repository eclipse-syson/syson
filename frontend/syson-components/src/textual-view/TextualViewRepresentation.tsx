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
import {
  useSelection,
  RepresentationComponentProps,
  RepresentationLoadingIndicator,
  WorkbenchMainRepresentationHandle,
} from '@eclipse-sirius/sirius-components-core';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import {
  ForwardedRef,
  forwardRef,
  JSX,
  KeyboardEvent,
  lazy,
  Suspense,
  useEffect,
  useImperativeHandle,
  useRef,
  useState,
} from 'react';

import { TextualDraftValidation, useTextualDraftValidation } from './TextualDraftValidation';
import { useTextualDraft } from './useTextualDraft';
import { TextualDraft, TextualElementRange } from './TextualViewEditor.types';

const TextualViewEditor = lazy(() =>
  import('./TextualViewEditor').then(({ TextualViewEditor }) => ({ default: TextualViewEditor }))
);

// Matches Ctrl+S or Cmd+S, by key position when the layout, such as a Cyrillic one, types no Latin letter.
const isSaveShortcut = (event: KeyboardEvent): boolean => {
  const key = event.key.toLowerCase();
  return (
    (event.ctrlKey || event.metaKey) &&
    !event.altKey &&
    !event.shiftKey &&
    (key === 's' || (!/^[a-z]$/.test(key) && event.code === 'KeyS'))
  );
};

export const TEXTUAL_VIEW_REPRESENTATION_KIND = 'siriusComponents://representation?type=TextualView';

const getTextualViewContent = gql`
  query getTextualViewContent($editingContextId: ID!, $representationId: ID!) {
    viewer {
      editingContext(editingContextId: $editingContextId) {
        textualViewContent(representationId: $representationId) {
          documentId
          snapshotId
          revision
          readOnly
          text
          elementRanges {
            elementId
            start
            end
          }
          syntaxErrors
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

const saveTextualDraft = gql`
  mutation saveTextualDraft($input: SaveTextualDraftInput!) {
    saveTextualDraft(input: $input) {
      __typename
      ... on ErrorPayload {
        messages {
          body
        }
      }
    }
  }
`;

interface TextualViewContentData {
  viewer: {
    editingContext: {
      textualViewContent: {
        documentId: string;
        snapshotId: string | null;
        revision: string | null;
        readOnly: boolean;
        text: string;
        elementRanges: TextualElementRange[];
        syntaxErrors: string[];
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
    const { data, previousData, loading, error, refetch } = useQuery<TextualViewContentData>(getTextualViewContent, {
      variables: { editingContextId, representationId },
      fetchPolicy: 'network-only',
    });
    // A failed refresh keeps the last text on screen, with the reason of the failure.
    const content = (data ?? previousData)?.viewer.editingContext?.textualViewContent;
    const key =
      content && !content.readOnly && !readOnly ? `syson.textualDraft/${editingContextId}/${content.documentId}` : null;
    const { draft, writable, error: draftError, changeDraft } = useTextualDraft(key);
    const dirty = draft !== null;
    // The changes made from a text that SysON cannot read back could never be saved: the server gives it no snapshot.
    const unreadable = !draft && !!content?.syntaxErrors.length;
    const { data: revisions, error: revisionError } = useQuery<{
      viewer: { editingContext: { textualDocumentRevision: string | null } | null };
    }>(getTextualDocumentRevision, {
      variables: { editingContextId, documentId: content?.documentId },
      skip: !content,
      pollInterval: 1000,
      fetchPolicy: 'no-cache',
    });
    const revision = revisions?.viewer.editingContext?.textualDocumentRevision;
    const [validationAttempt, setValidationAttempt] = useState(0);
    const validation = useTextualDraftValidation({
      editingContextId,
      documentId: content?.documentId,
      snapshotId: draft?.snapshotId,
      text: draft?.saveId ? undefined : draft?.text,
      attempt: validationAttempt,
      revision: revision === undefined ? content?.revision : revision,
    });
    const [mutate] = useMutation<{
      saveTextualDraft: { __typename: 'SuccessPayload' } | { __typename: 'ErrorPayload'; messages: { body: string }[] };
    }>(saveTextualDraft);
    const inFlight = useRef(false);
    const attemptedSaveId = useRef<string | null>(null);
    const [saving, setSaving] = useState(false);
    const [saveError, setSaveError] = useState<string | null>(null);
    const [queuedDraft, setQueuedDraft] = useState<TextualDraft | null>(null);
    const canRequestSave =
      writable &&
      !saving &&
      !draft?.saveId &&
      !readOnly &&
      !content?.readOnly &&
      !!draft?.snapshotId &&
      revision !== null &&
      !revisionError &&
      !draftError;
    const canSave = canRequestSave && !!revision && Array.isArray(validation) && !validation.length;
    const saveQueued = queuedDraft !== null && queuedDraft === draft && canRequestSave;
    const save = async () => {
      if (!draft?.snapshotId || !writable || !content || inFlight.current || (!canSave && !draft.saveId)) {
        return;
      }
      const id = draft.saveId ?? crypto.randomUUID();
      if (!draft.saveId && !changeDraft({ ...draft, saveId: id })) {
        return;
      }
      attemptedSaveId.current = id;
      inFlight.current = true;
      setSaving(true);
      setSaveError(null);
      try {
        const { data } = await mutate({
          variables: {
            input: {
              id,
              editingContextId,
              documentId: content.documentId,
              snapshotId: draft.snapshotId,
              text: draft.text,
            },
          },
        });
        const payload = data?.saveTextualDraft;
        if (payload?.__typename === 'ErrorPayload') {
          changeDraft({ ...draft, saveId: undefined });
          setValidationAttempt((attempt) => attempt + 1);
          setSaveError(payload.messages.map((message) => message.body).join(' '));
        } else if (payload?.__typename === 'SuccessPayload') {
          await refetch();
          if (changeDraft(null)) {
            setDiscardCount((count) => count + 1);
          }
        }
      } catch {
        setSaveError('Save confirmation unavailable. Your draft is kept.');
      } finally {
        inFlight.current = false;
        setSaving(false);
      }
    };
    useEffect(() => {
      if (!writable || !draft?.saveId) {
        return;
      }
      const confirmSave = () => {
        void save();
      };
      if (attemptedSaveId.current !== draft.saveId) {
        confirmSave();
      }
      window.addEventListener('online', confirmSave);
      return () => window.removeEventListener('online', confirmSave);
    }, [writable, draft?.saveId, save]);
    useEffect(() => {
      if (!queuedDraft) {
        return;
      }
      if (!saveQueued || (Array.isArray(validation) && validation.length > 0)) {
        setQueuedDraft(null);
      } else if (canSave) {
        setQueuedDraft(null);
        void save();
      }
    }, [queuedDraft, saveQueued, validation, canSave, save]);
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
    if (!content) {
      return <Alert severity="warning">{error?.message ?? 'The textual editor is unavailable.'}</Alert>;
    }
    return (
      <Box
        sx={{ height: '100%', minHeight: 0, display: 'flex', flexDirection: 'column' }}
        onKeyDownCapture={(event) => {
          if (isSaveShortcut(event)) {
            event.preventDefault();
            event.stopPropagation();
            if (!event.repeat && canRequestSave && draft) {
              if (canSave) {
                void save();
              } else if (typeof validation === 'string') {
                setQueuedDraft(draft);
              }
            }
          }
        }}>
        <Box
          role="group"
          aria-label="Textual editor status"
          sx={{
            flex: '0 0 36px',
            display: 'flex',
            alignItems: 'center',
            gap: 1.5,
            px: 1,
            borderBottom: 1,
            borderColor: 'divider',
            typography: 'caption',
            color: 'text.secondary',
            whiteSpace: 'nowrap',
            overflowX: 'auto',
            '& > *': { flexShrink: 0 },
          }}>
          <span>{dirty ? 'Local draft' : writable && !unreadable ? 'Saved' : 'Read-only'}</span>
          {draft && !draft.saveId && <TextualDraftValidation result={validation} />}
          {pendingRefresh && (dirty || !error) && (
            <Box component="span" role="status" sx={{ color: 'warning.dark' }}>
              {dirty ? 'Model changed. Your local edits are preserved.' : 'Model changed. Refreshing the text.'}
            </Box>
          )}
          {draftError && <span role="alert">{draftError}</span>}
          {key && !writable && !draftError && (
            <span role="status">
              This document is open for editing in another browser tab. Close that editor to edit here.
            </span>
          )}
          {revisionError && <span role="alert">Unable to check for model changes.</span>}
          {revealMissing && <span role="status">The declaration could not be located in the displayed text.</span>}
          {dirty && !draft?.snapshotId && (
            <span role="alert">Original snapshot unavailable. Copy your draft before discarding it.</span>
          )}
          {dirty && saveError && <span role="alert">{saveError}</span>}
          {saveQueued && !canSave && <span role="status">Save queued</span>}
          {saving && <span role="status">Saving…</span>}
          {draft?.saveId && !saving && (
            <Button size="small" onClick={save}>
              Confirm save
            </Button>
          )}
          {canSave && !saveQueued && (
            <Button variant="contained" size="small" aria-keyshortcuts="Control+S Meta+S" onClick={save}>
              Save
            </Button>
          )}
          {dirty && (
            <Button
              disabled={saving}
              size="small"
              color="inherit"
              sx={{ ml: 'auto' }}
              onClick={() => {
                if (changeDraft(null)) {
                  setDiscardCount((count) => count + 1);
                  // The model text comes with a new snapshot, in case the server no longer holds the draft's one.
                  void refetch().catch(() => {
                    /* The query exposes the error to the editor. */
                  });
                }
              }}>
              Discard draft
            </Button>
          )}
        </Box>
        {error && (
          <Alert severity="warning" sx={{ flex: '0 0 auto', borderRadius: 0 }}>
            The text may be out of date. {error.message}
          </Alert>
        )}
        {unreadable && (
          <Alert severity="error" sx={{ flex: '0 0 auto', borderRadius: 0 }}>
            SysON cannot read back the text it wrote for this document, so the text cannot be edited. Edit the model in
            another representation, and please report this problem. First error: {content.syntaxErrors[0]}
          </Alert>
        )}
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
              diagnostics={draft ? (Array.isArray(validation) ? validation : undefined) : content.syntaxErrors}
              onDraftChange={(value) => {
                if (!inFlight.current) {
                  setSaveError(null);
                  changeDraft(value);
                }
              }}
              snapshotId={content.snapshotId}
              readOnly={!writable || saving || !!draft?.saveId || unreadable}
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
