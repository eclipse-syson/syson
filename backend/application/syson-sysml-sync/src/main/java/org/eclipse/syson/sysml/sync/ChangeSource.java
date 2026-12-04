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
 * Tells which concurrent version a change comes from in a three-way merge.
 *
 * @author cbrun
 */
public enum ChangeSource {

    /**
     * The change was made in the current model since the origin, for example by another user editing the model in
     * SysON. It is already part of the current model.
     */
    CURRENT,

    /**
     * The change was made in the draft since the origin, for example by the user editing the model as text. It is
     * merged into the current model.
     */
    DRAFT
}
