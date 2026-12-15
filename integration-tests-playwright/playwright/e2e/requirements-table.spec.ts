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
import { expect, test } from '@playwright/test';
import { PlaywrightExplorer } from '../helpers/PlaywrightExplorer';
import { PlaywrightProject } from '../helpers/PlaywrightProject';

test('reopening a requirements table restores its expanded rows', async ({ page, request }) => {
  test.setTimeout(60_000);
  const project = new PlaywrightProject(request);
  const { projectId } = await project.createSysMLV2Project('requirements table');
  try {
    await page.goto(`/projects/${projectId}/edit`);
    const explorer = new PlaywrightExplorer(page);
    await explorer.expandDocument('SysMLv2.sysml');
    await explorer.insertTextualSysMLv2(
      'Package1',
      `requirement parentRequirement {
        requirement nestedRequirement;
      }`
    );
    await explorer.createRepresentation('Package1', 'Requirements Table View', 'Requirements');

    await page.getByRole('button', { name: 'Tools', exact: true }).click();
    await page.getByRole('menuitem', { name: 'Import all existing requirements' }).click();
    await page.getByRole('menu').press('Escape');

    const parentRequirement = page.getByRole('row').locator('input[value="parentRequirement"]');
    const nestedRequirement = page.getByRole('row').locator('input[value="nestedRequirement"]');
    await expect(parentRequirement).toBeVisible();
    await expect(nestedRequirement).toBeHidden();
    const expandAll = page.getByTestId('table-expand-all-button');
    await expandAll.click();
    await expect(nestedRequirement).toBeVisible();

    await page.getByTestId('close-representation-tab-Requirements').click();
    const tableTab = page.getByTestId('representation-tab-Requirements');
    await expect(tableTab).toBeHidden();

    await page.getByRole('button', { name: 'representation icon Requirements', exact: true }).click();
    await expect(tableTab).toBeVisible();
    await expect(parentRequirement).toBeVisible();
    await expect(nestedRequirement).toBeVisible();
    await expect(expandAll).toHaveAttribute('aria-expanded', 'true');
  } finally {
    await project.deleteProject(projectId);
  }
});
