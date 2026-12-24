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

import { useSelection } from '@eclipse-sirius/sirius-components-core';
import Editor, { loader } from '@monaco-editor/react';
import 'monaco-editor/esm/vs/base/browser/ui/codicons/codicon/codicon.css';
import 'monaco-editor/esm/vs/editor/contrib/find/browser/findController.js';
import 'monaco-editor/esm/vs/editor/contrib/gotoError/browser/gotoError.js';
import 'monaco-editor/esm/vs/editor/contrib/snippet/browser/snippetController2.js';
import 'monaco-editor/esm/vs/editor/contrib/suggest/browser/suggestController.js';
import 'monaco-editor/esm/vs/editor/contrib/wordOperations/browser/wordOperations.js';
import { DefaultLinesDiffComputer } from 'monaco-editor/esm/vs/editor/common/diff/defaultLinesDiffComputer/defaultLinesDiffComputer.js';
import * as monaco from 'monaco-editor/esm/vs/editor/editor.api';
import EditorWorker from 'monaco-editor/esm/vs/editor/editor.worker.js?worker&inline';
import { JSX, useEffect, useLayoutEffect, useRef, useState } from 'react';
import { registerSysMLLanguage, SYSML_LANGUAGE_ID } from './registerSysMLLanguage';
import { TextualDraft, TextualElementRange, TextualViewEditorProps } from './TextualViewEditor.types';
import { parseDiagnostic } from './textualDiagnostic';

globalThis.MonacoEnvironment ??= { getWorker: () => new EditorWorker() };
loader.config({ monaco });

interface LineChange {
  original: { startLineNumber: number; endLineNumberExclusive: number };
  modified: { startLineNumber: number; endLineNumberExclusive: number };
}

// A restored draft has no edit history. Map unchanged lines once, then let Monaco track further edits.
function unchangedLines(original: string[], modified: string[]): Map<number, number> {
  const { changes }: { changes: LineChange[] } = new DefaultLinesDiffComputer().computeDiff(original, modified, {
    ignoreTrimWhitespace: false,
    maxComputationTimeMs: 100,
    computeMoves: false,
  });
  const result = new Map<number, number>();
  let source = 1;
  let target = 1;
  const matchUntil = (end: number) => {
    while (source < end) {
      if (original[source - 1] === modified[target - 1]) {
        result.set(source, target);
      }
      source++;
      target++;
    }
  };
  changes.forEach((change) => {
    matchUntil(change.original.startLineNumber);
    source = change.original.endLineNumberExclusive;
    target = change.modified.endLineNumberExclusive;
  });
  matchUntil(original.length + 1);
  return result;
}

interface TrackedDeclarations {
  text: string;
  elements: TextualElementRange[];
  declarations: monaco.editor.IEditorDecorationsCollection;
  anchors: monaco.editor.IEditorDecorationsCollection;
}

function trackDeclarations(
  editor: monaco.editor.IStandaloneCodeEditor,
  model: monaco.editor.ITextModel,
  text: string,
  ranges: TextualElementRange[]
): TrackedDeclarations {
  const source = model.getValue() === text ? model : monaco.editor.createModel(text);
  try {
    const lines = source === model ? null : unchangedLines(source.getLinesContent(), model.getLinesContent());
    const locate = (offset: number) => {
      const position = source.getPositionAt(offset);
      const line = lines ? lines.get(position.lineNumber) : position.lineNumber;
      return line === undefined ? null : new monaco.Position(line, position.column);
    };
    const elements: TextualElementRange[] = [];
    const declarations: monaco.editor.IModelDeltaDecoration[] = [];
    const anchors: monaco.editor.IModelDeltaDecoration[] = [];
    const options = { stickiness: monaco.editor.TrackedRangeStickiness.NeverGrowsWhenTypingAtEdges };
    for (const range of ranges) {
      const start = locate(range.start);
      if (start) {
        const lineEnd = new monaco.Position(start.lineNumber, model.getLineMaxColumn(start.lineNumber));
        const end = locate(range.end) ?? lineEnd;
        elements.push(range);
        declarations.push({ range: monaco.Range.fromPositions(start, end), options });
        // The entire declaration may still have a range when the user has deleted its header.
        anchors.push({
          range: monaco.Range.fromPositions(start, end.lineNumber === start.lineNumber ? end : lineEnd),
          options,
        });
      }
    }
    return {
      text,
      elements,
      declarations: editor.createDecorationsCollection(declarations),
      anchors: editor.createDecorationsCollection(anchors),
    };
  } finally {
    if (source !== model) {
      source.dispose();
    }
  }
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
  tracked: TrackedDeclarations | null
) => {
  // Treat the indentation and end of a non-empty line as part of the declaration on that line.
  const firstColumn = model.getLineFirstNonWhitespaceColumn(position.lineNumber);
  const lastColumn = model.getLineLastNonWhitespaceColumn(position.lineNumber);
  const column = firstColumn ? Math.max(firstColumn, Math.min(position.column, lastColumn - 1)) : position.column;
  const point = new monaco.Position(position.lineNumber, column);
  // The serializer closes nested ranges before their parents.
  return tracked?.elements.find((_, index) => {
    const range = tracked.declarations.getRange(index);
    return range?.containsPosition(point) && !range.getEndPosition().equals(point);
  });
};

interface MarkerNavigationModel {
  readonly selected: { marker: monaco.editor.IMarker; index: number; total: number } | undefined;
  find(resource: monaco.Uri, position: monaco.IPosition): { index: number; total: number } | undefined;
  move(forward: boolean, model: monaco.editor.ITextModel, position: monaco.Position): boolean;
}

interface MarkerNavigationController extends monaco.editor.IEditorContribution {
  readonly _model?: MarkerNavigationModel;
  readonly _widget?: {
    readonly position: monaco.IPosition | undefined;
    showAtMarker(marker: monaco.editor.IMarker, index: number, total: number): void;
  };
  _getOrCreateModel(resource: monaco.Uri): MarkerNavigationModel;
  close(focusEditor: boolean): void;
}

export const TextualViewEditor = ({
  text,
  reveal,
  onRevealMissing,
  elementRanges,
  documentId,
  draft,
  draftActionsRef,
  diagnostics,
  revealDiagnostic,
  onDiagnosticHandled,
  onDraftChange,
  onReady,
  readOnly,
  wordWrap,
  revision,
  snapshotId,
}: TextualViewEditorProps): JSX.Element => {
  const [editor, setEditor] = useState<monaco.editor.IStandaloneCodeEditor | null>(null);
  useEffect(() => {
    const model = editor?.getModel();
    if (!editor || !model) {
      return;
    }
    const widget = diagnostics && editor.getDomNode()?.querySelector('.marker-widget');
    const peek = widget && widget.closest('.peekview-widget');
    const navigation = widget && editor.getContribution<MarkerNavigationController>('editor.contrib.markerController');
    const markerList = navigation?._model;
    const position = navigation?._widget?.position;
    // Read the displayed diagnostic before Monaco can replace it during a marker refresh.
    const messageLines = widget?.querySelectorAll('.message > div');
    const openDiagnostic =
      messageLines && parseDiagnostic(Array.from(messageLines, (line) => line.textContent).join('\n'))?.description;
    const markers: monaco.editor.IMarkerData[] = [];
    let matches = 0;
    let sameDiagnostic = false;
    for (const message of Array.isArray(diagnostics) ? diagnostics : []) {
      const diagnostic = parseDiagnostic(message);
      if (diagnostic) {
        const { line, offset, description, label } = diagnostic;
        if (line < 1 || line > model.getLineCount()) {
          continue;
        }
        // ANTLR counts code points, whereas Monaco columns count UTF-16 code units.
        const prefix = Array.from(model.getLineContent(line)).slice(0, offset).join('');
        const column = prefix.length + 1;
        const marker = {
          message: label,
          severity: monaco.MarkerSeverity.Error,
          startLineNumber: line,
          startColumn: column,
          endLineNumber: line,
          endColumn: model.getWordAtPosition({ lineNumber: line, column })?.endColumn ?? column + 1,
        };
        markers.push(marker);
        if (position && monaco.Range.containsPosition(marker, position)) {
          matches++;
          sameDiagnostic = description.replace(/\r\n?/g, '\n') === openDiagnostic;
        }
      }
    }

    const keepMessage = matches === 1 && sameDiagnostic;
    if (widget && !keepMessage) {
      navigation?.close(peek?.matches(':focus-within') ?? false);
    }

    // Reuse Monaco's lookup when it refreshes the message, so the ordinal follows the same marker.
    const find = markerList?.find;
    const title = peek?.querySelector('.peekview-title .dirname');
    if (keepMessage && markerList && find && title) {
      markerList.find = (resource, markerPosition) => {
        const problem = find.call(markerList, resource, markerPosition);
        if (problem) {
          const { index, total } = problem;
          title.textContent = `${index} of ${total} ${total === 1 ? 'problem' : 'problems'}`;
        }
        return problem;
      };
    }
    monaco.editor.setModelMarkers(model, 'sysml-draft', markers);
    return () => {
      if (markerList && find) {
        markerList.find = find;
      }
    };
  }, [editor, diagnostics]);
  useEffect(() => {
    if (!editor) {
      return;
    }
    const navigateToProblem = async (direction: 'next' | 'prev') => {
      const model = editor.getModel();
      await editor.getAction(`editor.action.marker.${direction}`)?.run();
      if (!model || editor.getModel() !== model) {
        return;
      }

      // Monaco leaves the caret in place if it is already inside the selected marker.
      const navigation = editor.getContribution<MarkerNavigationController>('editor.contrib.markerController');
      const marker = navigation?._model?.selected?.marker;
      if (marker) {
        editor.setPosition({ lineNumber: marker.startLineNumber, column: marker.startColumn });
      }
    };

    // Keep the standard problem shortcuts within this document. GNOME can intercept Alt+F8.
    const next = editor.addAction({
      id: 'syson.draftProblem.next',
      label: 'Go to Next Draft Problem',
      keybindings: [monaco.KeyCode.F8],
      keybindingContext: 'editorFocus',
      run: () => navigateToProblem('next'),
    });
    const previous = editor.addAction({
      id: 'syson.draftProblem.previous',
      label: 'Go to Previous Draft Problem',
      keybindings: [monaco.KeyMod.Shift | monaco.KeyCode.F8],
      keybindingContext: 'editorFocus',
      run: () => navigateToProblem('prev'),
    });
    return () => {
      next.dispose();
      previous.dispose();
    };
  }, [editor]);
  useEffect(() => {
    const model = editor?.getModel();
    if (!editor || !model || !revealDiagnostic) {
      return;
    }
    // Consume every request, including requests whose marker disappeared during validation.
    onDiagnosticHandled();
    const marker = monaco.editor
      .getModelMarkers({ resource: model.uri, owner: 'sysml-draft' })
      .find(({ message }) => message === revealDiagnostic.message);
    if (!marker) {
      return;
    }

    const position = new monaco.Position(marker.startLineNumber, marker.startColumn);
    const navigation = editor.getContribution<MarkerNavigationController>('editor.contrib.markerController');
    navigation?.close(false);
    editor.setPosition(position);
    editor.revealPositionInCenterIfOutsideViewport(position, monaco.editor.ScrollType.Immediate);
    editor.focus();
    if (!navigation) {
      return;
    }

    // Monaco's initial lookup includes range ends. Advance its selection until the exact marker is selected
    // before showing the native widget, so its message, ordinal, and keyboard navigation all agree.
    const markerList = navigation._getOrCreateModel(model.uri);
    markerList.move(true, model, position);
    const total = markerList.selected?.total ?? 0;
    for (let index = 0; index < total; index++) {
      const selection = markerList.selected;
      if (
        selection &&
        selection.marker.owner === marker.owner &&
        selection.marker.message === marker.message &&
        monaco.Range.equalsRange(selection.marker, marker)
      ) {
        navigation._widget?.showAtMarker(selection.marker, selection.index, selection.total);
        return;
      }
      markerList.move(true, model, position);
    }
    navigation.close(false);
  }, [editor, revealDiagnostic, onDiagnosticHandled]);
  const applyingRefresh = useRef<boolean>(false);
  const dirty = draft !== null;
  const displayed = useRef<
    Pick<TextualDraft, 'text' | 'snapshotId' | 'revision'> & { elementRanges: TextualElementRange[] }
  >({
    text: draft?.baseText ?? text,
    snapshotId: draft ? draft.snapshotId : snapshotId,
    revision: draft ? draft.revision : revision,
    elementRanges,
  });
  const draftShown = useRef<boolean>(dirty);
  const tracked = useRef<TrackedDeclarations | null>(null);
  useLayoutEffect(() => {
    const model = editor?.getModel();
    const draftCleared = draftShown.current && !dirty;
    draftShown.current = dirty;
    if (!editor || !model) {
      return;
    }
    tracked.current ??= trackDeclarations(editor, model, text, elementRanges);
    if (dirty) {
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
      const top = editor.getTopForPosition(position.lineNumber, position.column) - editor.getScrollTop();
      let target: () => monaco.IPosition;
      if (shown === displayed.current.text) {
        const offset = model.getOffsetAt(position);
        const previous = declarationAt(model, position, tracked.current);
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
      editor.setScrollTop(editor.getTopForPosition(caret.lineNumber, caret.column) - top);
      applyingRefresh.current = false;
    }
    if (draftCleared) {
      // Firefox can finish moving focus off the disabled button after this layout effect runs.
      window.requestAnimationFrame(() => {
        const activeElement = document.activeElement;
        if (
          !draftShown.current &&
          editor.getDomNode()?.isConnected &&
          (!activeElement || activeElement === document.body || draftActionsRef?.current?.contains(activeElement))
        ) {
          editor.focus();
        }
      });
    }
    if (shown !== text || displayed.current.elementRanges !== elementRanges) {
      tracked.current.declarations.clear();
      tracked.current.anchors.clear();
      tracked.current = trackDeclarations(editor, model, text, elementRanges);
    }
    displayed.current = { text, revision, snapshotId, elementRanges };
  }, [editor, text, revision, snapshotId, elementRanges, dirty, draftActionsRef]);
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
      const range = declarationAt(model, position, tracked.current);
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
  }, [editor, documentId, selection, setSelection]);
  useEffect(() => {
    const model = editor?.getModel();
    if (editor && model && reveal) {
      const declarations = tracked.current;
      const index =
        declarations?.text === reveal.text
          ? declarations.elements.findIndex((range) => range.elementId === reveal.elementId)
          : -1;
      const range = index >= 0 ? declarations?.anchors.getRange(index) : null;
      if (range && !range.isEmpty()) {
        const position = range.getStartPosition();
        editor.setPosition(position);
        editor.revealPositionInCenter(position);
        editor.focus();
        onRevealMissing(false);
      } else {
        onRevealMissing(true);
      }
    }
  }, [editor, reveal, onRevealMissing]);
  return (
    <Editor
      onMount={(editor) => {
        setEditor(editor);
        onReady(() => {
          editor.focus();
          void editor.getAction('actions.find')?.run();
        });
      }}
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
      loading={null}
      options={{
        ariaLabel: 'SysML v2 text',
        automaticLayout: true,
        lineNumbers: 'on',
        minimap: { enabled: false },
        padding: { top: 8 },
        readOnly,
        wordWrap: wordWrap ? 'on' : 'off',
        scrollBeyondLastLine: false,
      }}
      defaultValue={draft?.text ?? text}
    />
  );
};
