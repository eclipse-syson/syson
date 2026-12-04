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

import { gql, useQuery } from '@apollo/client';
import {
  RepresentationComponentProps,
  RepresentationLoadingIndicator,
  WorkbenchMainRepresentationHandle,
} from '@eclipse-sirius/sirius-components-core';
import Alert from '@mui/material/Alert';
import Box from '@mui/material/Box';
import { ForwardedRef, forwardRef, JSX, lazy, Suspense, useImperativeHandle } from 'react';

const TextualViewEditor = lazy(() =>
  import('./TextualViewEditor').then(({ TextualViewEditor }) => ({ default: TextualViewEditor }))
);

export const TEXTUAL_VIEW_REPRESENTATION_KIND = 'siriusComponents://representation?type=TextualView';

const getTextualViewDescription = gql`
  query getTextualViewDescription($editingContextId: ID!) {
    viewer {
      editingContext(editingContextId: $editingContextId) {
        representationDescription(representationDescriptionId: "syson-textual-view") {
          id
        }
      }
    }
  }
`;

interface TextualViewDescriptionData {
  viewer: { editingContext: { representationDescription: { id: string } | null } | null };
}

const mockedSysMLDocument = `package SimpleModel {
  part def Vehicle;
  part vehicle : Vehicle;
}`;

export const TextualViewRepresentation = forwardRef<WorkbenchMainRepresentationHandle, RepresentationComponentProps>(
  (
    { editingContextId, representationId }: RepresentationComponentProps,
    ref: ForwardedRef<WorkbenchMainRepresentationHandle>
  ): JSX.Element => {
    const { data, loading, error } = useQuery<TextualViewDescriptionData>(getTextualViewDescription, {
      variables: { editingContextId },
      fetchPolicy: 'network-only',
    });
    useImperativeHandle(
      ref,
      () => {
        return {
          id: representationId,
          applySelection: null,
        };
      },
      [representationId]
    );

    if (loading) {
      return <RepresentationLoadingIndicator />;
    }
    if (error || !data?.viewer.editingContext?.representationDescription) {
      return <Alert severity="warning">{error?.message ?? 'The textual editor is unavailable.'}</Alert>;
    }
    return (
      <Box sx={{ height: '100%', minHeight: 0 }}>
        <Suspense fallback={<RepresentationLoadingIndicator />}>
          <TextualViewEditor text={mockedSysMLDocument} />
        </Suspense>
      </Box>
    );
  }
);
