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
package org.eclipse.syson.diagram.services;

import org.eclipse.sirius.components.diagrams.events.IDiagramEvent;

/**
 * Places a newly created action or state in a nested General View compartment for the next render.
 *
 * @param targetObjectId the semantic identifier of the new element
 * @param compartmentOwnerId the semantic identifier of the destination compartment's owner
 */
public record CompartmentPlacementEvent(String targetObjectId, String compartmentOwnerId) implements IDiagramEvent {
}
