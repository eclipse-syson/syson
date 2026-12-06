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

import { expect, test, type Route } from '@playwright/test';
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

  test('Highlight SysML comments, keywords and literals in the textual editor', async ({ page }) => {
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    const explorer = new PlaywrightExplorer(page);
    await explorer.explorerLocator.getByTestId('Package1-more').click();
    await page.getByTestId('toolSection-Show in').click();
    await page.getByRole('menuitem', { name: 'Textual Editor', exact: true }).click();
    const lines = page.locator('.monaco-editor .view-lines');
    await expect(lines).toContainText('package Package1');
    await lines.click();
    await page.keyboard.press('Control+a');
    await page.keyboard.insertText(`package 'package // name' {
  doc /* documentation
    part def InsideComment;
  */ requirement def Actual;
  //* multiline note
    action def InsideNote;
  */ action def Run;
  // line note
  attribute measurement = 1.25e-3;
  attribute label = "/* string body */";
}`);

    const token = (text: string) => lines.locator('span[class^="mtk"]').filter({ hasText: text }).first();
    const color = (text: string) => token(text).evaluate((element) => getComputedStyle(element).color);
    await expect
      .poll(async () => {
        const commentColor = await color('line note');
        const keywordColor = await color('requirement');
        return Boolean(commentColor && keywordColor && commentColor !== keywordColor);
      })
      .toBe(true);

    const commentColor = await color('line note');
    const keywordColor = await color('requirement');
    for (const text of ['/* documentation', 'part def InsideComment', '//* multiline note', 'action def InsideNote']) {
      await expect(token(text)).toHaveCSS('color', commentColor);
    }
    const action = lines
      .locator('.view-line')
      .filter({ hasText: 'Run;' })
      .locator('span[class^="mtk"]')
      .filter({ hasText: 'action' })
      .first();
    await expect(action).toHaveCSS('color', keywordColor);
    await expect(token('"/* string body */"')).not.toHaveCSS('color', commentColor);
    await expect(token("'package // name'")).not.toHaveCSS('color', keywordColor);
    await expect(token('1.25e-3')).not.toHaveCSS('color', await color('measurement'));
  });

  test('Edit, restore and discard a local textual draft after a model change', async ({ page, context }) => {
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    const explorer = new PlaywrightExplorer(page);
    await explorer.explorerLocator.getByTestId('Package1-more').click();
    await page.getByTestId('toolSection-Show in').click();
    await page.getByRole('menuitem', { name: 'Textual Editor', exact: true }).click();
    const lines = page.locator('.monaco-editor .view-lines');
    await expect(lines).toContainText('package Package1');
    await lines.click();
    await page.keyboard.press('Control+a');
    await page.keyboard.insertText('X');
    const discard = page.getByRole('button', { name: 'Discard draft' });
    await expect(discard).toBeVisible();
    await page.keyboard.press('Control+z');
    await expect(lines).toContainText('package Package1');
    await expect(discard).toHaveCount(0);
    await page.keyboard.press('Control+Shift+z');
    await expect(discard).toBeVisible();
    await expect(lines).toHaveText('X');

    const other = await context.newPage();
    try {
      await other.goto(page.url());
      const otherLines = other.locator('.monaco-editor .view-lines');
      await expect(otherLines).toContainText('package Package1');
      const status = other.getByRole('group', { name: 'Textual editor status' });
      await expect(status.getByText('Read-only', { exact: true })).toBeVisible();
      await expect(status.getByText('This document is open for editing in another browser tab. Close that editor to edit here.')).toBeVisible();
      const otherExplorer = new PlaywrightExplorer(other);
      await expect(otherExplorer.explorerLocator.locator('[data-treeitemlabel="SysMLv2.sysml"]')).toBeVisible();
      if (!(await otherExplorer.explorerLocator.locator('[data-treeitemlabel="Package1"]').isVisible())) {
        await otherExplorer.expand('SysMLv2.sysml');
      }
      await otherExplorer.select('Package1');
      const name = other.getByTestId('input-Declared Name');
      await name.fill('ChangedInDetails');
      await name.press('Tab');
      await expect(page.getByText('Model changed. Your local edits are preserved.')).toBeVisible();
      await expect(lines).toHaveText('X');
      await page.getByTestId('close-representation-tab-SysMLv2.sysml').click();
      await expect(status.getByText('Read-only', { exact: true })).toHaveCount(0);
      await expect(otherLines).toHaveText('X');
      await other.reload();
      await expect(otherLines).toHaveText('X');
      await expect(other.getByText('Model changed. Your local edits are preserved.')).toBeVisible();
      await other.getByRole('button', { name: 'Discard draft' }).click();
      await expect(otherLines).toContainText('package ChangedInDetails');
      await other.reload();
      await expect(otherLines).toContainText('package ChangedInDetails');
      await expect(other.getByRole('button', { name: 'Discard draft' })).toHaveCount(0);
    } finally {
      await other.close();
    }
  });

  test('Validate syntax and references while preserving the model', async ({ page }) => {
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    const explorer = new PlaywrightExplorer(page);
    await explorer.explorerLocator.getByTestId('Package1-more').click();
    await page.getByTestId('toolSection-Show in').click();
    await page.getByRole('menuitem', { name: 'Textual Editor', exact: true }).click();
    const lines = page.locator('.monaco-editor .view-lines');
    const editor = page.locator('.monaco-editor');
    await expect(lines).toContainText('package Package1');
    const originalBounds = await editor.boundingBox();
    const statusBar = await page.getByRole('group', { name: 'Textual editor status' }).boundingBox();
    expect(statusBar!.y + statusBar!.height).toBeLessThanOrEqual(originalBounds!.y);
    const problems = page.getByRole('button', { name: /^\d+ problems?$/i });
    const checkProblem = async (message: RegExp) => {
      await problems.click({ timeout: 15000 });
      await expect(page.getByRole('dialog', { name: 'Draft diagnostics' })).toContainText(message);
      expect(await editor.boundingBox()).toEqual(originalBounds);
      await page.keyboard.press('Escape');
    };
    const replaceText = async (text: string) => {
      await lines.click();
      await page.keyboard.press('Control+a');
      await page.keyboard.insertText(text);
      await expect(page.getByText('Validation pending', { exact: true })).toBeVisible();
    };
    await replaceText('package P {');
    await page.keyboard.press('Control+s');
    await expect(page.getByText('Save queued', { exact: true })).toBeVisible();
    const syntaxMarker = editor.locator('.squiggly-error');
    await expect(syntaxMarker.first()).toBeVisible({ timeout: 15000 });
    await expect(page.getByText('Save queued', { exact: true })).toHaveCount(0);
    const save = page.getByRole('button', { name: 'Save', exact: true });
    await expect(save).toHaveCount(0);
    await page.keyboard.press('Control+s');
    await checkProblem(/syntax|line|missing|expect/i);
    await replaceText('package P { part x : MissingType; }');
    await checkProblem(/MissingType/);
    await expect(save).toHaveCount(0);
    await expect(syntaxMarker).toHaveCount(0);
    await replaceText('package P { part def T; part x : T; }');
    await expect(page.getByText('Draft syntax and references are valid.')).toBeVisible({ timeout: 15000 });
    expect(await editor.boundingBox()).toEqual(originalBounds);
    await expect(explorer.explorerLocator.locator('[data-treeitemlabel="Package1"]')).toBeVisible();
  });

  test('Save a textual rename with the button and Ctrl+S', async ({ page }) => {
    test.setTimeout(60000);
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    const explorer = new PlaywrightExplorer(page);
    const original = explorer.explorerLocator.locator('[data-treeitemlabel="Package1"]');
    const id = await original.getAttribute('data-treeitemid');
    await original.getByTestId('Package1-more').click();
    await page.getByTestId('toolSection-Show in').click();
    await page.getByRole('menuitem', { name: 'Textual Editor', exact: true }).click();
    const lines = page.locator('.monaco-editor .view-lines');
    const save = page.getByRole('button', { name: 'Save', exact: true });
    const packagePrefix = 'package ';
    for (const [before, after] of [['Package1', 'SavedOnce'], ['SavedOnce', 'SavedTwice']] as const) {
      await expect(lines).toContainText(packagePrefix + before);
      await lines.click();
      await page.keyboard.press('Control+Home');
      for (let index = 0; index < packagePrefix.length; index++) {
        await page.keyboard.press('ArrowRight');
      }
      for (let index = 0; index < before.length; index++) {
        await page.keyboard.press('Shift+ArrowRight');
      }
      if (before === 'Package1') {
        await page.keyboard.insertText(after);
        await expect(save).toBeVisible({ timeout: 15000 });
        await save.click();
      } else {
        let releaseValidation!: () => void;
        const validationGate = new Promise<void>((resolve) => {
          releaseValidation = resolve;
        });
        const handleGraphQL = async (route: Route) => {
          switch (route.request().postDataJSON()?.operationName) {
            case 'validateTextualDraft':
              await validationGate;
              await route.continue();
              break;
            case 'saveTextualDraft':
              await route.fetch();
              await route.abort();
              break;
            default:
              await route.continue();
          }
        };
        await page.route('**/api/graphql', handleGraphQL);
        try {
          await page.keyboard.insertText(after);
          await expect(page.getByText('Validating draft…', { exact: true })).toBeVisible();
          await expect(save).toHaveCount(0);
          await page.keyboard.press('Control+s');
          await expect(page.getByText('Save queued', { exact: true })).toBeVisible();
          await expect(explorer.explorerLocator.locator(`[data-treeitemid="${id}"]`)).toHaveAttribute('data-treeitemlabel', before);
          await page.keyboard.press('Control+Home');
          await page.keyboard.insertText(' ');
          await expect(page.getByText('Save queued', { exact: true })).toHaveCount(0);
          await page.keyboard.press('Control+s');
          await expect(page.getByText('Save queued', { exact: true })).toBeVisible();
          releaseValidation();
          await expect(page.getByRole('button', { name: 'Confirm save' })).toBeVisible({ timeout: 15000 });
        } finally {
          releaseValidation();
          await page.unroute('**/api/graphql', handleGraphQL);
        }
        await page.reload();
      }
      await expect(lines).toContainText(packagePrefix + after);
      if (!(await explorer.explorerLocator.locator(`[data-treeitemid="${id}"]`).isVisible())) {
        await explorer.expand('SysMLv2.sysml');
      }
      await expect(explorer.explorerLocator.locator(`[data-treeitemid="${id}"]`)).toHaveAttribute('data-treeitemlabel', after);
      await expect(page.getByRole('button', { name: 'Discard draft' })).toHaveCount(0);
    }
    await page.reload();
    await expect(lines).toContainText('package SavedTwice');
  });

  test('Keep the caret line and the scroll after saving or discarding a draft', async ({ page }) => {
    test.setTimeout(60000);
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    const explorer = new PlaywrightExplorer(page);
    await explorer.explorerLocator.getByTestId('Package1-more').click();
    await page.getByTestId('toolSection-Show in').click();
    await page.getByRole('menuitem', { name: 'Textual Editor', exact: true }).click();
    const editor = page.locator('.monaco-editor');
    const lines = editor.locator('.view-lines');
    await expect(lines).toContainText('package Package1');
    const caretLine = editor.locator('.active-line-number');
    const discard = page.getByRole('button', { name: 'Discard draft' });
    const firstVisibleLine = () =>
      editor.evaluate((element) => {
        const top = element.getBoundingClientRect().top;
        const numbers = [...element.querySelectorAll('.line-numbers')]
          .filter((number) => number.getBoundingClientRect().top >= top - 1 && number.textContent)
          .map((number) => Number(number.textContent));
        return Math.min(...numbers);
      });
    const expectSameView = async (line: string | null, firstLine: number) => {
      await expect(discard).toHaveCount(0, { timeout: 15000 });
      await expect(caretLine).toHaveText(line!);
      // At the end of the text, Monaco can shorten the scroll range by its horizontal scrollbar until it measures the new lines.
      expect(Math.abs((await firstVisibleLine()) - firstLine)).toBeLessThanOrEqual(1);
      await expect.poll(() => page.evaluate(() => !!document.activeElement?.closest('.monaco-editor'))).toBe(true);
    };

    await lines.click();
    await page.keyboard.press('Control+End');
    // Firefox inserts the line breaks of an inserted text twice: the lines are typed one by one.
    for (let index = 1; index <= 120; index++) {
      await page.keyboard.press('Enter');
      await page.keyboard.insertText(`part def P${index};`);
    }
    await expect(caretLine).toHaveText('123');
    const line = await caretLine.textContent();
    const firstLine = await firstVisibleLine();
    expect(firstLine).toBeGreaterThan(1);
    await page.getByRole('button', { name: 'Save', exact: true }).click({ timeout: 15000 });
    await expectSameView(line, firstLine);

    // SysON writes the edited line again with its own layout.
    await lines.getByText(/P110;$/).click();
    const editedLine = await caretLine.textContent();
    await page.keyboard.press('Home');
    await page.keyboard.press('Shift+End');
    await page.keyboard.insertText('part   def    Renamed  ;');
    await expect(page.getByRole('button', { name: 'Save', exact: true })).toBeVisible({ timeout: 15000 });
    await page.keyboard.press('Control+s');
    await expectSameView(editedLine, firstLine);
    await expect(editor.locator('.view-line').filter({ hasText: /^part\sdef\sRenamed;$/ })).toHaveCount(1);

    await page.keyboard.insertText(' ');
    await discard.click();
    await expectSameView(editedLine, firstLine);
  });

  test('Recheck conflicts and preserve independent changes at save time', async ({ page }) => {
    test.setTimeout(60000);
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    const explorer = new PlaywrightExplorer(page);
    await explorer.explorerLocator.getByTestId('Package1-more').click();
    await page.getByTestId('toolSection-Show in').click();
    const opened = page.waitForResponse(response => response.url().endsWith('/api/graphql') && response.request().postDataJSON()?.operationName === 'getTextualViewContent');
    await page.getByRole('menuitem', { name: 'Textual Editor', exact: true }).click();
    const response = await opened;
    const { documentId, text } = (await response.json()).data.viewer.editingContext.textualViewContent;
    const variables = response.request().postDataJSON().variables;
    const send = async (query: string, variables: object) => {
      const result = await page.request.post(response.url(), { data: { query, variables } });
      const body = await result.json();
      expect(body.errors).toBeUndefined();
      return body.data;
    };
    const snapshot = async () => (await send(response.request().postDataJSON().query, variables)).viewer.editingContext.textualViewContent.snapshotId;
    const save = async (snapshotId: string, text: string, id = crypto.randomUUID()) => {
      const { saveTextualDraft } = await send(
        'mutation($input: SaveTextualDraftInput!) { saveTextualDraft(input: $input) { __typename ... on ErrorPayload { messages { body } } } }',
        { input: { id, documentId, editingContextId: variables.editingContextId, snapshotId, text } }
      );
      return saveTextualDraft;
    };

    const local = await snapshot();
    const independent = await snapshot();
    const concurrent = await snapshot();
    const renamed = text.replace('package Package1', 'package Remote');
    const requestId = crypto.randomUUID();
    expect((await save(concurrent, renamed, requestId)).__typename).toBe('SuccessPayload');
    expect((await save(concurrent, renamed, requestId)).__typename).toBe('SuccessPayload');

    const conflict = await save(local, text.replace('package Package1', 'package Local'));
    expect(conflict.__typename).toBe('ErrorPayload');
    expect(conflict.messages[0].body).toContain('Conflicting model change');
    const independentId = crypto.randomUUID();
    expect((await save(independent, text.replace('view1', 'renamedView'), independentId)).__typename).toBe('SuccessPayload');
    await page.reload();
    const lines = page.locator('.monaco-editor .view-lines');
    await expect(lines).toContainText('package Remote');
    await expect(lines).toContainText('renamedView');
    const { undo } = await send('mutation($input: UndoInput!) { undo(input: $input) { __typename } }',
      { input: { id: crypto.randomUUID(), editingContextId: variables.editingContextId, inputId: independentId } });
    expect(undo.__typename).toBe('SuccessPayload');
    await expect(lines).toContainText('view1');
    await expect(lines).toContainText('package Remote');
    const reformatted = renamed.replace('{', '{\n    // view declaration\n');
    expect((await save(await snapshot(), reformatted)).__typename).toBe('SuccessPayload');
  });

  test('Reveal an unchanged declaration below a local textual edit', async ({ page }) => {
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    const explorer = new PlaywrightExplorer(page);
    const showIn = async (label: string) => {
      await explorer.explorerLocator.getByTestId(`${label}-more`).click();
      await page.getByTestId('toolSection-Show in').click();
      await page.getByRole('menuitem', { name: 'Textual Editor', exact: true }).click();
    };
    await showIn('Package1');
    const editor = page.locator('.monaco-editor');
    await expect(editor.locator('.active-line-number')).toHaveText('1');
    await page.keyboard.press('Control+Home');
    await page.keyboard.press('Enter');
    await expect(page.getByRole('button', { name: 'Discard draft' })).toBeVisible();
    await showIn('view1 [GeneralView]');
    await expect(editor.locator('.active-line-number')).toHaveText('3');
    await page.keyboard.press('ArrowUp');
    await page.getByTestId('explorer-reveal-selection-button').click();
    await expect(explorer.explorerLocator.locator('[data-treeitemlabel="Package1"]')).toHaveAttribute('data-testid', 'selected');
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

test('Save a new part from a fresh Batmobile project', async ({ page, request }) => {
  test.setTimeout(90000);
  test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
  const projects = new PlaywrightProject(request);
  const { projectId } = await projects.createSysMLV2Project('Batmobile editor test', 'batmobile-template');
  try {
    await page.goto(`/projects/${projectId}/edit`);
    const explorer = new PlaywrightExplorer(page);
    await explorer.explorerLocator.getByTestId('Batmobile.sysml-more').click();
    await page.getByRole('menuitem', { name: 'Open in Textual Editor', exact: true }).click();
    const lines = page.locator('.monaco-editor .view-lines');
    await expect(lines).toContainText('package Batmobile {');
    await lines.locator('.view-line').first().click();
    await page.keyboard.press('Control+Home');
    await page.keyboard.press('End');
    await page.keyboard.insertText('\n\tpart spareScanner;');
    const save = page.getByRole('button', { name: 'Save', exact: true });
    await expect(save).toBeVisible({ timeout: 30000 });
    await save.click();
    await expect(page.getByRole('button', { name: 'Discard draft' })).toHaveCount(0, { timeout: 30000 });
    await page.reload();
    await expect(lines).toContainText('part spareScanner;');
    await explorer.expand('Batmobile.sysml');
    await explorer.expand('Batmobile');
    await expect(explorer.explorerLocator.getByText('spareScanner', { exact: true })).toBeVisible();
    await expect(explorer.explorerLocator.getByText('Part list', { exact: false }).first()).toBeVisible();
  } finally {
    await projects.deleteProject(projectId);
  }
});

test('Delete the exposes of a Batmobile view from its text', async ({ page, request }) => {
  test.setTimeout(90000);
  test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
  const projects = new PlaywrightProject(request);
  const { projectId } = await projects.createSysMLV2Project('Batmobile exposes test', 'batmobile-template');
  try {
    await page.goto(`/projects/${projectId}/edit`);
    const explorer = new PlaywrightExplorer(page);
    await explorer.explorerLocator.getByTestId('Batmobile.sysml-more').click();
    const opened = page.waitForResponse(response => response.url().endsWith('/api/graphql') && response.request().postDataJSON()?.operationName === 'getTextualViewContent');
    await page.getByRole('menuitem', { name: 'Open in Textual Editor', exact: true }).click();
    const response = await opened;
    const { query, variables } = response.request().postDataJSON();
    const send = async (body: string, values: object) => {
      const result = await page.request.post(response.url(), { data: { query: body, variables: values } });
      const json = await result.json();
      expect(json.errors).toBeUndefined();
      return json.data;
    };
    const content = async () => (await send(query, variables)).viewer.editingContext.textualViewContent;
    const exposesOf = (text: string, view: string) => {
      const lines = text.split('\n');
      const start = lines.findIndex(line => line.includes(`view ${view} `));
      const exposes: string[] = [];
      for (let index = start + 1; lines[start].trim().endsWith('{') && index < lines.length && !/^\t}/.test(lines[index]); index++) {
        if (lines[index].trim().startsWith('expose')) {
          exposes.push(lines[index]);
        }
      }
      return exposes;
    };
    const shown = await content();
    const others = shown.text.split('\n').filter((line: string) => line.trim().startsWith('expose')).length - exposesOf(shown.text, 'view1').length;
    expect(exposesOf(shown.text, 'view1').length).toBeGreaterThan(0);
    let inView = false;
    const edited = shown.text.split('\n').filter((line: string) => {
      inView = line.includes('view view1 ') || (inView && !/^\t}/.test(line));
      return !(inView && line.trim().startsWith('expose'));
    }).join('\n');

    const { saveTextualDraft } = await send(
      'mutation($input: SaveTextualDraftInput!) { saveTextualDraft(input: $input) { __typename ... on ErrorPayload { messages { body } } } }',
      { input: { id: crypto.randomUUID(), editingContextId: variables.editingContextId, documentId: shown.documentId, snapshotId: shown.snapshotId, text: edited } }
    );

    expect(saveTextualDraft.__typename).toBe('SuccessPayload');
    const saved = (await content()).text;
    expect(exposesOf(saved, 'view1')).toEqual([]);
    expect(saved.split('\n').filter((line: string) => line.trim().startsWith('expose'))).toHaveLength(others);
  } finally {
    await projects.deleteProject(projectId);
  }
});
