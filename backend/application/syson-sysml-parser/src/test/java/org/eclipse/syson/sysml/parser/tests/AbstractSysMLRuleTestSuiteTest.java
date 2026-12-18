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
package org.eclipse.syson.sysml.parser.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.eclipse.emf.common.util.BasicDiagnostic;
import org.eclipse.emf.common.util.Diagnostic;
import org.junit.jupiter.api.Test;

/**
 * Tests the syntax diagnostic formatting used by {@link AbstractSysMLRuleTestSuite}.
 *
 * @author Obeo
 */
public class AbstractSysMLRuleTestSuiteTest {

    @Test
    public void formatsNoSyntaxErrorsAsAnEmptyString() {
        assertEquals("", AbstractSysMLRuleTestSuite.getSyntaxErrorsString(new BasicDiagnostic()));
    }

    @Test
    public void formatsDiagnosticsInOrderWithTheirSeverityAndLocation() {
        BasicDiagnostic diagnostic = new BasicDiagnostic();
        diagnostic.add(new BasicDiagnostic(Diagnostic.OK, null, 0, "Valid input", new Object[] { 1, 0 }));
        diagnostic.add(new BasicDiagnostic(Diagnostic.INFO, null, 0, "Parser note", new Object[] { 2, 4 }));
        diagnostic.add(new BasicDiagnostic(Diagnostic.WARNING, null, 0, "Unexpected token", new Object[] { 3, 5 }));
        diagnostic.add(new BasicDiagnostic(Diagnostic.ERROR, null, 0, "Missing semicolon", new Object[] { 4, 8 }));
        diagnostic.add(new BasicDiagnostic(Diagnostic.CANCEL, null, 0, "Parsing canceled", new Object[] { 5, 2 }));

        String expected = """
                1:0 - OK - Valid input
                2:4 - INFO - Parser note
                3:5 - WARNING - Unexpected token
                4:8 - ERROR - Missing semicolon
                5:2 - CANCEL - Parsing canceled
                """;
        assertEquals(expected, AbstractSysMLRuleTestSuite.getSyntaxErrorsString(diagnostic));
    }

    @Test
    public void formatsDiagnosticsWithoutACompleteLocation() {
        BasicDiagnostic diagnostic = new BasicDiagnostic();
        diagnostic.add(new BasicDiagnostic(Diagnostic.ERROR, null, 0, "Recovery failed", null));
        diagnostic.add(new BasicDiagnostic(Diagnostic.ERROR, null, 0, "Incomplete location", new Object[] { 5 }));

        String expected = """
                ERROR - Recovery failed
                ERROR - Incomplete location
                """;
        assertEquals(expected, AbstractSysMLRuleTestSuite.getSyntaxErrorsString(diagnostic));
    }
}
