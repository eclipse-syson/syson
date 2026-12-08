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
package org.eclipse.syson.sysml.sync.compare;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.eclipse.emf.common.util.BasicMonitor;
import org.eclipse.emf.common.util.Diagnostic;
import org.eclipse.emf.compare.Comparison;
import org.eclipse.emf.compare.merge.BatchMerger;
import org.eclipse.emf.compare.merge.IMerger;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.sync.SysMLTextualDocuments;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Synchronizes a document with a newer version of its text, for the typical edits of each kind of SysML construct.
 * <p>
 * Each case of {@code twoway/cases} holds the two versions of a document using the standard libraries. Synchronizing
 * the first version with the second must produce the model of the second text, which SysON can export and import
 * again, and keep every element that is still there, as SysON representations refer to model elements by identity.
 * </p>
 * <p>
 * Both models are compared as text without the spellings recorded by their imports: a merge does not carry them, so
 * a reference merged into the first version is named as SysON names it, possibly differently from the second text,
 * while unchanged elements keep their original spelling.
 * </p>
 *
 * @author cbrun
 */
public class SysMLTwoWaySynchronizationTest {

    private final SysMLTextualDocuments documents = SysMLTextualDocuments.withStandardLibraries();

    private final SysMLModelComparator comparator = new SysMLModelComparator();

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = { "requirements", "ports-interfaces", "actions", "states", "values-units", "enums-multiplicities", "specializations",
        "packages-imports", "reorder-comments", "flows", "constraints-calculations", "use-cases" })
    public void synchronizesWithTheNewerText(String scenario) {
        Resource left = this.documents.load("Model.sysml", SysMLTextualDocuments.read("twoway/cases/" + scenario + "/v1.sysml"));
        Resource right = this.documents.load("Model.sysml", SysMLTextualDocuments.read("twoway/cases/" + scenario + "/v2.sysml"));
        Map<String, Element> kept = SysMLTextualDocuments.namedElements(List.of(left));
        kept.keySet().retainAll(SysMLTextualDocuments.namedElements(List.of(right)).keySet());

        Comparison comparison = this.comparator.compare(List.of(left), List.of(right));
        assertThat(comparison.getDiagnostic() == null || comparison.getDiagnostic().getSeverity() < Diagnostic.ERROR).as("comparison without error").isTrue();
        assertThat(comparison.getDifferences()).isNotEmpty();
        new BatchMerger(IMerger.RegistryImpl.createStandaloneInstance()).copyAllRightToLeft(comparison.getDifferences(), new BasicMonitor());

        assertThat(this.comparator.compare(List.of(left), List.of(right)).getDifferences()).isEmpty();
        assertThat(SysMLTextualDocuments.foreignReferences(left)).isEmpty();
        assertThat(this.documents.serializeModelOnly(left)).isEqualTo(this.documents.serializeModelOnly(right));
        this.documents.reimport(left);
        Map<String, Element> afterMerge = SysMLTextualDocuments.namedElements(List.of(left));
        assertThat(kept).allSatisfy((qualifiedName, element) -> assertThat(afterMerge.get(qualifiedName)).as(qualifiedName).isSameAs(element));
    }
}
