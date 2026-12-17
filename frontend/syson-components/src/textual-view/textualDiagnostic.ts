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

import type { editor, IRange } from 'monaco-editor/esm/vs/editor/editor.api';

const locationPrefix = /^line (\d+):(\d+)(?:-(\d+):(\d+))?: /;

export function parseDiagnostic(message: string) {
  const match = locationPrefix.exec(message);
  if (!match) {
    return null;
  }
  const line = Number(match[1]);
  const offset = Number(match[2]);
  const end = match[3] === undefined ? null : { line: Number(match[3]), offset: Number(match[4]) };
  const description = message.slice(match[0].length);
  return { line, offset, end, description, label: `line ${line}:${offset + 1}: ${description}` };
}

export function createDiagnosticRangeResolver(
  model: Pick<editor.ITextModel, 'getLineContent' | 'getLineCount' | 'getWordAtPosition'>
) {
  const columnsByLine = new Map<number, number[]>();
  const lineCount = model.getLineCount();

  // ANTLR counts code points, whereas Monaco columns count UTF-16 code units.
  const toColumn = (lineNumber: number, codePointOffset: number) => {
    let columns = columnsByLine.get(lineNumber);
    if (!columns) {
      columns = [1];
      let column = 1;
      for (const codePoint of model.getLineContent(lineNumber)) {
        column += codePoint.length;
        columns.push(column);
      }
      columnsByLine.set(lineNumber, columns);
    }
    return columns[Math.min(codePointOffset, columns.length - 1)] ?? 1;
  };

  return (diagnostic: NonNullable<ReturnType<typeof parseDiagnostic>>): IRange | null => {
    const { line, offset, end } = diagnostic;
    if (line < 1 || line > lineCount) {
      return null;
    }

    const startColumn = toColumn(line, offset);
    if (end && end.line <= lineCount && (end.line > line || (end.line === line && end.offset > offset))) {
      return {
        startLineNumber: line,
        startColumn,
        endLineNumber: end.line,
        endColumn: toColumn(end.line, end.offset),
      };
    }
    return {
      startLineNumber: line,
      startColumn,
      endLineNumber: line,
      endColumn: model.getWordAtPosition({ lineNumber: line, column: startColumn })?.endColumn ?? startColumn + 1,
    };
  };
}
