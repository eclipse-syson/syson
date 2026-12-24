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

import { gql, useMutation, useQuery, useSubscription } from '@apollo/client';
import {
  useSelection,
  RepresentationComponentProps,
  WorkbenchMainRepresentationHandle,
} from '@eclipse-sirius/sirius-components-core';
import LocationSearchingIcon from '@mui/icons-material/LocationSearchingOutlined';
import SearchIcon from '@mui/icons-material/SearchOutlined';
import WrapTextIcon from '@mui/icons-material/WrapTextOutlined';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import CircularProgress from '@mui/material/CircularProgress';
import IconButton from '@mui/material/IconButton';
import Tooltip from '@mui/material/Tooltip';
import {
  ForwardedRef,
  forwardRef,
  JSX,
  KeyboardEvent,
  lazy,
  Suspense,
  useCallback,
  useEffect,
  useImperativeHandle,
  useRef,
  useMemo,
  useState,
} from 'react';

import { textualDraftStorageKey } from './textualDraftStorage';
import { parseDiagnostic } from './textualDiagnostic';
import {
  TextualDraftDiagnosticsButton,
  TextualDraftValidation,
  useTextualDraftValidation,
} from './TextualDraftValidation';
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
          project {
            revision
            documents {
              documentId
              revision
            }
            libraries
          }
          dependencyIds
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

const textualProjectRevision = gql`
  subscription textualProjectRevision($editingContextId: ID!) {
    textualProjectRevision(editingContextId: $editingContextId) {
      revision
      documents {
        documentId
        revision
      }
      libraries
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

interface ProjectRevision {
  revision: string | null;
  documents: { documentId: string; revision: string }[];
  libraries: string[];
}

interface TextualViewContentData {
  viewer: {
    editingContext: {
      textualViewContent: {
        documentId: string;
        snapshotId: string | null;
        revision: string | null;
        project: ProjectRevision;
        dependencyIds: string[];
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
    const { data, previousData, loading, error, refetch } = useQuery<TextualViewContentData>(getTextualViewContent, {
      variables: { editingContextId, representationId },
      fetchPolicy: 'network-only',
    });
    // A failed refresh keeps the last text on screen, with the reason of the failure.
    const content = (data ?? previousData)?.viewer.editingContext?.textualViewContent;
    const key =
      content && !content.readOnly && !readOnly ? textualDraftStorageKey(editingContextId, content.documentId) : null;
    const { draft, writable, error: draftError, changeDraft } = useTextualDraft(key);
    const dirty = draft !== null;
    // The changes made from a text that SysON cannot read back could never be saved: the server gives it no snapshot.
    const unreadable = !draft && !!content?.syntaxErrors.length;
    const snapshotUnavailable = !draft && !!content && !content.readOnly && !unreadable && !content.snapshotId;
    const [project, setProject] = useState<ProjectRevision>();
    const { error: revisionError } = useSubscription<{ textualProjectRevision: ProjectRevision }>(
      textualProjectRevision,
      {
        variables: { editingContextId },
        fetchPolicy: 'no-cache',
        onData: ({ data }) => {
          const next = data.data?.textualProjectRevision;
          if (next) {
            setProject((previous) =>
              !previous || (next.revision ?? '') > (previous.revision ?? '') ? next : previous
            );
          }
        },
      }
    );
    const projectIsNewer = !!project && (project.revision ?? '') > (content?.project.revision ?? '');
    const revision = projectIsNewer
      ? project.documents.find(({ documentId }) => documentId === content?.documentId)?.revision ?? null
      : content?.revision;
    const [validationAttempt, setValidationAttempt] = useState<number>(0);
    const retryValidation = useCallback(() => setValidationAttempt((attempt) => attempt + 1), []);
    const validation = useTextualDraftValidation({
      editingContextId,
      documentId: content?.documentId,
      snapshotId: draft?.snapshotId,
      text: draft?.saveId ? undefined : draft?.text,
      attempt: validationAttempt,
      revision: projectIsNewer ? project.revision : content?.project.revision,
    });
    useEffect(() => {
      if (validation !== 'unavailable') {
        return undefined;
      }
      window.addEventListener('online', retryValidation);
      return () => window.removeEventListener('online', retryValidation);
    }, [validation, retryValidation]);
    const [mutate] = useMutation<{
      saveTextualDraft: { __typename: 'SuccessPayload' } | { __typename: 'ErrorPayload'; messages: { body: string }[] };
    }>(saveTextualDraft);
    const inFlight = useRef<boolean>(false);
    const attemptedSaveId = useRef<string | null>(null);
    const [saving, setSaving] = useState<boolean>(false);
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
        setSaveError('The browser could not store the save request. Your draft is kept. Try saving again.');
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
          retryValidation();
          setSaveError(payload.messages.map((message) => message.body).join(' '));
        } else if (payload?.__typename === 'SuccessPayload') {
          await refetch();
          changeDraft(null);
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
      if (!saveQueued || validation === 'unavailable' || (Array.isArray(validation) && validation.length > 0)) {
        setQueuedDraft(null);
      } else if (canSave) {
        setQueuedDraft(null);
        void save();
      }
    }, [queuedDraft, saveQueued, validation, canSave, save]);
    const dependenciesChanged =
      !!content &&
      projectIsNewer &&
      (project.libraries.length !== content.project.libraries.length ||
        project.libraries.some((library, index) => library !== content.project.libraries[index]) ||
        content.dependencyIds.some(
          (dependency) =>
            project.documents.find(({ documentId }) => documentId === dependency)?.revision !==
            content.project.documents.find(({ documentId }) => documentId === dependency)?.revision
        ));
    const pendingRefresh =
      !!content && (dependenciesChanged || (draft ? draft.revision : content.revision) !== revision);
    useEffect(() => {
      if (dirty || !pendingRefresh) {
        return;
      }

      const refresh = window.setTimeout(() => {
        void refetch().catch(() => {
          /* The query exposes the error to the editor. */
        });
      }, 250);
      return () => window.clearTimeout(refresh);
    }, [dirty, pendingRefresh, project?.revision, refetch]);
    const { selection, setSelection } = useSelection();
    const [reveal, setReveal] = useState<{ text: string; elementId: string | null } | null>(null);
    const [revealMissing, setRevealMissing] = useState<boolean>(false);
    const revealRange = useCallback(
      (range?: TextualElementRange) => {
        if (content) {
          setReveal({ text: content.text, elementId: range?.elementId ?? null });
        }
      },
      [content]
    );
    const selectedRange =
      selection.entries.length === 1
        ? content?.elementRanges.find((range) => range.elementId === selection.entries[0]?.id)
        : undefined;
    useEffect(() => {
      if (content && selection.entries.length === 1 && selection.entries[0]?.id === representationId) {
        const entry = selection.entries[0];
        if ('revealElementId' in entry && typeof entry.revealElementId === 'string') {
          const range = content.elementRanges.find((range) => range.elementId === entry.revealElementId);
          revealRange(range);
          setSelection({ entries: [{ id: range?.elementId ?? content.documentId }] });
          return;
        }
        setSelection({ entries: [{ id: content.documentId }] });
      }
    }, [content, representationId, revealRange, selection, setSelection]);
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

    const diagnosticScope = useMemo(
      () => Symbol('diagnostic-model'),
      [content?.documentId, writable, draft?.text, content?.text]
    );
    const [revealDiagnostic, setRevealDiagnostic] = useState<{ message: string; scope: symbol }>();
    const consumeDiagnostic = useCallback(() => setRevealDiagnostic(undefined), []);
    useEffect(() => {
      setRevealDiagnostic((request) => (request?.scope === diagnosticScope ? request : undefined));
    }, [diagnosticScope]);
    const [editorReady, setEditorReady] = useState<boolean>(false);
    const [wordWrap, setWordWrap] = useState<boolean>(false);
    const searchRef = useRef<(() => void) | null>(null);
    const draftActionsRef = useRef<HTMLDivElement>(null);
    const canReveal = editorReady && !!selectedRange;
    const revealLabel = 'Reveal selection in the textual editor';
    const displayedDiagnostics = unreadable
      ? content?.syntaxErrors
      : draft && !draft.saveId && Array.isArray(validation)
      ? validation
      : undefined;
    const status = dirty ? 'Local draft' : writable && !unreadable && !snapshotUnavailable ? 'Saved' : 'Read-only';
    if (!content && !loading) {
      return <Alert severity="warning">{error?.message ?? 'The textual editor is unavailable.'}</Alert>;
    }
    return (
      <Box
        sx={{ height: '100%', minHeight: 0, minWidth: 0, display: 'flex', flexDirection: 'column' }}
        onKeyDownCapture={(event) => {
          if (isSaveShortcut(event)) {
            event.preventDefault();
            event.stopPropagation();
            if (!event.repeat && canRequestSave && draft) {
              if (canSave) {
                void save();
              } else if (typeof validation === 'string') {
                setQueuedDraft(draft);
                if (validation === 'unavailable') {
                  retryValidation();
                }
              }
            }
          }
        }}>
        <Box
          role="group"
          aria-label="Textual editor actions"
          sx={{
            flexShrink: 0,
            minHeight: 36,
            display: 'flex',
            flexWrap: 'wrap',
            alignItems: 'center',
            gap: 1.5,
            px: 1,
            borderBottom: 1,
            borderColor: 'divider',
          }}>
          <Box ref={draftActionsRef} sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
            <Button
              variant="contained"
              disabled={!canSave || saveQueued}
              size="small"
              aria-keyshortcuts="Control+S Meta+S"
              onClick={save}>
              Save
            </Button>
            <Box component="span" sx={{ typography: 'body2', color: 'text.secondary' }}>
              or
            </Box>
            <Button
              variant="contained"
              disabled={!dirty || saving}
              size="small"
              sx={{ '&.Mui-focusVisible': { outline: '2px solid currentColor', outlineOffset: '-3px' } }}
              onClick={() => {
                if (changeDraft(null)) {
                  // The model text comes with a new snapshot, in case the server no longer holds the draft's one.
                  void refetch().catch(() => {
                    /* The query exposes the error to the editor. */
                  });
                }
              }}>
              Discard draft
            </Button>
          </Box>
          {draft && !draft.saveId && validation === 'unavailable' && (
            <Button size="small" onClick={retryValidation}>
              Retry validation
            </Button>
          )}
          {!!displayedDiagnostics?.length && (
            <TextualDraftDiagnosticsButton
              diagnostics={displayedDiagnostics}
              onNavigate={(message) => setRevealDiagnostic({ message, scope: diagnosticScope })}
            />
          )}
          {draft?.saveId && !saving && (
            <Button size="small" onClick={save}>
              Confirm save
            </Button>
          )}
          <Box sx={{ ml: 'auto', display: 'flex', alignItems: 'center', gap: 0.5 }}>
            <Tooltip title="Search">
              <span>
                <IconButton
                  size="small"
                  aria-label="Search"
                  disabled={!editorReady}
                  onClick={() => searchRef.current?.()}>
                  <SearchIcon />
                </IconButton>
              </span>
            </Tooltip>
            <Tooltip title="Word wrap">
              <IconButton
                size="small"
                aria-label="Word wrap"
                aria-pressed={wordWrap}
                color={wordWrap ? 'primary' : 'default'}
                sx={{ '&[aria-pressed="true"]': { bgcolor: 'action.selected' } }}
                onClick={() => setWordWrap((previous) => !previous)}>
                <WrapTextIcon />
              </IconButton>
            </Tooltip>
            <Tooltip title={canReveal ? revealLabel : 'Select an element in this document to reveal it'}>
              <Box component="span">
                <IconButton
                  size="small"
                  aria-label={revealLabel}
                  disabled={!canReveal}
                  onClick={() => revealRange(selectedRange)}>
                  <LocationSearchingIcon />
                </IconButton>
              </Box>
            </Tooltip>
          </Box>
        </Box>
        <Box role="group" aria-label="Textual editor status" sx={{ flexShrink: 0 }}>
          <Box
            sx={{
              minHeight: 22,
              minWidth: 0,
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
            {!editorReady && (
              <CircularProgress
                size={16}
                color="inherit"
                disableShrink
                aria-hidden="true"
                sx={{ '@media (prefers-reduced-motion: reduce)': { display: 'none' } }}
              />
            )}
            <span>
              Editor state: <span role="status">{editorReady ? status : 'Loading textual editor…'}</span>
            </span>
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
          </Box>
          {error && (
            <Alert severity="warning" sx={{ borderRadius: 0 }}>
              The text may be out of date. {error.message}
            </Alert>
          )}
          {content && unreadable && (
            <Alert severity="error" sx={{ borderRadius: 0 }}>
              SysON cannot read back the text it wrote for this document, so the text cannot be edited. Edit the model
              in another representation, and please report this problem. First error:{' '}
              {parseDiagnostic(content.syntaxErrors[0] ?? '')?.label ?? content.syntaxErrors[0]}
            </Alert>
          )}
          {snapshotUnavailable && (
            <Alert severity="warning" sx={{ borderRadius: 0 }}>
              The project is too large to keep a merge snapshot. The text is read-only.
            </Alert>
          )}
        </Box>
        <Box
          sx={{
            flex: 1,
            minHeight: 0,
            // Keep wrapped Monaco tooltips from covering the find controls.
            '&:has(.find-widget.visible) .context-view:has(.workbench-hover-container > .monaco-hover.compact)': {
              minWidth: 'max-content',
            },
          }}
          onKeyDown={(event) => {
            // Monaco handles its own undo stack, including an exhausted one.
            if ((event.ctrlKey || event.metaKey) && ['z', 'y'].includes(event.key.toLowerCase())) {
              event.stopPropagation();
            }
          }}>
          <Suspense fallback={null}>
            {content && (
              <TextualViewEditor
                key={`${content.documentId}:${writable}`}
                draft={draft}
                revealDiagnostic={revealDiagnostic?.scope === diagnosticScope ? revealDiagnostic : undefined}
                onDiagnosticHandled={consumeDiagnostic}
                draftActionsRef={draftActionsRef}
                diagnostics={
                  draft
                    ? Array.isArray(validation) || validation === 'unavailable'
                      ? validation
                      : undefined
                    : content.syntaxErrors
                }
                onDraftChange={(value) => {
                  if (!inFlight.current) {
                    setSaveError(null);
                    changeDraft(value);
                  }
                }}
                snapshotId={content.snapshotId}
                readOnly={!writable || saving || !!draft?.saveId || unreadable || snapshotUnavailable}
                wordWrap={wordWrap}
                revision={content.revision}
                text={content.text}
                reveal={reveal}
                onRevealMissing={setRevealMissing}
                elementRanges={content.elementRanges}
                documentId={content.documentId}
                onReady={(search) => {
                  searchRef.current = search;
                  setEditorReady(true);
                }}
              />
            )}
          </Suspense>
        </Box>
      </Box>
    );
  }
);
