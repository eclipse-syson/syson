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

test.describe('explorer', () => {
  let projectId;
  test.beforeEach(async ({ page, request }) => {
    await page.addInitScript(() => {
      // @ts-expect-error: we use a variable in the DOM to disable `fitView` functionality for Cypress tests.
      window.document.DEACTIVATE_FIT_VIEW_FOR_CYPRESS_TESTS = true;
    });
    const project = await new PlaywrightProject(request).createSysMLV2Project('general');
    projectId = project.projectId;
    await page.goto(`/projects/${projectId}/edit`);

    const playwrightExplorer = new PlaywrightExplorer(page);
    await playwrightExplorer.expand('SysMLv2.sysml');
    await playwrightExplorer.expand('Package1');
  });

  test.afterEach(async ({ request }) => {
    await new PlaywrightProject(request).deleteProject(projectId);
  });

  test("WHEN we select a Package in the explorer THEN we can perform the 'New objects from text' menu entry with a state definition (which starts with an 's')", async ({
    page,
  }) => {
    const playwrightExplorer = new PlaywrightExplorer(page);
    await playwrightExplorer.insertTextualSysMLv2('Package1', 'state def InitialState');

    await expect(await playwrightExplorer.explorerLocator.locator(`[data-treeitemlabel="InitialState"]`)).toBeVisible();
  });

  test('Create Objects stops showing progress after a SysML syntax error', async ({ page }) => {
    const explorer = new PlaywrightExplorer(page);
    await explorer.explorerLocator.getByTestId('Package1-more').click();
    await page.getByTestId('insert-textual-sysmlv2-menu').click();

    const dialog = page.getByTestId('insert-textual-sysmlv2-modal');
    await dialog.getByRole('textbox').fill('package Recovered { part a;; part b; }');
    const submitButton = dialog.getByRole('button', { name: 'Create Objects' });
    await submitButton.click();

    await expect(page.getByText("extraneous input ';'", { exact: false })).toBeVisible();
    await expect(submitButton).toBeEnabled();
    await expect(submitButton.getByTestId('create-objects-circular-loading')).toHaveCount(0);
  });

  test('GIVEN two parts linked by a subsetting, WHEN deletion is previewed, cancelled and confirmed, THEN the target is deleted only after confirmation', async ({
    page,
  }) => {
    // GIVEN two parts linked by a subsetting in the explorer
    const explorer = new PlaywrightExplorer(page);
    await explorer.insertTextualSysMLv2('Package1', 'part target; part source :> target;');
    await expect(explorer.explorerLocator.getByTestId('target')).toBeVisible();
    await expect(explorer.explorerLocator.getByTestId('source')).toBeVisible();

    // WHEN the user requests deletion with impact analysis
    await explorer.explorerLocator.getByTestId('target-more').click();
    const deletionTool = page
      .getByTestId('Palette')
      .getByTestId('palette-tool-section')
      .getByTestId('tool-Delete with impact analysis');
    await deletionTool.click();

    // THEN the impact report is displayed while both parts remain in the explorer
    const dialog = page.getByTestId('impact-analysis-dialog');
    await expect(dialog).toBeVisible();
    await expect(dialog.getByTestId('impact-analysis-report-nbElementModified')).toBeVisible();
    await expect(dialog.getByTestId('datatree')).toBeVisible();
    await expect(explorer.explorerLocator.getByTestId('target')).toBeVisible();
    await expect(explorer.explorerLocator.getByTestId('source')).toBeVisible();

    // WHEN the user cancels the preview with Escape
    await page.keyboard.press('Escape');

    // THEN the dialog closes and both parts remain in the explorer
    await expect(dialog).toBeHidden();
    await expect(explorer.explorerLocator.getByTestId('target')).toBeVisible();
    await expect(explorer.explorerLocator.getByTestId('source')).toBeVisible();

    // WHEN the user requests a new preview and confirms the deletion
    await explorer.explorerLocator.getByTestId('target-more').click();
    await deletionTool.click();
    await expect(dialog).toBeVisible();
    await expect(dialog.getByTestId('impact-analysis-report-nbElementModified')).toBeVisible();
    await expect(dialog.getByTestId('impact-analysis-dialog-button-ok')).toBeEnabled();
    await dialog.getByTestId('impact-analysis-dialog-button-ok').click();

    // THEN the target disappears and the source remains
    await expect(dialog).toBeHidden();
    await expect(explorer.explorerLocator.getByTestId('target')).toHaveCount(0);
    await expect(explorer.explorerLocator.getByTestId('source')).toBeVisible();
  });

  test('Collapse all resets descendants and preserves unrelated expanded branches', async ({ page }) => {
    const explorer = new PlaywrightExplorer(page);
    await explorer.insertTextualSysMLv2(
      'Package1',
      'package CollapseBranch { package NestedBranch { part CollapseLeaf; } } package OtherBranch { part OtherLeaf; }'
    );
    await explorer.expandAll('Package1');
    await expect(explorer.explorerLocator.getByTestId('CollapseLeaf')).toBeVisible();
    await expect(explorer.explorerLocator.getByTestId('OtherLeaf')).toBeVisible();

    await explorer.collapseAll('CollapseBranch');
    await expect(explorer.explorerLocator.getByTestId('NestedBranch')).toBeHidden();
    await expect(explorer.explorerLocator.getByTestId('OtherLeaf')).toBeVisible();

    await explorer.expand('CollapseBranch');
    await expect(explorer.explorerLocator.getByTestId('NestedBranch')).toBeVisible();
    await expect(explorer.explorerLocator.getByTestId('CollapseLeaf')).toBeHidden();

    await explorer.explorerLocator.getByTestId('OtherLeaf-more').click();
    await expect(page.getByTestId('Palette').getByTestId('collapse-all')).toHaveCount(0);
  });

  test('Collapse all is available on library directories without enabling Expand all', async ({ page }) => {
    const explorer = new PlaywrightExplorer(page);
    await explorer.expand('Libraries');
    const kerml = explorer.explorerLocator.locator('[data-treeitemkind="KerMLStandardLibraryDirectory"]');
    await expect(kerml).toBeVisible();
    await kerml.dblclick();
    await expect(kerml).toHaveAttribute('data-expanded', 'true');
    await explorer.explorerLocator.getByTestId('Libraries-more').click();
    await expect(page.getByTestId('Palette').getByTestId('expand-all')).toHaveCount(0);
    await page.getByTestId('Palette').getByTestId('collapse-all').click();
    await expect(kerml).toBeHidden();
    await expect(explorer.explorerLocator.getByTestId('Package1')).toBeVisible();
    await explorer.expand('Libraries');
    await expect(kerml).toBeVisible();
    await expect(kerml).toHaveAttribute('data-expanded', 'false');
  });
});
