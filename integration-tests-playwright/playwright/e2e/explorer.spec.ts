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
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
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
    await playwrightExplorer.expandDocument('SysMLv2.sysml');
    await playwrightExplorer.expand('Package1');
  });

  test.afterEach(async ({ request }) => {
    await new PlaywrightProject(request).deleteProject(projectId);
  });

  test('Expire old textual drafts at startup and when reopening an editor', async ({ page, context }) => {
    test.setTimeout(60000);
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    const explorer = new PlaywrightExplorer(page);
    const openEditor = async () => {
      await explorer.document('SysMLv2.sysml').getByTestId('SysMLv2.sysml-more').click();
      await page.getByTestId('palette-tool-section').getByRole('menuitem', { name: 'Open in Textual Editor' }).click();
    };
    await openEditor();
    await expect(page.getByText('Saved', { exact: true })).toBeVisible({ timeout: 15000 });
    await page.locator('.monaco-editor .view-lines').click();
    await page.keyboard.press('Control+Home');
    await page.keyboard.insertText('// Draft to expire\n');
    await expect(page.getByRole('group', { name: 'Textual editor status' })).toContainText('Editor state: Local draft');

    const { key, draft } = await page.evaluate(() => {
      const key = Object.keys(localStorage).find((key) => key.startsWith('syson.textualDraft/'))!;
      return { key, draft: JSON.parse(localStorage.getItem(key)!) };
    });
    expect(draft.lastEditedAt).toBeGreaterThan(0);
    await page.getByTestId('close-representation-tab-SysMLv2.sysml').click();

    const expired = { ...draft, lastEditedAt: draft.lastEditedAt - 8 * 24 * 60 * 60 * 1000 };
    const lockedKey = 'syson.textualDraft/test/locked';
    const recentKey = 'syson.textualDraft/test/recent';
    const legacyKey = 'syson.textualDraft/test/legacy';
    const other = await context.newPage();
    try {
      await other.goto('/');
      await other.evaluate(
        (key) =>
          new Promise<void>((ready, reject) => {
            void navigator.locks
              .request(key, () => {
                ready();
                return new Promise<void>(() => {});
              })
              .catch(reject);
          }),
        lockedKey
      );
      await page.evaluate(
        (entries) => {
          for (const [key, draft] of entries) {
            localStorage.setItem(key, JSON.stringify(draft));
          }
        },
        [
          [key, expired],
          [lockedKey, expired],
          [recentKey, draft],
          [legacyKey, { ...draft, lastEditedAt: undefined }],
        ]
      );
      await page.reload();
      await expect.poll(() => page.evaluate((key) => localStorage.getItem(key), key)).toBeNull();
      await expect
        .poll(() => page.evaluate((key) => JSON.parse(localStorage.getItem(key)!)?.lastEditedAt, legacyKey))
        .toBeGreaterThan(0);
      const retained = await page.evaluate(
        (keys) => keys.map((key) => JSON.parse(localStorage.getItem(key)!)),
        [lockedKey, recentKey, legacyKey]
      );
      expect(retained[0]).toEqual(expired);
      expect(retained[1]).toEqual(draft);
      expect(retained[2]).toMatchObject({ text: draft.text, lastEditedAt: expect.any(Number) });
    } finally {
      await other.close();
    }

    // A draft can also expire after the startup sweep, while the workbench is still open.
    await page.evaluate(({ key, expired }) => localStorage.setItem(key, JSON.stringify(expired)), { key, expired });
    await openEditor();
    await expect(page.getByText('Saved', { exact: true })).toBeVisible({ timeout: 15000 });
    await expect(page.locator('.monaco-editor .view-lines')).not.toContainText('Draft to expire');
    expect(await page.evaluate((key) => localStorage.getItem(key), key)).toBeNull();
  });

  test('Keep a draft when the browser cannot store its save request', async ({ page }) => {
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    let saveRequests = 0;
    page.on('request', (request) => {
      if (request.url().endsWith('/api/graphql') && request.postDataJSON()?.operationName === 'saveTextualDraft') {
        saveRequests++;
      }
    });
    const explorer = new PlaywrightExplorer(page);
    await explorer.document('SysMLv2.sysml').getByTestId('SysMLv2.sysml-more').click();
    await page.getByTestId('palette-tool-section').getByRole('menuitem', { name: 'Open in Textual Editor' }).click();
    const lines = page.locator('.monaco-editor .view-lines');
    await lines.click();
    await page.keyboard.press('Control+Home');
    await page.keyboard.press('End');
    await page.keyboard.insertText(' ');
    const save = page.getByRole('button', { name: 'Save', exact: true });
    await expect(save).toBeEnabled({ timeout: 15000 });

    await page.evaluate(() => {
      Storage.prototype.setItem = new Proxy(Storage.prototype.setItem, {
        apply(target, thisArg, args) {
          const [key, value] = args;
          if (key.startsWith('syson.textualDraft/') && JSON.parse(value).saveId) {
            throw new DOMException('Simulated storage failure', 'QuotaExceededError');
          }
          return Reflect.apply(target, thisArg, args);
        },
      });
    });
    await save.click();
    await expect(page.getByText('The browser could not store the save request.', { exact: false })).toBeVisible();
    await expect(save).toBeEnabled();
    await expect(page.getByRole('button', { name: 'Confirm save' })).toHaveCount(0);
    expect(saveRequests).toBe(0);

    await page.reload();
    await expect(page.getByText('Local draft', { exact: true })).toBeVisible();
    await save.click();
    await expect(page.getByText('Saved', { exact: true })).toBeVisible();
    expect(saveRequests).toBe(1);
  });

  test('Retry a failed draft validation with Ctrl+S', async ({ page }) => {
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    let validations = 0;
    await page.route('**/api/graphql', async (route) => {
      if (route.request().postDataJSON()?.operationName === 'validateTextualDraft' && ++validations === 1) {
        await route.abort();
      } else {
        await route.continue();
      }
    });

    const explorer = new PlaywrightExplorer(page);
    await explorer.document('SysMLv2.sysml').getByTestId('SysMLv2.sysml-more').click();
    await page.getByTestId('palette-tool-section').getByRole('menuitem', { name: 'Open in Textual Editor' }).click();
    await page.locator('.monaco-editor .view-lines').click();
    await page.keyboard.press('Control+Home');
    await page.keyboard.insertText(' ');
    const actions = page.getByRole('group', { name: 'Textual editor actions' });
    const status = page.getByRole('group', { name: 'Textual editor status' });
    await expect(actions.getByRole('button', { name: 'Retry validation' })).toBeVisible({ timeout: 15000 });
    await expect(status.getByText('Local draft', { exact: true })).toBeVisible();
    await expect(status.getByText('Draft validation is unavailable.')).toBeVisible();

    await page.keyboard.press('Control+s');
    await expect(page.getByText('Saved', { exact: true })).toBeVisible({ timeout: 15000 });
    await expect(page.getByRole('button', { name: 'Discard draft' })).toBeDisabled();
    expect(validations).toBe(2);
  });

  test('Close an open diagnostic after overlapping, changed, or unavailable validation', async ({ page }) => {
    test.setTimeout(60000);
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    let validationUnavailable = false;
    let diagnostics = ['line 1:0: A', 'line 1:0: B'];
    await page.route('**/api/graphql', async (route) => {
      if (route.request().postDataJSON()?.operationName === 'validateTextualDraft') {
        if (validationUnavailable) {
          await route.abort();
          return;
        }
        await route.fulfill({
          json: { data: { viewer: { editingContext: { textualDraftDiagnostics: diagnostics } } } },
        });
      } else {
        await route.continue();
      }
    });

    const explorer = new PlaywrightExplorer(page);
    await explorer.document('SysMLv2.sysml').getByTestId('SysMLv2.sysml-more').click();
    await page.getByTestId('palette-tool-section').getByRole('menuitem', { name: 'Open in Textual Editor' }).click();
    const editor = page.locator('.monaco-editor');
    await editor.locator('.view-lines').click();
    await page.keyboard.press('ControlOrMeta+End');
    await page.keyboard.press('Enter');
    await page.keyboard.insertText('// Draft');

    const status = page.getByRole('group', { name: 'Textual editor status' });
    const message = editor.locator('.marker-widget').getByRole('alert');
    await expect(status.getByText('2 problems', { exact: true })).toBeVisible();
    await page.keyboard.press('F8');
    await expect(message).toHaveText('line 1:1: A');
    await page.keyboard.press('F8');
    await expect(message).toHaveText('line 1:1: B');

    await page.keyboard.press('ControlOrMeta+End');
    await page.keyboard.insertText(' updated');
    await expect(status.getByText('Validation pending', { exact: true })).toBeVisible();
    await expect(status.getByText('2 problems', { exact: true })).toBeVisible();
    await expect(message).toHaveCount(0);

    await page.keyboard.press('F8');
    await expect(message).toHaveText('line 1:1: A');
    await page.keyboard.press('F8');
    await expect(message).toHaveText('line 1:1: B');

    diagnostics = ['line 1:0: A'];
    await page.keyboard.press('ControlOrMeta+End');
    await page.keyboard.insertText(' once more');
    await expect(status.getByText('1 problem', { exact: true })).toBeVisible();
    await expect(message).toHaveCount(0);
    await page.keyboard.press('F8');
    await expect(message).toHaveText('line 1:1: A');
    validationUnavailable = true;
    await page.keyboard.press('ControlOrMeta+End');
    await page.keyboard.insertText(' again');
    const discard = page.getByRole('button', { name: 'Discard draft' });
    await discard.focus();
    await expect(status.getByText('Validation pending', { exact: true })).toBeVisible();
    await expect(message).toHaveText('line 1:1: A');
    await expect(status.getByText('Draft validation is unavailable.')).toBeVisible();
    await expect(editor.locator('.squiggly-error')).toHaveCount(0);
    await expect(message).toHaveCount(0);
    await expect(discard).toBeFocused();
  });

  test('Place the caret at the problem start when it is already inside the underline', async ({ page }) => {
    test.setTimeout(60000);
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    const explorer = new PlaywrightExplorer(page);
    await explorer.document('SysMLv2.sysml').getByTestId('SysMLv2.sysml-more').click();
    await page.getByTestId('palette-tool-section').getByRole('menuitem', { name: 'Open in Textual Editor' }).click();
    const editor = page.locator('.monaco-editor');
    await editor.locator('.view-lines').click();
    await page.keyboard.press('ControlOrMeta+a');
    const draftLines = ['package Package1 {', '\tpart a;', '\tpart part b;', '}'];
    for (const [index, line] of draftLines.entries()) {
      if (index > 0) {
        await page.keyboard.press('Enter');
        await page.keyboard.press('Shift+Home');
      }
      await page.keyboard.insertText(line);
    }

    const status = page.getByRole('group', { name: 'Textual editor status' });
    await expect(status.getByText('1 problem', { exact: true })).toBeVisible();
    const underline = editor.locator('.squiggly-error');
    await expect(underline).toHaveCount(1);

    const caretLine = editor.locator('.active-line-number');
    const caret = editor.locator('.cursors-layer .cursor');
    const problemMessage = editor.locator('.marker-widget').getByRole('alert');
    const startColumnOffset = await underline.evaluate((element) => parseFloat(getComputedStyle(element).left));
    const caretColumnOffset = () =>
      caret.evaluate((element) => {
        const { left, paddingLeft } = getComputedStyle(element);
        return parseFloat(left) + parseFloat(paddingLeft);
      });
    await page.keyboard.press('ArrowUp');

    for (const shortcut of ['F8', 'Shift+F8']) {
      // From the end of "part part b;", move back to "part pa|rt b;" on line 3.
      await page.keyboard.press('End');
      for (let column = 0; column < 5; column++) {
        await page.keyboard.press('ArrowLeft');
      }
      await expect(caretLine).toHaveText('3');
      await expect.poll(caretColumnOffset).not.toBeCloseTo(startColumnOffset, 0);
      await expect(problemMessage).toHaveCount(0);
      await page.keyboard.press(shortcut);
      await expect(problemMessage).toHaveText(/^line 3:7: /);
      await expect(caretLine).toHaveText('3');
      await expect.poll(caretColumnOffset).toBeCloseTo(startColumnOffset, 0);
      await page.keyboard.press('Escape');
    }
  });

  test('Scroll distant draft problems and their messages into view', async ({ page }) => {
    test.setTimeout(60000);
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    const explorer = new PlaywrightExplorer(page);
    await explorer.document('SysMLv2.sysml').getByTestId('SysMLv2.sysml-more').click();
    await page.getByTestId('palette-tool-section').getByRole('menuitem', { name: 'Open in Textual Editor' }).click();
    const editor = page.locator('.monaco-editor');
    await editor.locator('.view-lines').click();
    await page.keyboard.press('ControlOrMeta+a');

    // Keep the markers more than one editor viewport apart, even at the configured desktop size.
    const emptyLineCount = 100;
    const draftLines = [
      'package Package1 {',
      'part def Vehicle;;',
      ...Array<string>(emptyLineCount).fill(''),
      'part other;;',
      '}',
    ];
    for (const [index, line] of draftLines.entries()) {
      if (index > 0) {
        await page.keyboard.press('Enter');
      }
      if (line) {
        await page.keyboard.insertText(line);
      }
    }

    const status = page.getByRole('group', { name: 'Textual editor status' });
    await expect(status.getByText('2 problems', { exact: true })).toBeVisible();
    const firstLine = editor.locator('.view-line').filter({ hasText: 'part def Vehicle;;' });
    const secondLine = editor.locator('.view-line').filter({ hasText: 'part other;;' });
    const message = editor.locator('.marker-widget').getByRole('alert');

    await expect(secondLine).toBeInViewport();
    await expect(firstLine).toBeHidden();
    await page.keyboard.press('F8');
    await expect(firstLine).toBeInViewport();
    await expect(message).toHaveText(/^line 2:18: /);
    await expect(message).toBeInViewport();

    await expect(secondLine).toBeHidden();
    await page.keyboard.press('F8');
    await expect(secondLine).toBeInViewport();
    await expect(message).toHaveText(new RegExp(`^line ${emptyLineCount + 3}:12: `));
    await expect(message).toBeInViewport();
  });

  test('Open a draft diagnostic by clicking it', async ({ page }) => {
    test.setTimeout(90000);
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    const draftLines = [
      'package Package1 {',
      'view view1 : StandardViewDefinitions::GeneralView;',
      'package Garage {',
      'part def Vehicle;;',
      'part car;',
      'part other;;',
      '}',
      '}',
    ];
    const secondProblem = /^line 6:12: \S/;

    const explorer = new PlaywrightExplorer(page);
    await explorer.document('SysMLv2.sysml').getByTestId('SysMLv2.sysml-more').click();
    await page.getByTestId('palette-tool-section').getByRole('menuitem', { name: 'Open in Textual Editor' }).click();
    const editor = page.locator('.monaco-editor');
    await editor.locator('.view-lines').click();
    await page.keyboard.press('ControlOrMeta+a');
    for (const [index, line] of draftLines.entries()) {
      if (index > 0) {
        await page.keyboard.press('Enter');
      }
      await page.keyboard.insertText(line);
    }

    // Add enough blank lines to put the second syntax error outside the editor viewport.
    const paddingLines = 100;
    for (let index = 0; index < paddingLines; index++) {
      await page.keyboard.press('Enter');
    }
    await expect(editor.locator('.active-line-number')).toHaveText(String(draftLines.length + paddingLines));
    const targetLine = editor.locator('.line-numbers').filter({ hasText: /^6$/ });
    await expect(targetLine).not.toBeInViewport();
    await page.getByRole('button', { name: 'View diagnostics' }).click();
    const diagnostics = page.getByRole('dialog', { name: 'Draft diagnostics' });
    await diagnostics.getByRole('button', { name: secondProblem }).click();

    await expect(diagnostics).toBeHidden();
    await expect(editor.locator('.active-line-number')).toHaveText('6');
    await expect(targetLine).toBeInViewport();
    const message = editor.locator('.marker-widget').getByRole('alert');
    await expect(message).toHaveText(secondProblem);
    await expect(message).toBeInViewport();
    await expect(editor.getByRole('textbox', { name: 'SysML v2 text' })).toBeFocused();

    // Insert between the semicolons to verify the exact caret column.
    await page.keyboard.insertText('/* caret */');
    await expect(editor.locator('.view-line').filter({ hasText: 'part other;' })).toHaveText('part other;/* caret */;');
  });

  test('Navigate to unresolved references from the diagnostics list and with F8', async ({ page }) => {
    test.setTimeout(60000);
    test.skip(
      process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true',
      'Requires an instance with the textual editor enabled'
    );

    const explorer = new PlaywrightExplorer(page);
    await explorer.document('SysMLv2.sysml').getByTestId('SysMLv2.sysml-more').click();
    await page.getByTestId('palette-tool-section').getByRole('menuitem', { name: 'Open in Textual Editor' }).click();
    const editor = page.locator('.monaco-editor');
    await editor.locator('.view-lines').click();
    await page.keyboard.press('ControlOrMeta+a');
    const draftLines = [
      'package Package1 {',
      '  view view1 : StandardViewDefinitions::GeneralView;',
      '  package Types { part def Driver; }',
      '  part driver : Types::Pilot;',
      '  part backup : Types::Pilot;',
      '}',
    ];
    // Enter line breaks with Monaco's keyboard commands and replace any auto-indent to keep columns exact.
    for (const [index, line] of draftLines.entries()) {
      if (index > 0) {
        await page.keyboard.press('Enter');
        await page.keyboard.press('Shift+Home');
      }
      await page.keyboard.insertText(line);
    }

    const status = page.getByRole('group', { name: 'Textual editor status' });
    await expect(status.getByText('2 problems', { exact: true })).toBeVisible();
    const underlines = editor.locator('.squiggly-error');
    await expect(underlines).toHaveCount(2);

    // Measure the end column before the semicolon so the underline must reach past `Types` through `Pilot`.
    const caret = editor.locator('.cursors-layer .cursor');
    const caretColumnOffset = () =>
      caret.evaluate((element) => {
        const { left, paddingLeft } = getComputedStyle(element);
        return parseFloat(left) + parseFloat(paddingLeft);
      });
    await page.keyboard.press('ControlOrMeta+End');
    for (const index of [1, 0]) {
      await page.keyboard.press('ArrowUp');
      await page.keyboard.press('End');
      await page.keyboard.press('ArrowLeft');
      await expect(editor.locator('.active-line-number')).toHaveText(String(4 + index));
      const underlineEnd = await underlines.nth(index).evaluate((element) => {
        const { left, width } = getComputedStyle(element);
        return parseFloat(left) + parseFloat(width);
      });
      await expect.poll(async () => Math.abs((await caretColumnOffset()) - underlineEnd)).toBeLessThan(2);
    }

    await page.getByRole('button', { name: 'View diagnostics' }).click();
    const diagnostics = page.getByRole('dialog', { name: 'Draft diagnostics' });
    const firstProblem = /^line 4:17: Unable to resolve name 'Types::Pilot'/;
    const secondProblem = /^line 5:17: Unable to resolve name 'Types::Pilot'/;
    await expect(diagnostics.getByRole('button', { name: firstProblem })).toBeVisible();
    await diagnostics.getByRole('button', { name: secondProblem }).click();

    const message = editor.locator('.marker-widget').getByRole('alert');
    await expect(diagnostics).toBeHidden();
    await expect(editor.locator('.active-line-number')).toHaveText('5');
    await expect(message).toHaveText(secondProblem);
    await expect(message).toBeInViewport();
    await expect(editor.getByRole('textbox', { name: 'SysML v2 text' })).toBeFocused();

    await page.keyboard.press('F8');
    await expect(editor.locator('.active-line-number')).toHaveText('4');
    await expect(message).toHaveText(firstProblem);
    await page.keyboard.press('Escape');

    // Inserting before the first segment verifies the caret landed at the start of the qualified name.
    await page.keyboard.insertText('/* caret */');
    await expect(editor.locator('.view-line').filter({ hasText: 'part driver' })).toHaveText(
      'part driver : /* caret */Types::Pilot;'
    );
  });

  test('Open the clicked diagnostic when two marker ranges touch', async ({ page }) => {
    test.setTimeout(60000);
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');

    const explorer = new PlaywrightExplorer(page);
    await explorer.document('SysMLv2.sysml').getByTestId('SysMLv2.sysml-more').click();
    await page.getByTestId('palette-tool-section').getByRole('menuitem', { name: 'Open in Textual Editor' }).click();
    const editor = page.locator('.monaco-editor');
    await editor.locator('.view-lines').click();
    await page.keyboard.press('ControlOrMeta+a');
    await page.keyboard.insertText('package P { part a : :; }');

    // The colon marker ends where the semicolon marker starts.
    await page.getByRole('button', { name: 'View diagnostics' }).click();
    const diagnostics = page.getByRole('dialog', { name: 'Draft diagnostics' });
    await expect(diagnostics.getByRole('button', { name: /^line 1:22: / })).toBeVisible();
    const semicolon = diagnostics.getByRole('button', { name: /^line 1:23: / });
    const messageText = await semicolon.innerText();
    await semicolon.click();

    const message = editor.locator('.marker-widget').getByRole('alert');
    await expect(message).toHaveText(messageText);
    await expect(editor.locator('.peekview-title .dirname')).toHaveText('2 of 2 problems');
    await expect(message).toBeInViewport();
    await expect(editor.getByRole('textbox', { name: 'SysML v2 text' })).toBeFocused();
    await page.keyboard.press('Escape');
    await expect(message).toBeHidden();
    await page.keyboard.insertText('/* caret */');
    await expect(editor.locator('.view-line')).toHaveText('package P { part a : :/* caret */; }');
  });

  for (const { description, draftLines, diagnostic, endColumn } of [
    {
      description: 'spans both lines of a Unicode target',
      draftLines: ["  part '🚀x' : P::'First", "  🚀x';"],
      diagnostic: 'line 1:14-2:5: Unable to resolve name',
      endColumn: 7,
    },
    {
      description: 'ends after the word when only the start is reported',
      draftLines: ["  part '🚀x' : Missing;"],
      diagnostic: 'line 1:14: Unable to resolve name',
      endColumn: 23,
    },
    {
      description: 'extends one column when only the start is reported and there is no word',
      draftLines: ["  part '🚀x' : ;"],
      diagnostic: 'line 1:14: Unable to resolve name',
      endColumn: 17,
    },
  ]) {
    test(`A draft diagnostic marker ${description}`, async ({ page }) => {
      test.setTimeout(60000);
      test.skip(
        process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true',
        'Requires an instance with the textual editor enabled'
      );

      // Supply the exact backend coordinates so the rendered marker exercises Monaco's conversion and fallback.
      const draftText = draftLines.join('\n');
      await page.route('**/api/graphql', async (route) => {
        const request = route.request().postDataJSON();
        if (request?.operationName === 'validateTextualDraft' && request.variables?.text === draftText) {
          await route.fulfill({
            json: { data: { viewer: { editingContext: { textualDraftDiagnostics: [diagnostic] } } } },
          });
        } else {
          await route.continue();
        }
      });

      const explorer = new PlaywrightExplorer(page);
      await explorer.document('SysMLv2.sysml').getByTestId('SysMLv2.sysml-more').click();
      await page.getByTestId('palette-tool-section').getByRole('menuitem', { name: 'Open in Textual Editor' }).click();
      const editor = page.locator('.monaco-editor');
      await editor.locator('.view-lines').click();
      await page.keyboard.press('ControlOrMeta+a');
      for (const [index, line] of draftLines.entries()) {
        if (index > 0) {
          await page.keyboard.press('Enter');
          await page.keyboard.press('Shift+Home');
        }
        await page.keyboard.insertText(line);
      }

      const status = page.getByRole('group', { name: 'Textual editor status' });
      await expect(status.getByText('1 problem', { exact: true })).toBeVisible();
      const underlines = editor.locator('.squiggly-error');
      await expect(underlines).toHaveCount(draftLines.length);

      // A collapsed DOM range measures the expected UTF-16 column in the rendered text, across token spans.
      const columnLeft = (lineNumber: number, column: number) =>
        editor
          .locator('.view-line')
          .nth(lineNumber - 1)
          .evaluate((line, column) => {
            const textNodes = document.createTreeWalker(line, NodeFilter.SHOW_TEXT);
            let offset = column - 1;
            for (let node = textNodes.nextNode(); node; node = textNodes.nextNode()) {
              const length = node.textContent?.length ?? 0;
              if (offset <= length) {
                const range = document.createRange();
                range.setStart(node, offset);
                range.collapse(true);
                return range.getBoundingClientRect().left;
              }
              offset -= length;
            }
            throw new Error(`The rendered line has no column ${column}`);
          }, column);

      const start = await columnLeft(1, 16);
      const end = await columnLeft(draftLines.length, endColumn);
      await expect
        .poll(async () =>
          Math.abs((await underlines.first().evaluate((element) => element.getBoundingClientRect().left)) - start)
        )
        .toBeLessThan(2);
      await expect
        .poll(async () =>
          Math.abs((await underlines.last().evaluate((element) => element.getBoundingClientRect().right)) - end)
        )
        .toBeLessThan(2);
    });
  }

  test('Navigate draft problems and close the message when its problem is cleared', async ({ page }) => {
    test.setTimeout(90000);
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    const draftLines = [
      'package Package1 {',
      'view view1 : StandardViewDefinitions::GeneralView;',
      'package Garage {',
      'part def Vehicle;;',
      'part car;',
      'part other;;',
      '}',
      '}',
    ];
    const firstProblem = /^line 4:18: \S/;
    const secondProblem = /^line 6:12: \S/;

    const explorer = new PlaywrightExplorer(page);
    await explorer.document('SysMLv2.sysml').getByTestId('SysMLv2.sysml-more').click();
    await page.getByTestId('palette-tool-section').getByRole('menuitem', { name: 'Open in Textual Editor' }).click();
    const editor = page.locator('.monaco-editor');
    await editor.locator('.view-lines').click();
    await page.keyboard.press('ControlOrMeta+a');
    for (const [index, line] of draftLines.entries()) {
      if (index > 0) {
        await page.keyboard.press('Enter');
      }
      await page.keyboard.insertText(line);
    }

    const status = page.getByRole('group', { name: 'Textual editor status' });
    const underlines = editor.locator('.squiggly-error');
    await expect(status.getByText('2 problems', { exact: true })).toBeVisible();
    await expect(underlines).toHaveCount(2);

    const widget = editor.locator('.marker-widget');
    const problemMessage = widget.getByRole('alert');
    const textInput = editor.getByRole('textbox', { name: 'SysML v2 text' });
    const jump = async (shortcut: string, line: string, message: RegExp) => {
      await page.keyboard.press(shortcut);
      await expect(editor.locator('.active-line-number')).toHaveText(line);
      await expect(problemMessage).toHaveText(message);
      await expect(problemMessage).toBeInViewport();
    };

    // The caret starts below both problems after entering the draft.
    await jump('F8', '4', firstProblem);
    await jump('F8', '6', secondProblem);
    await jump('Shift+F8', '4', firstProblem);
    await jump('Shift+F8', '6', secondProblem);
    const problemCount = editor.locator('.peekview-title .dirname');
    await expect(problemCount).toHaveText('2 of 2 problems');
    await page.keyboard.press('ArrowUp');
    await page.keyboard.press('ArrowUp');
    await page.keyboard.press('End');
    await page.keyboard.press('Backspace');
    await expect(problemCount).toHaveText('1 of 1 problem');
    await expect(problemMessage).toHaveText(secondProblem);
    await expect(editor.locator('.active-line-number')).toHaveText('4');
    await expect(textInput).toBeFocused();
    await page.keyboard.insertText(';');
    await expect(problemCount).toHaveText('2 of 2 problems');
    await expect(problemMessage).toHaveText(secondProblem);

    await page.keyboard.press('ControlOrMeta+End');
    await jump('Shift+F8', '6', secondProblem);
    await page.keyboard.press('End');
    await page.keyboard.press('Backspace');
    const discard = page.getByRole('button', { name: 'Discard draft' });
    await discard.focus();
    await expect(status.getByText('1 problem', { exact: true })).toBeVisible();
    await expect(underlines).toHaveCount(1);
    await expect(problemMessage).toHaveCount(0);
    await expect(discard).toBeFocused();
    await textInput.focus();
    await jump('F8', '4', firstProblem);
    await jump('Shift+F8', '4', firstProblem);

    await page.keyboard.press('ControlOrMeta+End');
    await page.keyboard.insertText(' // Keep the remaining problem');
    await expect(status.getByText('Validation pending', { exact: true })).toBeVisible();
    await expect(status.getByText('1 problem', { exact: true })).toBeVisible();
    await expect(problemMessage).toHaveText(firstProblem);

    await jump('F8', '4', firstProblem);
    await page.keyboard.press('End');
    await page.keyboard.press('Backspace');
    await page.keyboard.press('Shift+ArrowLeft');
    await widget.focus();
    await expect(widget).toBeFocused();
    await expect(status.getByText('Draft syntax and references are valid.', { exact: true })).toBeVisible({
      timeout: 20000,
    });
    await expect(underlines).toHaveCount(0);
    await expect(problemMessage).toHaveCount(0);
    await expect(textInput).toBeFocused();
    await page.keyboard.insertText('; // Continue at the fix');
    await expect(editor.locator('.view-lines')).toContainText('part def Vehicle; // Continue at the fix');
  });

  test('Revalidate a draft when another document starts using a deleted definition', async ({ page }) => {
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    let revisionQueries = 0;
    page.on('request', (request) => {
      if (request.url().endsWith('/api/graphql') && request.postDataJSON()?.operationName === 'getTextualDocumentRevision') {
        revisionQueries++;
      }
    });
    const upload = async (name: string, text: string) => {
      await page.getByTestId('upload-document-icon').click();
      await page.locator('input[name="file"]').setInputFiles({ name, mimeType: 'text/plain', buffer: Buffer.from(text) });
      await page.getByTestId('upload-document-split-button').click();
      await expect(page.getByText('The document has been successfully uploaded', { exact: true })).toBeVisible({ timeout: 15000 });
      await page.getByTestId('upload-document-close').click();
    };

    await upload('Definitions.sysml', 'package DraftDefinitions { part def X; }');
    const explorer = new PlaywrightExplorer(page);
    await explorer.explorerLocator.getByTestId('Definitions.sysml-more').click();
    await page.getByTestId('palette-tool-section').getByRole('menuitem', { name: 'Open in Textual Editor' }).click();
    const lines = page.locator('.monaco-editor .view-lines');
    await lines.click();
    await page.keyboard.press('Control+a');
    await page.keyboard.insertText('package DraftDefinitions {}');
    const save = page.getByRole('button', { name: 'Save', exact: true });
    await expect(save).toBeEnabled({ timeout: 15000 });

    await upload('UsesDefinition.sysml', 'package UsesDefinition { part referencingPart : DraftDefinitions::X; }');
    await expect(save).toBeDisabled();
    await page.getByRole('button', { name: 'View diagnostics' }).click({ timeout: 15000 });
    await expect(page.getByRole('dialog', { name: 'Draft diagnostics' })).toContainText('DraftDefinitions::X');
    await expect(lines).toHaveText('package DraftDefinitions {}');
    expect(revisionQueries).toBe(0);
  });

  test('Open and reopen the same textual editor from the document menu', async ({ page }) => {
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    const explorer = new PlaywrightExplorer(page);
    const iconPath = /TextualEditor\.svg$/;
    const document = explorer.document('SysMLv2.sysml');
    const tabIcon = page.getByTestId('representation-tab-SysMLv2.sysml').locator('img');
    const openEditor = async () => {
      await document.getByTestId('SysMLv2.sysml-more').click();
      const action = page.getByTestId('palette-tool-section').getByRole('menuitem', { name: 'Open in Textual Editor' });
      await expect(action.locator('img')).toHaveAttribute('src', iconPath);
      await expect(action.locator('img')).toHaveJSProperty('naturalWidth', 16);
      await action.click();
    };
    let releaseContent!: () => void;
    const contentGate = new Promise<void>((resolve) => {
      releaseContent = resolve;
    });
    await page.route('**/api/graphql', async (route) => {
      if (route.request().postDataJSON()?.operationName === 'getTextualViewContent') {
        await contentGate;
      }
      await route.continue();
    });
    const status = page.getByRole('group', { name: 'Textual editor status' });
    try {
      await openEditor();
      await expect(tabIcon).toHaveAttribute('src', iconPath);
      await expect(status.getByRole('status')).toHaveText('Loading textual editor…');
      await expect(status.getByText('Editor state: Loading textual editor…', { exact: true })).toBeVisible();
      await expect(page.locator('.monaco-editor')).toHaveCount(0);
      await document.getByTestId('SysMLv2.sysml-more').click();
      await page.getByTestId('Palette').getByRole('button', { name: 'close', exact: true }).click();
    } finally {
      releaseContent();
    }
    await expect(page.locator('.monaco-editor .view-lines')).toContainText('Package1');
    await expect(status.getByRole('status')).toHaveText('Saved');
    await expect(status.getByText('Editor state: Saved', { exact: true })).toBeVisible();
    const editorUrl = page.url();
    await page.reload();
    await expect(tabIcon).toHaveJSProperty('naturalWidth', 16);
    await expect(page.locator('.monaco-editor .view-lines')).toContainText('Package1');
    await page.getByTestId('view-explorer').getByTestId('explorer-reveal-selection-button').click();
    await expect(document).toHaveAttribute('data-testid', 'selected');
    await openEditor();
    await expect(page).toHaveURL((url) => url.pathname === new URL(editorUrl).pathname);
    await expect(page.locator('.monaco-editor .view-lines')).toContainText('Package1');
  });

  test('Reveal an element from the explorer menu and the textual editor banner', async ({ page }) => {
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    const explorer = new PlaywrightExplorer(page);
    const showIn = async (label: string) => {
      await explorer.explorerLocator.getByTestId(`${label}-more`).click();
      await page.getByTestId('toolSection-Show in').click();
      const back = page.getByTestId('back-show_in');
      const action = page.getByRole('menuitem', { name: 'Textual Editor', exact: true });
      await expect(back).toBeFocused();
      await expect(action).toBeVisible();
      const backBounds = await back.boundingBox();
      const actionBounds = await action.boundingBox();
      assert(backBounds && actionBounds);
      expect(backBounds.y).toBeLessThan(actionBounds.y);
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

    const revealSelection = page.getByRole('button', { name: 'Reveal selection in the textual editor' });
    await explorer.document('SysMLv2.sysml').click();
    await expect(revealSelection).toBeDisabled();
    await explorer.select('view1 [GeneralView]');
    await expect(editor.locator('.active-line-number')).toHaveText('1');
    await revealSelection.click();
    await expect(editor.locator('.active-line-number')).toHaveText('2');
    await explorer.select('Package1');
    await revealSelection.click();
    await expect(editor.locator('.active-line-number')).toHaveText('1');
    await expect(page).toHaveURL(url => url.pathname === new URL(editorUrl).pathname);

    await page.keyboard.press('ArrowDown');
    await expect(editor.locator('.active-line-number')).toHaveText('2');
    await page.getByTestId('view-explorer').getByTestId('explorer-reveal-selection-button').click();
    await expect(explorer.explorerLocator.locator('[data-treeitemlabel="view1 [GeneralView]"]')).toHaveAttribute('data-testid', 'selected');
    await expect(explorer.explorerLocator.locator('[data-treeitemkind="siriusComponents://representation?type=TextualView"]')).toHaveCount(1);
  });

  test('Move the caret by word in the textual editor', async ({ page }) => {
    test.skip(
      process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true',
      'Requires an instance with the textual editor enabled'
    );
    const explorer = new PlaywrightExplorer(page);
    await explorer.document('SysMLv2.sysml').getByTestId('SysMLv2.sysml-more').click();
    await page.getByTestId('palette-tool-section').getByRole('menuitem', { name: 'Open in Textual Editor' }).click();

    const lines = page.locator('.monaco-editor .view-lines');
    await expect(lines).toContainText('package Package1');
    const isMac = await page.evaluate(() => navigator.platform.startsWith('Mac'));
    const wordModifier = isMac ? 'Alt' : 'Control';
    await lines.click();
    await page.keyboard.press(isMac ? 'Meta+ArrowUp' : 'Control+Home');
    await page.keyboard.press(`${wordModifier}+ArrowRight`);
    await page.keyboard.press(`${wordModifier}+ArrowRight`);
    await page.keyboard.press(`${wordModifier}+ArrowLeft`);
    await page.keyboard.insertText('/*word*/');
    await expect(lines).toContainText('package /*word*/Package1');
  });

  test('Keep the caret at the same height when discarding a wrapped draft', async ({ page }) => {
    test.skip(
      process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true',
      'Requires an instance with the textual editor enabled'
    );
    const explorer = new PlaywrightExplorer(page);
    const fileName = 'WordWrap.sysml';
    await explorer.uploadDocument(fileName);
    await explorer.document(fileName).getByTestId(`${fileName}-more`).click();
    await page.getByTestId('palette-tool-section').getByRole('menuitem', { name: 'Open in Textual Editor' }).click();

    const editor = page.locator('.monaco-editor');
    const lines = editor.locator('.view-lines');
    const target = lines.locator('.view-line').filter({ hasText: 'wrapTarget' });
    const wrap = page.getByRole('button', { name: 'Word wrap' });
    await expect(page.getByText('Saved', { exact: true })).toBeVisible();
    await expect(wrap).toHaveAttribute('aria-pressed', 'false');
    await wrap.click();
    await expect(wrap).toHaveAttribute('aria-pressed', 'true');
    await lines.click();
    const isMac = await page.evaluate(() => navigator.userAgent.includes('Macintosh'));
    await page.keyboard.press(isMac ? 'Meta+f' : 'Control+f');
    await editor.getByRole('textbox', { name: 'Find', exact: true }).fill('wrapTarget');
    await expect(target).toBeInViewport();
    await page.keyboard.press('Escape');
    await target.click();
    await page.keyboard.press('End');
    await page.keyboard.insertText(` // ${'extra words '.repeat(30)}draftEnd`);

    const discard = page.getByRole('button', { name: 'Discard draft' });
    const caret = editor.locator('.cursors-layer .cursor');
    const caretTop = () => caret.evaluate((element) => element.getBoundingClientRect().top);
    const targetTop = () => target.evaluate((element) => element.getBoundingClientRect().top);
    await expect(discard).toBeEnabled();
    await expect(lines.getByText(/draftEnd/)).toBeInViewport();
    // The caret must be on a continuation row for this to exercise scroll restoration.
    await expect.poll(async () => (await caretTop()) - (await targetTop())).toBeGreaterThan(10);
    const beforeDiscard = await caretTop();

    await discard.click();

    await expect(discard).toBeDisabled();
    await expect(target).toBeInViewport();
    await expect(lines).not.toContainText('draftEnd');
    await expect.poll(caretTop).toBeCloseTo(beforeDiscard, 0);
  });

  test('Find and replace SysML text with Monaco shortcuts', async ({ page }) => {
    test.skip(process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true', 'Requires an instance with the textual editor enabled');
    const explorer = new PlaywrightExplorer(page);
    await explorer.document('SysMLv2.sysml').getByTestId('SysMLv2.sysml-more').click();
    await page.getByTestId('palette-tool-section').getByRole('menuitem', { name: 'Open in Textual Editor' }).click();

    const editor = page.locator('.monaco-editor');
    const lines = editor.locator('.view-lines');
    await expect(lines).toContainText('package Package1');
    await lines.click();
    await page.keyboard.press('Control+f');

    const find = editor.getByRole('textbox', { name: 'Find', exact: true });
    await expect(find).toBeFocused();
    await find.fill('Package1');

    const close = editor.getByRole('button', { name: /^Close\b/ });
    await close.hover();
    const closeTooltip = page.locator('.monaco-hover').filter({ hasText: 'Close (Escape)' });
    await expect(closeTooltip).toBeVisible();
    const tooltipCoversClose = await closeTooltip.evaluate((tooltip, { x, y, width, height }) => {
      return tooltip.contains(document.elementFromPoint(x + width / 2, y + height / 2));
    }, (await close.boundingBox())!);
    expect(tooltipCoversClose).toBe(false);
    await close.click();
    await expect(find).toBeHidden();

    await page.keyboard.press('Control+h');
    const replace = editor.getByRole('textbox', { name: 'Replace', exact: true });
    await expect(replace).toBeVisible();
    await replace.fill('RenamedPackage');
    const replaceAll = editor.getByRole('button', { name: /^Replace All\b/ });
    await expect(replaceAll).toHaveCSS('font-family', 'codicon');
    await expect
      .poll(() => page.evaluate(() => [...document.fonts].some((font) => font.family === 'codicon' && font.status === 'loaded')))
      .toBe(true);
    await replaceAll.click();
    await expect(lines).toContainText('package RenamedPackage');
    await expect(page.getByText('Local draft', { exact: true })).toBeVisible();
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
    await expect(discard).toBeEnabled();
    await page.keyboard.press('Control+z');
    await expect(lines).toContainText('package Package1');
    await expect(discard).toBeDisabled();
    await page.keyboard.press('Control+Shift+z');
    await expect(discard).toBeEnabled();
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
      await expect(otherExplorer.document('SysMLv2.sysml')).toBeVisible();
      if (!(await otherExplorer.explorerLocator.locator('[data-treeitemlabel="Package1"]').isVisible())) {
        await otherExplorer.expandDocument('SysMLv2.sysml');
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
      await expect(other.getByRole('button', { name: 'Discard draft' })).toBeDisabled();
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
    const status = page.getByRole('group', { name: 'Textual editor status' });
    const actions = page.getByRole('group', { name: 'Textual editor actions' });
    const save = actions.getByRole('button', { name: 'Save', exact: true });
    const discard = actions.getByRole('button', { name: 'Discard draft' });
    const separator = actions.getByText('or', { exact: true });
    await expect(save).toBeVisible();
    await expect(save).toBeDisabled();
    await expect(discard).toBeVisible();
    await expect(discard).toBeDisabled();
    await expect(separator).toBeVisible();
    const firstLineBounds = await lines.locator('.view-line').first().boundingBox();
    assert(originalBounds && firstLineBounds);
    expect(firstLineBounds.y).toBeGreaterThan(originalBounds.y);
    const problems = actions.getByRole('button', { name: 'View diagnostics' });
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
      await expect(status.getByText('Validation pending', { exact: true })).toBeVisible();
    };
    await replaceText('package P {');
    await page.keyboard.press('Control+s');
    await expect(page.getByText('Save queued', { exact: true })).toBeVisible();
    const underlines = editor.locator('.squiggly-error');
    await expect(underlines.first()).toBeVisible({ timeout: 15000 });
    await expect(page.getByText('Save queued', { exact: true })).toHaveCount(0);
    await expect(save).toBeVisible();
    await expect(save).toBeDisabled();
    await expect(discard).toBeEnabled();
    await expect(separator).toBeVisible();
    await page.keyboard.press('Control+s');
    await expect(status.getByText(/^\d+ problems?$/)).toBeVisible();
    await checkProblem(/syntax|line|missing|expect/i);
    await replaceText('package P { part x : MissingType; }');
    await checkProblem(/MissingType/);
    await expect(save).toBeDisabled();
    await expect(underlines).toHaveCount(1);
    await replaceText('package P { part def T; part x : T; }');
    const validationStatus = status.getByText('Draft syntax and references are valid.', { exact: true });
    await expect(validationStatus).toBeVisible({ timeout: 15000 });
    await expect(status.getByText('Editor state: Local draft', { exact: true })).toBeVisible();
    await expect(page.getByText('Drafts expire after 7 days')).toHaveCount(0);
    await expect(status.getByRole('button')).toHaveCount(0);
    await expect(save).toBeEnabled();
    await expect(discard).toBeEnabled();
    await expect(separator).toBeVisible();
    const wrap = actions.getByRole('button', { name: 'Word wrap' });
    const reveal = actions.getByRole('button', { name: 'Reveal selection in the textual editor' });
    await expect(wrap).toBeVisible();
    await expect(reveal).toBeVisible();
    const discardBounds = await discard.boundingBox();
    const separatorBounds = await separator.boundingBox();
    const saveBounds = await save.boundingBox();
    assert(discardBounds && separatorBounds && saveBounds);
    expect(saveBounds.x + saveBounds.width).toBeLessThan(separatorBounds.x);
    expect(separatorBounds.x + separatorBounds.width).toBeLessThan(discardBounds.x);
    expect(discardBounds.y).toBe(saveBounds.y);
    const statusBounds = await status.boundingBox();
    const actionBounds = await actions.boundingBox();
    const wrapBounds = await wrap.boundingBox();
    const revealBounds = await reveal.boundingBox();
    assert(statusBounds && actionBounds && wrapBounds && revealBounds);
    expect(saveBounds.x - actionBounds.x).toBeLessThan(24);
    expect(revealBounds.x - (wrapBounds.x + wrapBounds.width)).toBeGreaterThanOrEqual(0);
    expect(revealBounds.x - (wrapBounds.x + wrapBounds.width)).toBeLessThan(16);
    expect(actionBounds.x + actionBounds.width - (revealBounds.x + revealBounds.width)).toBeLessThan(24);
    expect(actionBounds.y + actionBounds.height).toBeLessThanOrEqual(statusBounds.y);
    expect(statusBounds.height).toBeLessThan(actionBounds.height);
    expect(statusBounds.y + statusBounds.height).toBeLessThanOrEqual(originalBounds.y);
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
        await expect(save).toBeEnabled({ timeout: 15000 });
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
          await expect(save).toBeDisabled();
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
        await explorer.expandDocument('SysMLv2.sysml');
      }
      await expect(explorer.explorerLocator.locator(`[data-treeitemid="${id}"]`)).toHaveAttribute('data-treeitemlabel', after);
      await expect(page.getByText('Saved', { exact: true })).toBeVisible({ timeout: 15000 });
      await expect(save).toBeDisabled();
      await expect(page.getByRole('button', { name: 'Discard draft' })).toBeDisabled();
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
      await expect(page.getByText('Saved', { exact: true })).toBeVisible({ timeout: 15000 });
      await expect(discard).toBeDisabled();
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
    await expect(page.getByRole('button', { name: 'Save', exact: true })).toBeEnabled({ timeout: 15000 });
    await page.keyboard.press('Control+s');
    await expectSameView(editedLine, firstLine);
    await expect(editor.locator('.view-line').filter({ hasText: /^part\sdef\sRenamed;$/ })).toHaveCount(1);

    await page.keyboard.insertText(' ');
    await discard.click();
    await expectSameView(editedLine, firstLine);

    await page.keyboard.insertText(' ');
    await expect(discard).toBeEnabled();
    await discard.focus();
    await page.keyboard.press('Enter');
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

  test('Reveal an unchanged declaration between local edits and after restoring the draft', async ({ page }) => {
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
    await expect(page.getByText('Saved', { exact: true })).toBeVisible({ timeout: 15000 });
    await editor.locator('.view-lines').click();
    await page.keyboard.press('Control+Home');
    await page.keyboard.press('Enter');
    await page.keyboard.press('Control+End');
    await page.keyboard.press('Enter');
    await page.keyboard.insertText('// End of the draft');
    const selectAndReveal = async () => {
      await expect(page.getByRole('button', { name: 'Discard draft' })).toBeVisible({ timeout: 15000 });
      await explorer.select('view1 [GeneralView]');
      await page.getByRole('button', { name: 'Reveal selection in the textual editor' }).click();
      await expect(editor.locator('.active-line-number')).toHaveText('3');
    };
    await selectAndReveal();
    await page.reload();
    await selectAndReveal();
    await page.keyboard.press('ArrowUp');
    await page.getByTestId('view-explorer').getByTestId('explorer-reveal-selection-button').click();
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
      // Open a fresh workbench without restoring the textual editor and its view1 selection from the URL.
      await other.goto(new URL(`/projects/${projectId}/edit`, page.url()).href);
      const otherExplorer = new PlaywrightExplorer(other);
      await otherExplorer.expandDocument('SysMLv2.sysml');
      const otherName = other.getByTestId('input-Declared Name');
      await otherExplorer.select('RenamedLocally');
      await expect(otherName).toHaveValue('RenamedLocally');
      await otherName.fill('RenamedRemotely');
      await otherName.press('Tab');
      await expect(lines).toContainText('package RenamedRemotely', { timeout: 10000 });
      await expect(lines).not.toContainText('RenamedLocally');
      await expect(activeLine).toHaveText(lineNumber);
      await page.getByTestId('view-explorer').getByTestId('explorer-reveal-selection-button').click();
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
    await explorer.document('SysMLv2.sysml').getByTestId('SysMLv2.sysml-more').click();
    await page.getByTestId('palette-tool-section').getByRole('menuitem', { name: 'Open in Textual Editor' }).click();
    const lines = page.locator('.monaco-editor .view-line').filter({ hasText: 'wheel' });
    await expect(lines).toHaveCount(2);
    await lines.nth(1).click({ position: { x: 12, y: 6 } });
    await page.getByTestId('view-explorer').getByTestId('explorer-reveal-selection-button').click();
    await expect(explorer.explorerLocator.locator(`[data-treeitemid="${secondWheel}"]`)).toHaveAttribute('data-testid', 'selected');
    await wheels.first().getByTestId('wheel-more').click();
    await page.getByTestId('toolSection-Show in').click();
    await page.getByRole('menuitem', { name: 'Textual Editor', exact: true }).click();
    await page.keyboard.press('End');
    await page.getByTestId('view-explorer').getByTestId('explorer-reveal-selection-button').click();
    await expect(wheels.first()).toHaveAttribute('data-testid', 'selected');
  });

  test("WHEN we select a Package in the explorer THEN we can perform the 'New objects from text' menu entry with a state definition (which starts with an 's')", async ({
    page,
  }) => {
    const playwrightExplorer = new PlaywrightExplorer(page);
    await playwrightExplorer.insertTextualSysMLv2('Package1', 'state def InitialState');

    await expect(await playwrightExplorer.explorerLocator.locator(`[data-treeitemlabel="InitialState"]`)).toBeVisible();
  });

  test('WHEN invalid SysML creates no objects THEN its diagnostics are downloadable', async ({ page }) => {
    const explorer = new PlaywrightExplorer(page);
    await explorer.select('Package1');
    await explorer.explorerLocator.getByTestId('Package1-more').click();
    await page.getByTestId('palette-tool-section').getByTestId('insert-textual-sysmlv2-menu').click({ force: true });

    const dialog = page.getByTestId('insert-textual-sysmlv2-modal');
    await dialog.getByTestId('insert-textual-sysmlv2-modal-textarea').locator('textarea:visible').fill('$ù./+?');
    const [response] = await Promise.all([
      page.waitForResponse(
        (response) =>
          response.url().endsWith('/api/graphql') &&
          response.request().postDataJSON()?.operationName === 'insertTextualSysMLv2'
      ),
      dialog.getByTestId('insert-textual-sysmlv2-submit').click(),
    ]);
    const {
      data: { insertTextualSysMLv2: payload },
    } = await response.json();
    expect(payload.__typename).toBe('ErrorPayload');
    const messages: { body: string }[] = payload.messages;
    expect(messages.length).toBeGreaterThan(1);

    await expect(dialog.getByRole('status')).toHaveText('No objects were created');
    await expect(dialog.getByTestId('insert-textual-sysmlv2-submit')).toBeEnabled();

    const [download] = await Promise.all([
      page.waitForEvent('download'),
      dialog.getByRole('button', { name: 'Download report' }).click(),
    ]);
    expect(await readFile(await download.path(), 'utf8')).toBe(messages.map((message) => message.body).join('\n'));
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
    await expect(save).toBeEnabled({ timeout: 30000 });
    await save.click();
    await expect(page.getByText('Saved', { exact: true })).toBeVisible({ timeout: 30000 });
    await expect(page.getByRole('button', { name: 'Discard draft' })).toBeDisabled();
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
