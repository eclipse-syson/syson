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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.antlr.v4.runtime.CharStreams;
import org.eclipse.emf.common.util.Diagnostic;
import org.eclipse.syson.sysml.parser.SysMLModelParser;
import org.eclipse.syson.sysml.parser.internal.SysMLLexer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Checks the source locations of syntax errors after incomplete declarations.
 *
 * @author ylussaud
 */
public class MissingSemicolonTests {

    @BeforeAll
    public static void setUp() {
        AbstractSysMLRuleTestSuite.beforeClass();
    }

    @AfterAll
    public static void tearDown() {
        AbstractSysMLRuleTestSuite.afterClass();
    }

    @Test
    public void locatesSemicolonBeforeTheCarriageReturnAndLineFeed() {
        String declaration = "\tpart '🚗' ";
        Diagnostic error = this.firstError("package Garage {\r\n" + declaration + "\r\n\t}");

        assertEquals(List.of(2, declaration.codePointCount(0, declaration.length())), error.getData());
        assertEquals("expecting {';', '{', '=', ':=', 'default'}", error.getMessage());
    }

    @Test
    public void skipsBlankLinesAfterTheDeclaration() {
        for (String gap : List.of("\n\n", "\r\n  \t\r\n\r\n", " // Vehicle\n\n")) {
            Diagnostic error = this.firstError("package Garage {\n    part car" + gap + "    part spare;\n}");

            assertEquals(List.of(2, 12), error.getData());
            assertEquals("expecting {';', '{', '=', ':=', 'default'}", error.getMessage());
        }
    }

    @Test
    public void skipsBlankLinesAtEndOfFile() {
        Diagnostic error = this.firstError("part car  \n\n   \n");

        assertEquals(List.of(1, 10), error.getData());
    }

    @Test
    public void insertsSemicolonBeforeLineNotes() {
        for (String notes : List.of(" // Vehicle\n", "\n    // Vehicle\n", "// Vehicle\r\n    // Spare\r\n")) {
            String input = "part car" + notes + "    part spare;";
            Diagnostic error = this.firstError(input);

            assertEquals(List.of(1, 8), error.getData());
            int offset = (int) error.getData().get(1);
            String corrected = input.substring(0, offset) + ";" + input.substring(offset);
            var lexer = new SysMLLexer(CharStreams.fromString(corrected));
            assertEquals(Diagnostic.OK, new SysMLModelParser().parseRootNamespace(lexer).diagnostic().getSeverity());
        }
    }

    @Test
    public void ignoresDoubleSlashInsideAQuotedName() {
        String declaration = "part 'a//b' ";
        Diagnostic error = this.firstError(declaration + "\npart spare;");

        assertEquals(List.of(1, declaration.length()), error.getData());
    }

    @Test
    public void locatesSemicolonBeforeAnAnonymousDeclaration() {
        for (String declaration : List.of("part;", "part { attribute x; }", "port;")) {
            Diagnostic error = this.firstError("part car\n    " + declaration);

            assertEquals(List.of(1, 8), error.getData());
            assertEquals("expecting {';', '{', '=', ':=', 'default'}", error.getMessage());
        }
    }

    @Test
    public void keepsInvalidTokensThatAntlrCanDeleteAtTheirOwnLocation() {
        for (String invalid : List.of("?;", "private;")) {
            Diagnostic error = this.firstError("part car\n    " + invalid);

            assertEquals(List.of(2, 4), error.getData());
            assertTrue(error.getMessage().startsWith("extraneous input"));
        }
    }

    @Test
    public void keepsAnInvalidNextTokenAtItsOwnLocation() {
        Diagnostic error = this.firstError("package Garage {\n    part car\n    ?\n}");

        assertEquals(List.of(3, 4), error.getData());
        assertTrue(error.getMessage().startsWith("mismatched input '?'"));
    }

    @Test
    public void keepsASameLineErrorAtItsOwnLocation() {
        Diagnostic error = this.firstError("package Garage {\n    part car part spare;\n}");

        assertEquals(List.of(2, 13), error.getData());
        assertTrue(error.getMessage().startsWith("mismatched input 'part'"));
    }

    private Diagnostic firstError(String input) {
        var lexer = new SysMLLexer(CharStreams.fromString(input));
        return new SysMLModelParser().parseRootNamespace(lexer).diagnostic().getChildren().get(0);
    }
}
