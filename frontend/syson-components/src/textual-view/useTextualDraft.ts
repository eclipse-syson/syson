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

import { useEffect, useRef, useState } from 'react';
import { readTextualDraft, type StoredTextualDraft } from './textualDraftStorage';
import { TextualDraft } from './TextualViewEditor.types';

interface DraftState {
  key: string;
  draft: StoredTextualDraft | null;
  writable: boolean;
  error?: string;
}

export function useTextualDraft(key: string | null) {
  const [state, setState] = useState<DraftState | null>(null);
  const owner = useRef<string | null>(null);
  useEffect(() => {
    if (!key) {
      return;
    }
    const controller = new AbortController();
    const released = new Promise<void>((resolve) => controller.signal.addEventListener('abort', () => resolve()));
    const unavailable = () => {
      if (!controller.signal.aborted) {
        setState({
          key,
          draft: null,
          writable: false,
          error: 'Local draft storage is unavailable. The text is read-only.',
        });
      }
    };
    if (navigator.locks) {
      // Only the owning window may read and replace the persisted draft.
      void navigator.locks
        .request(key, { signal: controller.signal }, async () => {
          if (!controller.signal.aborted) {
            owner.current = key;
            let draft: StoredTextualDraft | null = null;
            let error: string | undefined;
            try {
              draft = readTextualDraft(key);
            } catch {
              // An unreadable draft, such as one stored by another version, must not keep the document read-only.
              error = 'The stored draft of this document could not be read. Your next edit replaces it.';
            }
            setState({ key, draft, writable: true, error });
            await released;
          }
        })
        .catch(unavailable);
    } else {
      unavailable();
    }
    return () => {
      owner.current = null;
      controller.abort();
      setState(null);
    };
  }, [key]);

  const current = state?.key === key ? state : null;
  const changeDraft = (draft: TextualDraft | null) => {
    if (!current?.writable || owner.current !== current.key) {
      return false;
    }
    let storedDraft: StoredTextualDraft | null = null;
    try {
      if (draft) {
        const lastEditedAt = current.draft?.text === draft.text ? current.draft.lastEditedAt : Date.now();
        storedDraft = { ...draft, lastEditedAt };
        localStorage.setItem(current.key, JSON.stringify(storedDraft));
      } else {
        localStorage.removeItem(current.key);
      }
      setState({ ...current, draft: storedDraft, error: undefined });
      return true;
    } catch {
      if (!draft?.saveId) {
        setState({
          ...current,
          draft: storedDraft ?? current.draft,
          error: 'The browser could not update the stored draft. Copy your text before closing.',
        });
      }
      return false;
    }
  };
  return { draft: current?.draft ?? null, writable: !!current?.writable, error: current?.error, changeDraft };
}
