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
package org.eclipse.syson.sysml.linker;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.syson.sysml.parser.DanglingLink;
import org.eclipse.syson.sysml.parser.DanglingLink.Position;

/**
 * Groups parsed links for resolution while retaining the source position of each occurrence.
 *
 * @author ylussaud
 */
public class LinkTargetCollector {

    /**
     * Builds the mutable lookup map for parsed links, preserving every occurrence of each lookup name.
     *
     * @param links the parsed references to resolve
     * @return the links to resolve, grouped by owner, reference, and target name
     */
    public Map<EObject, Map<EReference, Set<QualifiedName>>> collect(Collection<DanglingLink> links) {
        Map<ReferenceTarget, List<Position>> occurrences = new LinkedHashMap<>();
        Position unknown = new Position(-1, -1);
        for (DanglingLink link : links) {
            for (var occurrence : link.targetOccurrences()) {
                Position position = Objects.requireNonNullElse(occurrence.position(), unknown);
                var name = new QualifiedName(occurrence.name(), position.line(), position.charPositionInLine(),
                        position.endLine(), position.endCharPositionInLine());
                var target = new ReferenceTarget(link.context(), link.reference(), name);
                occurrences.computeIfAbsent(target, key -> new ArrayList<>()).add(position);
            }
        }

        Map<EObject, Map<EReference, Set<QualifiedName>>> toResolve = new LinkedHashMap<>();
        occurrences.forEach((target, positions) -> toResolve.computeIfAbsent(target.owner(), key -> new LinkedHashMap<>())
                .computeIfAbsent(target.reference(), key -> new LinkedHashSet<>())
                .add(target.name().withSourcePositions(positions)));
        return toResolve;
    }

    /**
     * Identifies occurrences of one name on a reference.
     *
     * @param owner
     *            the object containing the reference
     * @param reference
     *            the reference being resolved
     * @param name
     *            the target name
     */
    private record ReferenceTarget(EObject owner, EReference reference, QualifiedName name) {
    }
}
