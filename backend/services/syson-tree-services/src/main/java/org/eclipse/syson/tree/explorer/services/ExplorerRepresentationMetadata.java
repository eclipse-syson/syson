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
package org.eclipse.syson.tree.explorer.services;

import java.util.AbstractList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.RandomAccess;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.eclipse.sirius.web.domain.boundedcontexts.representationdata.RepresentationMetadata;

/**
 * An Explorer render's metadata list, indexed by target ID for tree expansion.
 *
 * @author arichard
 */
public final class ExplorerRepresentationMetadata extends AbstractList<RepresentationMetadata> implements RandomAccess {

    private final List<RepresentationMetadata> metadata;

    private final Map<String, List<RepresentationMetadata>> byTarget;

    /**
     * Indexes a metadata snapshot while retaining the list expected by Explorer delegates.
     */
    public ExplorerRepresentationMetadata(List<RepresentationMetadata> metadata) {
        this.metadata = List.copyOf(metadata);
        this.byTarget = this.metadata.stream().collect(Collectors.groupingBy(RepresentationMetadata::getTargetObjectId));
    }

    /**
     * Returns the metadata at the given list position.
     */
    @Override
    public RepresentationMetadata get(int index) {
        return this.metadata.get(index);
    }

    /**
     * Returns the number of representations in the snapshot.
     */
    @Override
    public int size() {
        return this.metadata.size();
    }

    /** Returns the metadata bucket for one target to trusted Explorer callers. */
    List<RepresentationMetadata> getForTarget(String targetId) {
        return this.byTarget.getOrDefault(targetId, List.of());
    }

    /**
     * Finds representations by target, including when a caller supplies a plain list.
     */
    public static Stream<RepresentationMetadata> forTarget(List<RepresentationMetadata> metadata, String targetId) {
        if (metadata instanceof ExplorerRepresentationMetadata indexed) {
            return indexed.getForTarget(targetId).stream();
        }
        return metadata.stream().filter(representation -> Objects.equals(representation.getTargetObjectId(), targetId));
    }
}
