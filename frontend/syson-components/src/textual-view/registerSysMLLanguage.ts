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

import { Monaco } from '@monaco-editor/react';

export const SYSML_LANGUAGE_ID = 'sysml';

const declarations = [
  { label: 'part def', insertText: 'part def ${1:PartName} {\n\t$2\n}$0' },
  { label: 'requirement def', insertText: 'requirement def ${1:RequirementName} {\n\t$2\n}$0' },
  { label: 'attribute', insertText: 'attribute ${1:propertyName};$0' },
];

// Word tokens from the SysML grammar and its KerML expression rules.
const keywords = [
  'about',
  'abstract',
  'accept',
  'action',
  'actor',
  'after',
  'alias',
  'all',
  'allocate',
  'allocation',
  'analysis',
  'and',
  'as',
  'assert',
  'assign',
  'assume',
  'at',
  'attribute',
  'bind',
  'binding',
  'by',
  'calc',
  'case',
  'comment',
  'concern',
  'connect',
  'connection',
  'constant',
  'constraint',
  'crosses',
  'decide',
  'def',
  'default',
  'defined',
  'dependency',
  'derived',
  'do',
  'doc',
  'else',
  'end',
  'entry',
  'enum',
  'event',
  'exhibit',
  'exit',
  'expose',
  'filter',
  'first',
  'flow',
  'for',
  'fork',
  'frame',
  'from',
  'hastype',
  'if',
  'implies',
  'import',
  'in',
  'include',
  'individual',
  'inout',
  'interface',
  'istype',
  'item',
  'join',
  'language',
  'library',
  'locale',
  'loop',
  'merge',
  'message',
  'meta',
  'metadata',
  'new',
  'nonunique',
  'not',
  'objective',
  'occurrence',
  'of',
  'or',
  'ordered',
  'out',
  'package',
  'parallel',
  'part',
  'perform',
  'port',
  'private',
  'protected',
  'public',
  'redefines',
  'ref',
  'references',
  'render',
  'rendering',
  'rep',
  'require',
  'requirement',
  'return',
  'satisfy',
  'send',
  'snapshot',
  'specializes',
  'stakeholder',
  'standard',
  'state',
  'subject',
  'subsets',
  'succession',
  'terminate',
  'then',
  'timeslice',
  'to',
  'transition',
  'until',
  'use',
  'variant',
  'variation',
  'verification',
  'verify',
  'via',
  'view',
  'viewpoint',
  'when',
  'while',
  'xor',
];

export const registerSysMLLanguage = (monaco: Monaco): void => {
  if (monaco.languages.getLanguages().some((language) => language.id === SYSML_LANGUAGE_ID)) {
    return;
  }

  monaco.languages.register({ id: SYSML_LANGUAGE_ID, extensions: ['.sysml'], aliases: ['SysML v2'] });
  monaco.languages.registerCompletionItemProvider(SYSML_LANGUAGE_ID, {
    provideCompletionItems(model, position) {
      const { lineNumber, column } = position;
      const beforeCursor = model.getLineContent(lineNumber).slice(0, column - 1);
      const text = model.getValueInRange(new monaco.Range(1, 1, lineNumber, column));
      // Tokenize through the cursor to include comments and quotes opened on earlier lines.
      // The added space only belongs to an identifier token inside an open quoted name.
      const tokens = monaco.editor.tokenize(text + ' ', SYSML_LANGUAGE_ID)[lineNumber - 1];
      if (/^(?:comment|string|identifier)\b/.test(tokens?.[tokens.length - 1]?.type ?? '')) {
        return { suggestions: [] };
      }
      const prefix = beforeCursor.match(/\b(?:part|requirement)[ \t]+\w*$/)?.[0];
      const word = model.getWordAtPosition(position);
      const startColumn = prefix ? column - prefix.length : word?.startColumn ?? column;
      const normalized = prefix?.replace(/[ \t]+/, ' ');
      const matches = normalized ? declarations.filter(({ label }) => label.startsWith(normalized)) : declarations;
      const range = new monaco.Range(lineNumber, startColumn, lineNumber, word?.endColumn ?? column);
      return {
        suggestions: matches.map((declaration) => ({
          ...declaration,
          filterText: prefix ? declaration.label.replace(' ', prefix.match(/[ \t]+/)![0]) : declaration.label,
          kind: monaco.languages.CompletionItemKind.Snippet,
          insertTextRules: monaco.languages.CompletionItemInsertTextRule.InsertAsSnippet,
          range,
        })),
      };
    },
  });
  monaco.languages.setMonarchTokensProvider(SYSML_LANGUAGE_ID, {
    keywords,
    literals: ['false', 'null', 'true'],
    tokenizer: {
      root: [
        [/\/\/?\*/, 'comment', '@blockComment'],
        [/\/\/.*$/, 'comment'],
        [/[a-zA-Z_]\w*/, { cases: { '@keywords': 'keyword', '@literals': 'constant', '@default': 'identifier' } }],
        [/'/, 'identifier', '@quotedName'],
        [/"/, 'string', '@string'],
        [/\.\.|\.\?/, 'operator'],
        [/(?:\d*\.\d+|\d+)(?:[eE][+-]?\d+)?/, 'number'],
        [/[{}()[\]]/, '@brackets'],
        [/[;,.]/, 'delimiter'],
        [/[<>=:+\-*/|&!~^%?@#$]/, 'operator'],
      ],
      blockComment: [
        [/\*\//, 'comment', '@pop'],
        [/[^*]+|\*/, 'comment'],
      ],
      quotedName: [
        [/[^'\\]+|\\./, 'identifier'],
        [/'/, 'identifier', '@pop'],
      ],
      string: [
        [/[^"\\]+|\\./, 'string'],
        [/"/, 'string', '@pop'],
      ],
    },
  });
};
