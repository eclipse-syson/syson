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

  test('Open and reopen the same textual editor from the document menu', async ({ page }) => {
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    const explorer = new PlaywrightExplorer(page);
    const iconPath = /TextualEditor\.svg$/;
    const openEditor = async () => {
      await explorer.explorerLocator.locator('[data-treeitemkind="siriusWeb://document"]').getByTestId('SysMLv2.sysml-more').click();
      const action = page.getByTestId('palette-tool-section').getByRole('menuitem', { name: 'Open in Textual Editor' });
      await expect(action.locator('img')).toHaveAttribute('src', iconPath);
      await expect(action.locator('img')).toHaveJSProperty('naturalWidth', 16);
      await action.click();
    };
    await openEditor();
    await expect(page.locator('.monaco-editor .view-lines')).toContainText('Package1');
    const editorUrl = page.url();
    const document = explorer.explorerLocator.locator('[data-treeitemkind="siriusWeb://document"]');
    const tabIcon = page.getByTestId('representation-tab-SysMLv2.sysml').locator('img');
    await expect(tabIcon).toHaveAttribute('src', iconPath);
    await page.reload();
    await expect(tabIcon).toHaveJSProperty('naturalWidth', 16);
    await expect(page.locator('.monaco-editor .view-lines')).toContainText('Package1');
    await page.getByTestId('explorer-reveal-selection-button').click();
    await expect(document).toHaveAttribute('data-testid', 'selected');
    await openEditor();
    await expect(page).toHaveURL((url) => url.pathname === new URL(editorUrl).pathname);
    await expect(page.locator('.monaco-editor .view-lines')).toContainText('Package1');
  });

  test('Show an element in the textual editor from its explorer menu', async ({ page }) => {
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    const explorer = new PlaywrightExplorer(page);
    const showIn = async (label: string) => {
      await explorer.explorerLocator.getByTestId(`${label}-more`).click();
      await page.getByTestId('toolSection-Show in').click();
      const back = page.getByTestId('back-show_in');
      const action = page.getByRole('menuitem', { name: 'Textual Editor', exact: true });
      await expect(back).toBeFocused();
      await expect(action).toBeVisible();
      expect((await back.boundingBox())!.y).toBeLessThan((await action.boundingBox())!.y);
      await action.click();
    };
    await showIn('view1 [GeneralView]');
    const editor = page.locator('.monaco-editor');
    await expect(editor.locator('.view-lines')).toContainText('view1');
    await expect(editor.locator('.active-line-number')).toHaveText('2');
    const editorUrl = page.url();
    await showIn('Package1');
    await expect(editor.locator('.active-line-number')).toHaveText('1');
    await expect(page).toHaveURL(url => url.pathname === new URL(editorUrl).pathname);
    await page.keyboard.press('ArrowDown');
    await expect(editor.locator('.active-line-number')).toHaveText('2');
    await page.getByTestId('explorer-reveal-selection-button').click();
    await expect(explorer.explorerLocator.locator('[data-treeitemlabel="view1 [GeneralView]"]')).toHaveAttribute('data-testid', 'selected');
    await expect(explorer.explorerLocator.locator('[data-treeitemkind*="TextualView"]')).toHaveCount(0);
  });

  test('Refresh the open textual editor after a rename in Details', async ({ page, browser }) => {
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    const explorer = new PlaywrightExplorer(page);
    await explorer.explorerLocator.getByTestId('Package1-more').click();
    await page.getByTestId('toolSection-Show in').click();
    await page.getByRole('menuitem', { name: 'Textual Editor', exact: true }).click();
    const lines = page.locator('.monaco-editor .view-lines');
    await expect(lines).toContainText('package Package1');
    const name = page.getByTestId('input-Declared Name');
    await expect(name).toHaveValue('Package1');
    await name.fill('RenamedLocally');
    await name.press('Tab');
    await expect(lines).toContainText('package RenamedLocally', { timeout: 10000 });

    const viewLine = lines.locator('.view-line').filter({ hasText: 'view1' }).first();
    await viewLine.click();
    const activeLine = page.locator('.monaco-editor .active-line-number');
    const lineNumber = await activeLine.innerText();
    const other = await browser.newPage();
    try {
      await other.goto(page.url());
      const otherExplorer = new PlaywrightExplorer(other);
      await otherExplorer.expand('SysMLv2.sysml');
      await otherExplorer.select('RenamedLocally');
      const otherName = other.getByTestId('input-Declared Name');
      await otherName.fill('RenamedRemotely');
      await otherName.press('Tab');
      await expect(lines).toContainText('package RenamedRemotely', { timeout: 10000 });
      await expect(lines).not.toContainText('RenamedLocally');
      await expect(activeLine).toHaveText(lineNumber);
      await page.getByTestId('explorer-reveal-selection-button').click();
      await expect(explorer.explorerLocator.locator('[data-treeitemlabel="view1 [GeneralView]"]')).toHaveAttribute('data-testid', 'selected');
    } finally {
      await other.close();
    }
  });

  test('Reveal the declaration under the caret when two elements have the same name', async ({ page }) => {
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    const explorer = new PlaywrightExplorer(page);
    await explorer.insertTextualSysMLv2('Package1', 'package Left { part wheel; } package Right { part wheel; }');
    await explorer.expandAll('Package1');
    const wheels = explorer.explorerLocator.locator('[data-treeitemlabel="wheel"]');
    await expect(wheels).toHaveCount(2);
    const secondWheel = await wheels.nth(1).getAttribute('data-treeitemid');
    await explorer.explorerLocator.getByTestId('SysMLv2.sysml-more').click();
    await page.getByTestId('palette-tool-section').getByRole('menuitem', { name: 'Open in Textual Editor' }).click();
    const lines = page.locator('.monaco-editor .view-line').filter({ hasText: 'wheel' });
    await expect(lines).toHaveCount(2);
    await lines.nth(1).click({ position: { x: 12, y: 6 } });
    await page.getByTestId('explorer-reveal-selection-button').click();
    await expect(explorer.explorerLocator.locator(`[data-treeitemid="${secondWheel}"]`)).toHaveAttribute('data-testid', 'selected');
    await wheels.first().getByTestId('wheel-more').click();
    await page.getByTestId('toolSection-Show in').click();
    await page.getByRole('menuitem', { name: 'Textual Editor', exact: true }).click();
    await page.keyboard.press('End');
    await page.getByTestId('explorer-reveal-selection-button').click();
    await expect(wheels.first()).toHaveAttribute('data-testid', 'selected');
  });

  test("WHEN we select a Package in the explorer THEN we can perform the 'New objects from text' menu entry with a state definition (which starts with an 's')", async ({
    page,
  }) => {
    const playwrightExplorer = new PlaywrightExplorer(page);
    await playwrightExplorer.insertTextualSysMLv2('Package1', 'state def InitialState');

    await expect(await playwrightExplorer.explorerLocator.locator(`[data-treeitemlabel="InitialState"]`)).toBeVisible();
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
