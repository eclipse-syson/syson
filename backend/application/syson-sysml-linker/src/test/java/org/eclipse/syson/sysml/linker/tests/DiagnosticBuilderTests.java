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
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.emf.common.util.Diagnostic;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.syson.sysml.linker.DiagnosticBuilder;
import org.eclipse.syson.sysml.linker.QualifiedName;
import org.eclipse.syson.sysml.parser.DanglingLink.Position;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.omg.sysml.lang.sysml.Membership;
import org.omg.sysml.lang.sysml.Namespace;
import org.omg.sysml.lang.sysml.Redefinition;
import org.omg.sysml.lang.sysml.SysMLFactory;
import org.omg.sysml.lang.sysml.SysMLPackage;
import org.omg.sysml.logic.SysMLLogicStandaloneSetup;

/**
 * Tests {@link DiagnosticBuilder}.
 *
 * @author Arthur Daussy
 */
public class DiagnosticBuilderTests {

    private static final EReference REDEFINED_FEATURE = SysMLPackage.Literals.REDEFINITION__REDEFINED_FEATURE;

    /**
     * Installs OMG logic delegates before tests create SysML elements.
     */
    @BeforeAll
    public static void beforeClass() {
        SysMLLogicStandaloneSetup.doSetup();
    }

    @Test
    public void newBuilderProducesAnEmptyDiagnostic() {
        Diagnostic diagnostic = new DiagnosticBuilder().buildDiagnostic();

        assertEquals(Diagnostic.OK, diagnostic.getSeverity());
        assertTrue(diagnostic.getChildren().isEmpty());
    }

    @Test
    public void unresolvedReferenceRetainsContextInInsertionOrder() {
        DiagnosticBuilder builder = new DiagnosticBuilder();
        Namespace namespace = SysMLFactory.eINSTANCE.createNamespace();
        Redefinition owner = SysMLFactory.eINSTANCE.createRedefinition();
        QualifiedName qualifiedName = new QualifiedName("missing", 12, 31);

        builder.startDiagnosticContext();
        builder.addNotResolvedLocally(namespace, qualifiedName);
        builder.addNotResolvedViaSpecializations(namespace, qualifiedName);
        builder.addUnresolvedReference(owner, REDEFINED_FEATURE, qualifiedName);
        builder.endDiagnosticContext();

        Diagnostic root = builder.buildDiagnostic();
        assertEquals(Diagnostic.ERROR, root.getSeverity());
        assertEquals(1, root.getChildren().size());
        Diagnostic unresolved = root.getChildren().get(0);
        assertEquals("12:31 - Can't resolve $'s reference redefinedFeature to missing.", unresolved.getMessage());
        assertEquals(3, unresolved.getChildren().size());
        assertEquals(Diagnostic.INFO, unresolved.getChildren().get(0).getSeverity());
        assertEquals("Namespace $ can't resolve missing locally.", unresolved.getChildren().get(0).getMessage());
        assertEquals(Diagnostic.INFO, unresolved.getChildren().get(1).getSeverity());
        assertEquals("Namespace $ can't resolved missing via specializations.", unresolved.getChildren().get(1).getMessage());
        assertEquals(Diagnostic.ERROR, unresolved.getChildren().get(2).getSeverity());
        assertEquals(unresolved.getMessage(), unresolved.getChildren().get(2).getMessage());
    }

    /**
     * A failed lookup with multiple occurrences is expanded only when the root diagnostic is requested.
     * Each occurrence uses the lookup trace as it was recorded.
     */
    @Test
    public void expandsUnresolvedOccurrencesOnRequest() {
        DiagnosticBuilder builder = new DiagnosticBuilder();
        Namespace namespace = SysMLFactory.eINSTANCE.createNamespace();
        Redefinition owner = SysMLFactory.eINSTANCE.createRedefinition();
        var positions = List.of(new Position(12, 3, 12, 17), new Position(13, 5, 13, 19));
        var reads = new AtomicInteger();
        QualifiedName qualifiedName = new QualifiedName("DeferredTarget") {
            /** {@inheritDoc} */
            @Override
            public List<Position> getSourcePositions() {
                reads.incrementAndGet();
                return positions;
            }
        };

        builder.startDiagnosticContext();
        builder.addNotResolvedLocally(namespace, qualifiedName);
        builder.addUnresolvedReference(owner, REDEFINED_FEATURE, qualifiedName);
        builder.addNotResolvedViaImports(namespace, qualifiedName);
        builder.endDiagnosticContext();
        assertEquals(0, reads.get());

        var diagnostics = builder.buildDiagnostic().getChildren();
        assertEquals(1, reads.get());
        assertEquals(2, diagnostics.size());
        for (int i = 0; i < diagnostics.size(); i++) {
            var diagnostic = diagnostics.get(i);
            assertEquals(2, diagnostic.getChildren().size());
            assertEquals(List.of(positions.get(i)), ((QualifiedName) diagnostic.getData().get(2)).getSourcePositions());
        }
        assertSame(diagnostics.getFirst().getChildren().getFirst(), diagnostics.getLast().getChildren().getFirst());
    }

    /**
     * Unresolved references without source coordinates omit the location in both diagnostic formats.
     */
    @Test
    public void unresolvedDiagnosticsOmitMissingSourceLocation() {
        DiagnosticBuilder builder = new DiagnosticBuilder();
        Redefinition owner = SysMLFactory.eINSTANCE.createRedefinition();
        QualifiedName qualifiedName = new QualifiedName("Unlocated");

        builder.startDiagnosticContext();
        builder.addUnresolvedReference(owner, REDEFINED_FEATURE, qualifiedName);
        builder.endDiagnosticContext();
        builder.addUnresolvedRedefinitionViaContainingFeature(owner, REDEFINED_FEATURE, qualifiedName);

        var diagnostics = builder.buildDiagnostic().getChildren();
        assertEquals(2, diagnostics.size());
        var unresolved = diagnostics.getFirst();
        assertEquals("Can't resolve $'s reference redefinedFeature to Unlocated.", unresolved.getMessage());
        assertEquals(unresolved.getMessage(), unresolved.getChildren().getFirst().getMessage());
        assertEquals("Can't resolve $'s reference redefinedFeature to Unlocated via feature not in containing type.", diagnostics.getLast().getMessage());
    }

    @Test
    public void endingAnUnmaterializedContextDiscardsItsDiagnostics() {
        DiagnosticBuilder builder = new DiagnosticBuilder();

        builder.startDiagnosticContext();
        builder.addNotResolvedLocally(SysMLFactory.eINSTANCE.createNamespace(), new QualifiedName("missing", -1, -1));
        builder.endDiagnosticContext();

        assertTrue(builder.buildDiagnostic().getChildren().isEmpty());
    }

    @Test
    public void structuralErrorIsSharedByContextAndRoot() {
        DiagnosticBuilder builder = new DiagnosticBuilder();
        Namespace namespace = SysMLFactory.eINSTANCE.createNamespace();
        Membership importedMembership = SysMLFactory.eINSTANCE.createMembership();
        Redefinition owner = SysMLFactory.eINSTANCE.createRedefinition();
        QualifiedName qualifiedName = new QualifiedName("missing", -1, -1);

        builder.startDiagnosticContext();
        builder.addRecursiveImportNotNamespace(namespace, importedMembership, qualifiedName);
        builder.addUnresolvedReference(owner, REDEFINED_FEATURE, qualifiedName);
        builder.endDiagnosticContext();

        Diagnostic root = builder.buildDiagnostic();
        assertEquals(2, root.getChildren().size());
        Diagnostic structuralError = root.getChildren().get(0);
        Diagnostic unresolved = root.getChildren().get(1);
        assertSame(structuralError, unresolved.getChildren().get(0));
    }

    @Test
    public void clearResetsDiagnosticsAndContexts() {
        DiagnosticBuilder builder = new DiagnosticBuilder();
        builder.startDiagnosticContext();
        builder.addMissingContext(SysMLFactory.eINSTANCE.createRedefinition(), REDEFINED_FEATURE, new QualifiedName("missing", -1, -1));

        builder.clear();

        assertTrue(builder.buildDiagnostic().getChildren().isEmpty());
        builder.startDiagnosticContext();
        builder.endDiagnosticContext();
    }

    @Test
    public void instancesHaveIndependentState() {
        DiagnosticBuilder first = new DiagnosticBuilder();
        DiagnosticBuilder second = new DiagnosticBuilder();
        first.addMissingContext(SysMLFactory.eINSTANCE.createRedefinition(), REDEFINED_FEATURE, new QualifiedName("missing", -1, -1));

        Diagnostic firstDiagnostic = first.buildDiagnostic();
        Diagnostic secondDiagnostic = second.buildDiagnostic();
        assertNotSame(firstDiagnostic, secondDiagnostic);
        assertEquals(1, firstDiagnostic.getChildren().size());
        assertTrue(secondDiagnostic.getChildren().isEmpty());
    }
}
