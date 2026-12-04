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

/**
 * Decision sent back by the user of a merge session to settle one conflict.
 *
 * @param conflictId
 *            the identifier of the conflict, as given by {@link SysMLConflict#id()}.
 * @param resolution
 *            how to settle it.
 * @author cbrun
 */
public record SysMLConflictDecision(String conflictId, ConflictResolution resolution) {

    /**
     * Requires both the conflict and its resolution.
     */
    public SysMLConflictDecision {
        Objects.requireNonNull(conflictId);
        Objects.requireNonNull(resolution);
    }
}
