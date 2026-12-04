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
import { JSX, useEffect, useState } from 'react';
import { registerSysMLLanguage, SYSML_LANGUAGE_ID } from './registerSysMLLanguage';
import { TextualViewEditorProps } from './TextualViewEditor.types';

globalThis.MonacoEnvironment ??= { getWorker: () => new EditorWorker() };
loader.config({ monaco });

export const TextualViewEditor = ({ text, reveal, elementRanges, documentId }: TextualViewEditorProps): JSX.Element => {
  const [editor, setEditor] = useState<monaco.editor.IStandaloneCodeEditor | null>(null);
  const { selection, setSelection } = useSelection();
  useEffect(() => {
    if (!editor) {
      return;
    }
    const selectAt = (position: monaco.IPosition) => {
      const model = editor.getModel();
      if (!model) {
        return;
      }
      // Treat the indentation and end of a non-empty line as part of the declaration on that line.
      const firstColumn = model.getLineFirstNonWhitespaceColumn(position.lineNumber);
      const lastColumn = model.getLineLastNonWhitespaceColumn(position.lineNumber);
      const column = firstColumn ? Math.max(firstColumn, Math.min(position.column, lastColumn - 1)) : position.column;
      const offset = model.getOffsetAt({ lineNumber: position.lineNumber, column });
      // The serializer closes nested ranges before their parents.
      const range = elementRanges.find((range) => range.start <= offset && offset < range.end);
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
      beforeMount={registerSysMLLanguage}
      height="100%"
      language={SYSML_LANGUAGE_ID}
      loading={<RepresentationLoadingIndicator />}
      options={{
        ariaLabel: 'SysML v2 text',
        automaticLayout: true,
        lineNumbers: 'on',
        minimap: { enabled: false },
        readOnly: true,
        scrollBeyondLastLine: false,
      }}
      value={text}
    />
  );
};
