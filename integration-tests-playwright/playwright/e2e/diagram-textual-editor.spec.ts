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
import { expect, test, type Page } from '@playwright/test';
import { PlaywrightEdge } from '../helpers/PlaywrightEdge';
import { PlaywrightExplorer } from '../helpers/PlaywrightExplorer';
import { PlaywrightNode } from '../helpers/PlaywrightNode';
import { PlaywrightProject } from '../helpers/PlaywrightProject';

const documentName = 'DiagramTextualEditor.sysml';
// Match the complete name line so Vehicle does not also match the subclass's label.
const vehicleLabel = /\nVehicle$/;
const sportsCarLabel = /\nSportsCar :> Vehicle$/;

/** Center the diagram and leave room for the toolbar before interacting with its elements. */
async function frameDiagram(page: Page) {
  await page.getByTestId('fit-to-screen').click();
  await page.getByTestId('zoom-out').click();
}

/** Open the native Show in submenu and check that its back button precedes the textual action. */
async function openShowIn(page: Page) {
  await page.getByTestId('toolSection-Show in').click();
  const back = page.getByTestId('back-show_in');
  const action = page.getByRole('menuitem', { name: 'Textual Editor', exact: true });
  await expect(back).toBeFocused();
  await expect(action).toBeVisible();
  const backBounds = await back.boundingBox();
  const actionBounds = await action.boundingBox();
  expect(backBounds).not.toBeNull();
  expect(actionBounds).not.toBeNull();
  if (backBounds && actionBounds) {
    expect(actionBounds.y).toBeGreaterThan(backBounds.y);
  }
  return action;
}

/** Exported text and semantic ranges used to verify declaration reveal. */
interface TextualContent {
  text: string;
  elementRanges: { elementId: string; start: number; end: number }[];
}

/** Open the textual editor and return the semantic target, representation and exported content. */
async function openTextualEditor(page: Page, cachedContent?: TextualContent) {
  const opened = page.waitForResponse(
    (response) =>
      response.url().endsWith('/api/graphql') &&
      response.request().postDataJSON()?.operationName === 'openTextualEditor'
  );
  const loaded = cachedContent
    ? null
    : page.waitForResponse(
        (response) =>
          response.url().endsWith('/api/graphql') &&
          response.request().postDataJSON()?.operationName === 'getTextualViewContent'
      );
  await page.getByRole('menuitem', { name: 'Textual Editor', exact: true }).click();
  const response = await opened;
  const input = response.request().postDataJSON().variables.input;
  expect(input.representationDescriptionId).toBe('syson-textual-view');
  const payload = (await response.json()).data.createRepresentation;
  expect(payload.__typename).toBe('CreateRepresentationSuccessPayload');
  const content: TextualContent =
    cachedContent ?? (loaded ? (await (await loaded).json()).data.viewer.editingContext.textualViewContent : null);
  expect(content).not.toBeNull();
  await expect(page.locator('.monaco-editor')).toBeVisible();
  await expect(page.getByTestId('Palette')).toBeHidden();
  return { objectId: input.objectId as string, representationId: payload.representation.id as string, content };
}

/** Verify that Monaco moves the caret to the requested model element's exported range. */
async function expectTextualReveal(page: Page, cachedContent?: TextualContent) {
  const result = await openTextualEditor(page, cachedContent);
  const { content, objectId } = result;
  const range = content.elementRanges.find((candidate) => candidate.elementId === objectId);
  expect(range).toBeDefined();
  if (!range) {
    throw new Error(`Missing textual range for model element ${objectId}`);
  }
  const line = content.text.slice(0, range.start).split('\n').length;
  await expect(page.locator('.monaco-editor .active-line-number')).toHaveText(String(line));
  return result;
}

test.describe('diagram - Show in Textual Editor', () => {
  let projectId: string | undefined;

  test.beforeEach(async ({ page, request }) => {
    projectId = undefined;
    test.skip(
      process.env.SYSON_TEXTUAL_EDITOR_ENABLED !== 'true',
      'Requires an instance with the textual editor enabled'
    );
    const project = await new PlaywrightProject(request).createSysMLV2Project('diagram textual editor');
    projectId = project.projectId;
    await page.goto(`/projects/${projectId}/edit`);
    const explorer = new PlaywrightExplorer(page);
    await explorer.uploadDocument(documentName);
    await explorer.expand(documentName);
    await explorer.expand('Vehicles');
    await explorer.createRepresentation('view1 [GeneralView]', 'General View', 'vehicles');
    await page.getByTestId('arrange-all-main-button').click();
    await expect(new PlaywrightNode(page, vehicleLabel, 'List').nodeLocator).toBeVisible();
    await expect(new PlaywrightNode(page, sportsCarLabel, 'List').nodeLocator).toBeVisible();
    await expect(new PlaywrightEdge(page).edgeLocator).toHaveCount(1);
    await frameDiagram(page);
  });

  test.afterEach(async ({ request }) => {
    if (projectId) {
      await new PlaywrightProject(request).deleteProject(projectId);
    }
  });

  // A node must pass its semantic ID to the shared Explorer action and reveal that declaration.
  test('opens a node declaration from the Show in submenu', async ({ page }) => {
    const explorer = new PlaywrightExplorer(page);
    const modelId = await (await explorer.getTreeItemLabel('Vehicle')).getAttribute('data-treeitemid');
    await new PlaywrightNode(page, vehicleLabel, 'List').openPalette();
    await openShowIn(page);
    const result = await expectTextualReveal(page);
    expect(result.objectId).toBe(modelId);
    await expect(page.locator('.monaco-editor .view-lines')).toContainText('part def Vehicle');
  });

  // The edge must reveal the inline subclassification rather than either of its endpoint declarations.
  test('reveals the clause underlying a specialization edge', async ({ page }) => {
    const edge = new PlaywrightEdge(page);
    const diagramId = await edge.edgeLocator.getAttribute('data-id');
    const explorer = new PlaywrightExplorer(page);
    const vehicleId = await (await explorer.getTreeItemLabel('Vehicle')).getAttribute('data-treeitemid');
    const sportsCarId = await (await explorer.getTreeItemLabel('SportsCar')).getAttribute('data-treeitemid');
    await edge.openPalette();
    await openShowIn(page);
    const result = await expectTextualReveal(page);
    expect(result.objectId).not.toBe(diagramId);
    expect(result.objectId).not.toBe(vehicleId);
    expect(result.objectId).not.toBe(sportsCarId);
    await expect(page.locator('.monaco-editor .view-lines')).toContainText('SportsCar :> Vehicle');
    const range = result.content.elementRanges.find((candidate) => candidate.elementId === result.objectId);
    expect(range && result.content.text.slice(range.start, range.end)).toBe(':> Vehicle');
  });

  // Opening a different element in the same document must activate the existing textual representation.
  test('reuses the textual representation when revealing another node', async ({ page }) => {
    await new PlaywrightNode(page, vehicleLabel, 'List').openPalette();
    await openShowIn(page);
    const first = await expectTextualReveal(page);
    await page.getByTestId('representation-tab-vehicles').click();
    await frameDiagram(page);
    await new PlaywrightNode(page, sportsCarLabel, 'List').openPalette();
    await openShowIn(page);
    const second = await expectTextualReveal(page, first.content);
    expect(second.objectId).not.toBe(first.objectId);
    expect(second.representationId).toBe(first.representationId);
    await expect(page.getByTestId(`representation-tab-${documentName}`)).toHaveCount(1);
  });

  // Multiple model elements are ambiguous for a single-declaration action.
  test('hides the action for multiple selected nodes', async ({ page }) => {
    const vehicle = new PlaywrightNode(page, vehicleLabel, 'List');
    const sportsCar = new PlaywrightNode(page, sportsCarLabel, 'List');
    await vehicle.click();
    await sportsCar.controlClick();
    await expect(vehicle.nodeLocator).toHaveClass(/selected/);
    await expect(sportsCar.nodeLocator).toHaveClass(/selected/);
    await sportsCar.openPalette();
    await page.getByTestId('toolSection-Show in').click();
    await expect(page.getByRole('menuitem', { name: 'Textual Editor', exact: true })).toHaveCount(0);
  });

  // A diagram background has no underlying SysML element to reveal.
  test('hides the action on the diagram background', async ({ page }) => {
    await page.locator('.react-flow__pane').click({ button: 'right', position: { x: 10, y: 10 } });
    await expect(page.getByTestId('Palette')).toBeVisible();
    await page.getByTestId('Palette').getByRole('textbox').fill('Textual Editor');
    await expect(page.getByRole('menuitem', { name: 'Textual Editor', exact: true })).toHaveCount(0);
  });

  // The diagram action honors the same representation-availability response as the Explorer.
  test('hides the action when the textual representation is unavailable', async ({ page }) => {
    await page.route('**/api/graphql', async (route) => {
      if (route.request().postDataJSON()?.operationName === 'getTextualEditorAvailability') {
        await route.fulfill({ json: { data: { viewer: { editingContext: { representationDescription: null } } } } });
      } else {
        await route.continue();
      }
    });
    const unavailable = page.waitForResponse(
      (response) => response.request().postDataJSON()?.operationName === 'getTextualEditorAvailability'
    );
    await new PlaywrightNode(page, vehicleLabel, 'List').openPalette();
    await page.getByTestId('toolSection-Show in').click();
    await unavailable;
    await expect(page.getByRole('menuitem', { name: 'Textual Editor', exact: true })).toHaveCount(0);
  });
});
