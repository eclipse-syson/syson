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
import { type Locator, type Page, expect } from '@playwright/test';

export class PlaywrightEdge {
  readonly page: Page;
  readonly edgeLocator: Locator;

  constructor(page: Page, index = 0) {
    this.page = page;
    this.edgeLocator = page.locator('[data-testid^="rf__edge-"]').nth(index);
  }

  async click() {
    await this.edgeLocator.click();
  }

  async controlClick() {
    await this.edgeLocator.click({ modifiers: ['ControlOrMeta'] });
  }

  async isSelected() {
    await expect(this.edgeLocator).toHaveClass(/selected/);
  }

  async getEdgePath() {
    return await this.edgeLocator.locator('path').first().getAttribute('d');
  }

  async getEdgeStyle() {
    return await this.edgeLocator.locator('.react-flow__edge-path').first();
  }

  /** Opens the palette at a point on the edge that can receive pointer events. */
  async openPalette() {
    const path = this.edgeLocator.locator('path.react-flow__edge-path');
    await expect(async () => {
      const point = await path.evaluate((element) => {
        if (!(element instanceof SVGPathElement)) {
          throw new Error('Expected an SVG edge path');
        }
        const matrix = element.getScreenCTM();
        const edge = element.closest('.react-flow__edge');
        if (!matrix || !edge) {
          return null;
        }
        const length = element.getTotalLength();
        for (const fraction of [0.5, 0.4, 0.6, 0.3, 0.7, 0.2, 0.8]) {
          const { x, y } = element.getPointAtLength(length * fraction).matrixTransform(matrix);
          const hit = document.elementFromPoint(x, y);
          if (hit && edge.contains(hit)) {
            return { x, y };
          }
        }
        return null;
      });
      if (!point) {
        throw new Error('No exposed point on the diagram edge');
      }
      await this.page.mouse.click(point.x, point.y, { button: 'right' });
    }).toPass({ timeout: 5000 });
  }

  async closePalette() {
    await this.page.getByTestId('Close-palette').click();
  }

  async getEdgeColor() {
    const path = this.edgeLocator.locator('path').first();
    return await path.evaluate((el) => {
      return window.getComputedStyle(el).getPropertyValue('stroke');
    });
  }
}
