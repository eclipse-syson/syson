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

const locationPrefix = /^line (\d+):(\d+): /;

export function parseDiagnostic(message: string) {
  const match = locationPrefix.exec(message);
  if (!match) {
    return null;
  }
  const line = Number(match[1]);
  const offset = Number(match[2]);
  const description = message.slice(match[0].length);
  return { line, offset, description, label: `line ${line}:${offset + 1}: ${description}` };
}
