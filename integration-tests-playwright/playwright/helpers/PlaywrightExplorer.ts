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

export class PlaywrightExplorer {
  readonly page: Page;
  readonly explorerLocator: Locator;

  constructor(page: Page) {
    this.page = page;
    this.explorerLocator = page.locator('[data-testid^="explorer://"]').first();
  }

  async createRootObject(treeItemLabel: string, domain: string, entity: string) {
    await this.explorerLocator.getByTestId(`${treeItemLabel}-more`).click();
    await this.page.getByTestId('new-object').click({ force: true });
    await this.page.getByTestId('domain').click();
    await this.page.locator(`[data-value="domain://${domain}"]`).click();
    await this.page.getByTestId('type').click();
    await this.page.locator(`[data-value="${entity}"]`).click();
    await this.page.getByTestId('create-object').click();
  }

  async createNewObject(treeItemLabel: string, childCreationDescriptionLabel: string) {
    await this.explorerLocator.getByTestId(`${treeItemLabel}-more`).click();
    await this.page.getByTestId('new-object').click({ force: true });
    await this.page.getByTestId('childCreationDescription').click();
    await this.page.locator(`[data-value="${childCreationDescriptionLabel}"]`).click();
    await this.page.getByTestId('create-object').click();
  }

  async createRepresentation(
    treeItemLabel: string,
    representationDescriptionName: string,
    representationLabel: string
  ) {
    await this.explorerLocator.getByTestId(`${treeItemLabel}-more`).click();
    const contextMenu = this.page.getByTestId('Palette');
    await expect(contextMenu).toBeVisible();
    await contextMenu.getByTestId('palette-tool-section').getByTestId('new-representation').click();

    const dialog = this.page.locator('[aria-labelledby="dialog-title"]');
    await expect(dialog).toBeVisible();
    await dialog.getByTestId('name').clear();
    await dialog.getByTestId('name').fill(representationLabel);
    await dialog.getByTestId('representationDescription').click();
    await this.page.locator('.MuiPopover-root').getByTestId(representationDescriptionName).click();
    await dialog.getByTestId('create-representation').click();
    await expect(dialog).toBeHidden();
    await expect(this.page.getByTestId(`representation-tab-${representationLabel}`)).toBeVisible();
  }

  async select(treeItemLabel: string) {
    await this.explorerLocator.locator(`[data-treeitemlabel="${treeItemLabel}"]`).click();
  }

  async getTreeItemLabel(treeItemLabel: string) {
    return await this.explorerLocator.locator(`[data-treeitemlabel="${treeItemLabel}"]`);
  }

  document(label: string): Locator {
    return this.explorerLocator.locator(`[data-treeitemkind="siriusWeb://document"][data-treeitemlabel="${label}"]`);
  }

  async expand(treeItemLabel: string, matchingItem = this.explorerLocator.locator(`[data-treeitemlabel="${treeItemLabel}"]`)) {
    await matchingItem.waitFor();
    const treeItemId = await matchingItem.getAttribute('data-treeitemid');
    expect(treeItemId).toBeTruthy();
    const item = this.explorerLocator.locator(`[data-treeitemid="${treeItemId}"]`);
    if ((await item.getAttribute('data-expanded')) !== 'true') {
      await item.locator('..').getByTestId(`${treeItemLabel}-toggle`).click();
    }
    await expect(item).toHaveAttribute('data-expanded', 'true');
  }

  async expandDocument(label: string) {
    await this.expand(label, this.document(label));
  }

  async expandAll(treeItemLabel: string) {
    await this.explorerLocator.getByTestId(`${treeItemLabel}-more`).click();
    await this.page.getByTestId('palette-tool-section').getByTestId('expand-all').click();
  }

  async collapseAll(treeItemLabel: string) {
    await this.explorerLocator.getByTestId(`${treeItemLabel}-more`).click();
    await this.page.getByTestId('Palette').getByTestId('collapse-all').click();
  }

  async uploadDocument(fileName: string) {
    await this.page.getByTestId('upload-document-icon').click();
    await this.page.locator('input[name="file"]').setInputFiles(`./playwright/resources/${fileName}`);
    await this.page.getByTestId('upload-document-split-button').click();
    await this.page.getByTestId('upload-document-close').click();
  }

  async dragTo(treeItemLabel: string, target: Locator) {
    await this.explorerLocator.locator(`[data-treeitemlabel="${treeItemLabel}"]`).dragTo(target);
  }

  async revealGlobalSelection() {
    await this.page.getByTestId('view-explorer').getByTestId('explorer-reveal-selection-button').click();
  }

  async showIn(treeItemLabel: string, selectionTargetLabel: string) {
    await this.explorerLocator.locator(`[data-treeitemlabel="${treeItemLabel}"]`).click();
    await this.explorerLocator.getByTestId(`${treeItemLabel}-more`).click();
    await this.page.getByTestId(`push-selection-to-${selectionTargetLabel}`).click();
  }

  async insertTextualSysMLv2(treeItemLabel: string, textualContent: string) {
    await this.explorerLocator.locator(`[data-treeitemlabel="${treeItemLabel}"]`).click();
    await this.explorerLocator.getByTestId(`${treeItemLabel}-more`).click();

    const menu = 'insert-textual-sysmlv2-menu';
    const textarea = 'insert-textual-sysmlv2-modal-textarea';
    const submitButton = 'insert-textual-sysmlv2-submit';
    const closeButton = 'new-object-from-text-close';

    await this.page.getByTestId('Palette').getByTestId('palette-tool-section').getByTestId(menu).click({ force: true });
    await expect(this.page.getByTestId(textarea)).toBeAttached();
    await expect(this.page.getByTestId(submitButton)).toBeAttached();
    await expect(this.page.getByTestId(submitButton)).toBeDisabled();

    await this.page.getByTestId(textarea).locator('textarea:visible').fill(textualContent);
    await expect(this.page.getByTestId(submitButton)).toBeEnabled();
    await this.page.getByTestId(submitButton).click();

    await expect(this.page.getByTestId(submitButton)).toBeDisabled();
    await expect(
      this.page
        .getByTestId('insert-textual-sysmlv2-modal')
        .getByText(/The new object has been (successfully|partially) created/)
    ).toBeVisible({ timeout: 30_000 });

    await this.page.getByTestId(closeButton).click();
  }
}
