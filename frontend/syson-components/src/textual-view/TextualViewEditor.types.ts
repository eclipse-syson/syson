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

export interface TextualElementRange {
  elementId: string;
  start: number;
  end: number;
}

export interface TextualViewEditorProps {
  dirty: boolean;
  onDirtyChange: (dirty: boolean) => void;
  elementRanges: TextualElementRange[];
  documentId: string;
  text: string;
  reveal: { offset: number } | null;
}
