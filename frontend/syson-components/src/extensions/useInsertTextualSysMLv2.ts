/*******************************************************************************
 * Copyright (c) 2025, 2026 Obeo.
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

import { gql, useMutation } from '@apollo/client';
import { GQLMessage, useMultiToast } from '@eclipse-sirius/sirius-components-core';
import { useEffect } from 'react';
import { GQLInsertTextualSysMLv2MutationData, UseInsertTextualSysMLv2Value } from './useInsertTextualSysMLv2.types';

const insertTextualSysMLv2Mutation = gql`
  mutation insertTextualSysMLv2($input: InsertTextualSysMLv2Input!) {
    insertTextualSysMLv2(input: $input) {
      __typename
      ... on ErrorPayload {
        messages {
          body
          level
        }
      }
      ... on SuccessPayload {
        messages {
          body
          level
        }
      }
    }
  }
`;

export const useInsertTextualSysMLv2 = (): UseInsertTextualSysMLv2Value => {
  const { addErrorMessage } = useMultiToast();

  const [performInsertTextualSysMLv2, { loading, data, error }] =
    useMutation<GQLInsertTextualSysMLv2MutationData>(insertTextualSysMLv2Mutation);

  useEffect(() => {
    if (error) {
      addErrorMessage('An unexpected error has occurred, please refresh the page');
    }
  }, [error]);

  const insertTextualSysMLv2 = (editingContextId: string, objectId: string, textualContent: string) => {
    const input = {
      id: crypto.randomUUID(),
      editingContextId,
      objectId,
      textualContent,
    };

    performInsertTextualSysMLv2({ variables: { input } });
  };

  const payload = data?.insertTextualSysMLv2;
  const textualSysMLv2Inserted = payload?.__typename === 'SuccessPayload';
  const messages: GQLMessage[] = payload?.messages ?? [];
  return {
    insertTextualSysMLv2,
    loading,
    textualSysMLv2Inserted,
    hasResult: payload !== undefined,
    messages,
  };
};
