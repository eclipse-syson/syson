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
package org.eclipse.syson.sysml.sync;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.syson.sysml.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Merges concurrent edits spread over a large generated document of about 3000 lines and 10000 elements, made of many
 * look-alike definitions, which is where matching by structure has the most candidates to tell apart.
 * <p>
 * In every package, Alice renames a definition referred to by a sibling and adds an attribute to another one, while
 * Bob updates the documentation of a third definition and adds a definition.
 * </p>
 *
 * @author cbrun
 */
public class SysMLLargeModelTest {

    private static final String DOCUMENT = "Model.sysml";

    private static final int PACKAGES = 20;

    private static final int DEFINITIONS = 25;

    private final SysMLTextualDocuments documents = SysMLTextualDocuments.withStandardLibraries();

    @DisplayName("GIVEN a large document edited on both sides in every package, WHEN merging, THEN both sides' edits are merged without decision")
    @Test
    public void mergesEditsSpreadOverALargeDocument() {
        Resource current = this.documents.load(DOCUMENT, generate(false, true));
        Map<String, Element> kept = SysMLTextualDocuments.namedElements(List.of(current));
        Resource expected = this.documents.load(DOCUMENT, generate(true, true));
        kept.keySet().retainAll(SysMLTextualDocuments.namedElements(List.of(expected)).keySet());

        SysMLMergeSession session = new SysMLThreeWayMerger().prepare(List.of(this.documents.load(DOCUMENT, generate(false, false))), List.of(current),
                List.of(this.documents.load(DOCUMENT, generate(true, false)))).session().orElseThrow();

        assertThat(session.pendingConflicts()).isEmpty();
        assertThat(session.changes()).filteredOn(change -> change.source() == ChangeSource.DRAFT && change.description().contains("declaredName set to"))
                .as("renames recognized among look-alike definitions").hasSize(PACKAGES);
        assertThat(session.mergeNonConflictingChanges().isComplete()).isTrue();
        assertThat(this.documents.serializeModelOnly(current)).isEqualTo(this.documents.serializeModelOnly(expected));
        Map<String, Element> afterMerge = SysMLTextualDocuments.namedElements(List.of(current));
        assertThat(kept).allSatisfy((qualifiedName, element) -> assertThat(afterMerge.get(qualifiedName)).as(qualifiedName).isSameAs(element));
        assertThat(afterMerge.get("PartDefinition Big::P7::D7_1Renamed")).isSameAs(SysMLTextualDocuments.find(current, "Big::P7::D7_1Renamed").orElseThrow());
    }

    /**
     * Generates a version of the document: with Alice's edits, Bob's edits, both or none.
     */
    private static String generate(boolean alice, boolean bob) {
        StringBuilder text = new StringBuilder("package Big {\n    private import ScalarValues::*;\n");
        for (int pack = 0; pack < PACKAGES; pack++) {
            text.append("    package P").append(pack).append(" {\n");
            for (int definition = 0; definition < DEFINITIONS; definition++) {
                text.append("        part def ").append(name(pack, definition, alice)).append(" {\n");
                text.append("            doc /* Definition ").append(pack).append(' ').append(definition);
                if (bob && definition == 2) {
                    text.append(", reviewed");
                }
                text.append(". */\n");
                text.append("            attribute mass : Real = ").append(definition).append(".0;\n");
                text.append("            attribute power : Real;\n");
                if (definition > 0) {
                    // The second definition, renamed by Alice, is referred to by the third one.
                    int sub = 0;
                    if (definition == 2) {
                        sub = 1;
                    }
                    text.append("            part sub : ").append(name(pack, sub, alice)).append(";\n");
                }
                if (alice && definition == 3) {
                    text.append("            attribute torque : Real;\n");
                }
                text.append("        }\n");
            }
            if (bob) {
                text.append("        part def Extra").append(pack).append(";\n");
            }
            text.append("    }\n");
        }
        return text.append("}\n").toString();
    }

    private static String name(int pack, int definition, boolean alice) {
        String name = "D" + pack + "_" + definition;
        if (alice && definition == 1) {
            name += "Renamed";
        }
        return name;
    }
}
