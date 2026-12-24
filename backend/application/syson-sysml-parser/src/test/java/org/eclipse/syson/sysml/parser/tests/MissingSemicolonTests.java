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

    private static final String EXPECTED_USAGE_COMPLETION = "expecting {';', '{', '=', ':=', 'default'}";

    /**
     * Runs the shared parser test suite setup before this class.
     */
    @BeforeAll
    public static void setUp() {
        AbstractSysMLRuleTestSuite.beforeClass();
    }

    /**
     * Runs the shared parser test suite cleanup after this class.
     */
    @AfterAll
    public static void tearDown() {
        AbstractSysMLRuleTestSuite.afterClass();
    }

    /**
     * Checks that a declaration with indentation, a supplementary Unicode character, and trailing whitespace
     * reports only the missing semicolon and parses cleanly when it is inserted before the CRLF.
     */
    @Test
    public void locatesSemicolonBeforeTheCarriageReturnAndLineFeed() {
        String declaration = "\tpart '🚗' ";
        String input = "package Garage {\r\n" + declaration + "\r\n\t}";
        Diagnostic error = this.onlyError(input);

        assertEquals(List.of(2, declaration.codePointCount(0, declaration.length())), error.getData());
        assertEquals(EXPECTED_USAGE_COMPLETION, error.getMessage());
        this.assertSemicolonRepairs(input, error);
    }

    /**
     * Checks that the diagnostic points to the incomplete declaration when blank lines, whitespace-only lines,
     * or a line note separate it from the next declaration.
     */
    @Test
    public void skipsBlankLinesAfterTheDeclaration() {
        for (String gap : List.of("\n\n", "\r\n  \t\r\n\r\n", " // Vehicle\n\n")) {
            Diagnostic error = this.onlyError("package Garage {\n    part car" + gap + "    part spare;\n}");

            assertEquals(List.of(2, 12), error.getData());
            assertEquals(EXPECTED_USAGE_COMPLETION, error.getMessage());
        }
    }

    /**
     * Checks that blank and whitespace-only lines before end of file leave the diagnostic at the end of the declaration.
     */
    @Test
    public void skipsBlankLinesAtEndOfFile() {
        Diagnostic error = this.onlyError("part car  \n\n   \n");

        assertEquals(List.of(1, 10), error.getData());
    }

    /**
     * Checks that inserting a semicolon at the reported position yields valid syntax when inline or standalone
     * line notes follow the incomplete declaration, including a note at end of file without a final newline.
     */
    @Test
    public void insertsSemicolonBeforeLineNotes() {
        for (String input : List.of("part car // Vehicle\n    part spare;", "part car\n    // Vehicle\n    part spare;",
                "part car// Vehicle\r\n    // Spare\r\n    part spare;", "part car // note")) {
            Diagnostic error = this.onlyError(input);

            assertEquals(List.of(1, 8), error.getData());
            this.assertSemicolonRepairs(input, error);
        }
    }

    /**
     * Checks that leading block notes on the next declaration's line leave the diagnostic at the preceding declaration.
     */
    @Test
    public void locatesSemicolonBeforeLeadingBlockNotes() {
        for (String gap : List.of("\n  //* note */ ", "\n  //* first */ //* second */ ", " //* multi\nline */ ")) {
            String input = "part car" + gap + "part spare;";
            Diagnostic error = this.onlyError(input);

            assertEquals(List.of(1, 8), error.getData());
            assertEquals(EXPECTED_USAGE_COMPLETION, error.getMessage());
            this.assertSemicolonRepairs(input, error);
        }
    }

    /**
     * Checks that double slashes inside a quoted name do not affect the reported end-of-line position.
     */
    @Test
    public void ignoresDoubleSlashInsideAQuotedName() {
        String declaration = "part 'a//b' ";
        Diagnostic error = this.onlyError(declaration + "\npart spare;");

        assertEquals(List.of(1, declaration.length()), error.getData());
    }

    /**
     * Checks that each anonymous declaration on the next line adds no extra errors and that inserting the
     * semicolon at the reported position makes the whole input valid.
     */
    @Test
    public void locatesSemicolonBeforeAnAnonymousDeclaration() {
        for (String declaration : List.of("part;", "part { attribute x; }", "port;")) {
            String input = "part car\n    " + declaration;
            Diagnostic error = this.onlyError(input);

            assertEquals(List.of(1, 8), error.getData());
            assertEquals(EXPECTED_USAGE_COMPLETION, error.getMessage());
            this.assertSemicolonRepairs(input, error);
        }
    }

    /**
     * Checks that ANTLR's single-token deletion reports invalid input at its original position.
     */
    @Test
    public void keepsInvalidTokensThatAntlrCanDeleteAtTheirOwnLocation() {
        for (String invalid : List.of("?;", "private;")) {
            Diagnostic error = this.onlyError("part car\n    " + invalid);

            assertEquals(List.of(2, 4), error.getData());
            assertTrue(error.getMessage().startsWith("extraneous input"));
        }
    }

    /**
     * Checks that a malformed declaration on the next line keeps its own diagnostic and the preceding
     * incomplete declaration still reports its missing semicolon.
     */
    @Test
    public void keepsMalformedDeclarationPrefixesAtTheirOwnLocation() {
        for (String invalid : List.of("private ?", "private part ?", "private part x ?;")) {
            var diagnostics = this.parseDiagnostic("part a\n" + invalid).getChildren();

            assertTrue(diagnostics.stream().anyMatch(error -> error.getData().equals(List.of(1, 6))
                    && error.getMessage().equals(EXPECTED_USAGE_COMPLETION)), "Missing semicolon diagnostic for " + invalid);
            assertTrue(diagnostics.stream().anyMatch(error -> error.getData().equals(List.of(2, 0))
                    && error.getMessage().startsWith("mismatched input 'private'")), "Malformed prefix diagnostic for " + invalid);
        }
    }

    /**
     * Checks that a well-formed declaration with a visibility prefix still locates the missing semicolon.
     */
    @Test
    public void locatesSemicolonBeforeACompleteDeclarationWithVisibility() {
        Diagnostic error = this.onlyError("part a\nprivate part x;");

        assertEquals(List.of(1, 6), error.getData());
        assertEquals(EXPECTED_USAGE_COMPLETION, error.getMessage());
    }

    /**
     * Checks that the missing semicolon is located before a valid declaration whose qualified type extends
     * beyond the initial lookahead window.
     */
    @Test
    public void locatesSemicolonBeforeALongQualifiedType() {
        for (String type : List.of("A::B::C", "A::B::C::D")) {
            Diagnostic error = this.onlyError("part car\npart spare : " + type + ";");

            assertEquals(List.of(1, 8), error.getData());
            assertEquals(EXPECTED_USAGE_COMPLETION, error.getMessage());
        }
    }

    /**
     * Checks that the original diagnostic stays on the malformed declaration when its invalid token
     * falls within the initial lookahead window, in the extended window, or beyond both windows.
     */
    @Test
    public void keepsDiagnosticOnMalformedQualifiedTypes() {
        for (String type : List.of("A::B::?", "A::B::C::?", "A::B::C::D::E::F::G::H::?")) {
            var diagnostics = this.parseDiagnostic("part a\npart b : " + type + ";").getChildren();

            assertEquals(List.of(2, 0), diagnostics.get(0).getData(), type);
            assertTrue(diagnostics.get(0).getMessage().startsWith("mismatched input 'part'"), type);
            assertTrue(diagnostics.stream().allMatch(error -> error.getData().get(0).equals(2)), type);
        }
    }

    /**
     * Checks that an invalid token on the next line keeps its mismatched-input diagnostic at that token.
     */
    @Test
    public void keepsAnInvalidNextTokenAtItsOwnLocation() {
        Diagnostic error = this.onlyError("package Garage {\n    part car\n    ?\n}");

        assertEquals(List.of(3, 4), error.getData());
        assertTrue(error.getMessage().startsWith("mismatched input '?'"));
    }

    /**
     * Checks that an invalid token on the same line as the incomplete declaration keeps its original location.
     */
    @Test
    public void keepsASameLineErrorAtItsOwnLocation() {
        Diagnostic error = this.onlyError("package Garage {\n    part car ?\n}");

        assertEquals(List.of(2, 13), error.getData());
        assertTrue(error.getMessage().startsWith("mismatched input '?'"));
    }

    /**
     * Checks that two declarations separated by spaces on the same line report the missing semicolon immediately
     * after the first declaration.
     */
    @Test
    public void locatesSemicolonBeforeSpacesBetweenDeclarations() {
        Diagnostic error = this.onlyError("part a    part b;");

        assertEquals(List.of(1, 6), error.getData());
    }

    /**
     * Checks that a package filter before a part declaration reports only the explicit missing-token message
     * and that inserting the semicolon makes the package valid.
     */
    @Test
    public void keepsMissingSemicolonMessageAfterAnUnterminatedFilter() {
        String input = """
                package P {
                  filter true
                  part x;
                }
                """;
        Diagnostic error = this.onlyError(input);

        assertEquals(List.of(2, 13), error.getData());
        assertEquals("missing ';'", error.getMessage());
        this.assertSemicolonRepairs(input, error);
    }

    /**
     * Checks that imports missing their semicolon produce one diagnostic and preserve the following part on the same line.
     */
    @Test
    public void preservesDeclarationAfterMissingImportSemicolon() {
        for (String importTarget : List.of("Q::R", "Q::*", "Q::R::**", "Q::*::**")) {
            String prefix = "package P {     private import " + importTarget;
            var lexer = new SysMLLexer(CharStreams.fromString(prefix + "     part x; }"));
            var result = new SysMLModelParser().parseRootNamespace(lexer);

            var diagnostics = result.diagnostic().getChildren();
            assertEquals(1, diagnostics.size());
            assertEquals(List.of(1, prefix.length()), diagnostics.get(0).getData());
            assertEquals("expecting {';', '{'}", diagnostics.get(0).getMessage());

            var packageElement = result.model().getOwnedRelationship().get(0).getOwnedRelatedElement().get(0);
            assertEquals(2, packageElement.getOwnedRelationship().size());
            var part = packageElement.getOwnedRelationship().get(1).getOwnedRelatedElement().get(0);
            assertEquals("x", part.getDeclaredName());
        }
    }

    /**
     * Checks that an import body with an invalid token reports the error inside the braces and preserves the
     * following declaration inside its package.
     */
    @Test
    public void preservesPackageContainmentAfterAnInvalidImportBody() {
        String input = "package P {   private import Q::R { ? }   part x; }";
        var lexer = new SysMLLexer(CharStreams.fromString(input));
        var result = new SysMLModelParser().parseRootNamespace(lexer);

        var diagnostics = result.diagnostic().getChildren();
        assertEquals(1, diagnostics.size(), diagnostics.toString());
        assertEquals(List.of(1, input.indexOf('?')), diagnostics.get(0).getData());
        assertTrue(diagnostics.get(0).getMessage().contains("input '?'"));

        var rootMembers = result.model().getOwnedRelationship();
        assertEquals(1, rootMembers.size());
        var packageElement = rootMembers.get(0).getOwnedRelatedElement().get(0);
        assertEquals("P", packageElement.getDeclaredName());
        assertEquals(2, packageElement.getOwnedRelationship().size());
        var part = packageElement.getOwnedRelationship().get(1).getOwnedRelatedElement().get(0);
        assertEquals("x", part.getDeclaredName());
    }

    /**
     * Asserts that the parser reports exactly one syntax error and returns it.
     *
     * @param input the SysML text to parse
     * @return the only error reported by the parser
     */
    private Diagnostic onlyError(String input) {
        var diagnostics = this.parseDiagnostic(input).getChildren();
        assertEquals(1, diagnostics.size(), input + "\nDiagnostics: " + diagnostics);
        Diagnostic error = diagnostics.get(0);
        assertEquals(Diagnostic.ERROR, error.getSeverity());
        return error;
    }

    /**
     * Checks that inserting a semicolon at the reported line and code-point column produces valid syntax.
     *
     * @param input the incomplete SysML text
     * @param error the missing-semicolon diagnostic
     */
    private void assertSemicolonRepairs(String input, Diagnostic error) {
        int line = (int) error.getData().get(0);
        int column = (int) error.getData().get(1);
        int lineStart = 0;
        for (int i = 1; i < line; i++) {
            lineStart = input.indexOf('\n', lineStart) + 1;
            assertTrue(lineStart > 0, "No source line " + line + " in " + input);
        }
        int offset = input.offsetByCodePoints(lineStart, column);
        String corrected = input.substring(0, offset) + ";" + input.substring(offset);
        Diagnostic result = this.parseDiagnostic(corrected);
        assertEquals(Diagnostic.OK, result.getSeverity(), corrected + "\nDiagnostics: " + result.getChildren());
    }

    /**
     * Parses the supplied text as a root namespace.
     *
     * @param input the SysML text to parse
     * @return the parser diagnostic containing any reported errors
     */
    private Diagnostic parseDiagnostic(String input) {
        var lexer = new SysMLLexer(CharStreams.fromString(input));
        return new SysMLModelParser().parseRootNamespace(lexer).diagnostic();
    }
}
