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

/// <reference types="vite/client" />

import { RepresentationLoadingIndicator, useSelection } from '@eclipse-sirius/sirius-components-core';
import Editor, { loader } from '@monaco-editor/react';
import * as monaco from 'monaco-editor/esm/vs/editor/editor.api';
import EditorWorker from 'monaco-editor/esm/vs/editor/editor.worker.js?worker&inline';
import { JSX, useEffect, useLayoutEffect, useRef, useState } from 'react';
import { registerSysMLLanguage, SYSML_LANGUAGE_ID } from './registerSysMLLanguage';
import { TextualElementRange, TextualViewEditorProps } from './TextualViewEditor.types';

globalThis.MonacoEnvironment ??= { getWorker: () => new EditorWorker() };
loader.config({ monaco });

// Keep offsets only where the complete line still belongs to an unchanged prefix or suffix.
function correspondingOffset(from: string, to: string, offset: number): number | null {
  if (from === to) {
    return offset;
  }
  const lineStart = offset === 0 ? 0 : from.lastIndexOf('\n', offset - 1) + 1;
  const newline = from.indexOf('\n', offset);
  const samePrefix = to.startsWith(from.slice(0, newline < 0 ? from.length : newline + 1));
  const sameSuffix = to.endsWith(from.slice(lineStart));
  if (samePrefix && sameSuffix && from.length !== to.length) {
    return null;
  }
  if (samePrefix) {
    return offset;
  }
  return sameSuffix ? offset + to.length - from.length : null;
}

const indentation = (line: string): number => line.length - line.trimStart().length;

// Finds where a line of an edited text went in the text SysON wrote from it, whose layout may differ.
function correspondingLine(from: string[], to: string[], index: number): number {
  const key = (line: string) => line.trim();
  let prefix = 0;
  while (prefix <= index && prefix < to.length && key(from[prefix]!) === key(to[prefix]!)) {
    prefix++;
  }
  if (index < prefix) {
    return index;
  }
  let suffix = 0;
  while (
    suffix < from.length - index &&
    suffix < to.length - prefix &&
    key(from[from.length - 1 - suffix]!) === key(to[to.length - 1 - suffix]!)
  ) {
    suffix++;
  }
  if (index >= from.length - suffix) {
    return index + to.length - from.length;
  }
  // Between the first and the last change, follow the nearest line found once in each text.
  const counts = new Map<string, { from: number; to: number; toIndex: number }>();
  from.forEach((line) => {
    const count = counts.get(key(line)) ?? { from: 0, to: 0, toIndex: -1 };
    counts.set(key(line), { ...count, from: count.from + 1 });
  });
  to.forEach((line, toIndex) => {
    const count = counts.get(key(line));
    if (count) {
      counts.set(key(line), { ...count, to: count.to + 1, toIndex });
    }
  });
  const anchorAt = (fromIndex: number) => {
    const count = counts.get(key(from[fromIndex]!));
    return count && count.from === 1 && count.to === 1 && key(from[fromIndex]!) ? count.toIndex : null;
  };
  for (let distance = 0; index - distance >= prefix || index + distance < from.length - suffix; distance++) {
    const above = index - distance >= prefix ? anchorAt(index - distance) : null;
    if (above !== null) {
      return Math.min(above + distance, to.length - 1);
    }
    const below = index + distance < from.length - suffix ? anchorAt(index + distance) : null;
    if (below !== null) {
      return Math.max(below - distance, 0);
    }
  }
  return Math.min(index, Math.max(to.length - suffix - 1, prefix));
}

// Keeps the caret on the same character of a line whose indentation changed.
function correspondingPosition(from: string, to: string, position: monaco.IPosition): monaco.IPosition {
  const fromLines = from.split('\n');
  const toLines = to.split('\n');
  const line = correspondingLine(fromLines, toLines, position.lineNumber - 1);
  const shift = indentation(toLines[line] ?? '') - indentation(fromLines[position.lineNumber - 1] ?? '');
  return { lineNumber: line + 1, column: Math.max(position.column + shift, 1) };
}

const declarationAt = (
  model: monaco.editor.ITextModel,
  position: monaco.IPosition,
  ranges: TextualElementRange[],
  rangeText?: string
) => {
  // Treat the indentation and end of a non-empty line as part of the declaration on that line.
  const firstColumn = model.getLineFirstNonWhitespaceColumn(position.lineNumber);
  const lastColumn = model.getLineLastNonWhitespaceColumn(position.lineNumber);
  const column = firstColumn ? Math.max(firstColumn, Math.min(position.column, lastColumn - 1)) : position.column;
  const offset = model.getOffsetAt({ lineNumber: position.lineNumber, column });
  const sourceOffset = rangeText === undefined ? offset : correspondingOffset(model.getValue(), rangeText, offset);
  // The serializer closes nested ranges before their parents.
  return sourceOffset === null
    ? undefined
    : ranges.find((range) => range.start <= sourceOffset && sourceOffset < range.end);
};

export const TextualViewEditor = ({
  text,
  reveal,
  onRevealMissing,
  elementRanges,
  documentId,
  draft,
  diagnostics,
  onDraftChange,
  readOnly,
  revision,
  snapshotId,
}: TextualViewEditorProps): JSX.Element => {
  const [editor, setEditor] = useState<monaco.editor.IStandaloneCodeEditor | null>(null);
  useEffect(() => {
    const model = editor?.getModel();
    if (!model) {
      return;
    }
    const markers: monaco.editor.IMarkerData[] = [];
    for (const message of diagnostics ?? []) {
      const match = /^line (\d+):(\d+): /.exec(message);
      if (match) {
        const line = Number(match[1]);
        // ANTLR counts code points, whereas Monaco columns count UTF-16 code units.
        const prefix = Array.from(model.getLineContent(line)).slice(0, Number(match[2])).join('');
        const column = prefix.length + 1;
        markers.push({
          message,
          severity: monaco.MarkerSeverity.Error,
          startLineNumber: line,
          startColumn: column,
          endLineNumber: line,
          endColumn: model.getWordAtPosition({ lineNumber: line, column })?.endColumn ?? column + 1,
        });
      }
    }
    monaco.editor.setModelMarkers(model, 'sysml-draft', markers);
  }, [editor, diagnostics]);
  const applyingRefresh = useRef(false);
  const dirty = draft !== null;
  const displayed = useRef({
    text: draft?.baseText ?? text,
    snapshotId: draft ? draft.snapshotId : snapshotId,
    revision: draft ? draft.revision : revision,
    elementRanges,
    rangeText: text,
  });
  const draftShown = useRef(dirty);
  useLayoutEffect(() => {
    const model = editor?.getModel();
    const draftCleared = draftShown.current && !dirty;
    draftShown.current = dirty;
    if (!editor || !model || dirty) {
      return;
    }
    const shown = model.getValue();
    // Text typed before its draft is recorded must not be replaced.
    if (shown !== displayed.current.text && !draftCleared) {
      return;
    }
    const position = editor.getPosition();
    // Setting the text again after a saved or discarded draft also empties the undo stack, which holds its typing.
    // A draft undone to its original text keeps its stack, to be redone.
    if (position && (text !== shown || (draftCleared && shown !== displayed.current.text))) {
      const top = editor.getTopForLineNumber(position.lineNumber) - editor.getScrollTop();
      let target: () => monaco.IPosition;
      if (shown === displayed.current.text) {
        const offset = model.getOffsetAt(position);
        const previous = declarationAt(model, position, displayed.current.elementRanges);
        const next = previous && elementRanges.find((range) => range.elementId === previous.elementId);
        target = () =>
          previous && next
            ? model.getPositionAt(Math.min(next.start + offset - previous.start, next.end))
            : model.validatePosition(position);
      } else {
        // A saved or discarded draft gives way to the text of the model: the caret stays on the line it was on.
        const mapped = correspondingPosition(shown, text, position);
        target = () => model.validatePosition(mapped);
      }
      applyingRefresh.current = true;
      model.setValue(text);
      const caret = target();
      editor.setPosition(caret);
      editor.setScrollTop(editor.getTopForLineNumber(caret.lineNumber) - top);
      applyingRefresh.current = false;
    }
    // The Save and Discard draft buttons disappear with the draft: typing goes on in the text, unless the user went elsewhere.
    if (draftCleared && (!document.activeElement || document.activeElement === document.body)) {
      editor.focus();
    }
    displayed.current = { text, revision, snapshotId, elementRanges, rangeText: text };
  }, [editor, text, revision, snapshotId, elementRanges, dirty]);
  const { selection, setSelection } = useSelection();
  useEffect(() => {
    if (!editor) {
      return;
    }
    const selectAt = (position: monaco.IPosition) => {
      const model = editor.getModel();
      if (!model || applyingRefresh.current) {
        return;
      }
      const range = declarationAt(
        model,
        position,
        displayed.current.elementRanges,
        dirty ? displayed.current.rangeText : undefined
      );
      const id = range?.elementId ?? documentId;
      if (selection.entries.length !== 1 || selection.entries[0]?.id !== id) {
        setSelection({ entries: [{ id }] });
      }
    };
    const cursor = editor.onDidChangeCursorPosition((event) => selectAt(event.position));
    const mouse = editor.onMouseDown((event) => {
      if (event.target.position && event.target.type === monaco.editor.MouseTargetType.CONTENT_TEXT) {
        selectAt(event.target.position);
      }
    });
    return () => {
      cursor.dispose();
      mouse.dispose();
    };
  }, [editor, dirty, elementRanges, documentId, selection, setSelection]);
  useEffect(() => {
    const model = editor?.getModel();
    if (editor && model && reveal) {
      const offset = reveal.offset === null ? null : correspondingOffset(reveal.text, model.getValue(), reveal.offset);
      const position = model.getPositionAt(offset ?? 0);
      editor.setPosition(position);
      editor.revealPositionInCenter(position);
      editor.focus();
      onRevealMissing(offset === null);
    }
  }, [editor, reveal, onRevealMissing]);
  return (
    <Editor
      onMount={setEditor}
      onChange={(value) => {
        if (!applyingRefresh.current && !readOnly && value !== undefined) {
          const base = displayed.current;
          onDraftChange(
            value === base.text
              ? null
              : { text: value, baseText: base.text, revision: base.revision, snapshotId: base.snapshotId }
          );
        }
      }}
      beforeMount={registerSysMLLanguage}
      height="100%"
      language={SYSML_LANGUAGE_ID}
      loading={<RepresentationLoadingIndicator />}
      options={{
        ariaLabel: 'SysML v2 text',
        automaticLayout: true,
        lineNumbers: 'on',
        minimap: { enabled: false },
        readOnly,
        scrollBeyondLastLine: false,
      }}
      defaultValue={draft?.text ?? text}
    />
  );
};
