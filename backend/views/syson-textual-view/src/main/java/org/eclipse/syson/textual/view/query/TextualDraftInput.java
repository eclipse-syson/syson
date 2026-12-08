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
package org.eclipse.syson.textual.view.query;

import java.util.UUID;

import org.eclipse.sirius.components.core.api.IInput;

/**
 * Requests validation of a document draft.
 *
 * @author cbrun
 */
public record TextualDraftInput(UUID id, String documentId, String snapshotId, String text) implements IInput {
}
