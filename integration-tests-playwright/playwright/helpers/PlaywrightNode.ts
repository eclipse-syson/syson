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
import { expect, type Locator, type Page } from '@playwright/test';

export class PlaywrightNode {
  readonly page: Page;
  readonly nodeLocator: Locator;
  readonly nodeStyleLocator: Locator;

  constructor(page: Page, name: string | RegExp, type: string = 'FreeForm', index = 0) {
    this.page = page;
    const nodes =
      typeof name === 'string'
        ? page.locator(`[data-testid^="${type}"][data-testid$="${name}"]`)
        : page.locator(`[data-testid^="${type}"]`).and(page.getByTestId(name));
    this.nodeLocator = nodes.nth(index).locator('..');
    this.nodeStyleLocator = nodes.first();
  }

  async click() {
    await this.nodeLocator.click({ position: { x: 10, y: 10 } });
  }

  async controlClick() {
    await this.nodeLocator.click({ position: { x: 10, y: 10 }, modifiers: ['ControlOrMeta'] });
  }

  async resetNodeLabelPosition() {
    await this.openPalette();
    await this.page.locator(`[data-testid="Reset outside labels positions - Tool"]`).first().click();
  }

  async getDOMXYPosition() {
    const box = (await this.nodeLocator.boundingBox())!;
    return {
      x: box.x,
      y: box.y,
    };
  }

  async getDOMBoundingBox() {
    return (await this.nodeLocator.boundingBox())!;
  }

  async getReactFlowXYPosition(label: string | null = null, withClick = true) {
    if (withClick) {
      await this.nodeLocator.click({ position: { x: 10, y: 10 } });
    }
    let nodePanel = this.page.locator(`div[data-testid="nodePanelInfos"]`);
    if (label) {
      nodePanel = nodePanel.filter({ hasText: `Label : ${label}` });
    }

    const xSpan = nodePanel.locator('span:has-text("x :")');
    const xText = await xSpan.textContent();
    const xValue = Number(xText?.split(':')[1]?.trim());

    const ySpan = nodePanel.locator('span:has-text("y :")');
    const yText = await ySpan.textContent();
    const yValue = Number(yText?.split(':')[1]?.trim());

    return {
      x: xValue,
      y: yValue,
    };
  }

  async getReactFlowSize(label: string | null = null, withClick = true) {
    if (withClick) {
      await this.nodeLocator.click({ position: { x: 10, y: 10 } });
    }
    let nodePanel = this.page.locator(`div[data-testid="nodePanelInfos"]`);
    if (label) {
      nodePanel = nodePanel.filter({ hasText: `Label : ${label}` });
    }

    const heightSpan = nodePanel.locator('span:has-text("Height :")');
    const heightText = await heightSpan.textContent();
    const heightValue = Number(heightText?.split(':')[1]?.trim());

    const widthSpan = nodePanel.locator('span:has-text("Width :")');
    const widthText = await widthSpan.textContent();
    const widthValue = Number(widthText?.split(':')[1]?.trim());

    return {
      height: heightValue,
      width: widthValue,
    };
  }

  async move(offset: { x: number; y: number }, steps: number = 10) {
    const xyPosition = await this.getDOMXYPosition();
    await this.nodeLocator.hover({ position: { x: 10, y: 10 } });
    await this.page.mouse.down();
    await this.page.mouse.move(xyPosition.x + offset.x, xyPosition.y + offset.y, { steps });
    await this.page.mouse.up();
  }

  async resize(offset: { height: number; width: number }, anchor: string = 'bottom.right', steps: number = 2) {
    const resizeAnchor = this.nodeLocator.locator(`.react-flow__resize-control.${anchor}`).first();

    await resizeAnchor.hover();
    const box = (await resizeAnchor.boundingBox())!;
    await this.page.mouse.down();
    await this.page.mouse.move(box.x + box.width / 2 + offset.width, box.y + box.height / 2 + offset.height, { steps });
    await this.page.mouse.up();
  }

  async openPalette() {
    await this.nodeLocator.click({ button: 'right', position: { x: 10, y: 10 } });
  }

  async closePalette() {
    await this.page.getByTestId('Close-palette').click();
  }

  async waitForAnimationToFinish() {
    // Playwright performs checks before making actions, so Playwright waits for the animation to finish before performing the next action.
    // see https://playwright.dev/docs/actionability
    await this.nodeLocator.click({ trial: true });
  }

  async revealElement(name: string) {
    await this.nodeLocator.hover({ position: { x: 10, y: 10 } });
    await expect(this.nodeLocator.getByTestId('manage-visibility')).toBeVisible();
    await this.nodeLocator.getByTestId('manage-visibility').click();
    await this.page.getByTestId(`manage_visibility_list_item_button_${name}`).click({ force: true });
  }
}
