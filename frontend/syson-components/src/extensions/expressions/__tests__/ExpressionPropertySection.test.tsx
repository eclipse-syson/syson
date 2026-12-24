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
import { gql } from '@apollo/client';
import { MockedProvider } from '@apollo/client/testing';
import type { GQLLabelWidget } from '@eclipse-sirius/sirius-components-forms';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { ExpressionPropertySection } from '../ExpressionPropertySection';
import type { GQLCreateExpressionVariables } from '../useCreateExpression.types';
import type { GQLEditExpressionVariables } from '../useEditExpression.types';

const getExpressionTextualRepresentation = gql`
  query getExpressionTextualRepresentation($editingContextId: ID!, $elementId: ID!) {
    viewer {
      editingContext(editingContextId: $editingContextId) {
        expressionTextualRepresentation(elementId: $elementId) {
          textualRepresentation
          featureValueProperties {
            isDefault
            isInitial
          }
        }
      }
    }
  }
`;

const editExpression = gql`
  mutation editExpression($input: EditExpressionInput!) {
    editExpression(input: $input) {
      __typename
      ... on ErrorPayload {
        messages {
          body
          level
        }
      }
      ... on EditExpressionSuccessPayload {
        newExpressionId
        messages {
          body
          level
        }
      }
    }
  }
`;

const createExpression = gql`
  mutation createExpression($input: CreateExpressionInput!) {
    createExpression(input: $input) {
      __typename
      ... on ErrorPayload {
        messages {
          body
          level
        }
      }
      ... on CreateExpressionSuccessPayload {
        newExpressionId
        messages {
          body
          level
        }
      }
    }
  }
`;

const labelWidget: GQLLabelWidget = {
  __typename: 'Label',
  id: 'expression',
  label: 'syson:expression-value-widget',
  iconURL: [],
  diagnostics: [],
  hasHelpText: false,
  readOnly: false,
  stringValue: '1',
  style: { color: null, fontSize: null, italic: null, bold: null, underline: null, strikeThrough: null },
};

const expressionResponse = {
  data: {
    viewer: {
      editingContext: {
        expressionTextualRepresentation: {
          textualRepresentation: '1',
          featureValueProperties: { isDefault: false, isInitial: false },
        },
      },
    },
  },
};

afterEach(cleanup);

describe('ExpressionPropertySection', () => {
  it('GIVEN an expression widget with an explicit object id without any expression, WHEN creating an expression, THEN the mutation targets the object from the label', async () => {
    // GIVEN the form element and the owner of the missing expression are different model elements.
    const editingContextId = 'editing-context';
    const formObjectId = '11111111-1111-4111-8111-111111111111';
    const targetObjectId = '22222222-2222-4222-8222-222222222222';
    const widget: GQLLabelWidget = {
      ...labelWidget,
      label: `syson:missing-expression-value-widget:${targetObjectId}`,
      stringValue: '',
    };
    const expressionResult = vi.fn(() => ({
      data: {
        viewer: {
          editingContext: {
            expressionTextualRepresentation: {
              textualRepresentation: '',
              featureValueProperties: { isDefault: false, isInitial: false },
            },
          },
        },
      },
    }));
    const createResult = vi.fn(() => ({
      data: {
        createExpression: {
          __typename: 'CreateExpressionSuccessPayload',
          newExpressionId: 'created-expression',
          messages: [],
        },
      },
    }));
    render(
      <MockedProvider
        mocks={[
          {
            request: {
              query: getExpressionTextualRepresentation,
              variables: { editingContextId, elementId: targetObjectId },
            },
            result: expressionResult,
          },
          {
            request: { query: createExpression },
            variableMatcher: ({ input }: GQLCreateExpressionVariables) => input.parentElementId === targetObjectId,
            result: createResult,
          },
        ]}>
        <ExpressionPropertySection
          editingContextId={editingContextId}
          formId={`details://?objectIds=[${formObjectId}]`}
          widget={widget}
          readOnly={false}
        />
      </MockedProvider>
    );
    expect(screen.getByTestId('details-expression-value').textContent).toBe('<none>');

    // WHEN opening the creation dialog for the explicit target object.
    fireEvent.click(screen.getByTestId('Create-expression-button'));

    // THEN the editor loads the empty expression state of that object.
    expect(await screen.findByRole('heading', { name: 'Create Expression' })).toBeDefined();
    await waitFor(() =>
      expect(expressionResult).toHaveBeenCalledExactlyOnceWith({ editingContextId, elementId: targetObjectId })
    );
    const input = await screen.findByRole('textbox');
    await waitFor(() => expect((input as HTMLTextAreaElement).disabled).toBe(false));

    // WHEN entering a value and submitting the creation dialog.
    fireEvent.change(input, { target: { value: '18' } });
    fireEvent.click(screen.getByTestId('edit-expression-submit'));

    // THEN the creation mutation uses the explicit object as the expression owner.
    await waitFor(() =>
      expect(createResult).toHaveBeenCalledExactlyOnceWith({
        input: {
          id: expect.any(String),
          editingContextId,
          parentElementId: targetObjectId,
          expressionText: '18',
          properties: { featureValue: { isDefault: false, isInitial: false } },
        },
      })
    );
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
  });

  it('GIVEN different object ids in the form and expressionce widget, WHEN loading and editing the expression, THEN both requests target the object from the label of expression widget', async () => {
    // GIVEN the form and widget label identify different model elements.
    const editingContextId = 'editing-context';
    const formObjectId = '11111111-1111-4111-8111-111111111111';
    const targetObjectId = '22222222-2222-4222-8222-222222222222';
    const widget: GQLLabelWidget = {
      ...labelWidget,
      label: `syson:expression-value-widget:${targetObjectId}`,
    };
    const expressionResult = vi.fn(() => expressionResponse);
    const editResult = vi.fn(() => ({
      data: {
        editExpression: {
          __typename: 'EditExpressionSuccessPayload',
          newExpressionId: 'updated-expression',
          messages: [],
        },
      },
    }));
    render(
      <MockedProvider
        mocks={[
          {
            request: {
              query: getExpressionTextualRepresentation,
              variables: { editingContextId, elementId: targetObjectId },
            },
            result: expressionResult,
          },
          {
            request: { query: editExpression },
            // The mutation generates a request UUID; assert the complete input after the response is consumed.
            variableMatcher: ({ input }: GQLEditExpressionVariables) => input.elementId === targetObjectId,
            result: editResult,
          },
        ]}>
        <ExpressionPropertySection
          editingContextId={editingContextId}
          formId={`details://?objectIds=[${formObjectId}]`}
          widget={widget}
          readOnly={false}
        />
      </MockedProvider>
    );
    expect(screen.getByTestId('details-expression-value').textContent).toBe('1');

    // WHEN opening the real expression editor from the property section.
    fireEvent.click(screen.getByTestId('Edit-expression-button'));

    // THEN the edit dialog loads the expression using the object id from the label.
    expect(await screen.findByRole('heading', { name: 'Edit Expression' })).toBeDefined();
    const input = await screen.findByRole('textbox');
    await waitFor(() => expect((input as HTMLTextAreaElement).value).toBe('1'));
    expect(expressionResult).toHaveBeenCalledExactlyOnceWith({ editingContextId, elementId: targetObjectId });

    // WHEN changing the expression and submitting the edit dialog.
    fireEvent.change(input, { target: { value: '42' } });
    fireEvent.click(screen.getByTestId('edit-expression-submit'));

    // THEN the edit mutation targets the same object and the dialog closes on success.
    await waitFor(() =>
      expect(editResult).toHaveBeenCalledExactlyOnceWith({
        input: {
          id: expect.any(String),
          editingContextId,
          elementId: targetObjectId,
          newExpressionText: '42',
          properties: { featureValue: { isDefault: false, isInitial: false } },
        },
      })
    );
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
  });

  it('GIVEN an expression widget without an object id, WHEN opening the editor, THEN the expression of the object identified by the form is loaded', async () => {
    // GIVEN the widget label contains only the expression widget key.
    const editingContextId = 'editing-context';
    const formObjectId = '11111111-1111-4111-8111-111111111111';
    const expressionResult = vi.fn(() => expressionResponse);
    render(
      <MockedProvider
        mocks={[
          {
            request: {
              query: getExpressionTextualRepresentation,
              variables: { editingContextId, elementId: formObjectId },
            },
            result: expressionResult,
          },
        ]}>
        <ExpressionPropertySection
          editingContextId={editingContextId}
          formId={`details://?objectIds=[${formObjectId}]`}
          widget={labelWidget}
          readOnly={false}
        />
      </MockedProvider>
    );

    // WHEN opening the real expression editor without an explicit target object id.
    fireEvent.click(screen.getByTestId('Edit-expression-button'));

    // THEN the edit dialog loads the expression using the object id from the form.
    expect(await screen.findByRole('heading', { name: 'Edit Expression' })).toBeDefined();
    const input = await screen.findByRole('textbox');
    await waitFor(() => expect((input as HTMLTextAreaElement).value).toBe('1'));
    expect(expressionResult).toHaveBeenCalledExactlyOnceWith({ editingContextId, elementId: formObjectId });
  });
});
