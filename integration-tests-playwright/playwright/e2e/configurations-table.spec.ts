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
import { expect, test, type Locator, type Page } from '@playwright/test';
import { PlaywrightExplorer } from '../helpers/PlaywrightExplorer';
import { PlaywrightProject } from '../helpers/PlaywrightProject';

const pagedAttributes = Array.from(
  { length: 13 },
  (_, index) => `        attribute a${String(index + 1).padStart(2, '0')};`
).join('\n');

const model = `package P1 {
    part def A {
        attribute a1;
        attribute x;
    }

    part def B :> A {
        attribute a2;
    }

    part def C {
        attribute a3 default = 3;
        part p1 : B;
    }

    part c : C;

    part def PagedAttributes {
${pagedAttributes}
    }

    part def PagedDefinition {
        part component : PagedAttributes;
    }

    part paged : PagedDefinition;
}`;

async function createConfigurationsTable(page: Page) {
  await new PlaywrightExplorer(page).createRepresentation('c', 'Configurations Table View', 'Configurations');
}

async function updateValue(page: Page, row: Locator, previousValue: string, value: string) {
  await row.getByTestId('ctv-edit-expression').click();
  const dialog = page.getByTestId('edit-sysml-expression-modal');
  const input = dialog.getByTestId('edit-sysml-expression-modal-textarea').locator('textarea:visible');
  await expect(input).toHaveValue(previousValue);
  await input.fill(value);
  await dialog.getByTestId('edit-expression-submit').click();
  await expect(dialog).toBeHidden();
  await expect(row.getByTestId('ctv-edit-expression')).toHaveText(`${value} (default)`);
}

test.describe('configurations table', () => {
  test.setTimeout(60_000);
  let projectId: string;

  test.beforeEach(async ({ page, request }) => {
    projectId = '';
    const project = await new PlaywrightProject(request).createSysMLV2Project('configurations table');
    projectId = project.projectId;
    await page.goto(`/projects/${projectId}/edit`);

    const explorer = new PlaywrightExplorer(page);
    await explorer.expandDocument('SysMLv2.sysml');
    await explorer.explorerLocator.getByTestId('Package1-more').click();
    await page.getByTestId('Palette').getByTestId('delete').click();
    await page.getByRole('dialog').getByRole('button', { name: 'Delete', exact: true }).click();
    await expect(explorer.explorerLocator.locator('[data-treeitemlabel="Package1"]')).toHaveCount(0);

    await page.getByTestId('tree-filter-menu-icon').click();
    await page.getByTestId('tree-filter-menu-checkbox-Hide Root Namespaces').uncheck();
    await page.getByTestId('tree-filter-menu-checkbox-Hide Root Namespaces').press('Escape');

    await explorer.insertTextualSysMLv2('Namespace', model);
    await expect(explorer.explorerLocator.locator('[data-treeitemlabel="P1"]')).toBeVisible();
    await explorer.expand('P1');
  });

  test.afterEach(async ({ request }) => {
    if (projectId) {
      await new PlaywrightProject(request).deleteProject(projectId);
    }
  });

  test('WHEN clearing a prefilled inherited value THEN the editor requires a local expression before saving', async ({
    page,
  }) => {
    await createConfigurationsTable(page);
    const row = page.getByRole('row').filter({ has: page.getByRole('img', { name: /^\^?a3$/ }) });
    const value = row.getByTestId('ctv-edit-expression');
    const inheritedValueColumn = page.getByRole('columnheader', { name: /^Inherited Value/ });
    await expect(inheritedValueColumn).toBeVisible();
    const inheritedValueColumnIndex = await inheritedValueColumn.getAttribute('data-index');
    expect(inheritedValueColumnIndex).toBeTruthy();
    const inheritedValue = row.locator(`td[data-index="${inheritedValueColumnIndex}"]`);
    await expect(value).toHaveText('3');
    await expect(inheritedValue).toHaveText('3');

    await value.click();
    const dialog = page.getByTestId('edit-sysml-expression-modal');
    const input = dialog.getByTestId('edit-sysml-expression-modal-textarea').locator('textarea:visible');
    const submit = dialog.getByTestId('edit-expression-submit');
    await expect(dialog.getByRole('heading', { name: 'Create Expression' })).toBeVisible();
    await expect(input).toHaveValue('3');

    await input.fill('');
    await expect(submit).toBeDisabled();
    await input.press('Control+Enter');
    await expect(dialog).toBeVisible();

    await input.fill('4');
    await submit.click();
    await expect(dialog).toBeHidden();
    await expect(value).toHaveText('4 (default)');
    await expect(inheritedValue).toHaveText('3');

    await value.click();
    await expect(dialog.getByRole('heading', { name: 'Edit Expression' })).toBeVisible();
  });

  test('GIVEN a configured attribute, WHEN clearing its local value in the configurations table, THEN the inherited value remains after reloading', async ({
    page,
  }) => {
    // GIVEN a local default of 2 redefining an inherited default of 1.
    const explorer = new PlaywrightExplorer(page);
    await explorer.insertTextualSysMLv2(
      'Namespace',
      `package TableConfiguration {
        part def System {
          attribute count default = 1;
        }
        part configured : System {
          :>> count default = 2;
        }
      }`
    );
    await explorer.expand('TableConfiguration');
    await explorer.createRepresentation('configured', 'Configurations Table View', 'Configuration table');

    const table = page.getByRole('table');
    const row = table.getByRole('row').filter({ has: page.getByRole('img', { name: 'count', exact: true }) });
    const value = row.getByTestId('ctv-edit-expression');
    await expect(value).toHaveText('2 (default)');
    await expect(row.getByRole('cell', { name: '1', exact: true })).toBeVisible();

    await value.click();
    const dialog = page.getByTestId('edit-sysml-expression-modal');
    const input = dialog.getByTestId('edit-sysml-expression-modal-textarea').locator('textarea:visible');
    await expect(dialog.getByRole('heading', { name: 'Edit Expression' })).toBeVisible();
    await expect(input).toHaveValue('2');

    // WHEN clearing the local expression.
    await input.fill('');
    await dialog.getByTestId('edit-expression-submit').click();
    await expect(dialog).toBeHidden();
    // THEN the local cell refreshes while the inherited default remains available, including after reloading.
    await expect(value).toHaveText('');
    await expect(row.getByRole('cell', { name: '1', exact: true })).toBeVisible();

    await page.reload();
    await expect(table).toBeVisible({ timeout: 30_000 });
    await expect(value).toHaveText('');
    await value.click();
    await expect(dialog.getByRole('heading', { name: 'Create Expression' })).toBeVisible();
    await expect(input).toHaveValue('1');
    await dialog.getByRole('button', { name: 'Cancel', exact: true }).click();
  });

  test('WHEN configuring an enumeration THEN the Select saves the choice and preserves the inherited value', async ({
    page,
  }) => {
    const explorer = new PlaywrightExplorer(page);
    await explorer.insertTextualSysMLv2(
      'Namespace',
      `package EnumerationConfiguration {
        enum def Color {
          enum red;
          enum green;
        }
        part def PaintedPart {
          attribute color : Color default = Color::red;
        }
        part painted : PaintedPart;
      }`
    );
    await explorer.expand('EnumerationConfiguration');
    await explorer.createRepresentation('painted', 'Configurations Table View', 'Enumeration configuration');

    const table = page.getByRole('table');
    const row = table.getByRole('row').filter({ has: page.getByRole('img', { name: /^\^?color$/ }) });
    const select = row.getByRole('combobox');
    const inheritedValue = row
      .getByRole('cell', { name: 'red', exact: true })
      .filter({ hasNot: page.getByRole('combobox') });
    await expect(select).toBeVisible();
    await expect(select).toHaveText('red');
    await expect(row.getByTestId('ctv-edit-expression')).toHaveCount(0);
    await expect(inheritedValue).toBeVisible();

    await select.click();
    await expect(page.getByRole('option')).toHaveText(['red', 'green']);
    await page.getByRole('option', { name: 'green', exact: true }).click();
    await expect(select).toHaveText('green');
    await expect(inheritedValue).toBeVisible();

    await select.click();
    await page.getByRole('option', { name: 'red', exact: true }).click();
    await expect(select).toHaveText('red');
    await page.reload();
    await expect(select).toHaveText('red');
    await expect(inheritedValue).toBeVisible();
    await expect(row).toHaveCount(1);
  });

  test('WHEN choosing an anonymous enumeration literal THEN Value shows the local choice', async ({ page }) => {
    const explorer = new PlaywrightExplorer(page);
    await explorer.insertTextualSysMLv2(
      'Namespace',
      `package AnonymousEnumerationConfiguration {
        enum def SizeChoice :> ScalarValues::Real {
          = 60.0;
          = 70.0;
        }
        part def SizedPart {
          attribute size : SizeChoice default = 60.0;
        }
        part sized : SizedPart;
      }`
    );
    await explorer.expand('AnonymousEnumerationConfiguration');
    await explorer.createRepresentation('sized', 'Configurations Table View', 'Size configuration');

    const row = page
      .getByRole('table')
      .getByRole('row')
      .filter({ has: page.getByRole('img', { name: /^\^?size$/ }) });
    const select = row.getByRole('combobox');
    await expect(select).toHaveText('60.0');
    await select.click();
    await expect(page.getByRole('option')).toHaveText(['60.0', '70.0']);
    await page.getByRole('option', { name: '70.0', exact: true }).click();

    await expect(select).toHaveText('70.0');
    await expect(row.getByRole('cell', { name: '60.0', exact: true })).toBeVisible();
  });

  for (const alreadyConfigured of [false, true]) {
    test(`WHEN configuring a variation ${
      alreadyConfigured ? 'with' : 'without'
    } a local selection THEN the Select refreshes variant rows and persists the choice`, async ({ page }) => {
      const explorer = new PlaywrightExplorer(page);
      await explorer.insertTextualSysMLv2(
        'Namespace',
        `package VariationConfiguration {
          part def Common {
            attribute commonAttr default = 1;
          }
          part def Variant1 :> Common {
            attribute attrVar1;
          }
          part def Variant2 :> Common {
            attribute attr1Var2;
            attribute attr2Var2;
          }
          part def Machine {
            variation part variantPart : Common {
              variant part var1 : Variant1;
              variant part var2 : Variant2;
            }
          }
          part machine : Machine ${alreadyConfigured ? '{ :>> variantPart :> Machine::variantPart::var1; }' : ';'}
        }`
      );
      await explorer.expand('VariationConfiguration');
      await explorer.createRepresentation('machine', 'Configurations Table View', 'Variation configuration');

      const table = page.getByRole('table');
      const variationRow = table.getByRole('row').filter({ has: page.getByRole('img', { name: /^\^?variantPart$/ }) });
      const select = variationRow.getByRole('combobox');
      const commonRow = table.getByRole('row').filter({
        has: page.getByRole('img', { name: /^\^?variantPart\.\^?commonAttr$/ }),
      });
      const firstVariantRow = table.getByRole('row').filter({
        has: page.getByRole('img', { name: /^\^?variantPart\.\^?attrVar1$/ }),
      });
      const secondVariantRows = table.getByRole('row').filter({
        has: page.getByRole('img', { name: /^\^?variantPart\.\^?attr[12]Var2$/ }),
      });
      await expect(select).toBeVisible();
      await expect(select).toHaveText(alreadyConfigured ? 'var1' : '');
      await expect(variationRow.getByTestId('ctv-edit-expression')).toHaveCount(0);
      await expect(commonRow).toHaveCount(1);
      await expect(firstVariantRow).toHaveCount(alreadyConfigured ? 1 : 0);
      await expect(secondVariantRows).toHaveCount(0);

      await select.click();
      await expect(page.getByRole('option')).toHaveText(['var1', 'var2']);
      await page.getByRole('option', { name: 'var2', exact: true }).click();
      await expect(select).toHaveText('var2');
      await expect(firstVariantRow).toHaveCount(0);
      await expect(secondVariantRows).toHaveCount(2);
      await expect(commonRow).toHaveCount(1);

      await select.click();
      await page.getByRole('option', { name: 'var1', exact: true }).click();
      await expect(select).toHaveText('var1');
      await expect(firstVariantRow).toHaveCount(1);
      await expect(secondVariantRows).toHaveCount(0);
      await expect(commonRow).toHaveCount(1);

      await page.reload();
      await expect(select).toHaveText('var1');
      await expect(firstVariantRow).toHaveCount(1);
      await expect(secondVariantRows).toHaveCount(0);
      await expect(commonRow).toHaveCount(1);
    });
  }

  test('WHEN configuring p1.x THEN inherited and enclosing attributes resolve in its expression', async ({ page }) => {
    await createConfigurationsTable(page);
    const table = page.getByRole('table');
    await expect(table).toBeVisible();
    await expect(table.getByRole('columnheader', { name: /^Value/ })).toBeVisible();
    await expect(table.getByRole('columnheader', { name: /^Inherited Value/ })).toBeVisible();

    const rows = table.getByRole('row').filter({ has: page.getByTestId('ctv-edit-expression') });
    await expect(rows).toHaveCount(4);
    await expect
      .poll(async () => {
        const labels = await rows.locator('td:first-child').allTextContents();
        return labels.map((label) => label.replace(/\^/g, '').trim());
      })
      .toEqual(['a3', 'p1.a1', 'p1.x', 'p1.a2']);
    await expect(table.getByTestId('ctv-edit-expression')).toHaveText(['3', '', '', '']);

    const row = rows.filter({ has: page.getByRole('img', { name: /^\^?p1\.\^?x$/ }) });
    await row.getByTestId('ctv-edit-expression').click();
    const dialog = page.getByTestId('edit-sysml-expression-modal');
    const input = dialog.getByTestId('edit-sysml-expression-modal-textarea').locator('textarea:visible');
    await expect(input).toHaveValue('');
    await input.fill('a1 + a2 + a3');

    const creationResponse = page.waitForResponse(
      (response) =>
        response.url().endsWith('/api/graphql') &&
        response.request().postDataJSON()?.operationName === 'createExpression'
    );
    await dialog.getByTestId('edit-expression-submit').click();
    const response = await (await creationResponse).json();
    expect(response.errors).toBeUndefined();
    expect(response.data.createExpression.__typename, JSON.stringify(response.data.createExpression)).toBe(
      'CreateExpressionSuccessPayload'
    );
    expect(
      response.data.createExpression.messages.filter((message) => ['ERROR', 'WARNING'].includes(message.level))
    ).toEqual([]);
    await expect(dialog).toBeHidden();
    await expect(row.getByTestId('ctv-edit-expression')).toHaveText('a1 + a2 + a3 (default)');
    await expect(rows).toHaveCount(4);

    await row.getByTestId('ctv-edit-expression').click();
    await expect(input).toHaveValue('a1 + a2 + a3');
    await expect(dialog.getByRole('checkbox', { name: 'Default value', exact: true })).toBeChecked();
    await expect(dialog.getByRole('checkbox', { name: 'Initial value', exact: true })).not.toBeChecked();
    await dialog.getByTestId('edit-expression-close').click();
    await expect(dialog).toBeHidden();

    const explorer = new PlaywrightExplorer(page);
    await explorer.expandAll('c');
    const context = explorer.explorerLocator.locator('[data-treeitemlabel="c"]');
    const contextBranch = context.locator('xpath=ancestor::li[1]');
    await expect(context).toHaveAttribute('data-expanded', 'true');
    const localPart = contextBranch.locator('[data-treeitemlabel="p1"]');
    await expect(localPart).toBeVisible();
    await expect(localPart).toHaveAttribute('data-treeitemkind', /entity=PartUsage$/);

    await expect(localPart).toHaveAttribute('data-expanded', 'true');
    const localPartBranch = localPart.locator('xpath=ancestor::li[1]');
    const childDepth = Number(await localPart.getAttribute('data-depth')) + 1;
    const localPartChildren = localPartBranch.locator(`[data-treeitemlabel][data-depth="${childDepth}"]`);
    await expect(localPartChildren).toHaveCount(2);
    await expect(
      localPartChildren.filter({ has: page.getByRole('img', { name: /entity=Redefinition$/ }) })
    ).toHaveCount(1);
    const localAttributes = localPartChildren.filter({
      has: page.getByRole('img', { name: /entity=AttributeUsage$/ }),
    });
    await expect(localAttributes).toHaveCount(1);
    await expect(localAttributes).toHaveAttribute('data-treeitemlabel', 'x');

    const expression = localAttributes.locator('xpath=ancestor::li[1]').locator('[data-treeitemlabel="a1 + a2 + a3"]');
    await expect(expression).toBeVisible();
    await expression.click();
    await expect(page.getByTestId('details-expression-value')).toHaveText('a1 + a2 + a3');
  });

  test('WHEN an inherited expression is invalid THEN the local branch is removed and a corrected value can be saved', async ({
    page,
  }) => {
    await createConfigurationsTable(page);
    const row = page.getByRole('row').filter({ has: page.getByRole('img', { name: /^\^?p1\.\^?x$/ }) });
    await row.getByTestId('ctv-edit-expression').click();
    const dialog = page.getByTestId('edit-sysml-expression-modal');
    const input = dialog.getByTestId('edit-sysml-expression-modal-textarea').locator('textarea:visible');
    await input.fill('unknownAttribute');
    await dialog.getByTestId('edit-expression-submit').click();

    await expect(dialog.getByText('Invalid expression, please check the syntax', { exact: true })).toBeVisible();
    await expect(dialog.getByTestId('validation-error')).toContainText('unknownAttribute');
    await expect(input).toHaveValue('unknownAttribute');
    await expect(dialog).toBeVisible();
    await dialog.getByTestId('edit-expression-close').click();

    // Request a fresh tree computation: an unchanged, collapsed tree alone would not prove rollback.
    const explorer = new PlaywrightExplorer(page);
    await explorer.expandAll('c');
    const context = explorer.explorerLocator.locator('[data-treeitemlabel="c"]');
    const contextBranch = context.locator('xpath=ancestor::li[1]');
    await expect(context).toHaveAttribute('data-expanded', 'true');
    await expect(contextBranch.locator('[data-treeitemlabel="p1"]')).toHaveCount(0);
    await expect(row.getByRole('img')).toHaveAttribute('alt', /^\^p1\.\^?x$/);
    await expect(row.getByTestId('ctv-edit-expression')).toHaveText('');

    await updateValue(page, row, '', 'a1 + a2 + a3');
    await explorer.expandAll('c');
    const localPart = contextBranch.locator('[data-treeitemlabel="p1"]');
    await expect(localPart).toHaveCount(1);
    const localAttribute = localPart.locator('xpath=ancestor::li[1]').locator('[data-treeitemlabel="x"]');
    await expect(localAttribute).toHaveCount(1);
    await expect(
      localAttribute.locator('xpath=ancestor::li[1]').locator('[data-treeitemlabel="a1 + a2 + a3"]')
    ).toBeVisible();
  });

  test('WHEN saving a value on the second page THEN the row and its neighbors stay on that page', async ({ page }) => {
    const explorer = new PlaywrightExplorer(page);
    await explorer.createRepresentation('paged', 'Configurations Table View', 'Paged configurations');
    await page.getByTestId('cursor-based-pagination-size').getByRole('combobox').click();
    await page.getByRole('option', { name: '10', exact: true }).click();

    const rows = page
      .getByRole('table')
      .getByRole('row')
      .filter({ has: page.getByTestId('ctv-edit-expression') });
    const labels = rows.locator('td:first-child');
    await expect(labels.last()).toHaveText('^component.^a10');
    await page.getByTestId('pagination-next').click();
    await expect(labels).toHaveText(['^component.^a11', '^component.^a12', '^component.^a13']);

    const row = rows.filter({ has: page.getByRole('img', { name: /^\^?component\.\^?a12$/ }) });
    await updateValue(page, row, '', '12');
    await expect(labels).toHaveText(['component.^a11', 'component.a12', 'component.^a13']);
    await expect(page.getByTestId('pagination-prev')).toBeEnabled();

    await updateValue(page, row, '12', '42');
    await expect(labels).toHaveText(['component.^a11', 'component.a12', 'component.^a13']);
    await page.getByTestId('pagination-prev').click();
    await expect(labels.last()).toHaveText('component.^a10');
  });

  test('WHEN editing a configured value and another attribute THEN local redefinitions are reused without duplicates', async ({
    page,
  }) => {
    await createConfigurationsTable(page);
    const row = page.getByRole('row').filter({ has: page.getByRole('img', { name: /^\^?p1\.\^?x$/ }) });
    await updateValue(page, row, '', 'a1 + a2 + a3');

    const explorer = new PlaywrightExplorer(page);
    await explorer.expandAll('c');
    const contextBranch = explorer.explorerLocator.locator('[data-treeitemlabel="c"]').locator('xpath=ancestor::li[1]');
    const localPart = contextBranch.locator('[data-treeitemlabel="p1"]');
    await expect(localPart).toHaveCount(1);
    const localPartId = await localPart.getAttribute('data-treeitemid');
    expect(localPartId).toBeTruthy();
    const localPartBranch = localPart.locator('xpath=ancestor::li[1]');
    const localX = localPartBranch.locator('[data-treeitemlabel="x"]');
    await expect(localX).toHaveCount(1);
    const localXId = await localX.getAttribute('data-treeitemid');
    expect(localXId).toBeTruthy();

    await updateValue(page, row, 'a1 + a2 + a3', 'a2 + a3');
    const a1Row = page.getByRole('row').filter({ has: page.getByRole('img', { name: /^\^?p1\.\^?a1$/ }) });
    await updateValue(page, a1Row, '', 'a2 * 2');

    await explorer.expandAll('c');
    await expect(localPart).toHaveCount(1);
    await expect(localPart).toHaveAttribute('data-treeitemid', localPartId!);
    await expect(localX).toHaveCount(1);
    await expect(localX).toHaveAttribute('data-treeitemid', localXId!);
    const attributes = localPartBranch.locator('[data-treeitemkind$="entity=AttributeUsage"]');
    await expect(attributes).toHaveCount(2);
    await expect
      .poll(async () =>
        (
          await attributes.evaluateAll((elements) =>
            elements.map((element) => element.getAttribute('data-treeitemlabel'))
          )
        ).sort()
      )
      .toEqual(['a1', 'x']);
    const xBranch = localX.locator('xpath=ancestor::li[1]');
    await expect(xBranch.locator('[data-treeitemlabel="a1 + a2 + a3"]')).toHaveCount(0);
    await expect(xBranch.locator('[data-treeitemlabel="a2 + a3"]')).toHaveCount(1);
    const a1Branch = localPartBranch.locator('[data-treeitemlabel="a1"]').locator('xpath=ancestor::li[1]');
    await expect(a1Branch.locator('[data-treeitemlabel="a2 * 2"]')).toHaveCount(1);
  });
});
