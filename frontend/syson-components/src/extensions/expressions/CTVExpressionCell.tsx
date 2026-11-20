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

import { CustomCellProps } from '@eclipse-sirius/sirius-components-tables';
import ButtonBase from '@mui/material/ButtonBase';
import { useState } from 'react';
import { EditSysMLExpressionModal } from './EditSysMLExpressionModal';

export const CTVExpressionCell = ({ editingContextId, cell, disabled }: CustomCellProps) => {
  const [modalOpened, setModalOpened] = useState<boolean>(false);
  const value = cell && 'value' in cell && typeof cell.value === 'string' ? cell.value : '';
  const hasLocalExpression = cell && 'hasLocalExpression' in cell && cell.hasLocalExpression === true;

  return (
    <>
      <ButtonBase
        aria-label="Edit Expression"
        data-testid="ctv-edit-expression"
        disabled={disabled || cell === null}
        sx={{
          width: '100%',
          height: '100%',
          minHeight: 24,
          justifyContent: 'flex-start',
          textAlign: 'left',
          whiteSpace: 'pre-wrap',
          overflowWrap: 'anywhere',
        }}
        onClick={() => setModalOpened(true)}>
        {value}
      </ButtonBase>
      {modalOpened && cell ? (
        <EditSysMLExpressionModal
          editingContextId={editingContextId}
          elementId={cell.targetObjectId}
          mode={hasLocalExpression ? 'edit' : 'create'}
          onClose={() => setModalOpened(false)}
        />
      ) : null}
    </>
  );
};
