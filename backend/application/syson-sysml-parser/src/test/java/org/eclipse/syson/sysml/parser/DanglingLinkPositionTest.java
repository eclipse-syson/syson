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
package org.eclipse.syson.sysml.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Stream;

import org.eclipse.syson.sysml.parser.DanglingLink.Position;
import org.eclipse.syson.sysml.parser.DanglingLink.Target;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Tests source positions on dangling targets produced by the parser.
 *
 * @author ylussaud
 */
public class DanglingLinkPositionTest {

    private static final String MEMBER_ELEMENT = "memberElement";

    /**
     * Checks each grammar action that creates a single target range, including paths that end in punctuation.
     *
     * @param parser the grammar entry point
     * @param reference the reference set by that rule
     * @param prefix the source before the target line
     * @param suffix the source after the target name
     * @throws IOException if the input cannot be read
     */
    @ParameterizedTest(name = "{argumentSetName}")
    @MethodSource("singleTargetRules")
    public void locatesSingleTargets(IRuleParser parser, String reference, String prefix, String suffix) throws IOException {
        String target = "P::'Missing Target'";
        var result = parser.parse(new SysMLModelParser(), this.input(prefix + "\n    " + target + suffix), StandardCharsets.UTF_8);

        assertTrue(result.diagnostic().getChildren().isEmpty());
        assertEquals(1, result.danglingLinks().size());
        var link = result.danglingLinks().iterator().next();
        assertEquals(reference, link.reference().getName());
        assertEquals(List.of(new Target(target, new Position(2, 4, 2, 4 + target.length()))), link.targetOccurrences());
    }

    /**
     * Supplies rules whose individual actions record qualified names.
     *
     * @return the parser entry points, expected references and surrounding syntax
     */
    public static Stream<Arguments> singleTargetRules() {
        return Stream.of(
                rule("annotation", SysMLModelParser::parseAnnotation, "annotatedElement", "", ""),
                rule("metadataTyping", SysMLModelParser::parseMetadataTyping, "type", "", ""),
                rule("aliasMember", SysMLModelParser::parseAliasMember, MEMBER_ELEMENT, "alias target for", ";"),
                rule("importedMembership", SysMLModelParser::parseMembershipImport, "importedMembership", "private import", "::**"),
                rule("importedNamespace", SysMLModelParser::parseNamespaceImport, "importedNamespace", "private import", "::*"),
                rule("ownedSubclassification", SysMLModelParser::parseOwnedSubclassification, "superclassifier", "", ""),
                rule("ownedFeatureTyping", SysMLModelParser::parseOwnedFeatureTyping, "type", "", ""),
                rule("ownedSubsetting", SysMLModelParser::parseOwnedSubsetting, "subsettedFeature", "", ""),
                rule("ownedReferenceSubsetting", SysMLModelParser::parseOwnedReferenceSubsetting, "referencedFeature", "", ""),
                rule("ownedCrossSubsetting", SysMLModelParser::parseOwnedCrossSubsetting, "crossedFeature", "", ""),
                rule("ownedRedefinition", SysMLModelParser::parseOwnedRedefinition, "redefinedFeature", "", ""),
                rule("flowEndSubsetting", SysMLModelParser::parseFlowEndSubsetting, "referencedFeature", "", "."),
                rule("flowRedefinition", SysMLModelParser::parseFlowRedefinition, "redefinedFeature", "", ""),
                rule("initialNodeMember", SysMLModelParser::parseInitialNodeMember, MEMBER_ELEMENT, "first", ";"),
                rule("transitionSourceMember", SysMLModelParser::parseTransitionSourceMember, MEMBER_ELEMENT, "", ""),
                rule("referenceTyping", SysMLModelParser::parseReferenceTyping, "type", "", ""),
                rule("featureChainMember", SysMLModelParser::parseFeatureChainMember, MEMBER_ELEMENT, "", ""),
                rule("featureReferenceMember", SysMLModelParser::parseFeatureReferenceMember, MEMBER_ELEMENT, "", ""),
                rule("elementReferenceMember", SysMLModelParser::parseElementReferenceMember, MEMBER_ELEMENT, "", ""),
                rule("instantiatedTypeMember", SysMLModelParser::parseInstantiatedTypeMember, MEMBER_ELEMENT, "", ""),
                rule("ownedFeatureChaining", SysMLModelParser::parseOwnedFeatureChaining, "chainingFeature", "", ""),
                rule("parameterRedefinition", SysMLModelParser::parseParameterRedefinition, "redefinedFeature", "", ""));
    }

    /**
     * Names a grammar case and types its parser method reference.
     *
     * @param name the grammar action
     * @param parser the parser entry point
     * @param reference the expected EMF reference name
     * @param prefix the source before the target line
     * @param suffix the source after the target name
     * @return the named test arguments
     */
    private static Arguments rule(String name, IRuleParser parser, String reference, String prefix, String suffix) {
        return Arguments.argumentSet(name, parser, reference, prefix, suffix);
    }

    /**
     * A parser entry point for one rule.
     */
    @FunctionalInterface
    private interface IRuleParser {

        /**
         * Parses the source with the selected grammar rule.
         *
         * @param modelParser the parser
         * @param input the source to parse
         * @param charset the source encoding
         * @return the parse result
         * @throws IOException if the source cannot be read
         */
        ISysMLParseResult<?> parse(SysMLModelParser modelParser, InputStream input, Charset charset) throws IOException;
    }

    /** Checks that a qualified name spans all tokens, including the quotes of its final segment. */
    @Test
    public void qualifiedNameWithColon() throws IOException {
        var result = new SysMLModelParser().parseOwnedFeatureTyping(this.input("\n    P::'Missing Type'"), StandardCharsets.UTF_8);

        assertTrue(result.diagnostic().getChildren().isEmpty());
        assertEquals(1, result.danglingLinks().size());
        DanglingLink link = result.danglingLinks().iterator().next();
        assertEquals(List.of(new Target("P::'Missing Type'", new Position(2, 4, 2, 21))), link.targetOccurrences());
    }

    /** Checks the exclusive end of a multiline quoted name containing a supplementary character. */
    @Test
    public void quotedNameWithLineFeed() throws IOException {
        var result = new SysMLModelParser().parseOwnedFeatureTyping(this.input("P::'First\n  \uD83D\uDE80x'"), StandardCharsets.UTF_8);

        assertTrue(result.diagnostic().getChildren().isEmpty());
        assertEquals(1, result.danglingLinks().size());
        DanglingLink link = result.danglingLinks().iterator().next();
        assertEquals(new Position(1, 0, 2, 5), link.targetOccurrences().getFirst().position());
    }

    /** Checks separate ranges for repeated clients and suppliers, excluding commas and the terminating semicolon. */
    @Test
    public void dependencyWithComma() throws IOException {
        var result = new SysMLModelParser().parseDependency(this.input("dependency from A,\n    A to B,\n    B;"), StandardCharsets.UTF_8);

        assertTrue(result.diagnostic().getChildren().isEmpty());
        assertEquals(2, result.danglingLinks().size());
        DanglingLink clients = result.danglingLinks().stream()
                .filter(link -> "client".equals(link.reference().getName())).findFirst().orElseThrow();
        assertEquals(List.of(new Target("A", new Position(1, 16, 1, 17)), new Target("A", new Position(2, 4, 2, 5))), clients.targetOccurrences());
        DanglingLink supplier = result.danglingLinks().stream()
                .filter(link -> "supplier".equals(link.reference().getName())).findFirst().orElseThrow();
        assertEquals(List.of(new Target("B", new Position(2, 9, 2, 10)), new Target("B", new Position(3, 4, 3, 5))), supplier.targetOccurrences());
    }

    /** Checks that a conjugated port type starts at the tilde. */
    @Test
    public void conjugatedPortTypingWithTilde() throws IOException {
        var result = new SysMLModelParser().parseConjugatedPortTyping(this.input("  ~P::Missing"), StandardCharsets.UTF_8);

        assertTrue(result.diagnostic().getChildren().isEmpty());
        assertEquals(1, result.danglingLinks().size());
        DanglingLink link = result.danglingLinks().iterator().next();
        assertEquals(List.of(new Target("~P::Missing", new Position(1, 2, 1, 13))), link.targetOccurrences());
    }

    private ByteArrayInputStream input(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
