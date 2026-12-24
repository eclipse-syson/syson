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

import type { RefObject } from 'react';

export interface TextualElementRange {
  elementId: string;
  start: number;
  end: number;
}

export interface TextualDraft {
  baseText: string;
  snapshotId?: string | null;
  saveId?: string;
  revision: string | null;
  text: string;
}

export interface TextualViewEditorProps {
  draft: TextualDraft | null;
  draftActionsRef?: RefObject<HTMLDivElement | null>;
  diagnostics?: string[] | 'unavailable';
  revealDiagnostic?: { message: string };
  onDiagnosticHandled: () => void;
  snapshotId: string | null;
  onDraftChange: (draft: TextualDraft | null) => void;
  onReady: (search: () => void) => void;
  readOnly: boolean;
  wordWrap: boolean;
  revision: string | null;
  elementRanges: TextualElementRange[];
  documentId: string;
  text: string;
  reveal: { text: string; elementId: string | null } | null;
  onRevealMissing: (missing: boolean) => void;
}
