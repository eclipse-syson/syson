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

import { DocumentTransform } from '@apollo/client';
import { Kind, visit } from 'graphql';

export const ctvExpressionCellsDocumentTransform = new DocumentTransform((document) => {
  const isTableOrFormEvent = document.definitions.some(
    (definition) =>
      definition.kind === Kind.OPERATION_DEFINITION &&
      (definition.name?.value === 'tableEvent' ||
        definition.name?.value === 'formEvent' ||
        definition.name?.value === 'detailsEvent')
  );
  if (!isTableOrFormEvent) {
    return document;
  }
  return visit(document, {
    Field(field) {
      if (field.name.value !== 'cells' || !field.selectionSet) {
        return undefined;
      }
      return {
        ...field,
        selectionSet: {
          ...field.selectionSet,
          selections: [
            ...field.selectionSet.selections,
            {
              kind: Kind.INLINE_FRAGMENT,
              typeCondition: { kind: Kind.NAMED_TYPE, name: { kind: Kind.NAME, value: 'CTVExpressionCell' } },
              selectionSet: {
                kind: Kind.SELECTION_SET,
                selections: [
                  { kind: Kind.FIELD, name: { kind: Kind.NAME, value: 'value' } },
                  { kind: Kind.FIELD, name: { kind: Kind.NAME, value: 'hasLocalExpression' } },
                ],
              },
            },
          ],
        },
      };
    },
  });
});
