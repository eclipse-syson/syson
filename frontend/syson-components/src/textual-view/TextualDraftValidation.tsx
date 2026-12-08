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
import { useEffect, useState } from 'react';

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

export function TextualDraftValidation({
  result,
  retry,
}: {
  result: ReturnType<typeof useTextualDraftValidation>;
  retry: () => void;
}) {
  if (result === 'pending') {
    return <span role="status">Validation pending</span>;
  }
  if (result === 'checking') {
    return <span role="status">Validating draft…</span>;
  }
  if (result === 'unavailable') {
    return (
      <>
        <span role="status">Draft validation is unavailable.</span>
        <Button size="small" onClick={retry}>
          Retry validation
        </Button>
      </>
    );
  }
  if (result.length) {
    return <DraftProblems diagnostics={result} />;
  }
  return <span role="status">Draft syntax and references are valid.</span>;
}

function DraftProblems({ diagnostics }: { diagnostics: string[] }) {
  const [anchor, setAnchor] = useState<HTMLButtonElement | null>(null);
  return (
    <>
      <span role="status">
        <Button
          size="small"
          color="error"
          variant="contained"
          disableElevation
          startIcon={<ErrorOutlineIcon />}
          aria-haspopup="dialog"
          aria-expanded={!!anchor}
          onClick={(event) => setAnchor(event.currentTarget)}>
          {diagnostics.length} {diagnostics.length === 1 ? 'problem' : 'problems'}
        </Button>
      </span>
      <Popover
        open={!!anchor}
        anchorEl={anchor}
        onClose={() => setAnchor(null)}
        anchorOrigin={{ vertical: 'bottom', horizontal: 'left' }}
        transformOrigin={{ vertical: 'top', horizontal: 'left' }}
        slotProps={{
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
        {diagnostics.map((message) => (
          <p key={message}>{message}</p>
        ))}
      </Popover>
    </>
  );
}
