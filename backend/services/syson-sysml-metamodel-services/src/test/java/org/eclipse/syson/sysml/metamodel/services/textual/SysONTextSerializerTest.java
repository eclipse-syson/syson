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
package org.eclipse.syson.sysml.metamodel.services.textual;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

import org.eclipse.syson.sysml.Element;
import org.eclipse.syson.sysml.FlowUsage;
import org.eclipse.syson.sysml.NamespaceImport;
import org.eclipse.syson.sysml.Package;
import org.eclipse.syson.sysml.PartDefinition;
import org.eclipse.syson.sysml.PartUsage;
import org.eclipse.syson.sysml.PortUsage;
import org.eclipse.syson.sysml.metamodel.services.MetamodelMutationElementService;
import org.eclipse.syson.sysml.util.ModelBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Test class for {@link SysONTextSerializer}.
 *
 * @author cbrun
 */
public class SysONTextSerializerTest {

    /**
     * SysON stores the variability of a usage, which users can set in the details view, while the OMG metamodel the
     * text is written from derives it.
     */
    @Test
    @DisplayName("GIVEN a usage whose variability is set, WHEN writing its package, THEN the usage is written")
    public void writesVariableUsage() {
        var builder = new ModelBuilder();
        Package root = builder.createWithName(Package.class, "P");
        PartUsage part = builder.createInWithName(PartUsage.class, root, "p");
        part.setIsVariable(true);

        assertThat(new SysONTextSerializer().serialize(root)).contains("part p;");
    }

    /**
     * The textual editor receives the original SysON relationships and their exact text spans, including when
     * multiple targets share an operator. Implied relationships have no span.
     */
    @Test
    @DisplayName("Trace inline specializations and body relationships by their original SysON elements")
    public void tracesRelationshipRanges() {
        var builder = new ModelBuilder();
        var root = builder.createWithName(Package.class, "P");
        var type = builder.createInWithName(PartDefinition.class, root, "T");
        var subtype = builder.createInWithName(PartDefinition.class, root, "U");
        builder.addSubclassification(subtype, type);
        var a = builder.createInWithName(PartUsage.class, root, "a");
        var b = builder.createInWithName(PartUsage.class, root, "b");
        builder.addSubsetting(b, a);
        var c = builder.createInWithName(PartUsage.class, root, "c");
        builder.setType(c, type);
        builder.addSubsetting(c, a);
        builder.addSubsetting(c, b);
        builder.addRedefinition(c, a);
        var reference = builder.addReferenceSubsetting(c, b);
        builder.addSubsetting(c, c);
        var implied = c.getOwnedRelationship().getLast();
        implied.setIsImplied(true);
        var otherPackage = builder.createInWithName(Package.class, root, "Other");
        var namespaceImport = builder.create(NamespaceImport.class);
        namespaceImport.setImportedNamespace(otherPackage);
        root.getOwnedRelationship().add(namespaceImport);

        var serializer = new SysONTextSerializer();
        var ranges = new IdentityHashMap<Element, List<int[]>>();
        var text = serializer.serializeWithElementRanges(root, (element, start, end) ->
                ranges.computeIfAbsent(element, key -> new ArrayList<>()).add(new int[] { start, end }));

        assertThat(text).isEqualTo(serializer.serialize(root));
        assertThat(ranges).doesNotContainKey(implied);
        this.assertRange(text, ranges, b, "part b :> a;");
        this.assertRange(text, ranges, b.getOwnedRelationship().getFirst(), ":> a");
        this.assertRange(text, ranges, subtype.getOwnedRelationship().getFirst(), ":> T");
        this.assertRange(text, ranges, c.getOwnedRelationship().get(0), ": T");
        this.assertRange(text, ranges, c.getOwnedRelationship().get(1), ":> a");
        this.assertRange(text, ranges, c.getOwnedRelationship().get(2), "b");
        this.assertRange(text, ranges, c.getOwnedRelationship().get(3), ":>> a");
        this.assertRange(text, ranges, reference, "::> b");
        this.assertRange(text, ranges, namespaceImport, "private import Other::*;");
    }

    /**
     * A flow with qualified endpoint paths has a separate range for each original FlowEnd element.
     */
    @Test
    @DisplayName("Trace each FlowEnd to its complete endpoint path")
    public void tracesFlowEndRanges() {
        var builder = new ModelBuilder();
        var root = builder.createWithName(Package.class, "P");
        var a = builder.createInWithName(PartUsage.class, root, "a");
        var b = builder.createInWithName(PartUsage.class, root, "b");
        var source = builder.createInWithName(PortUsage.class, a, "outPort");
        var target = builder.createInWithName(PortUsage.class, b, "inPort");
        var flow = builder.createWithName(FlowUsage.class, "f");
        var mutations = new MetamodelMutationElementService();
        mutations.addChildInParent(root, flow);
        flow.getOwnedRelationship().add(mutations.createFlowConnectionEnd(source));
        flow.getOwnedRelationship().add(mutations.createFlowConnectionEnd(target));

        var serializer = new SysONTextSerializer();
        var ranges = new IdentityHashMap<Element, List<int[]>>();
        var text = serializer.serializeWithElementRanges(root, (element, start, end) ->
                ranges.computeIfAbsent(element, key -> new ArrayList<>()).add(new int[] { start, end }));

        assertThat(text).isEqualTo(serializer.serialize(root)).contains("flow f from a.outPort to b.inPort;");
        this.assertRange(text, ranges, flow.getFlowEnd().getFirst(), "a.outPort");
        this.assertRange(text, ranges, flow.getFlowEnd().getLast(), "b.inPort");
    }

    /** Asserts that one original element has exactly one range containing the expected text. */
    private void assertRange(String text, IdentityHashMap<Element, List<int[]>> ranges, Element element, String expected) {
        assertThat(ranges.get(element)).singleElement().satisfies(range ->
                assertThat(text.substring(range[0], range[1]).stripTrailing()).isEqualTo(expected));
    }
}
