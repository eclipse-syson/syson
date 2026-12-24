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

import { Project } from '../../pages/Project';
import { SysMLv2 } from '../../usecases/SysMLv2';

const nested = (declaration: string) => `package Package1 {\n\tpackage Nested {\n\t\t${declaration}// keep\n\t}\n}`;

function expectDraft(text: string) {
  cy.window().should(({ localStorage }) => {
    const key = Object.keys(localStorage).find((key) => key.startsWith('syson.textualDraft/'));
    expect(key).to.exist;
    expect(JSON.parse(localStorage.getItem(key!)!).text).to.equal(text);
  });
}

function startDeclaration(prefix: string) {
  cy.contains('[aria-label="Textual editor status"]', 'Saved').should('be.visible');
  cy.get('.monaco-editor .view-lines').click();
  cy.focused().type(Cypress.platform === 'darwin' ? '{meta+a}' : '{ctrl+a}');
  cy.focused().then(($input) => {
    const clipboardData = new DataTransfer();
    clipboardData.setData('text/plain', nested(''));
    const input = $input[0];
    if (!input) {
      throw new Error('Expected the SysML editor to have a focused input');
    }
    input.dispatchEvent(new ClipboardEvent('paste', { clipboardData, bubbles: true, cancelable: true }));
  });
  cy.focused().type('{uparrow}{uparrow}{home}' + prefix);
  expectDraft(nested(prefix));
}

function pressKey(key: string, keyCode: number, ctrlKey = false) {
  // Monaco keeps its focused input underneath the rendered text and suggestions.
  cy.focused().trigger('keydown', { eventConstructor: 'KeyboardEvent', key, keyCode, ctrlKey, force: true });
}

function acceptSnippet(label: string) {
  pressKey(' ', 32, true);
  cy.contains('.suggest-widget .monaco-list-row .label-name', label).should('be.visible').click();
}

function checkValidation(text: string) {
  cy.intercept('POST', '**/api/graphql', (request) => {
    if (request.body.operationName === 'validateTextualDraft' && request.body.variables.text === text) {
      request.alias = 'validateExample';
    }
  });
}

function expectValidDraft(text: string) {
  expectDraft(text);
  cy.wait('@validateExample')
    .its('response.body.data.viewer.editingContext.textualDraftDiagnostics')
    .should('deep.equal', []);
}

describe('SysML declaration snippets', () => {
  const sysmlv2 = new SysMLv2();
  let projectId: string | undefined;

  beforeEach(() => {
    sysmlv2.createSysMLv2Project().then((project) => {
      projectId = project.projectId;
      new Project().visit(projectId);
    });
    cy.get(`[data-testid="${sysmlv2.getProjectLabel()}-more"]`).click();
    cy.contains('[data-testid="palette-tool-section"] [role="menuitem"]', 'Open in Textual Editor').click();
  });

  afterEach(() => {
    if (projectId) {
      cy.deleteProject(projectId);
      projectId = undefined;
    }
  });

  [
    { prefix: 'part  d', label: 'part def', declaration: 'part def PartName {\n\t\t\t\n\t\t}' },
    { prefix: 'part d', label: 'part def', declaration: 'part def PartName {\n\t\t\t\n\t\t}' },
    {
      prefix: 'requirement d',
      label: 'requirement def',
      declaration: 'requirement def RequirementName {\n\t\t\t\n\t\t}',
    },
    { prefix: 'att', label: 'attribute', declaration: 'attribute propertyName;' },
  ].forEach(({ prefix, label, declaration }) => {
    it(`inserts and undoes ${label} from ${prefix} in one edit`, () => {
      startDeclaration(prefix);
      const expected = nested(declaration);
      checkValidation(expected);
      acceptSnippet(label);
      expectValidDraft(expected);
      cy.focused().type(Cypress.platform === 'darwin' ? '{meta+z}' : '{ctrl+z}');
      expectDraft(nested(prefix));
    });
  });

  it('replaces the keyword suffix after the cursor', () => {
    startDeclaration('part def');
    cy.focused().type('{leftarrow}{leftarrow}');
    acceptSnippet('part def');
    expectDraft(nested('part def PartName {\n\t\t\t\n\t\t}'));
  });

  it('replaces the multi-word keyword suffix after the cursor', () => {
    startDeclaration('requirement de');
    cy.focused().type('{leftarrow}');
    acceptSnippet('requirement def');
    expectDraft(nested('requirement def RequirementName {\n\t\t\t\n\t\t}'));
  });

  [
    { context: 'a line comment', prefix: '// par' },
    { context: 'a quoted name', prefix: "'par" },
    { context: 'a string', prefix: '"par' },
  ].forEach(({ context, prefix }) => {
    it(`does not offer declarations in ${context}`, () => {
      startDeclaration(prefix);
      pressKey(' ', 32, true);
      cy.contains('.suggest-widget .monaco-list-row .label-name', 'part def').should('not.exist');
      expectDraft(nested(prefix));
    });
  });

  it('selects the name, indents the body and exits after the closing brace', () => {
    startDeclaration('par');
    const expected = nested('part def Engine {\n\t\t\tattribute power;\n\t\t} ');
    checkValidation(expected);
    acceptSnippet('part def');
    cy.focused().type('Engine');
    pressKey('Tab', 9);
    cy.focused().type('attribute power;');
    pressKey('Tab', 9);
    cy.focused().type(' ');
    expectValidDraft(expected);
  });
});
