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

import { ExtensionRegistry } from '@eclipse-sirius/sirius-components-core';
import {
  type GQLCell,
  type TableCellContribution,
  tableCellExtensionPoint,
} from '@eclipse-sirius/sirius-components-tables';
import { describe, expect, it } from 'vitest';
import { SysONExtensionRegistryMergeStrategy } from './SysONExtensionRegistryMergeStrategy';

describe('SysONExtensionRegistryMergeStrategy', () => {
  it('GIVEN a checkbox renderer, WHEN merging the expression cell contribution, THEN both renderers remain available', () => {
    const checkboxContribution: TableCellContribution = {
      canHandle: (cell) => cell.__typename === 'CheckboxCell',
      component: () => null,
    };
    const expressionContribution: TableCellContribution = {
      canHandle: (cell) => cell.__typename === 'CTVExpressionCell',
      component: () => null,
    };
    const registry = new ExtensionRegistry();
    registry.putData(tableCellExtensionPoint, {
      identifier: 'siriusweb_table_cells',
      data: [checkboxContribution],
    });
    const sysONRegistry = new ExtensionRegistry();
    sysONRegistry.putData(tableCellExtensionPoint, {
      identifier: 'syson_table_cells',
      data: [expressionContribution],
    });

    registry.addAll(sysONRegistry, new SysONExtensionRegistryMergeStrategy());

    const contributions = registry.getData(tableCellExtensionPoint)?.data ?? [];
    const checkboxCell: GQLCell = {
      __typename: 'CheckboxCell',
      id: 'checkbox',
      columnId: 'column',
      targetObjectId: 'target',
      targetObjectKind: 'kind',
      tooltipValue: '',
    };
    const expressionCell: GQLCell = { ...checkboxCell, __typename: 'CTVExpressionCell', id: 'expression' };
    expect(contributions).toEqual([checkboxContribution, expressionContribution]);
    expect(contributions.find((contribution) => contribution.canHandle(checkboxCell))).toBe(checkboxContribution);
    expect(contributions.find((contribution) => contribution.canHandle(expressionCell))).toBe(expressionContribution);
  });
});
