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

import type { TextualDraft } from './TextualViewEditor.types';

const draftKeyPrefix = 'syson.textualDraft/';
const draftRetention = 7 * 24 * 60 * 60 * 1000;

export interface StoredTextualDraft extends TextualDraft {
  lastEditedAt: number;
}

export function textualDraftStorageKey(editingContextId: string, documentId: string): string {
  return `${draftKeyPrefix}${editingContextId}/${documentId}`;
}

/** Reads a draft while holding its document lock, pruning it if it has expired. */
export function readTextualDraft(key: string): StoredTextualDraft | null {
  const item = localStorage.getItem(key);
  if (item === null) {
    return null;
  }
  const value = JSON.parse(item);
  if (
    typeof value?.text !== 'string' ||
    typeof value.baseText !== 'string' ||
    (value.revision !== null && typeof value.revision !== 'string')
  ) {
    throw new Error('Invalid textual draft');
  }
  const now = Date.now();
  if (typeof value.lastEditedAt !== 'number' || !Number.isFinite(value.lastEditedAt)) {
    // Older versions did not record the edit date. Give existing drafts a week from migration.
    const migrated = { ...value, lastEditedAt: now };
    try {
      localStorage.setItem(key, JSON.stringify(migrated));
    } catch {
      // A full store must not prevent restoring a draft.
    }
    return migrated;
  }
  if (now - value.lastEditedAt >= draftRetention) {
    localStorage.removeItem(key);
    return null;
  }
  return value;
}

/**
 * Removes expired drafts for this origin. Pass { all: true } to clear draft storage on logout.
 * Unmount active editors before calling this on logout. The returned keys identify drafts that
 * were skipped because a tab holds their lock or because the expiry check could not read them.
 * The promise rejects if the browser blocks storage or locking.
 */
export async function cleanupTextualDrafts({ all = false } = {}): Promise<string[]> {
  const locks = navigator.locks;
  if (!locks) {
    throw new Error('Textual draft locks are unavailable.');
  }
  const keys = Object.keys(localStorage).filter((key) => key.startsWith(draftKeyPrefix));
  const results = await Promise.all(
    keys.map((key) =>
      locks.request(key, { ifAvailable: true }, (lock) => {
        if (!lock) {
          return key;
        }
        if (all) {
          localStorage.removeItem(key);
        } else {
          try {
            readTextualDraft(key);
          } catch {
            // Keep unreadable drafts for the editor to report or for explicit removal.
            return key;
          }
        }
        return null;
      })
    )
  );
  return results.filter((key) => key !== null);
}
