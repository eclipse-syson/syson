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

import { gql, useApolloClient } from '@apollo/client';
import ErrorOutlineIcon from '@mui/icons-material/ErrorOutline';
import Button from '@mui/material/Button';
import Popover from '@mui/material/Popover';
import { useEffect, useMemo, useRef, useState } from 'react';
import { parseDiagnostic } from './textualDiagnostic';

const validateDraft = gql`
  query validateTextualDraft($editingContextId: ID!, $documentId: ID!, $text: String!, $snapshotId: ID) {
    viewer {
      editingContext(editingContextId: $editingContextId) {
        textualDraftDiagnostics(documentId: $documentId, text: $text, snapshotId: $snapshotId)
      }
    }
  }
`;

interface ValidationInput {
  editingContextId: string;
  documentId: string | undefined;
  attempt: number;
  snapshotId: string | null | undefined;
  text: string | undefined;
  revision: string | null | undefined;
}

interface ValidationData {
  viewer: { editingContext: { textualDraftDiagnostics: string[] | null } | null };
}

export function useTextualDraftValidation({
  editingContextId,
  documentId,
  snapshotId,
  text,
  revision,
  attempt,
}: ValidationInput) {
  const client = useApolloClient();
  const [result, setResult] = useState<(ValidationInput & { outcome: 'checking' | 'unavailable' | string[] }) | null>(
    null
  );
  useEffect(() => {
    if (!documentId || text === undefined) {
      return;
    }
    const controller = new AbortController();
    const input = { editingContextId, documentId, snapshotId, text, revision, attempt };
    const timer = window.setTimeout(async () => {
      setResult({ ...input, outcome: 'checking' });
      try {
        const { data } = await client.query<ValidationData>({
          query: validateDraft,
          variables: { editingContextId, documentId, snapshotId, text },
          fetchPolicy: 'no-cache',
          context: { queryDeduplication: false, fetchOptions: { signal: controller.signal } },
        });
        if (!controller.signal.aborted) {
          const outcome = data.viewer.editingContext?.textualDraftDiagnostics ?? 'unavailable';
          setResult({ ...input, outcome });
        }
      } catch {
        if (!controller.signal.aborted) {
          setResult({ ...input, outcome: 'unavailable' });
        }
      }
    }, 1000);
    return () => {
      window.clearTimeout(timer);
      controller.abort();
    };
  }, [client, editingContextId, documentId, snapshotId, text, revision, attempt]);

  if (
    !result ||
    result.attempt !== attempt ||
    result.snapshotId !== snapshotId ||
    result.text !== text ||
    result.revision !== revision ||
    result.documentId !== documentId ||
    result.editingContextId !== editingContextId
  ) {
    return 'pending';
  }
  return result.outcome;
}

export function TextualDraftValidation({ result }: { result: ReturnType<typeof useTextualDraftValidation> }) {
  if (result === 'pending') {
    return <span role="status">Validation pending</span>;
  }
  if (result === 'checking') {
    return <span role="status">Validating draft…</span>;
  }
  if (result === 'unavailable') {
    return <span role="status">Draft validation is unavailable.</span>;
  }
  if (result.length) {
    return (
      <span role="status">
        {result.length} {result.length === 1 ? 'problem' : 'problems'}
      </span>
    );
  }
  return <span role="status">Draft syntax and references are valid.</span>;
}

export function TextualDraftDiagnosticsButton({
  diagnostics,
  onNavigate,
}: {
  diagnostics: string[];
  onNavigate: (message: string) => void;
}) {
  const [anchor, setAnchor] = useState<HTMLButtonElement | null>(null);
  const [open, setOpen] = useState<boolean>(false);
  const entries = useMemo(
    () => diagnostics.map((message) => ({ message, location: parseDiagnostic(message) })),
    [diagnostics]
  );
  const pendingNavigation = useRef<string | null>(null);
  return (
    <>
      <Button
        size="small"
        color="error"
        variant="contained"
        disableElevation
        startIcon={<ErrorOutlineIcon />}
        aria-haspopup="dialog"
        aria-expanded={open}
        onClick={(event) => {
          setAnchor(event.currentTarget);
          setOpen(true);
        }}>
        View diagnostics
      </Button>
      <Popover
        open={open}
        disableRestoreFocus={pendingNavigation.current !== null}
        anchorEl={anchor}
        onClose={() => setOpen(false)}
        anchorOrigin={{ vertical: 'bottom', horizontal: 'left' }}
        transformOrigin={{ vertical: 'top', horizontal: 'left' }}
        slotProps={{
          transition: {
            onExited: () => {
              setAnchor(null);
              const message = pendingNavigation.current;
              pendingNavigation.current = null;
              if (message !== null) {
                onNavigate(message);
              }
            },
          },
          paper: {
            role: 'dialog',
            'aria-label': 'Draft diagnostics',
            sx: {
              px: 2,
              maxWidth: 'min(60ch, 90vw)',
              maxHeight: '40vh',
              overflowWrap: 'anywhere',
              typography: 'body2',
            },
          },
        }}>
        {anchor &&
          entries.map(({ message, location }, index) =>
            location ? (
              <Button
                key={index}
                color="inherit"
                sx={{ display: 'block', textAlign: 'left', textTransform: 'none', my: 1 }}
                onClick={() => {
                  pendingNavigation.current = location.label;
                  setOpen(false);
                }}>
                {location.label}
              </Button>
            ) : (
              <p key={index}>{message}</p>
            )
          )}
      </Popover>
    </>
  );
}
