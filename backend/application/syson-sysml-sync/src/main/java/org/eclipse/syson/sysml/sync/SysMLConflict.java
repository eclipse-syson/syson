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

import java.util.List;
import java.util.Objects;

/**
 * Overlapping changes made in the current model and in the draft, which only a user can settle.
 *
 * @param id
 *            identifies the conflict within its merge session, to send a {@link SysMLConflictDecision} back.
 * @param description
 *            a sentence describing the conflict to the user.
 * @param currentChanges
 *            the changes of the current model involved in the conflict.
 * @param draftChanges
 *            the changes of the draft involved in the conflict.
 * @param resolutions
 *            the decisions that can settle the conflict: both, or only {@link ConflictResolution#KEEP_CURRENT} when the
 *            draft refers to an element that no longer exists in the current model.
 * @author cbrun
 */
public record SysMLConflict(String id, String description, List<SysMLChange> currentChanges, List<SysMLChange> draftChanges,
        List<ConflictResolution> resolutions) {

    /**
     * Requires every component and keeps immutable copies of the changes.
     */
    public SysMLConflict {
        Objects.requireNonNull(id);
        Objects.requireNonNull(description);
        currentChanges = List.copyOf(currentChanges);
        draftChanges = List.copyOf(draftChanges);
        resolutions = List.copyOf(resolutions);
    }
}
