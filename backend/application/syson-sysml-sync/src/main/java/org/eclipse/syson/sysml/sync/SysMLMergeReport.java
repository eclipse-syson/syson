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

/**
 * Outcome of one step of a merge session.
 *
 * @param merged
 *            the draft changes applied to the current model by this step.
 * @param discarded
 *            the draft changes given up by this step because a conflict was settled in favor of the current model.
 * @param overridden
 *            the changes of the current model undone by this step because a conflict was settled in favor of the draft,
 *            such as a concurrent deletion of an element the draft changed.
 * @param blocked
 *            the draft changes that do not conflict themselves but depend on a change of a pending conflict; they are
 *            merged or discarded once that conflict is settled.
 * @param pendingConflicts
 *            the conflicts still waiting for a decision.
 * @param rejectedDecisions
 *            why the decisions given to this step were rejected; when there is a reason, no decision was applied and
 *            nothing was merged.
 * @author cbrun
 */
public record SysMLMergeReport(List<SysMLChange> merged, List<SysMLChange> discarded, List<SysMLChange> overridden, List<SysMLChange> blocked,
        List<SysMLConflict> pendingConflicts, List<String> rejectedDecisions) {

    /**
     * Keeps immutable copies of the lists.
     */
    public SysMLMergeReport {
        merged = List.copyOf(merged);
        discarded = List.copyOf(discarded);
        overridden = List.copyOf(overridden);
        blocked = List.copyOf(blocked);
        pendingConflicts = List.copyOf(pendingConflicts);
        rejectedDecisions = List.copyOf(rejectedDecisions);
    }

    /**
     * Tells whether every draft change has been merged or discarded and no conflict is left.
     *
     * @return {@code true} when the merge is complete.
     */
    public boolean isComplete() {
        return this.blocked.isEmpty() && this.pendingConflicts.isEmpty();
    }
}
