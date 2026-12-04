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
  useLayoutEffect(() => {
    const model = editor?.getModel();
    if (!editor || !model || dirty || model.getValue() !== displayed.current.text) {
      return;
    }
    const position = editor.getPosition();
    if (position && text !== displayed.current.text) {
      const offset = model.getOffsetAt(position);
      const previous = declarationAt(model, position, displayed.current.elementRanges);
      const next = previous && elementRanges.find((range) => range.elementId === previous.elementId);
      const top = editor.getTopForLineNumber(position.lineNumber) - editor.getScrollTop();
      applyingRefresh.current = true;
      model.setValue(text);
      const target =
        previous && next
          ? model.getPositionAt(Math.min(next.start + offset - previous.start, next.end))
          : model.validatePosition(position);
      editor.setPosition(target);
      editor.setScrollTop(editor.getTopForLineNumber(target.lineNumber) - top);
      applyingRefresh.current = false;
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
