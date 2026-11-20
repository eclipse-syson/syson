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

import {
  ApolloClient,
  type ApolloClientOptions,
  ApolloLink,
  ApolloProvider,
  gql,
  InMemoryCache,
  type NormalizedCacheObject,
  Observable,
  useSubscription,
} from '@apollo/client';
import type { ExtensionRegistry } from '@eclipse-sirius/sirius-components-core';
import { formRefreshedEventPayloadFragment } from '@eclipse-sirius/sirius-components-forms';
import type { CustomCellProps } from '@eclipse-sirius/sirius-components-tables';
import {
  apolloClientOptionsConfigurersExtensionPoint,
  SiriusWebApplication,
} from '@eclipse-sirius/sirius-web-application';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { buildSchema, executeSync, print } from 'graphql';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { CTVExpressionCell } from './CTVExpressionCell';
import { ctvExpressionCellsDocumentTransform } from './CTVExpressionCellsDocumentTransform';

const tableSubscription = gql`
  subscription tableEvent {
    tableEvent {
      table {
        lines {
          cells {
            __typename
            id
            targetObjectId
          }
        }
      }
    }
  }
`;

const formSubscription = gql`
  subscription formEvent {
    formEvent {
      form {
        pages {
          groups {
            widgets {
              ...widgetFields
            }
          }
        }
      }
    }
  }

  fragment widgetFields on Widget {
    id
    ... on TableWidget {
      table {
        lines {
          cells {
            __typename
            id
            targetObjectId
          }
        }
      }
    }
  }
`;

const detailsSubscription = gql`
  subscription detailsEvent($input: DetailsEventInput!) {
    detailsEvent(input: $input) {
      __typename
      ... on FormRefreshedEventPayload {
        ...formRefreshedEventPayloadFragment
      }
    }
  }
  ${formRefreshedEventPayloadFragment}
`;

afterEach(cleanup);

describe('ctvExpressionCellsDocumentTransform', () => {
  it.each([tableSubscription, formSubscription])(
    'GIVEN a table subscription, WHEN transforming it, THEN custom cell values and edit mode are requested',
    (document) => {
      const transformed = ctvExpressionCellsDocumentTransform.transformDocument(document);

      expect(print(transformed).replace(/\s+/g, ' ')).toContain(
        '... on CTVExpressionCell { value hasLocalExpression }'
      );
      expect(print(document)).not.toContain('CTVExpressionCell');
    }
  );

  it('GIVEN a Details subscription, WHEN applying Sirius Web transforms then the SysON transform, THEN embedded expression cell fields are requested', () => {
    // Inspect the application's registry without mounting it or opening network connections.
    const registry: ExtensionRegistry = SiriusWebApplication({ httpOrigin: '', wsOrigin: '' }).props.registry;
    const configurers = registry.getData(apolloClientOptionsConfigurersExtensionPoint)?.data ?? [];
    let options: ApolloClientOptions<NormalizedCacheObject> = { cache: new InMemoryCache(), link: ApolloLink.empty() };
    for (const configurer of configurers) {
      options = configurer(options);
    }
    const tableDocument = options.documentTransform?.transformDocument(detailsSubscription) ?? detailsSubscription;

    const transformed = ctvExpressionCellsDocumentTransform.transformDocument(tableDocument);

    expect(print(detailsSubscription)).not.toContain('... on TableWidget');
    expect(print(tableDocument)).toContain('... on TableWidget');
    expect(print(tableDocument)).not.toContain('CTVExpressionCell');
    expect(print(transformed).replace(/\s+/g, ' ')).toContain('... on CTVExpressionCell { value hasLocalExpression }');
  });

  it('GIVEN an unrelated operation, WHEN transforming it, THEN its cells are unchanged', () => {
    const document = gql`
      query otherCells {
        cells {
          id
        }
      }
    `;

    expect(ctvExpressionCellsDocumentTransform.transformDocument(document)).toBe(document);
  });

  it('GIVEN a form without a table, WHEN transforming it, THEN the document is unchanged', () => {
    const document = gql`
      subscription formEvent {
        formEvent {
          form {
            id
          }
        }
      }
    `;

    expect(ctvExpressionCellsDocumentTransform.transformDocument(document)).toBe(document);
  });
});

type FormData = {
  formEvent: {
    form: {
      pages: { groups: { widgets: { table: { lines: { cells: NonNullable<CustomCellProps['cell']>[] }[] } }[] }[] }[];
    };
  };
};

const EmbeddedTable = () => {
  const { data } = useSubscription<FormData>(formSubscription);
  const cell = data?.formEvent.form.pages[0]?.groups[0]?.widgets[0]?.table.lines[0]?.cells[0];
  return cell ? (
    <CTVExpressionCell
      editingContextId="context"
      representationId="form"
      tableId="table"
      cell={cell}
      disabled={false}
    />
  ) : null;
};

describe('expression cells in a form', () => {
  it('GIVEN a form table with a local expression, WHEN opening and clearing its cell, THEN the value is displayed, edited and deleted', async () => {
    const schema = buildSchema(`
      type Query { unused: Boolean }
      type Subscription { formEvent: FormRefreshedEventPayload! }
      type FormRefreshedEventPayload { form: Form! }
      type Form { pages: [Page!]! }
      type Page { groups: [Group!]! }
      type Group { widgets: [Widget!]! }
      interface Widget { id: ID! }
      type TableWidget implements Widget { id: ID!, table: Table! }
      type Table { lines: [Line!]! }
      type Line { cells: [Cell!]! }
      interface Cell { id: ID!, targetObjectId: ID! }
      type CTVExpressionCell implements Cell {
        id: ID!, targetObjectId: ID!, value: String!, hasLocalExpression: Boolean!
      }
    `);
    const cell = {
      __typename: 'CTVExpressionCell',
      id: 'cell',
      targetObjectId: 'chain',
      value: '42',
      hasLocalExpression: true,
    };
    const widget = { __typename: 'TableWidget', id: 'widget', table: { lines: [{ cells: [cell] }] } };
    const deleteExpression = vi.fn();
    const link = new ApolloLink(
      (operation) =>
        new Observable((observer) => {
          switch (operation.operationName) {
            case 'formEvent':
              observer.next(
                executeSync({
                  schema,
                  document: operation.query,
                  rootValue: { formEvent: { form: { pages: [{ groups: [{ widgets: [widget] }] }] } } },
                })
              );
              break;
            case 'getExpressionTextualRepresentation':
              observer.next({
                data: {
                  viewer: {
                    editingContext: {
                      expressionTextualRepresentation: {
                        textualRepresentation: '42',
                        featureValueProperties: { isDefault: true, isInitial: false },
                      },
                    },
                  },
                },
              });
              observer.complete();
              break;
            case 'deleteExpression':
              deleteExpression(operation.variables.input);
              observer.next({ data: { deleteExpression: { __typename: 'SuccessPayload' } } });
              observer.complete();
              break;
            default:
              observer.error(new Error(`Unexpected operation: ${operation.operationName}`));
          }
        })
    );
    const client = new ApolloClient({
      cache: new InMemoryCache(),
      link,
      documentTransform: ctvExpressionCellsDocumentTransform,
    });
    render(
      <ApolloProvider client={client}>
        <EmbeddedTable />
      </ApolloProvider>
    );

    const button = await screen.findByRole('button', { name: 'Edit Expression' });
    expect(button.textContent).toBe('42');
    fireEvent.click(button);
    expect(await screen.findByRole('heading', { name: 'Edit Expression' })).toBeDefined();
    const input = await screen.findByRole('textbox');
    await waitFor(() => expect((input as HTMLTextAreaElement).value).toBe('42'));

    fireEvent.change(input, { target: { value: '' } });
    fireEvent.click(screen.getByTestId('edit-expression-submit'));

    await waitFor(() =>
      expect(deleteExpression).toHaveBeenCalledWith({
        id: expect.any(String),
        editingContextId: 'context',
        parentElementId: 'chain',
      })
    );
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    client.stop();
  });
});
