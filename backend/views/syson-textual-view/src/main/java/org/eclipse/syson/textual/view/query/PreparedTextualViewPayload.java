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
import java.util.function.Supplier;

import org.eclipse.sirius.components.core.api.IPayload;

/**
 * A textual view whose detached model can be rendered outside the project queue.
 *
 * @author cbrun
 */
public record PreparedTextualViewPayload(UUID id, Supplier<IPayload> render) implements IPayload {
}
