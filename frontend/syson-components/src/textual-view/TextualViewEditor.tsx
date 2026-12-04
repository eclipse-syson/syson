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

const declarationAt = (model: monaco.editor.ITextModel, position: monaco.IPosition, ranges: TextualElementRange[]) => {
  // Treat the indentation and end of a non-empty line as part of the declaration on that line.
  const firstColumn = model.getLineFirstNonWhitespaceColumn(position.lineNumber);
  const lastColumn = model.getLineLastNonWhitespaceColumn(position.lineNumber);
  const column = firstColumn ? Math.max(firstColumn, Math.min(position.column, lastColumn - 1)) : position.column;
  const offset = model.getOffsetAt({ lineNumber: position.lineNumber, column });
  // The serializer closes nested ranges before their parents.
  return ranges.find((range) => range.start <= offset && offset < range.end);
};

export const TextualViewEditor = ({
  text,
  reveal,
  elementRanges,
  documentId,
  draft,
  onDraftChange,
  readOnly,
  revision,
}: TextualViewEditorProps): JSX.Element => {
  const [editor, setEditor] = useState<monaco.editor.IStandaloneCodeEditor | null>(null);
  const applyingRefresh = useRef(false);
  const dirty = draft !== null;
  const displayed = useRef({
    text: draft?.baseText ?? text,
    revision: draft ? draft.revision : revision,
    elementRanges,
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
    displayed.current = { text, revision, elementRanges };
  }, [editor, text, revision, elementRanges, dirty]);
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
      const range = declarationAt(model, position, displayed.current.elementRanges);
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
  }, [editor, elementRanges, documentId, selection, setSelection]);
  useEffect(() => {
    const position = reveal && editor?.getModel()?.getPositionAt(reveal.offset);
    if (editor && position) {
      editor.setPosition(position);
      editor.revealPositionInCenter(position);
      editor.focus();
    }
  }, [editor, reveal]);
  return (
    <Editor
      onMount={setEditor}
      onChange={(value) => {
        if (!applyingRefresh.current && !readOnly && value !== undefined) {
          const base = displayed.current;
          onDraftChange(value === base.text ? null : { text: value, baseText: base.text, revision: base.revision });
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
