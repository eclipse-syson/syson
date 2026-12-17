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

import java.util.List;
import java.util.Objects;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;

/**
 * Describes one unresolved reference produced while building a parsed model.
 *
 * @param context
 *            the object that owns the unresolved reference
 * @param reference
 *            the unresolved structural reference
 * @param targetOccurrences
 *            the textual qualified names and their source ranges, in occurrence order
 * @param eClass
 *            the expected target type
 */
public record DanglingLink(EObject context, EReference reference, List<Target> targetOccurrences, EClass eClass) {

    /**
     * Creates a link with an immutable snapshot of the target occurrences.
     */
    public DanglingLink {
        targetOccurrences = List.copyOf(targetOccurrences);
    }

    /**
     * Creates a link from names without source ranges.
     *
     * @param context the reference owner
     * @param reference the reference to resolve
     * @param eClass the expected target type
     * @param targets the target names, or {@code null} for an empty list
     */
    public DanglingLink(EObject context, EReference reference, EClass eClass, List<String> targets) {
        this(context, reference, Objects.requireNonNullElse(targets, List.<String>of()).stream().map(Target::new).toList(), eClass);
    }

    /**
     * Returns just the target names for callers that do not need source ranges.
     *
     * @return the target names in occurrence order
     */
    public List<String> targets() {
        return this.targetOccurrences.stream().map(Target::name).toList();
    }

    /**
     * One occurrence of a target name and its source range.
     *
     * @param name the textual qualified name
     * @param position the source range, or {@code null} when unavailable
     */
    public record Target(String name, Position position) {

        /** Creates a target whose name is required and whose position is optional. */
        public Target {
            Objects.requireNonNull(name);
        }

        /**
         * Creates a target with no source range.
         *
         * @param name the textual qualified name
         */
        public Target(String name) {
            this(name, null);
        }
    }

    /**
     * The range of a target in the source text, using the same coordinates as syntax diagnostics.
     *
     * @param line
     *            the one-based start line
     * @param charPositionInLine
     *            the zero-based start column
     * @param endLine
     *            the one-based line of the exclusive end, or -1 if unavailable
     * @param endCharPositionInLine
     *            the zero-based column of the exclusive end, or -1 if unavailable
     */
    public record Position(int line, int charPositionInLine, int endLine, int endCharPositionInLine) {

        /**
         * Creates a position whose end is unavailable.
         *
         * @param line
         *            the one-based start line
         * @param charPositionInLine
         *            the zero-based start column
         */
        public Position(int line, int charPositionInLine) {
            this(line, charPositionInLine, -1, -1);
        }
    }

}
