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
package org.eclipse.syson.sysml.linker.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.eclipse.syson.sysml.linker.QualifiedName;
import org.junit.jupiter.api.Test;
import org.omg.sysml.lang.sysml.Membership;
import org.omg.sysml.lang.sysml.Namespace;
import org.omg.sysml.lang.sysml.SysMLFactory;

/**
 * Checks qualified name segments and prefixes.
 *
 * @author cbrun
 */
public class QualifiedNameTests {

    /**
     * Checks that diagnostic names preserve decoded segments and their containment order.
     */
    @Test
    public void buildsDiagnosticNamesFromMembershipContainment() {
        Namespace root = SysMLFactory.eINSTANCE.createNamespace();
        Namespace parent = SysMLFactory.eINSTANCE.createNamespace();
        parent.setDeclaredName("a::b");
        Membership parentMembership = SysMLFactory.eINSTANCE.createOwningMembership();
        parentMembership.getOwnedRelatedElement().add(parent);
        root.getOwnedRelationship().add(parentMembership);

        Namespace child = SysMLFactory.eINSTANCE.createNamespace();
        child.setDeclaredName("c::d");
        Membership childMembership = SysMLFactory.eINSTANCE.createOwningMembership();
        childMembership.getOwnedRelatedElement().add(child);
        parent.getOwnedRelationship().add(childMembership);

        QualifiedName name = new QualifiedName(childMembership);

        assertTrue(name.isGlobal());
        assertFalse(name.isConjugated());
        assertEquals("a::b", name.getFirstSegment());
        assertEquals("c::d", name.getLastSegment());
        assertEquals("$::'a::b'::'c::d'", name.toString());
    }

    /**
     * Checks the diagnostic name used when an object has no containing membership.
     */
    @Test
    public void buildsAnEmptyGlobalDiagnosticNameWithoutAMembership() {
        QualifiedName name = new QualifiedName((Membership) null);

        assertTrue(name.isGlobal());
        assertTrue(name.isEmpty());
        assertEquals("$", name.toString());
    }

    @Test
    public void keepsColonsInsideAnUnrestrictedName() {
        QualifiedName name = new QualifiedName("'a::b'");
        assertTrue(name.isLocal());
        assertEquals("a::b", name.getFirstSegment());
    }

    @Test
    public void splitsOutsideUnrestrictedNamesWithEscapedCharacters() {
        QualifiedName name = new QualifiedName("$::'a\\'::b'::'c::d\\\\'");
        assertTrue(name.isGlobal());
        assertFalse(name.isLocal());
        assertEquals("a'::b", name.getFirstSegment());
        QualifiedName member = name.removeFirstSegment();
        assertTrue(member.isLocal());
        assertEquals("c::d\\", member.getFirstSegment());
    }

    @Test
    public void keepsLiteralDoubleColonWhenAddingQualification() {
        QualifiedName name = new QualifiedName("'a::b'");

        assertEquals("'a::b'", name.toString());
        QualifiedName member = new QualifiedName("SI::" + name).removeFirstSegment();
        assertTrue(member.isLocal());
        assertEquals("a::b", member.getFirstSegment());
    }

    @Test
    public void escapesApostropheAndBackslashInRenderedSegmentsWithColons() {
        String text = "$::'a\\'::b'::'c::d\\\\'";
        QualifiedName name = new QualifiedName(text);

        assertEquals(text, name.toString());
    }

    @Test
    public void quotesASegmentEndingWithASingleColon() {
        String text = "'a:'::Member";
        QualifiedName name = new QualifiedName(text);

        assertEquals(text, name.toString());
    }

    @Test
    public void keepsDoubleColonAndEscapedApostropheInTheFirstSegment() {
        QualifiedName firstSegment = new QualifiedName("'a\\'::b'::Member").firstSegmentAsLocalName();

        assertTrue(firstSegment.isLocal());
        assertEquals("a'::b", firstSegment.getFirstSegment());
    }

    @Test
    public void discardsGlobalAndConjugationPrefixes() {
        QualifiedName firstSegment = new QualifiedName("~$::Namespace::Member").firstSegmentAsLocalName();

        assertTrue(firstSegment.isLocal());
        assertFalse(firstSegment.isGlobal());
        assertFalse(firstSegment.isConjugated());
        assertEquals("Namespace", firstSegment.getFirstSegment());
    }

    @Test
    public void keepsADollarSignAsTheFirstSegment() {
        QualifiedName firstSegment = new QualifiedName("'$'::Member").firstSegmentAsLocalName();

        assertTrue(firstSegment.isLocal());
        assertFalse(firstSegment.isGlobal());
        assertEquals("$", firstSegment.getFirstSegment());
    }

    @Test
    public void keepsDollarAsALocalElementName() {
        QualifiedName name = new QualifiedName("'$'");
        assertFalse(name.isGlobal());
        assertTrue(name.isLocal());
        assertEquals("$", name.getFirstSegment());
    }

    @Test
    public void keepsQuotedDollarAsALocalNamespaceName() {
        QualifiedName name = new QualifiedName("'$'::Name");
        assertFalse(name.isGlobal());
        assertEquals("$", name.getFirstSegment());
        assertEquals("Name", name.removeFirstSegment().getFirstSegment());
    }

    @Test
    public void recognizesTheGlobalPrefix() {
        QualifiedName name = new QualifiedName("$::Name");
        assertTrue(name.isGlobal());
        assertEquals("Name", name.getFirstSegment());
        assertEquals("$::Name", name.toString());
    }

    @Test
    public void keepsConjugatedGlobalQualification() {
        QualifiedName name = new QualifiedName("~$::Name");
        assertTrue(name.isGlobal());
        assertTrue(name.isConjugated());
        assertEquals("$::Name::~Name", name.getLongNotation().toString());
    }
}
