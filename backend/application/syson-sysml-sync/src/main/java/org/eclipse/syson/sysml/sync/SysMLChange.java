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

import java.util.Objects;
import java.util.Optional;

import org.eclipse.emf.compare.Diff;

/**
 * A change made in one of the concurrent versions since their origin.
 *
 * @param source
 *            the version the change was made in.
 * @param description
 *            a sentence describing the change to the user, naming the changed element by its qualified name.
 * @param conflictId
 *            the identifier of the conflict the change belongs to, or {@code null} when it does not overlap any change
 *            of the other version.
 * @param diff
 *            the underlying EMF Compare difference, for clients that need the changed model elements.
 * @author cbrun
 */
public record SysMLChange(ChangeSource source, String description, String conflictId, Diff diff) {

    /**
     * Requires everything but the conflict.
     */
    public SysMLChange {
        Objects.requireNonNull(source);
        Objects.requireNonNull(description);
        Objects.requireNonNull(diff);
    }

    /**
     * Gives the conflict the change belongs to, if any.
     *
     * @return the conflict identifier.
     */
    public Optional<String> conflict() {
        return Optional.ofNullable(this.conflictId);
    }
}
