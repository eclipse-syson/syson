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
import { expect, test } from '@playwright/test';
import { PlaywrightExplorer } from '../helpers/PlaywrightExplorer';
import { PlaywrightNode } from '../helpers/PlaywrightNode';
import { PlaywrightProject } from '../helpers/PlaywrightProject';

test.describe('diagram - general view', () => {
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
    await playwrightExplorer.uploadDocument('SysMLv2WithGeneralView.sysml');
    await playwrightExplorer.expand('SysMLv2WithGeneralView.sysml');
    await playwrightExplorer.expand('Package1');
    await playwrightExplorer.createRepresentation('view1 [GeneralView]', 'General View', 'view1');

    await page.getByTestId('arrange-all-main-button').click();

    const partNode = new PlaywrightNode(page, 'part1', 'List');
    await expect(partNode.nodeLocator).toBeAttached();

    // Keep the diagram content visible without depending on Sirius Web's arrange-all toolbar controls.
    await page.getByTestId('zoom-out').click();
  });

  test.afterEach(async ({ request }) => {
    await new PlaywrightProject(request).deleteProject(projectId);
  });

  test('previews diagram deletion, preserves it on cancellation, and deletes it on confirmation', async ({ page }) => {
    const explorer = new PlaywrightExplorer(page);
    const partNode = new PlaywrightNode(page, 'part1', 'List');
    const target = await explorer.getTreeItemLabel('part1');
    const source = await explorer.getTreeItemLabel('source');
    await explorer.insertTextualSysMLv2('Package1', 'part source :> part1;');
    await expect(source).toBeVisible();
    await expect(new PlaywrightNode(page, 'source', 'List').nodeLocator).toHaveCount(0);

    const dialog = page.getByTestId('impact-analysis-dialog');
    const confirm = dialog.getByTestId('impact-analysis-dialog-button-ok');
    const palette = page.getByTestId('Palette');
    const previewDeletion = async (fromQuickAccess: boolean) => {
      await partNode.click();
      await partNode.openPalette();
      if (fromQuickAccess) {
        await palette.getByTestId('Delete with impact analysis - Tool').click();
      } else {
        await palette.getByTestId('toolSection-Edit').click();
        await palette.getByTestId('tool-Delete with impact analysis').click();
      }
      await expect(dialog.getByTestId('impact-analysis-report-nbElementModified')).toBeVisible();
      await expect(confirm).toBeEnabled();
    };

    await previewDeletion(false);
    await expect(dialog.getByTestId('datatree')).toBeVisible();
    await expect(partNode.nodeLocator).toBeVisible();
    await expect(target).toBeVisible();

    await page.keyboard.press('Escape');
    await expect(dialog).toBeHidden();
    await expect(partNode.nodeLocator).toBeVisible();
    await expect(target).toBeVisible();

    await previewDeletion(true);
    await page.keyboard.press('Escape');
    await expect(dialog).toBeHidden();

    await partNode.click();
    await page.keyboard.press('Alt+Delete');
    await expect(dialog.getByTestId('impact-analysis-report-nbElementModified')).toBeVisible();
    await confirm.click();
    await expect(dialog).toBeHidden();
    await expect(partNode.nodeLocator).toHaveCount(0);
    await expect(target).toHaveCount(0);
    await expect(source).toBeVisible();
  });

  test.skip('WHEN creating an attribute inside a part, THEN the new attribute is automatically selected and can be renamed immediately', async ({
    page,
  }) => {
    const partNode = new PlaywrightNode(page, 'part1', 'List');
    await expect(partNode.nodeLocator).toBeAttached();

    // Create a new attribute
    await partNode.click();
    await partNode.openPalette();
    await page.getByTestId('toolSection-Structure').click();
    await page.getByTestId('tool-New Attribute').click();

    // It should be selected
    const newNode = new PlaywrightNode(page, 'attribute1', 'IconLabel');
    await expect(newNode.nodeLocator).toBeAttached();
    await expect(newNode.nodeLocator).toContainClass('selected');

    // Start typing a new name immediately
    const newName = 'editedAttribute';
    await page.keyboard.type(newName);
    await page.keyboard.press('Enter');
    await expect(newNode.nodeLocator).not.toBeAttached();

    // The newly created node has changed its label and is still selected
    const editedNode = new PlaywrightNode(page, newName, 'IconLabel');
    await expect(editedNode.nodeLocator).toBeAttached();
    await expect(editedNode.nodeLocator).toContainClass('selected');

    // The selection can be seen from the rest of the workbench, e.g. in the Explorer
    const explorer = new PlaywrightExplorer(page);
    const treeItem = await explorer.getTreeItemLabel(newName);
    await expect(treeItem).not.toBeVisible();
    await explorer.revealGlobalSelection();
    await expect(treeItem).toBeVisible();
  });

  test('WHEN creating a port on a part, THEN the new port is automatically selected', async ({ page }) => {
    const partNode = new PlaywrightNode(page, 'part1', 'List');
    await expect(partNode.nodeLocator).toBeAttached();

    // Create a new port
    await partNode.click();
    await partNode.openPalette();
    await page.getByTestId('toolSection-Structure').click();
    await page.getByTestId('tool-New Port').click();

    // It should be selected
    const newNode = new PlaywrightNode(page, 'port1', 'FreeForm');
    await expect(newNode.nodeLocator).toBeAttached();
    await expect(newNode.nodeLocator).toContainClass('selected');

    // Start typing a new name immediately
    const newName = 'editedPort';
    await page.keyboard.type(newName);
    await page.keyboard.press('Enter');
    await expect(newNode.nodeLocator).not.toBeAttached();

    // The newly created node has changed its label and is still selected
    const editedNode = new PlaywrightNode(page, newName, 'FreeForm');
    await expect(editedNode.nodeLocator).toBeAttached();
    await expect(editedNode.nodeLocator).toContainClass('selected');

    // The selection can be seen from the rest of the workbench, e.g. in the Explorer
    const explorer = new PlaywrightExplorer(page);
    const treeItem = await explorer.getTreeItemLabel(newName);
    await expect(treeItem).not.toBeVisible();
    await explorer.revealGlobalSelection();
    await expect(treeItem).toBeVisible();
  });
});
