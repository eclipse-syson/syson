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
import java.util.Optional;

/**
 * Outcome of preparing a merge: either the merge session, or the diagnostics forbidding the merge.
 * <p>
 * Preparing never modifies the versions it is given, so a blocked merge leaves the current model as it was.
 * </p>
 *
 * @param blockingDiagnostics
 *            why the draft cannot be merged; empty when it can.
 * @param session
 *            the merge session when the draft can be merged.
 * @author cbrun
 */
public record SysMLMergePreparation(List<String> blockingDiagnostics, Optional<SysMLMergeSession> session) {

    /**
     * Keeps an immutable copy of the diagnostics.
     */
    public SysMLMergePreparation {
        blockingDiagnostics = List.copyOf(blockingDiagnostics);
    }

    /**
     * Tells whether the draft cannot be merged.
     *
     * @return {@code true} when there are blocking diagnostics and no session.
     */
    public boolean isBlocked() {
        return this.session.isEmpty();
    }
}
