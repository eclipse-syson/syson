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

/**
 * Settles a conflict between changes made in the current model and in the draft.
 *
 * @author cbrun
 */
public enum ConflictResolution {

    /**
     * Keeps the current model as it is and discards the draft changes of the conflict, along with the draft changes
     * that depend on them.
     */
    KEEP_CURRENT,

    /**
     * Applies the draft changes of the conflict to the current model, overriding the concurrent changes.
     */
    TAKE_DRAFT
}
